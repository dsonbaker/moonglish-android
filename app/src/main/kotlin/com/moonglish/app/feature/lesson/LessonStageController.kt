package com.moonglish.app.feature.lesson

import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.data.lessons.Clip
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.media.ClipPlayer
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.media.ClipReadiness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant

/** O que segura o trecho e a contagem parados (seção 5). */
enum class LessonHold {
    /** App em segundo plano: pausa e, na volta, fica pausado. Não registra saída (Q5). */
    BACKGROUND,

    /** Menu de etapas aberto: pausa o trecho e a contagem até fechar. */
    MENU,
}

/**
 * A lição em andamento na página encaixada (S-09): as 3 etapas, a contagem, os controles e a
 * reprodução assinada. Uma instância por visita à página; sair descarta tudo.
 *
 * Ritmo (D1, protótipo aprovado): o trecho começa sozinho sem legenda; ao terminar, a contagem de
 * 2,5 s leva à etapa 2 com legenda em inglês; ao terminar de novo, a contagem de 1,5 s abre o
 * exercício com o trecho pausado. Nada avança sozinho depois disso e o trecho não toca em laço.
 * O exercício pode ser recolhido (P33): o trecho fica pausado e, se tocar até o fim, o mesmo
 * exercício abre de novo depois do aviso de 1,5 s, sem passar para a etapa seguinte.
 *
 * Reprodução (P26): só pela URL assinada. Passou do `expires_at` ou o player recebeu 401 ou 403, o
 * app pede outra em `POST /v1/clips/{id}/playback` e continua do mesmo ponto, sem erro visível. Se a
 * renovação falhar, ou a URL nova também for recusada, o trecho fica com erro e "Tentar de novo".
 */
class LessonStageController(
    lessonId: String,
    private val clip: Clip,
    private val player: ClipPlayer,
    private val renewPlayback: suspend (clipId: String) -> ApiResult<Playback>,
    private val events: AnalyticsEvents,
    private val scope: CoroutineScope,
    private val now: () -> Instant,
    private val isOnline: () -> Boolean,
    private val timing: LessonTiming = LessonTiming(),
    private val onPlaybackRenewed: (Playback) -> Unit = {},
) {
    private val _state = MutableStateFlow(LessonStageState(lessonId = lessonId, durationMs = clip.durationMs))
    val state: StateFlow<LessonStageState> = _state.asStateFlow()

    /** Posição contínua do trecho, lida a cada [LessonTiming.positionTickMillis] enquanto toca. */
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private var playback: Playback = clip.playback
    private var arrival = LessonArrival.OPEN
    private var screenReader = false
    private var autoPlayAllowed = false
    private var settled = false
    private val holds = mutableSetOf<LessonHold>()

    /** O trecho tocou até o fim e está parado no último quadro. */
    private var ended = false

    /**
     * Já renovou depois de um 401 ou 403; outra recusa da URL nova vira erro, sem renovar em laço.
     * Volta a valer com "Tentar de novo" e depois de uma renovação pelo `expires_at`.
     */
    private var renewedAfterRefusal = false

    /** Depois de "Tentar de novo", toca assim que ficar pronto (a lição já tinha começado). */
    private var playWhenReady = false
    private var exited = false

    private var countdownJob: Job? = null
    private var positionJob: Job? = null
    private var loadJob: Job? = null
    private var loadTimeoutJob: Job? = null

    /** Começa a visita: carrega o trecho e, depois do encaixe, toca sozinho quando puder. */
    fun start(
        arrival: LessonArrival,
        screenReaderOn: Boolean,
    ) {
        this.arrival = arrival
        screenReader = screenReaderOn
        arrivalStatus()?.let { status ->
            val duration = if (status == ClipStatus.Ready) player.durationMs ?: clip.durationMs else clip.durationMs
            _state.update { it.copy(clipStatus = status, durationMs = duration) }
        }
        scope.launch {
            player.events.collect { event -> if (event.clipId == clip.id) onPlayerEvent(event) }
        }
        scope.launch {
            delay(timing.settleMillis + if (screenReader) timing.screenReaderAnnouncementMillis else 0L)
            settled = true
            maybeAutoPlay()
        }
        load(positionMs = 0, thenPlay = false, forceRenew = false)
    }

    /**
     * P30b: a lição que chega pré-carregada não passa pelo estado Carregando. Com o player da página
     * já preparado, começa pronta; com o começo do trecho só na memória, espera o decodificador no
     * quadro do trecho. Sem pré-carga, ou com a URL vencida (renova antes), fica o Carregando.
     */
    private fun arrivalStatus(): ClipStatus? {
        if (playback.isExpiredAt(now())) return null
        return when (player.readiness(clip.id, playback.hlsUrl)) {
            ClipReadiness.READY -> ClipStatus.Ready
            ClipReadiness.PRELOADED -> ClipStatus.Preparing
            ClipReadiness.NOT_LOADED -> null
        }
    }

    /** Q1: falso enquanto a S-40 está aberta e até 300 ms depois de ela sair. */
    fun setAutoPlayAllowed(allowed: Boolean) {
        autoPlayAllowed = allowed
        maybeAutoPlay()
    }

    fun setHold(
        hold: LessonHold,
        on: Boolean,
    ) {
        if (on) {
            if (holds.add(hold) && _state.value.playing) pause()
        } else if (holds.remove(hold)) {
            // O trecho fica pausado (o aluno toca para continuar); a contagem retoma sozinha.
            maybeAutoPlay()
        }
    }

    fun togglePlay() {
        val current = _state.value
        if (!current.canAnswer || exited) return
        if (current.playing) {
            pause()
            return
        }
        cancelCountdown()
        if (ended) {
            seekToStart()
            _state.update { it.copy(attempt = it.attempt.copy(replayCount = it.attempt.replayCount + 1)) }
        }
        play()
    }

    /** "Repetir trecho do início": volta ao início na mesma etapa e toca. */
    fun repeat() {
        if (!_state.value.canAnswer || exited) return
        cancelCountdown()
        seekToStart()
        _state.update { it.copy(attempt = it.attempt.copy(replayCount = it.attempt.replayCount + 1)) }
        play()
    }

    /** 0,75x até desligar; continua ligado ao repetir e ao trocar de etapa. */
    fun toggleSlow() {
        if (exited) return
        val slow = !_state.value.slow
        player.setSlow(slow)
        _state.update {
            it.copy(slow = slow, attempt = if (slow) it.attempt.copy(slowPlaybackUsed = true) else it.attempt)
        }
    }

    /** Legenda em qualquer etapa; ligar na etapa 1 fica guardado para a tentativa. */
    fun toggleCaption() {
        if (exited) return
        _state.update {
            val on = !it.captionOn
            val manual = it.attempt.subtitleManuallyEnabled || (on && it.stage == SubtitleStage.NONE)
            it.copy(captionOn = on, attempt = it.attempt.copy(subtitleManuallyEnabled = manual))
        }
    }

    /** Seletor (ou menu) de etapa: o trecho passa a tocar na etapa escolhida, do início. */
    fun selectStage(stage: SubtitleStage) = changeStage(stage, StageTrigger.SELECTOR)

    /** "Pular para o exercício": abre o exercício e guarda a etapa em que o aluno estava. */
    fun skipToExercise() {
        if (!_state.value.canSkip || exited) return
        enterExercise(StageTrigger.SKIP)
    }

    /**
     * "Recolher exercício" (P33b, P33c): a página volta ao arranjo de assistir na mesma etapa, com o
     * trecho pausado no mesmo ponto. Se ele tocava na parte de cima, pausa ali. Nada toca sozinho.
     */
    fun collapseExercise() {
        val current = _state.value
        if (!current.inExercise || exited) return
        if (current.playing) pause()
        _state.update { it.copy(inExercise = false, exerciseCollapsed = true) }
    }

    /**
     * "Voltar ao exercício" (P33d): abre o mesmo exercício de novo, com o trecho pausado. Não muda a
     * etapa em que o exercício abriu da primeira vez nem conta como avanço.
     */
    fun returnToExercise() {
        if (!_state.value.canReturnToExercise || exited) return
        enterExercise(trigger = null)
    }

    /** "Seguir agora" no aviso de contagem. */
    fun countdownGoNow() {
        if (_state.value.countdown == null) return
        countdownJob?.cancel()
        finishCountdown()
    }

    /** "Pausar" e "Retomar" no aviso de contagem (WCAG 2.2.1 e 2.2.2). */
    fun countdownTogglePause() {
        _state.update { current -> current.copy(countdown = current.countdown?.let { it.copy(paused = !it.paused) }) }
    }

    /** "Tentar de novo" no erro do trecho. */
    fun retry() {
        if (_state.value.clipStatus !is ClipStatus.Failed || exited) return
        renewedAfterRefusal = false
        playWhenReady = _state.value.started
        _state.update { it.copy(clipStatus = ClipStatus.Loading) }
        load(positionMs = 0, thenPlay = false, forceRenew = false)
    }

    /**
     * Saída sem concluir (deslizar ou trocar de aba): o trecho para, o progresso é descartado e o
     * `lesson_exited` registra o passo, só se a lição tinha começado (F1). Sem confirmação (V3).
     */
    fun exit(reason: LessonExitReason) {
        if (exited) return
        exited = true
        countdownJob?.cancel()
        positionJob?.cancel()
        loadJob?.cancel()
        loadTimeoutJob?.cancel()
        val current = _state.value
        if (current.started) {
            events.capture(
                LessonEvents.LESSON_EXITED,
                mapOf(
                    LessonEvents.PROP_LESSON_ID to current.lessonId,
                    LessonEvents.PROP_STEP to current.step.analyticsValue,
                    LessonEvents.PROP_STAGE to current.stage.number,
                    LessonEvents.PROP_REASON to reason.analyticsValue,
                ),
            )
        }
        player.stop()
        _state.update { it.copy(playing = false, countdown = null) }
    }

    private fun maybeAutoPlay() {
        val current = _state.value
        if (exited || current.started || !autoPlayAllowed || !settled || holds.isNotEmpty()) return
        if (current.clipStatus != ClipStatus.Ready) return
        play()
    }

    private fun play() {
        if (exited) return
        if (holds.contains(LessonHold.MENU)) return
        markStarted()
        ended = false
        _state.update { it.copy(playing = true) }
        if (playback.isExpiredAt(now())) {
            // URL vencida: renova e continua do mesmo ponto, sem erro visível.
            load(positionMs = player.positionMs, thenPlay = true, forceRenew = true)
            return
        }
        player.play()
        startPositionUpdates()
    }

    private fun pause() {
        player.pause()
        positionJob?.cancel()
        val position = player.positionMs.coerceIn(0, _state.value.durationMs)
        _position.value = position
        _state.update { it.copy(playing = false, positionMs = position) }
    }

    private fun seekToStart() {
        ended = false
        player.seekTo(0)
        _position.value = 0
        _state.update { it.copy(positionMs = 0) }
    }

    private fun markStarted() {
        val current = _state.value
        if (current.started) return
        _state.update { it.copy(started = true) }
        events.capture(
            LessonEvents.LESSON_STARTED,
            mapOf(
                LessonEvents.PROP_LESSON_ID to current.lessonId,
                LessonEvents.PROP_ARRIVAL to arrival.analyticsValue,
            ),
        )
    }

    private fun changeStage(
        stage: SubtitleStage,
        trigger: StageTrigger,
    ) {
        val current = _state.value
        if (exited || !current.canAnswer) return
        if (stage == SubtitleStage.PORTUGUESE && !current.stage3Available) return
        cancelCountdown()
        _state.update { it.copy(stage = stage, captionOn = stage != SubtitleStage.NONE) }
        seekToStart()
        play()
        if (current.stage != stage) stageChanged(current.stage, stage, trigger)
    }

    /**
     * Abre o exercício na metade de baixo, com o trecho pausado (H5). Com o exercício recolhido, é o
     * mesmo exercício voltando (P33d), pelo botão ([trigger] nulo) ou pelo fim do trecho: a etapa da
     * primeira abertura fica. Só o "Pular" registra evento de etapa.
     */
    private fun enterExercise(trigger: StageTrigger?) {
        val current = _state.value
        if (current.inExercise) return
        cancelCountdown()
        if (current.playing) pause()
        _state.update {
            it.copy(
                inExercise = true,
                exerciseCollapsed = false,
                exerciseReopened = it.exerciseReopened || it.exerciseCollapsed,
                attempt = it.attempt.copy(answeredAfterStage = it.attempt.answeredAfterStage ?: it.stage),
            )
        }
        // "Pular" fica registrado com a etapa em que o aluno respondeu (plano de teste LI-H4-05).
        if (trigger == StageTrigger.SKIP) stageChanged(current.stage, current.stage, trigger)
    }

    private fun stageChanged(
        from: SubtitleStage,
        to: SubtitleStage,
        trigger: StageTrigger,
    ) {
        events.capture(
            LessonEvents.SUBTITLE_STAGE_CHANGED,
            mapOf(
                LessonEvents.PROP_LESSON_ID to _state.value.lessonId,
                LessonEvents.PROP_FROM_STAGE to from.number,
                LessonEvents.PROP_TO_STAGE to to.number,
                LessonEvents.PROP_TRIGGER to trigger.analyticsValue,
            ),
        )
    }

    private fun onPlayerEvent(event: ClipPlayerEvent) {
        if (exited) return
        when (event) {
            is ClipPlayerEvent.Ready -> onReady()
            is ClipPlayerEvent.Ended -> onEnded()
            is ClipPlayerEvent.Failed -> onFailed(event.httpStatus)
        }
    }

    private fun onReady() {
        loadTimeoutJob?.cancel()
        val duration = player.durationMs ?: clip.durationMs
        _state.update { it.copy(clipStatus = ClipStatus.Ready, durationMs = duration) }
        if (playWhenReady) {
            playWhenReady = false
            play()
        } else {
            maybeAutoPlay()
        }
    }

    private fun onEnded() {
        val current = _state.value
        positionJob?.cancel()
        ended = true
        _position.value = _state.value.durationMs
        _state.update { it.copy(playing = false, positionMs = it.durationMs) }
        when (current.countdownAfterClipEnds()) {
            CountdownTarget.ENGLISH_STAGE -> startCountdown(CountdownTarget.ENGLISH_STAGE, timing.toEnglishStageMillis)
            // Também com o exercício recolhido: o mesmo exercício abre de novo (P33d).
            CountdownTarget.EXERCISE -> startCountdown(CountdownTarget.EXERCISE, timing.toExerciseMillis)
            null -> Unit
        }
    }

    private fun onFailed(httpStatus: Int?) {
        val refused = httpStatus == HTTP_UNAUTHORIZED || httpStatus == HTTP_FORBIDDEN
        if (refused && !renewedAfterRefusal) {
            renewedAfterRefusal = true
            load(positionMs = _position.value, thenPlay = _state.value.playing, forceRenew = true)
            return
        }
        fail()
    }

    private fun fail() {
        loadJob?.cancel()
        loadTimeoutJob?.cancel()
        cancelCountdown()
        positionJob?.cancel()
        playWhenReady = false
        _state.update { it.copy(clipStatus = ClipStatus.Failed(offline = !isOnline()), playing = false) }
    }

    /** Carrega o trecho; renova antes se a URL venceu ([forceRenew] depois de 401 ou 403). */
    private fun load(
        positionMs: Long,
        thenPlay: Boolean,
        forceRenew: Boolean,
    ) {
        loadJob?.cancel()
        loadTimeoutJob?.cancel()
        loadTimeoutJob =
            scope.launch {
                delay(timing.loadTimeoutMillis)
                val status = _state.value.clipStatus
                if (status == ClipStatus.Loading || status == ClipStatus.Preparing) fail()
            }
        loadJob =
            scope.launch {
                if (forceRenew || playback.isExpiredAt(now())) {
                    // Renovar pelo tempo não gasta a renovação reservada para um 401 ou 403.
                    if (!forceRenew) renewedAfterRefusal = false
                    _state.update { it.copy(clipStatus = ClipStatus.Loading) }
                    when (val renewed = renewPlayback(clip.id)) {
                        is ApiResult.Success -> {
                            playback = renewed.value
                            onPlaybackRenewed(renewed.value)
                        }
                        is ApiResult.Failure -> {
                            fail()
                            return@launch
                        }
                    }
                }
                player.load(clip.id, playback.hlsUrl, positionMs)
                if (thenPlay) {
                    player.play()
                    startPositionUpdates()
                }
            }
    }

    private fun startCountdown(
        target: CountdownTarget,
        baseMillis: Long,
    ) {
        val total = baseMillis * if (screenReader) timing.screenReaderCountdownFactor else 1
        _state.update { it.copy(countdown = Countdown(target, total, total)) }
        countdownJob?.cancel()
        countdownJob =
            scope.launch {
                while (isActive) {
                    delay(timing.countdownTickMillis)
                    val countdown = _state.value.countdown ?: return@launch
                    // Pausada no aviso, em segundo plano ou com o menu aberto, a contagem não anda.
                    if (countdown.paused || holds.isNotEmpty()) continue
                    val remaining = (countdown.remainingMillis - timing.countdownTickMillis).coerceAtLeast(0)
                    _state.update { it.copy(countdown = countdown.copy(remainingMillis = remaining)) }
                    if (remaining == 0L) break
                }
                finishCountdown()
            }
    }

    private fun finishCountdown() {
        val countdown = _state.value.countdown ?: return
        _state.update { it.copy(countdown = null) }
        when (countdown.target) {
            CountdownTarget.ENGLISH_STAGE -> changeStage(SubtitleStage.ENGLISH, StageTrigger.AUTOMATIC)
            CountdownTarget.EXERCISE -> enterExercise(StageTrigger.AUTOMATIC)
        }
    }

    private fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        if (_state.value.countdown != null) _state.update { it.copy(countdown = null) }
    }

    /**
     * Lê a posição enquanto toca, para a legenda seguir a fala e a barra de tempo andar. O estado da
     * página só muda quando a frase da legenda troca ou o segundo vira; a posição contínua vai em
     * [position], lida só pela legenda e pela barra.
     */
    private fun startPositionUpdates() {
        positionJob?.cancel()
        positionJob =
            scope.launch {
                while (isActive && _state.value.playing) {
                    val current = _state.value
                    val position = player.positionMs.coerceIn(0, current.durationMs)
                    _position.value = position
                    val cueChanged = current.cueAt(clip, position) != current.cueAt(clip, current.positionMs)
                    val secondChanged = position / MILLIS_PER_SECOND != current.positionMs / MILLIS_PER_SECOND
                    if (cueChanged || secondChanged) _state.update { it.copy(positionMs = position) }
                    delay(timing.positionTickMillis)
                }
            }
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1_000L
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
    }
}
