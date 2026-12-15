package com.moonglish.app.feature.lesson

import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.data.attempts.AttemptRecorder
import com.moonglish.app.data.attempts.AttemptResult
import com.moonglish.app.data.attempts.CorrectExercises
import com.moonglish.app.data.attempts.GradedAttempt
import com.moonglish.app.data.attempts.PendingAttempt
import com.moonglish.app.data.completions.CompletionDelivery
import com.moonglish.app.data.completions.CompletionRecorder
import com.moonglish.app.data.completions.PendingCompletion
import com.moonglish.app.data.lessons.Clip
import com.moonglish.app.data.lessons.Exercise
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.progress.DailyGoalRecorder
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.data.progress.DayCompletion
import com.moonglish.app.data.progress.RedoLessonRules
import com.moonglish.app.media.ClipPlayer
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.media.ClipReadiness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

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
     * Menu "Mais opções" ou o sheet "Créditos do trecho" aberto (P41c): pausa o trecho e a contagem;
     * ao fechar, o trecho fica pausado no mesmo ponto e a contagem retoma de onde parou (seção 5).
     */
    OPTIONS(holdsClip = true),

    /**
     * Arrasto do feed: o trecho continua tocando durante o arrasto (P29a); só a contagem para e
     * retoma de onde parou se a mesma lição volta ao lugar (seção 5).
     */
    FEED_DRAG(holdsClip = false),

    /**
     * Explicação do erro (S-10) aberta: o trecho fica pausado (só uma mídia toca no app; a ocorrência e
     * o trecho a 0,75x tocam no player da S-10) até ela fechar (estados.md seção 11).
     */
    EXPLANATION(holdsClip = true),

    /**
     * "Reportar problema" (S-12) aberto, pelo menu "Mais opções" ou pela S-10: o trecho fica pausado e a
     * contagem parada; ao fechar, a lição continua do ponto onde estava, com o trecho pausado (seção 13).
     */
    REPORT(holdsClip = true),
}

/** Holds que não deixam o trecho tocar nem pelo botão: menus e sheets abertos sobre a página. */
private val PLAY_BLOCKING_HOLDS = setOf(LessonHold.MENU, LessonHold.OPTIONS, LessonHold.EXPLANATION, LessonHold.REPORT)

/**
 * Holds que adiam a S-10: o menu de etapas, "Mais opções" (ou "Créditos do trecho") e a S-12 abertos.
 * A S-10 que chega 0,9 s depois do erro espera eles fecharem, para não abrir por cima.
 */
private val EXPLANATION_BLOCKING_HOLDS = setOf(LessonHold.MENU, LessonHold.OPTIONS, LessonHold.REPORT)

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
 *
 * Exercícios (H5, H6, H8, ticket 05): [exercises] na ordem, a escolha antes da lacuna (D2). Cada
 * resposta vira uma Tentativa entregue a [recordAttempt], que a guarda no aparelho e a envia; com rede,
 * a tela mostra a correção do servidor (até [LessonTiming.serverGradeTimeoutMillis]); sem rede, a do
 * aparelho ([AnswerGrader]) e a lição segue (D4). O resultado fica na tela 1,2 s (acerto) ou 0,9 s
 * (erro) e então a etapa 3 toca sozinha, só na primeira resposta da lição; depois nada avança sozinho
 * até "Próximo exercício" ou "Ver resultado" (D1). A lacuna abre com o player na etapa 1, sem legenda
 * e parado (D2). Os errados na primeira tentativa voltam uma vez no fim (H8).
 *
 * Conclusão (S-11, H8): "Ver resultado" mostra a S-11 com os acertos da primeira tentativa (D5),
 * registra `lesson_completed` e entrega a conclusão a [recordCompletion], que a guarda no aparelho e a
 * envia com o `Idempotency-Key` desta execução. A chave nasce com o controlador, uma instância por
 * visita à página: a execução começa quando a página encaixa e refazer a lição é outra visita, com
 * outra chave. O envio roda no escopo da fila: deslizar para fora da S-11 não o cancela.
 *
 * Progresso diário (H2, H3): cada resposta mostra o XP na hora ([DailyGoalRules.xpFor], ou o `xp_earned`
 * do servidor quando ele corrigiu a tempo) e a S-11 soma o XP da lição. A conclusão leva a data no fuso
 * do celular ([zone], `local_date`) e passa por [dailyGoal], que devolve na hora a meta do dia para a S-11.
 *
 * Lição refeita (H5, L10, L26): exercício já acertado rende 0 XP, pelo `already_correct` do detalhe ou
 * por um acerto feito neste aparelho ([correctExercises], que cada acerto atualiza). Quando o servidor
 * corrige uma Tentativa desta visita depois de a tela mostrar o XP do aparelho ([gradedAttempts], a fila
 * sem rede que entregou), o `xp_earned` dele troca o da resposta e o total da lição, sem animação de perda.
 * Com a S-11 já na tela, o cartão não muda ([ExerciseProgress.completedXp], fixado quando ela aparece,
 * estados.md do Progresso diário, seção 7): só o total da lição recebe o valor do servidor.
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
    private val exercises: List<Exercise> = emptyList(),
    private val recordAttempt: AttemptRecorder = AttemptRecorder.None,
    private val newAttemptKey: () -> String = { UUID.randomUUID().toString() },
    private val recordCompletion: CompletionRecorder = CompletionRecorder.None,
    newCompletionKey: () -> String = { UUID.randomUUID().toString() },
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val dailyGoal: DailyGoalRecorder = DailyGoalRecorder.None,
    private val correctExercises: CorrectExercises = CorrectExercises(),
    private val gradedAttempts: Flow<GradedAttempt> = emptyFlow(),
    /** Relógio monotônico do aparelho, em ms (não muda com a hora do sistema): mede o tempo da lição da S-11 (05d). */
    private val elapsedMillis: () -> Long = { System.nanoTime() / NANOS_PER_MILLI },
    /** As seguidas do dia (05f): continuam de uma lição para a outra no mesmo dia, só no aparelho. */
    private val inARow: InARowCounter = InARowCounter.inMemory(),
    /** Os exercícios já respondidos no aparelho (08b): só a primeira resposta a cada um conta para as seguidas. */
    private val firstAnswers: FirstAnswers = FirstAnswers.inMemory(),
    /** As vezes em que a dica de deslizar apareceu na S-11 no app, até 2 (08b, 08e). */
    private val swipeHints: SwipeHintCounter = SwipeHintCounter.inMemory(),
) {
    /**
     * Se a primeira tentativa de cada exercício desta visita contou para as seguidas, pelo id (08b): a volta do fim
     * segue a primeira. Na lição refeita, o exercício já respondido não conta em nenhuma das duas.
     */
    private val countsForInARow = mutableMapOf<String, Boolean>()

    /**
     * Quando o primeiro exercício abriu ([elapsedMillis]): o tempo da lição do cartão "Tempo" da S-11 vai
     * daqui até a conclusão. Fica só no aparelho: não vai para evento, log nem API.
     */
    private var exerciseStartedAtMillis: Long? = null

    /** `Idempotency-Key` da conclusão desta execução da lição, do início até a S-11. */
    private val completionKey: String = newCompletionKey()

    private val _state =
        MutableStateFlow(
            LessonStageState(lessonId = lessonId, durationMs = clip.durationMs, visitId = UUID.randomUUID().toString()),
        )
    val state: StateFlow<LessonStageState> = _state.asStateFlow()

    /** Posição contínua do trecho, lida a cada [LessonTiming.positionTickMillis] enquanto toca. */
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private var playback: Playback = clip.playback
    private var arrival = LessonArrival.OPEN
    private var screenReader = false

    /** A página desta lição tem a próxima lição logo abaixo, com "Próxima lição" na S-11 ([setNextLesson], 08e). */
    private var nextLesson = false

    /** Mínimo da contagem pelo "Tempo para agir" das configurações de acessibilidade (P39d). */
    private var actionTimeoutMillis = 0L
    private var autoPlayAllowed = false
    private var settled = false
    private val holds = mutableSetOf<LessonHold>()

    /** Algum dos [EXPLANATION_BLOCKING_HOLDS] está ativo: a S-10 pendente espera. */
    private val explanationBlocked = MutableStateFlow(false)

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

    /** A correção e a pausa depois da resposta (D1). */
    private var exerciseJob: Job? = null

    /** A etapa mais alta escolhida desde o começo da lição, para a primeira Tentativa (D-04). */
    private var highestStageSeen = SubtitleStage.NONE

    /** A etapa 3 já tocou sozinha depois da primeira resposta; nas outras, fica no seletor. */
    private var stage3Played = false

    /**
     * A primeira resposta da lição foi errada: a etapa 3 toca sozinha 0,5 s depois de a S-10 fechar
     * com "Continuar", não logo depois da resposta (estados.md seção 5).
     */
    private var stage3AfterExplanation = false

    /** A espera de 0,5 s entre "Continuar" na S-10 e a etapa 3. */
    private var stage3Job: Job? = null

    /** A palavra digitada na última resposta da lacuna, para "Você escreveu" na S-10. Nunca vai para log. */
    private var lastTypedAnswer: String? = null

    /** Muda a cada S-10 aberta, para a tela e o player da S-10 saberem que é outra explicação. */
    private var explanationCount = 0

    /** O XP que a tela contou para cada Tentativa desta visita, pela chave: o servidor pode trocá-lo depois. */
    private val xpByAttempt = mutableMapOf<String, Int>()

    /** A Tentativa cujo resultado está na tela (a faixa de acerto com o XP). */
    private var shownAttemptKey: String? = null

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
        scope.launch { gradedAttempts.collect(::applyServerXp) }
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
        explanationBlocked.value = holds.any { it in EXPLANATION_BLOCKING_HOLDS }
        // O aluno começou a deslizar o feed: a dica de deslizar da S-11 sai e não volta para esta lição (08b).
        if (on && hold == LessonHold.FEED_DRAG) dismissSwipeHint()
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

    /**
     * O leitor de tela ligou ou desligou: vale para a próxima contagem (P39d). Ligado, a dica de deslizar sai
     * (ela ensina um gesto que o leitor não usa, 08b).
     */
    fun setScreenReader(on: Boolean) {
        screenReader = on
        if (on) dismissSwipeHint()
    }

    /**
     * A página desta lição tem ([available]) ou não a próxima lição logo abaixo, como a tela de Hoje mostra: sem ela, a
     * S-11 não traz a dica de deslizar e a dica não se gasta (08e).
     */
    fun setNextLesson(available: Boolean) {
        nextLesson = available
    }

    private fun dismissSwipeHint() {
        _state.update { current ->
            val progress = current.exercise?.takeIf { it.swipeHint } ?: return@update current
            current.copy(exercise = progress.copy(swipeHint = false))
        }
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
     * A resposta do exercício, chamada por [checkAnswer]. A primeira resposta da lição libera a etapa 3 e o pedaço escolhido volta às pontas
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

    /** Marca a opção [optionId] do exercício de escolha (H5), antes de conferir. */
    fun selectOption(optionId: String) {
        val current = _state.value
        val progress = current.exercise ?: return
        if (exited || progress.phase != ExercisePhase.ANSWERING) return
        val exercise = exercises.getOrNull(progress.index) as? Exercise.MeaningChoice ?: return
        if (exercise.options.none { it.id == optionId }) return
        _state.update { it.copy(exercise = progress.copy(selectedOptionId = optionId)) }
    }

    /**
     * "Conferir resposta": a opção marcada na escolha, ou [typedAnswer] na lacuna (vazia não conta). O
     * trecho pausa e a Tentativa sai com a etapa mais alta desde que o exercício abriu, as ajudas e um
     * `Idempotency-Key` novo. Com rede, espera a correção do servidor até
     * [LessonTiming.serverGradeTimeoutMillis]; sem ela, ou sem rede, vale a do aparelho e a Tentativa
     * fica na fila (D4). A resposta digitada só vai na Tentativa: nunca em evento nem em log.
     */
    fun checkAnswer(typedAnswer: String = "") {
        val current = _state.value
        val progress = current.exercise ?: return
        if (exited || !current.canAnswer || !current.inExercise || progress.phase != ExercisePhase.ANSWERING) return
        val exercise = exercises.getOrNull(progress.index) ?: return
        val answer =
            when (exercise) {
                is Exercise.MeaningChoice -> progress.selectedOptionId
                is Exercise.ListenGap -> typedAnswer.take(MAX_ANSWER_LENGTH).takeIf { it.isNotBlank() }
            } ?: return
        if (current.playing) pause()
        val helps = answerExercise()
        val attempt =
            PendingAttempt(
                lessonId = current.lessonId,
                idempotencyKey = newAttemptKey(),
                exerciseId = exercise.id,
                answer = answer,
                attemptNumber = progress.attemptNumber,
                subtitleStage = progress.highestStage.number,
                subtitleManuallyEnabled = helps.subtitleManuallyEnabled,
                slowPlaybackUsed = helps.slowPlaybackUsed,
                loopRangeUsed = helps.loopRangeUsed,
                replayCount = helps.replayCount.coerceAtMost(MAX_REPLAY_COUNT),
                // Milissegundos: o reenvio da fila manda o mesmo texto, e o servidor guarda em microssegundos.
                answeredAt = now().truncatedTo(ChronoUnit.MILLIS).toString(),
            )
        lastTypedAnswer = answer.takeIf { exercise is Exercise.ListenGap }
        // Antes desta resposta: um acerto agora não faz o próprio exercício valer 0.
        val alreadyCorrect = RedoLessonRules.alreadyCorrect(exercise.alreadyCorrect, correctExercises.isCorrect(exercise.id))
        val local = AnswerGrader.grade(exercise, answer)
        val online = isOnline()
        _state.update { it.copy(exercise = progress.copy(phase = ExercisePhase.CHECKING)) }
        exerciseJob?.cancel()
        exerciseJob =
            scope.launch {
                val server =
                    if (online) {
                        withTimeoutOrNull(timing.serverGradeTimeoutMillis) { recordAttempt.record(attempt) }
                    } else {
                        // Sem rede: grava na fila sem esperar, e a lição segue com a correção do aparelho.
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { recordAttempt.record(attempt) }
                        null
                    }
                val outcome = outcomeOf(server, local)
                // O XP aparece na hora: o do servidor quando ele corrigiu a tempo; sem ele, a regra do aparelho,
                // com 0 no exercício já acertado.
                val deviceXp = RedoLessonRules.xpFor(attempt.attemptNumber, outcome.correct, alreadyCorrect)
                val xp = RedoLessonRules.xpShown(deviceXp, server?.xpEarned)
                // Acerto, com ou sem rede: o exercício conta como já acertado no aparelho até o servidor responder.
                if (outcome.correct) correctExercises.onAnsweredCorrect(exercise.id, attempt.idempotencyKey)
                showOutcome(exercise, attempt, outcome, xp)
            }
    }

    /**
     * "Próximo exercício" ou "Ver resultado", depois da pausa do D1: o exercício seguinte da lição; sem
     * ele, o aviso da repetição de um exercício errado (H8); sem repetição, a lição termina.
     */
    fun continueAfterAnswer() {
        val current = _state.value
        val progress = current.exercise ?: return
        if (exited || !current.canAnswer || progress.phase != ExercisePhase.ANSWERED) return
        when {
            progress.attemptNumber == 1 && progress.index < progress.total - 1 ->
                openExercise(progress.index + 1, attemptNumber = 1, pendingRetries = progress.pendingRetries)
            progress.pendingRetries.isNotEmpty() -> {
                // Uma S-10 ainda esperando o menu fechar não abre mais.
                exerciseJob?.cancel()
                cancelStage3AfterExplanation()
                dismissExplanation()
                _state.update {
                    it.copy(
                        exercise =
                            progress.copy(
                                phase = ExercisePhase.REPEAT_INTRO,
                                outcome = null,
                                outcomeXp = null,
                                selectedOptionId = null,
                                openCount = progress.openCount + 1,
                            ),
                    )
                }
            }
            else -> finishLesson()
        }
    }

    /** "Responder de novo": o exercício errado volta, uma vez só, como segunda tentativa (H8). */
    fun startRepeat() {
        val current = _state.value
        val progress = current.exercise ?: return
        if (exited || !current.canAnswer || progress.phase != ExercisePhase.REPEAT_INTRO) return
        val next = progress.pendingRetries.firstOrNull() ?: return
        openExercise(next, attemptNumber = 2, pendingRetries = progress.pendingRetries.drop(1))
    }

    private fun outcomeOf(
        server: AttemptResult?,
        local: LocalGrade,
    ): AnswerOutcome =
        if (server != null) {
            AnswerOutcome(server.correct, server.expectedAnswer.ifBlank { local.expectedAnswer }, GradedBy.SERVER)
        } else {
            AnswerOutcome(local.correct, local.expectedAnswer, GradedBy.DEVICE)
        }

    /**
     * Mostra o resultado (faixa de acerto ou de erro) e registra `exercise_answered`, sem a resposta. Depois
     * da pausa do D1 vem o botão de seguir e, na primeira resposta da lição, a etapa 3 toca sozinha.
     */
    private suspend fun showOutcome(
        exercise: Exercise,
        attempt: PendingAttempt,
        outcome: AnswerOutcome,
        xp: Int,
    ) {
        val first = attempt.attemptNumber == 1
        xpByAttempt[attempt.idempotencyKey] = xp
        shownAttemptKey = attempt.idempotencyKey
        // As seguidas do dia e os exercícios respondidos gravam uma vez, aqui fora: o lambda do update pode rodar
        // mais de uma vez. Só a primeira resposta a cada exercício conta para as seguidas (08b).
        val counts =
            if (first) {
                firstAnswers.markAnswered(exercise.id).also { countsForInARow[exercise.id] = it }
            } else {
                countsForInARow[exercise.id] ?: false
            }
        val inARowNow = if (counts) inARow.record(today(), attempt.attemptNumber, outcome.correct) else inARow.count(today())
        _state.update { current ->
            val progress = current.exercise ?: return@update current
            current.copy(
                exercise =
                    progress.copy(
                        phase = ExercisePhase.FEEDBACK,
                        outcome = outcome,
                        outcomeXp = xp,
                        xpEarned = progress.xpEarned + xp,
                        firstAttempts = if (first) progress.firstAttempts + (exercise.id to outcome.correct) else progress.firstAttempts,
                        correctInARow = inARowNow,
                        pendingRetries =
                            if (first && !outcome.correct) progress.pendingRetries + progress.index else progress.pendingRetries,
                    ),
            )
        }
        events.capture(
            LessonEvents.EXERCISE_ANSWERED,
            mapOf(
                LessonEvents.PROP_LESSON_ID to attempt.lessonId,
                LessonEvents.PROP_EXERCISE_ID to attempt.exerciseId,
                LessonEvents.PROP_ATTEMPT_NUMBER to attempt.attemptNumber,
                LessonEvents.PROP_SUBTITLE_STAGE to attempt.subtitleStage,
                LessonEvents.PROP_SUBTITLE_MANUALLY_ENABLED to attempt.subtitleManuallyEnabled,
                LessonEvents.PROP_SLOW_PLAYBACK_USED to attempt.slowPlaybackUsed,
                LessonEvents.PROP_REPLAY_COUNT to attempt.replayCount,
                LessonEvents.PROP_LOOP_RANGE_USED to attempt.loopRangeUsed,
                LessonEvents.PROP_CORRECT to outcome.correct,
            ),
        )
        delay(if (outcome.correct) timing.correctFeedbackMillis else timing.wrongFeedbackMillis)
        _state.update { current ->
            val progress = current.exercise ?: return@update current
            current.copy(exercise = progress.copy(phase = ExercisePhase.ANSWERED))
        }
        val firstAnswer = !stage3Played
        stage3Played = true
        if (!outcome.correct) {
            // A S-10 abre 0,9 s depois da resposta errada (D1); na primeira resposta da lição, a etapa 3
            // espera ela fechar (seção 5). Com o menu de etapas, "Mais opções" ou a S-12 abertos, ela
            // espera eles fecharem e abre em seguida.
            stage3AfterExplanation = firstAnswer
            explanationBlocked.first { blocked -> !blocked }
            openExplanation(exercise, attempt, outcome)
        } else if (firstAnswer) {
            changeStage(SubtitleStage.PORTUGUESE, StageTrigger.AUTOMATIC)
        }
    }

    /**
     * O servidor corrigiu uma Tentativa desta visita depois de a tela mostrar o XP do aparelho (H2): o
     * `xp_earned` dele vale. A resposta na tela e o total da lição trocam na hora, sem animação de perda; o
     * "+N XP" da S-11 já na tela fica como apareceu ([ExerciseProgress.completedXp]).
     */
    private fun applyServerXp(graded: GradedAttempt) {
        val key = graded.idempotencyKey
        val shown = xpByAttempt[key] ?: return
        val server = graded.result.xpEarned ?: return
        if (server == shown) return
        xpByAttempt[key] = server
        _state.update { current ->
            val progress = current.exercise ?: return@update current
            current.copy(
                exercise =
                    progress.copy(
                        xpEarned = (progress.xpEarned + server - shown).coerceAtLeast(0),
                        outcomeXp = if (shownAttemptKey == key && progress.outcomeXp != null) server else progress.outcomeXp,
                    ),
            )
        }
    }

    /**
     * Abre a Explicação do erro (S-10, H7) sobre a página: o trecho pausa e fica pausado até ela fechar.
     * A linha de abertura mostra a resposta certa e, na lacuna, o que o aluno escreveu; na repetição do
     * fim, "Continuar" leva ao "Ver resultado" do painel, sem outra repetição (R2.4).
     */
    private fun openExplanation(
        exercise: Exercise,
        attempt: PendingAttempt,
        outcome: AnswerOutcome,
    ) {
        explanationCount++
        val explanation =
            ErrorExplanation(
                exerciseId = exercise.id,
                expectedAnswer = outcome.expectedAnswer,
                answerInEnglish = exercise is Exercise.ListenGap,
                typedAnswer = lastTypedAnswer.takeIf { exercise is Exercise.ListenGap },
                finalAttempt = attempt.attemptNumber > 1,
                count = explanationCount,
            )
        _state.update { it.copy(explanation = explanation) }
        setHold(LessonHold.EXPLANATION, true)
    }

    /**
     * "Continuar" na S-10, arrastar para fechar ou o voltar do sistema: volta para a página como estava,
     * com o trecho pausado. Na primeira resposta da lição, a etapa 3 toca sozinha 0,5 s depois
     * (estados.md seção 5); nas outras, nada avança sozinho (D1).
     */
    fun closeExplanation() {
        if (exited || _state.value.explanation == null) return
        dismissExplanation()
        if (!stage3AfterExplanation) return
        stage3AfterExplanation = false
        stage3Job =
            scope.launch {
                delay(timing.explanationContinueMillis)
                changeStage(SubtitleStage.PORTUGUESE, StageTrigger.AUTOMATIC)
            }
    }

    /** Tira a S-10 da tela e solta o trecho, sem tocar a etapa 3. */
    private fun dismissExplanation() {
        if (_state.value.explanation != null) _state.update { it.copy(explanation = null) }
        setHold(LessonHold.EXPLANATION, false)
    }

    /** O próximo passo da lição saiu antes da etapa 3 esperada: ela não toca mais sozinha. */
    private fun cancelStage3AfterExplanation() {
        stage3AfterExplanation = false
        stage3Job?.cancel()
        stage3Job = null
    }

    /**
     * Abre o exercício [index] na metade de baixo, com o trecho pausado. Na lacuna, o player volta para a
     * etapa 1 sem legenda e não toca sozinho (D2). As ajudas da Tentativa recomeçam: contam o que o aluno
     * usar a partir daqui (o 0,75x ligado e a legenda ligada à mão na etapa 1 já contam).
     */
    private fun openExercise(
        index: Int,
        attemptNumber: Int,
        pendingRetries: List<Int>,
    ) {
        exerciseJob?.cancel()
        cancelStage3AfterExplanation()
        dismissExplanation()
        cancelCountdown()
        if (_state.value.playing) pause()
        if (exercises[index] is Exercise.ListenGap) moveToGapStage()
        _state.update { current ->
            val progress = current.exercise ?: return@update current
            current.copy(
                inExercise = true,
                exerciseCollapsed = false,
                attempt =
                    AttemptHelps(
                        subtitleManuallyEnabled = current.captionOn && current.stage == SubtitleStage.NONE,
                        slowPlaybackUsed = current.slow,
                        answeredAfterStage = current.stage,
                    ),
                exercise =
                    progress.copy(
                        index = index,
                        attemptNumber = attemptNumber,
                        phase = ExercisePhase.ANSWERING,
                        selectedOptionId = null,
                        outcome = null,
                        outcomeXp = null,
                        highestStage = current.stage,
                        pendingRetries = pendingRetries,
                        openCount = progress.openCount + 1,
                    ),
            )
        }
    }

    /**
     * D2: o player volta para a etapa 1, sem legenda, do início e parado. Se a etapa muda, as bolinhas
     * voltam às pontas e sai `subtitle_stage_changed` com o gatilho da lacuna; já na etapa 1, o pedaço
     * continua (P36d).
     */
    private fun moveToGapStage() {
        val current = _state.value
        cancelCountdown()
        if (current.playing) pause()
        val changed = current.stage != SubtitleStage.NONE
        if (changed) resetLoop()
        loopAdjusted = false
        _state.update { it.copy(stage = SubtitleStage.NONE, captionOn = false, loopOn = false) }
        seekTo(_state.value.loopRange?.startMs ?: 0)
        if (changed) stageChanged(current.stage, SubtitleStage.NONE, StageTrigger.GAP)
    }

    /** Hoje, na data local do aparelho (a mesma do dia da meta). */
    private fun today(): LocalDate = DailyGoalRules.localDate(now(), zone())

    /**
     * "Ver resultado": a lição termina com os acertos da primeira tentativa (D5). O painel sai, a página
     * fica parada e a S-11 aparece ([LessonStageState.result]); `lesson_completed` sai com os acertos e o
     * total. A conclusão vai para a fila na hora, sem esperar a coroutine começar: deslizar logo depois
     * não a perde. Sem rede ou com erro, a S-11 mostra a nota até a fila enviar.
     */
    private fun finishLesson() {
        val current = _state.value
        val progress = current.exercise ?: return
        exerciseJob?.cancel()
        cancelStage3AfterExplanation()
        dismissExplanation()
        cancelCountdown()
        if (current.playing) pause()
        val result = LessonResult(correctCount = progress.firstAttempts.values.count { it }, total = progress.total)
        // O dia da conclusão é a data no fuso do celular agora: conta nesse dia mesmo que chegue depois.
        val completedAt = now()
        val localDate = DailyGoalRules.localDate(completedAt, zone())
        val goal = dailyGoal.recordCompletion(DayCompletion(completionKey, current.lessonId, localDate))
        _state.update {
            it.copy(
                inExercise = false,
                exerciseCollapsed = false,
                // O XP do cartão fica fixo a partir daqui (estados.md do Progresso diário, seção 7).
                exercise =
                    progress.copy(
                        phase = ExercisePhase.FINISHED,
                        outcome = null,
                        outcomeXp = null,
                        result = result,
                        completedXp = progress.xpEarned,
                        lessonTimeMillis = exerciseStartedAtMillis?.let { started -> (elapsedMillis() - started).coerceAtLeast(0L) },
                    ),
                dailyGoal = goal,
            )
        }
        // A dica de deslizar (08b, 08e): só na S-11 que pode mostrá-la (sem a meta cumprida nela, com a próxima lição
        // logo abaixo e sem o leitor de tela), nas 2 primeiras vezes em que ela aparece no app. Só a S-11 que a mostra
        // conta. A contagem grava fora do update; com o guardado já lido, a dica entra junto com a S-11; antes, quando
        // a leitura terminar, se a S-11 ainda puder mostrá-la.
        val goalMet = goal?.metNow == true
        if (SwipeHintRules.fits(goalMet, nextLesson, screenReader)) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                val shown = swipeHints.show { swipeHintStillFits(goalMet) }
                if (shown) {
                    _state.update { state ->
                        val done = state.exercise?.takeIf { it.phase == ExercisePhase.FINISHED } ?: return@update state
                        state.copy(exercise = done.copy(swipeHint = true))
                    }
                }
            }
        }
        events.capture(
            LessonEvents.LESSON_COMPLETED,
            mapOf(
                LessonEvents.PROP_LESSON_ID to current.lessonId,
                LessonEvents.PROP_CORRECT_COUNT to result.correctCount,
                LessonEvents.PROP_TOTAL to result.total,
            ),
        )
        val completion =
            PendingCompletion(
                lessonId = current.lessonId,
                idempotencyKey = completionKey,
                correctCount = result.correctCount,
                total = result.total,
                // Milissegundos, como `answered_at`: o reenvio manda o mesmo texto.
                completedAt = completedAt.truncatedTo(ChronoUnit.MILLIS).toString(),
                localDate = localDate.toString(),
            )
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val delivery = recordCompletion.record(completion)
            showDelivery(delivery)
            if (delivery == CompletionDelivery.WAITING_FOR_NETWORK || delivery == CompletionDelivery.RETRYING) {
                recordCompletion.awaitDelivered(completion.idempotencyKey)
                showDelivery(CompletionDelivery.SENT)
            }
        }
    }

    /**
     * Na hora de contar a dica: a S-11 continua na tela, ainda pode mostrá-la e o feed não começou a deslizar (a dica
     * que sai ao deslizar não volta para esta lição).
     */
    private fun swipeHintStillFits(goalMet: Boolean): Boolean =
        !exited &&
            _state.value.exercise?.phase == ExercisePhase.FINISHED &&
            LessonHold.FEED_DRAG !in holds &&
            SwipeHintRules.fits(goalMet, nextLesson, screenReader)

    private fun showDelivery(delivery: CompletionDelivery) {
        _state.update { it.copy(completionDelivery = delivery) }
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

    /**
     * O exercício que vai no Reporte da S-12: aberto pela S-10, o exercício que o aluno errou; pelo menu,
     * o que está na tela, aberto ou recolhido. Nulo sem exercício na tela (estados.md seção 13).
     */
    fun reportExerciseId(fromExplanation: Boolean): String? {
        val current = _state.value
        if (fromExplanation) current.explanation?.exerciseId?.let { return it }
        val progress = current.exercise ?: return null
        if (!current.inExercise && !current.exerciseCollapsed) return null
        return exercises.getOrNull(progress.index)?.id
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
     * Saída (deslizar ou trocar de aba): o trecho para, o progresso é descartado e, se a lição tinha
     * começado e não foi concluída, o `lesson_exited` registra o passo (F1). Sem confirmação (V3). Uma
     * Tentativa já respondida continua na fila: o envio não depende da página.
     */
    fun exit(reason: LessonExitReason) {
        if (exited) return
        exited = true
        countdownJob?.cancel()
        loopPlayJob?.cancel()
        positionJob?.cancel()
        loadJob?.cancel()
        loadTimeoutJob?.cancel()
        exerciseJob?.cancel()
        stage3Job?.cancel()
        val current = _state.value
        // A lição concluída ("Ver resultado") não é saída sem concluir (H9).
        if (current.started && current.result == null) {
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
        _state.update { it.copy(playing = false, countdown = null, loopOn = false, explanation = null) }
    }

    private fun maybeAutoPlay() {
        val current = _state.value
        if (exited || current.started || !autoPlayAllowed || !settled || clipHeld) return
        if (current.clipStatus != ClipStatus.Ready) return
        play()
    }

    private fun play() {
        if (exited) return
        if (holds.any { it in PLAY_BLOCKING_HOLDS }) return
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
        noteStage(stage)
        seekTo(_state.value.loopRange?.startMs ?: 0)
        play()
        if (current.stage != stage) stageChanged(current.stage, stage, trigger)
    }

    /** A etapa mais alta da lição e, com um exercício esperando resposta, a dele (a da Tentativa). */
    private fun noteStage(stage: SubtitleStage) {
        highestStageSeen = maxOf(highestStageSeen, stage)
        _state.update { current ->
            val progress = current.exercise
            if (progress == null || progress.phase != ExercisePhase.ANSWERING) {
                current
            } else {
                current.copy(exercise = progress.copy(highestStage = maxOf(progress.highestStage, stage)))
            }
        }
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
        // Primeira abertura: o primeiro exercício da lição. Se for a lacuna, o player volta à etapa 1 (D2).
        val firstOpening = current.exercise == null && exercises.isNotEmpty()
        if (firstOpening) exerciseStartedAtMillis = elapsedMillis()
        if (firstOpening && exercises.first() is Exercise.ListenGap) moveToGapStage()
        _state.update {
            it.copy(
                inExercise = true,
                exerciseCollapsed = false,
                exerciseReopened = it.exerciseReopened || it.exerciseCollapsed,
                attempt = it.attempt.copy(answeredAfterStage = it.attempt.answeredAfterStage ?: it.stage),
                exercise =
                    it.exercise ?: if (firstOpening) {
                        ExerciseProgress(
                            index = 0,
                            total = exercises.size,
                            highestStage = maxOf(highestStageSeen, it.stage),
                            openCount = 1,
                        )
                    } else {
                        null
                    },
            )
        }
        // A pílula continua de onde a lição anterior parou: as seguidas que o dia já tem, lidas fora do update
        // (o lambda dele pode rodar mais de uma vez). Com o guardado já lido, entra na hora; antes, quando a
        // leitura terminar, se a lição ainda não teve resposta.
        if (firstOpening) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                val count = inARow.count(today())
                _state.update { state ->
                    val progress = state.exercise?.takeIf { it.outcome == null && it.firstAttempts.isEmpty() } ?: return@update state
                    state.copy(exercise = progress.copy(correctInARow = count))
                }
            }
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
            // A pausa do sistema no feed (que o player passou a avisar para a S-03) segue sem efeito na lição.
            is ClipPlayerEvent.PausedBySystem -> Unit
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
        /** Limites do contrato (`ExerciseAttemptRequest`): resposta até 200 caracteres, repetições até 1000. */
        const val MAX_ANSWER_LENGTH = 200
        const val MAX_REPLAY_COUNT = 1_000
        const val MILLIS_PER_SECOND = 1_000L
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
    }
}

/** Para o relógio monotônico do JVM ([System.nanoTime]) em ms. */
private const val NANOS_PER_MILLI = 1_000_000L
