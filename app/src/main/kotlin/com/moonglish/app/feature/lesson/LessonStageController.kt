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

/**
 * O que segura a contagem do círculo Seguir parada, no estado "Contagem pausada" (seção 5, P39); com
 * [holdsClip], também o trecho.
 */
enum class LessonHold(
    val holdsClip: Boolean,
) {
    /** App em segundo plano: pausa e, na volta, fica pausado. Não registra saída (Q5). */
    BACKGROUND(holdsClip = true),

    /** Menu de etapas aberto: pausa o trecho e a contagem até fechar. */
    MENU(holdsClip = true),

    /**
     * Arrasto do feed: o trecho continua tocando durante o arrasto (P29a); só a contagem para e
     * retoma de onde parou se a mesma lição volta ao lugar (seção 5).
     */
    FEED_DRAG(holdsClip = false),
}

/**
 * A lição em andamento na página encaixada (S-09): as 3 etapas, a contagem, os controles e a
 * reprodução assinada. Uma instância por visita à página; sair descarta tudo.
 *
 * Ritmo (D1, com o círculo Seguir do P39): o trecho começa sozinho sem legenda; ao terminar, o anel
 * do círculo Seguir corre 5 s e leva à etapa 2 com legenda em inglês; ao terminar de novo, corre 5 s
 * e abre o exercício com o trecho pausado. Tocar no círculo segue na hora; tocar no vídeo ou em
 * Pausar para a contagem (P39b). Nada avança sozinho depois disso e o trecho não toca em laço.
 * O exercício pode ser recolhido (P33): o trecho fica pausado e, se tocar até o fim, o mesmo
 * exercício abre de novo depois da contagem de 5 s, sem passar para a etapa seguinte.
 *
 * Com leitor de tela, a contagem dobra e só começa depois do anúncio; nunca fica abaixo do "Tempo
 * para agir" das configurações de acessibilidade ([setActionTimeout], P39d).
 *
 * Pedaço escolhido (P36): o aluno arrasta as bolinhas da barra de tempo (ou ajusta pelo leitor de
 * tela) e só o pedaço repete, porque ele pediu; a etapa não avança sozinha e nada reabre. O pedaço vale
 * só na etapa em que foi escolhido, continua com o exercício aberto ou recolhido e é descartado ao sair.
 *
 * Laço (P38): toque duplo em Repetir (ou a ação do leitor de tela) liga o laço, e o trecho inteiro
 * repete na etapa atual, sem contagem e sem abrir o exercício, como o pedaço. Desliga com outro toque
 * duplo, ao trocar de etapa, ao responder, ao sair ou ao escolher um pedaço (P38-q1). As voltas do
 * laço não somam em "repetições" da Tentativa (P38d).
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

    /** Mínimo da contagem pelo "Tempo para agir" das configurações de acessibilidade (P39d). */
    private var actionTimeoutMillis = 0L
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

    /**
     * O pedaço foi ajustado pelo leitor de tela, pelo acesso por interruptor ou pelo teclado (P36g):
     * o passo pausa e mostra o quadro, e o próximo Tocar começa do início do pedaço.
     */
    private var loopAdjusted = false

    /** O pedaço toca depois que a bolinha solta termina de deslizar até a ponta (encaixe, P36e). */
    private var loopPlayJob: Job? = null

    private var countdownJob: Job? = null

    /**
     * O que falta da contagem do círculo Seguir a cada tick. O estado da página só recebe estes
     * valores quando o segundo mostrado vira, ao pausar ou retomar, quando o anúncio do leitor de tela
     * acaba e no fim; o anel anda pelo relógio de quadro, não por eles.
     */
    private var countdownRemainingMillis = 0L
    private var countdownAnnouncementMillis = 0L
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
            if (holds.add(hold) && hold.holdsClip && _state.value.playing) pause()
        } else if (holds.remove(hold)) {
            // O trecho fica pausado (o aluno toca para continuar); a contagem retoma sozinha.
            if (hold.holdsClip) maybeAutoPlay()
        }
        // Estado "Contagem pausada" do círculo Seguir: o anel para onde estava (P39). Pausar e retomar
        // publicam o restante exato, para o anel partir dele sem recuar.
        val paused = holds.isNotEmpty()
        _state.update { current ->
            val countdown = current.countdown
            if (countdown == null || countdown.paused == paused) {
                current
            } else {
                current.copy(
                    countdown =
                        countdown.copy(
                            remainingMillis = countdownRemainingMillis,
                            announcementMillis = countdownAnnouncementMillis,
                            paused = paused,
                        ),
                )
            }
        }
    }

    /** O leitor de tela ligou ou desligou: vale para a próxima contagem (P39d). */
    fun setScreenReader(on: Boolean) {
        screenReader = on
    }

    /**
     * O "Tempo para agir" das configurações de acessibilidade, já calculado para a contagem de 5 s
     * (`calculateRecommendedTimeoutMillis`, P39d): a contagem nunca fica abaixo dele.
     */
    fun setActionTimeout(millis: Long) {
        actionTimeoutMillis = millis
    }

    private val clipHeld: Boolean get() = holds.any { it.holdsClip }

    /**
     * Tocar e pausar, também o toque no vídeo. Com o anel do círculo Seguir correndo (o botão mostra
     * "Pausar"), para a contagem e não toca o trecho: o círculo volta a parado, levando ao exercício
     * (P39b, P39-q3); o próximo toque toca o trecho do início, na mesma etapa. Com um pedaço escolhido
     * (P36, estados.md seção 10), retoma do ponto em que pausou se ele está dentro do pedaço; fora
     * dele, ou depois de ajustar uma bolinha pelo leitor de tela, começa do início do pedaço.
     */
    fun togglePlay() {
        val current = _state.value
        if (!current.canAnswer || exited || current.loopDragging != null) return
        if (current.countdown != null) {
            cancelCountdown()
            _state.update { it.copy(countdownStops = it.countdownStops + 1) }
            return
        }
        if (current.playing) {
            pause()
            return
        }
        cancelCountdown()
        cancelLoopPlay()
        val loop = current.loopRange
        when {
            loop != null -> if (loopAdjusted || player.positionMs !in loop) seekTo(loop.startMs)
            ended -> {
                seekTo(0)
                _state.update { it.copy(attempt = it.attempt.copy(replayCount = it.attempt.replayCount + 1)) }
            }
            loopAdjusted -> seekTo(0)
        }
        loopAdjusted = false
        play()
    }

    /**
     * "Repetir trecho do início" (ou "Repetir pedaço do início", P36e): volta ao início na mesma etapa e
     * toca. É o primeiro toque de Repetir, que age na hora (P38a); com o laço ligado, ele continua.
     */
    fun repeat() {
        val current = _state.value
        if (!current.canAnswer || exited || current.loopDragging != null) return
        cancelCountdown()
        cancelLoopPlay()
        loopAdjusted = false
        seekTo(current.loopRange?.startMs ?: 0)
        _state.update { it.copy(attempt = it.attempt.copy(replayCount = it.attempt.replayCount + 1)) }
        play()
    }

    /**
     * O segundo toque de um toque duplo em Repetir, ou a ação "Ligar laço"/"Desligar laço" do leitor de
     * tela (P38a, P38c): liga ou desliga o laço, sem voltar ao início de novo. Com um pedaço escolhido,
     * não muda nada (o pedaço já repete). Registra `lesson_loop_toggled` com a lição, o estado e a etapa
     * (P38-q3). Devolve o estado novo do laço, ou `null` quando não mudou.
     */
    fun toggleLoop(): Boolean? {
        val current = _state.value
        if (exited || !current.canAnswer || current.loopRange != null || current.loopDragging != null) return null
        val on = !current.loopOn
        // Ligar o laço com o anel correndo para a contagem, como o toque em Repetir (P38a): a etapa
        // fica e o exercício não abre. Desligar não mexe na contagem.
        if (on) cancelCountdown()
        _state.update { it.copy(loopOn = on) }
        events.capture(
            LessonEvents.LESSON_LOOP_TOGGLED,
            mapOf(
                LessonEvents.PROP_LESSON_ID to current.lessonId,
                LessonEvents.PROP_LOOP_STATE to if (on) LessonEvents.LOOP_ON else LessonEvents.LOOP_OFF,
                LessonEvents.PROP_STAGE to current.stage.number,
            ),
        )
        return on
    }

    /**
     * O aluno começou a arrastar a bolinha [handle] da barra de tempo (P36b): o trecho pausa sem som
     * e, se o anel do círculo Seguir corria, a contagem para e a etapa fica. Só com o trecho pronto e a barra na
     * tela (fora do exercício aberto).
     */
    fun startLoopDrag(handle: LoopHandle) {
        val current = _state.value
        if (exited || !current.canAnswer || current.inExercise || current.loopDragging != null) return
        if (current.durationMs <= LoopRange.MIN_MS) return
        cancelLoopPlay()
        cancelCountdown()
        if (current.playing) pause()
        // O pedaço antigo não repete durante o arrasto; o novo entra no player ao soltar.
        if (current.loopRange != null) player.clearLoop()
        _state.update { it.copy(loopDragging = handle) }
    }

    /**
     * A bolinha [handle] sob o dedo, no ponto [positionMs] do trecho: ela para a 1 s da outra (P36e) e
     * o vídeo mostra o quadro dela; a legenda, se ligada, mostra a frase daquele ponto.
     */
    fun dragLoopHandle(
        handle: LoopHandle,
        positionMs: Long,
    ) {
        val current = _state.value
        if (exited || current.loopDragging != handle) return
        val duration = current.durationMs
        val range = (current.loopRange ?: LoopRange.whole(duration)).moved(handle, positionMs, duration)
        val at = range.valueOf(handle)
        player.scrubTo(at)
        ended = false
        _position.value = at
        _state.update { it.copy(loopRange = range.orNullIfWhole(duration), positionMs = at) }
    }

    /**
     * O aluno soltou a bolinha [handle]. A menos de 0,3 s da sua ponta, ela encaixa nela (P36e); com as
     * duas nas pontas vale o trecho inteiro. Depois o trecho toca, com som, desde o início do pedaço,
     * mesmo que estivesse pausado antes (P36b). Se encaixou, toca depois de [settleMillis], o tempo de
     * a bolinha deslizar até a ponta (zero com "Remover animações"). Devolve se encaixou, para a
     * vibração leve.
     */
    fun releaseLoopHandle(
        handle: LoopHandle,
        settleMillis: Long = 0,
    ): Boolean {
        val current = _state.value
        if (exited || current.loopDragging != handle) return false
        val duration = current.durationMs
        val chosen = current.loopRange ?: LoopRange.whole(duration)
        val snapped = chosen.snapped(handle, duration)
        val range = (snapped ?: chosen).orNullIfWhole(duration)
        val start = range?.startMs ?: 0
        loopAdjusted = false
        // Escolher um pedaço com o laço ligado: o pedaço vale e o laço desliga (P38-q1).
        _state.update { it.copy(loopRange = range, loopDragging = null, loopOn = it.loopOn && range == null) }
        seekTo(start)
        applyLoop()
        if (snapped != null && settleMillis > 0) {
            loopPlayJob =
                scope.launch {
                    delay(settleMillis)
                    playChosenRange()
                }
        } else {
            playChosenRange()
        }
        return snapped != null
    }

    /**
     * Um passo de 0,5 s da bolinha [handle] pelo leitor de tela, pelo acesso por interruptor ou pelo
     * teclado (P36g, a alternativa ao arrasto): respeita o mínimo de 1 s e o encaixe. O passo pausa o
     * trecho e mostra o quadro, sem tocar sozinho, para o som não falar por cima do valor novo.
     */
    fun stepLoopHandle(
        handle: LoopHandle,
        forward: Boolean,
    ) {
        val current = _state.value
        if (exited || !current.canAnswer || current.inExercise || current.loopDragging != null) return
        val duration = current.durationMs
        if (duration <= LoopRange.MIN_MS) return
        val before = current.loopRange ?: LoopRange.whole(duration)
        val range = before.stepped(handle, forward, duration)
        if (range == before) return
        cancelLoopPlay()
        cancelCountdown()
        if (current.playing) pause()
        val at = range.valueOf(handle)
        player.seekTo(at)
        ended = false
        loopAdjusted = true
        _position.value = at
        val chosen = range.orNullIfWhole(duration)
        _state.update { it.copy(loopRange = chosen, positionMs = at, loopOn = it.loopOn && chosen == null) }
        applyLoop()
    }

    /**
     * A resposta do exercício (o exercício, o envio e a S-10 chegam no ticket 05, que chama este
     * ponto). A primeira resposta da lição libera a etapa 3 e o pedaço escolhido volta às pontas
     * (P36d); nas respostas seguintes o pedaço continua (P36-q1). O laço desliga em qualquer resposta
     * (P38b). Devolve as ajudas que a Tentativa leva, com o pedaço escolhido usado antes de responder
     * (P36h); o laço não entra nela (P38d).
     */
    fun answerExercise(): AttemptHelps {
        val current = _state.value
        if (exited || !current.canAnswer) return current.attempt
        if (current.loopOn) _state.update { it.copy(loopOn = false) }
        if (!current.stage3Available) {
            resetLoop()
            _state.update { it.copy(stage3Available = true) }
        }
        return current.attempt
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

    /**
     * Toque no círculo Seguir (P39a, P39b). Com o anel correndo ou pausado, segue na hora para o
     * destino da contagem: começa a etapa 2 ou abre o exercício (o mesmo, com o exercício recolhido).
     * Parado com o exercício recolhido, abre o mesmo exercício, como o antigo botão "Voltar ao
     * exercício" ([returnToExercise], P40a). Parado antes do primeiro exercício, abre o exercício na
     * etapa atual, como o antigo "Pular para o exercício": a Tentativa guarda a etapa em que o aluno
     * respondeu (D-04) e o `subtitle_stage_changed` sai com o gatilho `skip`. Não troca de etapa: o
     * laço e o pedaço continuam (P36d, P38b).
     */
    fun follow() {
        if (exited) return
        val current = _state.value
        when {
            current.countdown != null -> {
                countdownJob?.cancel()
                finishCountdown()
            }
            current.canReturnToExercise -> returnToExercise()
            current.canFollowToExercise -> enterExercise(StageTrigger.SKIP)
        }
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
     * Volta ao exercício recolhido (P33d), pelo círculo Seguir parado (P40a): abre o mesmo exercício de
     * novo, com o trecho pausado. Não muda a etapa em que o exercício abriu da primeira vez, não conta
     * como avanço e não gera Tentativa nem evento.
     */
    fun returnToExercise() {
        if (!_state.value.canReturnToExercise || exited) return
        enterExercise(trigger = null)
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
        loopPlayJob?.cancel()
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
        // O laço sai com o resto do progresso parcial (H9), sem evento (P38-q3).
        _state.update { it.copy(playing = false, countdown = null, loopOn = false) }
    }

    private fun maybeAutoPlay() {
        val current = _state.value
        if (exited || current.started || !autoPlayAllowed || !settled || clipHeld) return
        if (current.clipStatus != ClipStatus.Ready) return
        play()
    }

    private fun play() {
        if (exited) return
        if (holds.contains(LessonHold.MENU)) return
        markStarted()
        ended = false
        _state.update {
            // Um pedaço escolhido tocou antes de responder (P36h).
            val attempt = if (it.loopRange != null) it.attempt.copy(loopRangeUsed = true) else it.attempt
            it.copy(playing = true, attempt = attempt)
        }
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

    private fun seekTo(positionMs: Long) {
        ended = false
        player.seekTo(positionMs)
        _position.value = positionMs
        _state.update { it.copy(positionMs = positionMs) }
    }

    /** O pedaço escolhido no player: repete só ele (P36c), ou o trecho inteiro sem pedaço. */
    private fun applyLoop() {
        val loop = _state.value.loopRange
        if (loop == null) player.clearLoop() else player.setLoop(loop.startMs, loop.endMs)
    }

    /** As bolinhas voltam às pontas (P36d): vale o trecho inteiro de novo. */
    private fun resetLoop() {
        loopAdjusted = false
        cancelLoopPlay()
        if (_state.value.loopRange == null) return
        _state.update { it.copy(loopRange = null) }
        player.clearLoop()
    }

    /** Toca o pedaço que acabou de ser escolhido, se nada segura o trecho (segundo plano, menu). */
    private fun playChosenRange() {
        if (exited || clipHeld || _state.value.loopDragging != null) return
        play()
    }

    private fun cancelLoopPlay() {
        loopPlayJob?.cancel()
        loopPlayJob = null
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
        if (current.loopDragging != null) return
        cancelCountdown()
        // O pedaço e o laço valem só na etapa em que foram escolhidos (P36d, P38b); a mesma etapa de
        // novo toca o pedaço e mantém o laço.
        if (stage != current.stage) resetLoop()
        loopAdjusted = false
        _state.update {
            it.copy(stage = stage, captionOn = stage != SubtitleStage.NONE, loopOn = it.loopOn && stage == current.stage)
        }
        seekTo(_state.value.loopRange?.startMs ?: 0)
        play()
        if (current.stage != stage) stageChanged(current.stage, stage, trigger)
    }

    /**
     * Abre o exercício na metade de baixo, com o trecho pausado (H5). Com o exercício recolhido, é o
     * mesmo exercício voltando (P33d), pelo círculo Seguir parado ([trigger] nulo, P40a) ou pelo fim do trecho: a etapa da
     * primeira abertura fica. Só o círculo Seguir parado ([StageTrigger.SKIP]) registra evento de etapa.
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
        // O círculo parado fica registrado com a etapa em que o aluno respondeu (plano de teste LI-H4-05).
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
        // Só o fim que o trecho alcança tocando conta. A busca do fim exato, ao levar a bolinha de fim
        // até a ponta (arrasto ou passo do leitor de tela), também deixa o player no fim, com o trecho
        // pausado: isso não começa a contagem nem reabre o exercício (P36b, P36c, P36g).
        if (!current.playing || current.loopDragging != null) return
        val loop = current.loopRange
        if (loop != null) {
            // Pedaço que vai até o fim do trecho: volta na hora ao início dele, sem contagem, e a etapa
            // não avança; também no exercício, aberto ou recolhido, que não reabre sozinho (P36c,
            // P36-q2): o anel do círculo Seguir não corre (P39c).
            seekTo(loop.startMs)
            play()
            return
        }
        if (current.loopOn) {
            // Laço (P38b): volta na hora ao início do trecho, sem contagem; a etapa não avança, o
            // exercício não abre sozinho e o anel não corre (P39c). A volta não soma em "repetições" (P38d).
            seekTo(0)
            play()
            return
        }
        positionJob?.cancel()
        ended = true
        _position.value = _state.value.durationMs
        _state.update { it.copy(playing = false, positionMs = it.durationMs) }
        // Também com o exercício recolhido: o mesmo exercício abre de novo (P33d).
        current.countdownAfterClipEnds()?.let(::startCountdown)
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
                // Carregar tira o pedaço do player; ele continua valendo (URL renovada, "Tentar de novo").
                _state.value.loopRange?.let { player.setLoop(it.startMs, it.endMs) }
                if (thenPlay) {
                    player.play()
                    startPositionUpdates()
                }
            }
    }

    /**
     * O anel do círculo Seguir começa a correr (P39b). Com leitor de tela, dobra e só anda depois do
     * anúncio; nunca fica abaixo do "Tempo para agir" (P39d). Em segundo plano, com o menu aberto ou
     * durante um arrasto do feed, fica pausada onde estava.
     */
    private fun startCountdown(target: CountdownTarget) {
        val base = timing.followCountdownMillis
        val total = maxOf(if (screenReader) base * timing.screenReaderCountdownFactor else base, actionTimeoutMillis)
        val announcement = if (screenReader) timing.followAnnouncementMillis else 0L
        countdownRemainingMillis = total
        countdownAnnouncementMillis = announcement
        _state.update {
            it.copy(countdown = Countdown(target, total, total, announcementMillis = announcement, paused = holds.isNotEmpty()))
        }
        countdownJob?.cancel()
        countdownJob =
            scope.launch {
                val tick = timing.countdownTickMillis
                while (isActive) {
                    delay(tick)
                    val shown = _state.value.countdown ?: return@launch
                    if (holds.isNotEmpty()) continue
                    val announcing = countdownAnnouncementMillis > 0
                    if (announcing) {
                        countdownAnnouncementMillis = (countdownAnnouncementMillis - tick).coerceAtLeast(0)
                    } else {
                        countdownRemainingMillis = (countdownRemainingMillis - tick).coerceAtLeast(0)
                    }
                    if (countdownRemainingMillis == 0L) break
                    val next =
                        shown.copy(remainingMillis = countdownRemainingMillis, announcementMillis = countdownAnnouncementMillis)
                    val announcementEnded = announcing && next.announcementMillis == 0L
                    // Os ticks no meio do segundo não publicam: a página não recompõe 10 vezes por segundo.
                    if (announcementEnded || next.remainingSeconds != shown.remainingSeconds) {
                        _state.update { it.copy(countdown = next) }
                    }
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
