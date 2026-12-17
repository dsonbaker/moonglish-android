package com.moonglish.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.Player
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.analytics.OnboardingEvents
import com.moonglish.app.analytics.PlacementEvents
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.consent.ConsentRepository
import com.moonglish.app.data.network.ConnectivityMonitor
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.data.onboarding.AboutYouAnswers
import com.moonglish.app.data.onboarding.AboutYouRepository
import com.moonglish.app.data.onboarding.BeginnerOutcome
import com.moonglish.app.data.onboarding.GoalOutcome
import com.moonglish.app.data.onboarding.LearningGoal
import com.moonglish.app.data.onboarding.OnboardingRepository
import com.moonglish.app.data.onboarding.OpeningRoute
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.data.onboarding.PracticePeriod
import com.moonglish.app.data.onboarding.RouteResolution
import com.moonglish.app.data.onboarding.WelcomeSampleRepository
import com.moonglish.app.data.placement.PlacementRepository
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.media.ClipPlayer
import com.moonglish.app.media.ExplanationPlayer
import com.moonglish.app.media.Media3ClipPlayer
import com.moonglish.app.media.Media3ExplanationPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.time.Instant
import java.time.LocalTime

/** O que deu errado numa gravação: o servidor não respondeu ([ERROR]) ou o aparelho está sem rede ([OFFLINE]). */
enum class FailureNotice {
    ERROR,
    OFFLINE,
}

/**
 * Estado da primeira abertura (Teste de nível, docs/design/teste-de-nivel/estados.md, seções 3, 7, 8, 9 e 10).
 * Cada aviso traz um [Welcome.noticeCount] (e o mesmo nas outras telas) que sobe a cada falha, para o leitor de
 * tela anunciar de novo a faixa que já estava na tela.
 */
sealed interface OnboardingUiState {
    /** A abertura ainda não sabe a primeira tela: a tela de abertura do sistema (S-01) fica na frente. */
    data object Opening : OnboardingUiState

    /**
     * S-02 Boas-vindas. [notice] é a faixa acima do botão, que passa a "Tentar de novo": "Sem internet" ao tocar
     * em "Começar" sem rede, ou o teste que não começou. [checking] enquanto a abertura pergunta ao servidor a
     * rota que não sabia. [consentSheet] é a S-40 sobre a S-02, antes de qualquer trecho (R1.7).
     */
    data class Welcome(
        val notice: FailureNotice? = null,
        val noticeCount: Int = 0,
        val checking: Boolean = false,
        val consentSheet: Boolean = false,
    ) : OnboardingUiState

    /**
     * S-44 Sobre você (onboarding H5), entre a S-40 e a S-03: duas perguntas, uma por vez. [goals] são as caixas
     * marcadas da pergunta 1 (nada marcado ao abrir); [period], o rádio da pergunta 2. "Continuar" só com resposta
     * ([canContinue]); "Pular" segue sem resposta para a pergunta da tela.
     */
    data class AboutYou(
        val question: AboutYouQuestion = AboutYouQuestion.GOAL,
        val goals: Set<LearningGoal> = emptySet(),
        val period: PracticePeriod? = null,
    ) : OnboardingUiState {
        val canContinue: Boolean
            get() =
                when (question) {
                    AboutYouQuestion.GOAL -> goals.isNotEmpty()
                    AboutYouQuestion.TIME -> period != null
                }
    }

    /**
     * S-03 Teste de nível: o que é da primeira abertura nela, o "Sou iniciante, começar do A1". [confirming] é a
     * confirmação "Começar do A1?" (L4); [saving] enquanto o A1 é gravado; [notice] quando não gravou. O teste de
     * escuta em si (item, trecho, alternativas, envio) está em [OnboardingViewModel.placementTest].
     */
    data class Placement(
        val confirming: Boolean = false,
        val saving: Boolean = false,
        val notice: FailureNotice? = null,
        val noticeCount: Int = 0,
    ) : OnboardingUiState

    /**
     * S-04 Resultado do nível: o nível já gravado, o Lumi com o balão, a meta (3 marcada ao abrir) e "Continuar".
     * [beginnerChosen] mostra "Você escolheu começar do A1."; [saving] enquanto grava a meta; [notice] quando
     * não gravou (o nível continua salvo). [learningGoals] são os objetivos da S-44, para o balão de abertura
     * ([PlacementResultBubble]); [reactedGoal] é a meta da última reação do balão, e [reactionCount] sobe a cada
     * reação (o Lumi faz o `lumi-combinado`, igual para as três metas).
     */
    data class LevelResult(
        val level: PlacementLevel,
        val beginnerChosen: Boolean = false,
        val goal: Int = DailyGoalRules.DEFAULT_GOAL,
        val saving: Boolean = false,
        val notice: FailureNotice? = null,
        val noticeCount: Int = 0,
        val learningGoals: Set<LearningGoal>? = null,
        val reactedGoal: Int? = null,
        val reactionCount: Int = 0,
    ) : OnboardingUiState

    /**
     * S-43 Seu treino à vista (onboarding H3), depois da meta gravada na S-04. [goal] é a meta escolhida (a prévia do
     * widget mostra 0 dela); [suggestedReminderTime] é o horário com que a S-21 abre, pela resposta da S-44 (manhã
     * 08:00, tarde 13:00, noite 20:00); `null` em "varia" ou sem resposta, e a S-21 usa o horário padrão de hoje.
     * [widgetDone] só com a confirmação do sistema (ou o widget visto na tela depois da S-42 aberta daqui);
     * [reminderDone] só com o lembrete ativo na volta da S-21. Nada vem marcado ao abrir.
     */
    data class Habit(
        val goal: Int,
        val suggestedReminderTime: LocalTime? = null,
        val widgetDone: Boolean = false,
        val reminderDone: Boolean = false,
    ) : OnboardingUiState {
        /** Um dos dois foi feito: "Agora não" vira "Continuar". */
        val anyDone: Boolean get() = widgetDone || reminderDone
    }

    /**
     * S-45 Como funciona (onboarding H6), em [HOW_IT_WORKS_STEPS] passos: "Pular" nos passos 1 a 3, o gesto para cima ou
     * "Entendi" no passo 4 abrem a primeira lição (Hoje). O passo fica na tela (estados.md, seção 17).
     */
    data object HowItWorks : OnboardingUiState

    /** Primeira abertura concluída: Hoje, com as abas. O onboarding sai da pilha. */
    data object Today : OnboardingUiState
}

/** Os passos da S-45 Como funciona ("Passo X de 4"); o último é o gesto de deslizar. */
const val HOW_IT_WORKS_STEPS = 4

/** As duas perguntas da S-44, com o número que o contador mostra ("1 de 2"). */
enum class AboutYouQuestion(
    val number: Int,
) {
    GOAL(1),
    TIME(2),
    ;

    companion object {
        const val COUNT = 2
    }
}

/**
 * A primeira abertura, da rota da abertura (L7) até Hoje: S-02 (carrossel de 3 páginas, com o cartão da amostra
 * na página 1) → S-40 no "Começar" → S-44 (uma vez por aparelho) → S-03 (teste de escuta e "Sou iniciante" com a
 * confirmação) → S-04 → S-43 → S-45 → Hoje (a primeira lição).
 *
 * - Abertura: a rota sai do [repository] (primeira abertura concluída guardada, aluno novo, ou o progresso). Sem
 *   resposta em [ROUTE_TIMEOUT_MILLIS], sem rede ou com falha, a S-04 com o nível guardado (L2) ou a S-02, que
 *   pergunta de novo no "Começar" e quando a rede volta. Sem rede, a S-02 já abre com "Sem internet".
 * - S-02: "Começar" sem rede mostra "Sem internet" e nada avança; com rede, a S-40 se ela ainda não foi
 *   respondida neste processo ([promptGate]) e depois a S-03. Fechar a S-40 sem escolher conta como "Agora não"
 *   e segue (L3). A rede que volta tira a faixa sem avançar.
 * - S-03: o teste de escuta começa ao abrir ([PlacementTestController], estado em [placementTest]) e vive só na
 *   memória: voltar leva à S-02 e descarta o teste; o app fechado no meio recomeça na S-02. O fim guarda o nível
 *   no aparelho (L2), mostra "Teste concluído" e abre a S-04, com `placement_completed` (nível e se parou cedo).
 *   409 `learner_has_level` ao começar segue para a S-04 ou Hoje com o nível do servidor (L7).
 * - "Sou iniciante" pede a confirmação (o trecho para); confirmar grava A1, descarta o teste e abre a S-04. O
 *   "Tentar de novo" da falha grava de novo sem pedir a confirmação outra vez. O evento
 *   `placement_beginner_chosen` sai quando a API confirma o A1. Os eventos vão pelo [events], que só envia com
 *   consentimento.
 * - S-04: "Continuar" grava a meta com a primeira abertura concluída e abre a S-43; o "Tentar de novo" manda o
 *   mesmo corpo (trocar a meta antes também vale). `learner_has_no_level` volta à S-02.
 *   O balão cita o objetivo da S-44 (guardado no aparelho ou, sem ele, o da resposta do progresso) e reage a
 *   cada meta nova tocada.
 * - S-02: a amostra do cartão ([welcomeSample]) carrega quando a S-02 aparece; "Começar", trocar de página e sair
 *   da S-02 param o trecho. Nada do carrossel nem do cartão gera evento (vêm antes da S-40).
 * - S-44 ([aboutYou]): depois da S-40 respondida ou fechada, se ainda não terminou neste aparelho. O fim (a
 *   pergunta 2 respondida ou pulada) abre a S-03 na hora; as respostas são guardadas e enviadas sem esperar, e
 *   reenviadas quando a rede voltar. O evento `onboarding_about_you_completed` leva só as categorias.
 * - S-43 ([OnboardingUiState.Habit]): a S-42 e a S-21 abrem por cima dela (quem abre é a tela). O widget só fica
 *   marcado com a confirmação do sistema ([onHabitWidgetPinned]) ou com o widget visto na tela depois de a S-42 ter
 *   aberto daqui sem widget nenhum ([onHabitWidgetsOnScreen]); o lembrete, com ele ativo na volta da S-21
 *   ([onHabitReminderEnabled]). "Agora não" e "Continuar" abrem a S-45; o gesto ou "Entendi" nela abrem Hoje. A meta
 *   já foi gravada com a primeira abertura concluída: o app fechado na S-43 ou na S-45 reabre em Hoje.
 */
class OnboardingViewModel(
    private val repository: OnboardingRepository,
    private val connectivity: ConnectivityMonitor,
    private val consent: ConsentRepository,
    private val promptGate: ConsentPromptGate,
    private val events: AnalyticsEvents,
    placement: PlacementRepository,
    /** O player da Lição (Media3) para o trecho da S-03, criado quando o teste começa e solto quando ele sai. */
    playerFactory: () -> ClipPlayer,
    private val aboutYou: AboutYouRepository,
    welcomeSampleRepository: WelcomeSampleRepository,
    /** O player do "Ouvir" do cartão da S-02, criado no primeiro toque. */
    samplePlayerFactory: () -> ExplanationPlayer,
    now: () -> Instant = Instant::now,
) : ViewModel(),
    OnboardingActions {
    private val _uiState = MutableStateFlow<OnboardingUiState>(OnboardingUiState.Opening)
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private val test =
        PlacementTestController(
            scope = viewModelScope,
            repository = placement,
            playerFactory = playerFactory,
            events = events,
            isOnline = connectivity::isOnline,
            now = now,
            listener = PlacementListener(),
        )

    /** O teste de escuta da S-03 (item, trecho, alternativas, envio e fim). */
    val placementTest: StateFlow<PlacementTestUiState> = test.state

    /** O player do Media3 do trecho da S-03, para a superfície de vídeo. */
    val placementSurface: StateFlow<Player?> = test.surface

    private val sample =
        WelcomeSampleController(
            scope = viewModelScope,
            repository = welcomeSampleRepository,
            playerFactory = samplePlayerFactory,
            isOnline = connectivity::isOnline,
            now = now,
        )

    /** O cartão "como se escreve e como se fala" da página 1 da S-02. */
    val welcomeSample: StateFlow<WelcomeSampleUiState> = sample.state

    /**
     * As respostas da S-44 guardadas neste aparelho: lidas na abertura e trocadas no fim da S-44. `null` quando ela
     * ainda não terminou aqui (o balão da S-04 usa então os objetivos da resposta do progresso).
     */
    private var localAnswers: AboutYouAnswers? = null

    /** A S-02 está na tela porque o servidor disse (ou porque a abertura não conseguiu perguntar). */
    private var routeKnown = false
    private var job: Job? = null

    /** O último corpo da meta enviado: o "Tentar de novo" com a mesma meta manda o mesmo. */
    private var lastGoalRequest: ProgressSettingsRequestDto? = null

    /** A S-42 abriu pela S-43, e se já havia widget na tela no primeiro toque (aí só a confirmação do sistema vale). */
    private var widgetAsked = false
    private var hadWidgetWhenAsked = false

    /** A S-21 abriu pela S-43: só então o lembrete ativo marca. */
    private var reminderAsked = false

    init {
        job =
            viewModelScope.launch {
                localAnswers = aboutYou.answers()
                val resolution =
                    withTimeoutOrNull(ROUTE_TIMEOUT_MILLIS) { repository.resolveRoute() }
                        ?: RouteResolution.Unresolved(offline = false, lastKnownLevel = repository.lastKnownLevel())
                when (resolution) {
                    is RouteResolution.Resolved -> go(resolution.route)
                    is RouteResolution.Unresolved -> {
                        val level = resolution.lastKnownLevel
                        _uiState.value =
                            if (level != null) {
                                levelResult(level)
                            } else {
                                OnboardingUiState.Welcome(notice = FailureNotice.OFFLINE.takeIf { resolution.offline })
                            }
                    }
                }
            }
        viewModelScope.launch {
            connectivity.online.filter { it }.collect { onBackOnline() }
        }
        // A amostra carrega quando a S-02 aparece; fora dela, o trecho para.
        viewModelScope.launch {
            _uiState.collect { state -> if (state is OnboardingUiState.Welcome) sample.load() else sample.stop() }
        }
    }

    /** "Começar" e o "Tentar de novo" da faixa da S-02. */
    override fun onStart() {
        val state = _uiState.value as? OnboardingUiState.Welcome ?: return
        sample.stop()
        if (state.checking || state.consentSheet || job?.isActive == true) return
        if (!connectivity.isOnline()) {
            _uiState.value = state.copy(notice = FailureNotice.OFFLINE, noticeCount = state.noticeCount + 1)
            return
        }
        if (routeKnown) {
            job = viewModelScope.launch { leaveWelcome() }
            return
        }
        _uiState.value = state.copy(checking = true)
        job =
            viewModelScope.launch {
                when (val resolution = repository.resolveRoute()) {
                    is RouteResolution.Resolved ->
                        if (resolution.route == OpeningRoute.Welcome) {
                            routeKnown = true
                            leaveWelcome()
                        } else {
                            go(resolution.route)
                        }
                    is RouteResolution.Unresolved ->
                        _uiState.value =
                            state.copy(
                                notice = if (resolution.offline) FailureNotice.OFFLINE else FailureNotice.ERROR,
                                noticeCount = state.noticeCount + 1,
                                checking = false,
                            )
                }
            }
    }

    /** A página [page] (0 a 2) do carrossel encaixou: fora da página 1, o trecho do cartão para. */
    override fun onWelcomePageSettled(page: Int) {
        if (page != 0) sample.stop()
    }

    /** "Ouvir", "Parar" e "Ouvir de novo" do cartão. */
    override fun onSampleListen() {
        if (_uiState.value is OnboardingUiState.Welcome) sample.listen()
    }

    /** S-44, pergunta 1: marcar ou desmarcar um objetivo. Não avança a tela. */
    override fun onAboutYouToggleGoal(goal: LearningGoal) {
        val state = _uiState.value as? OnboardingUiState.AboutYou ?: return
        if (state.question != AboutYouQuestion.GOAL) return
        _uiState.value = state.copy(goals = if (goal in state.goals) state.goals - goal else state.goals + goal)
    }

    /** S-44, pergunta 2: escolher (ou trocar) o período. Não avança a tela. */
    override fun onAboutYouSelectPeriod(period: PracticePeriod) {
        val state = _uiState.value as? OnboardingUiState.AboutYou ?: return
        if (state.question != AboutYouQuestion.TIME) return
        _uiState.value = state.copy(period = period)
    }

    /** S-44: "Continuar", só com resposta. Na pergunta 1, a 2; na 2, o fim. */
    override fun onAboutYouContinue() {
        val state = _uiState.value as? OnboardingUiState.AboutYou ?: return
        if (!state.canContinue) return
        when (state.question) {
            AboutYouQuestion.GOAL -> _uiState.value = state.copy(question = AboutYouQuestion.TIME)
            AboutYouQuestion.TIME -> finishAboutYou(AboutYouAnswers(goals = state.goals.ifEmpty { null }, period = state.period))
        }
    }

    /** S-44: "Pular" segue sem resposta para a pergunta da tela. */
    override fun onAboutYouSkip() {
        val state = _uiState.value as? OnboardingUiState.AboutYou ?: return
        when (state.question) {
            AboutYouQuestion.GOAL -> _uiState.value = state.copy(question = AboutYouQuestion.TIME, goals = emptySet())
            AboutYouQuestion.TIME -> finishAboutYou(AboutYouAnswers(goals = state.goals.ifEmpty { null }, period = null))
        }
    }

    /** Voltar do sistema na S-44: da pergunta 2 à 1, com as marcas; da 1, à S-02 (como o voltar da S-03). */
    override fun onAboutYouBack() {
        val state = _uiState.value as? OnboardingUiState.AboutYou ?: return
        _uiState.value =
            when (state.question) {
                AboutYouQuestion.TIME -> state.copy(question = AboutYouQuestion.GOAL)
                AboutYouQuestion.GOAL -> OnboardingUiState.Welcome()
            }
    }

    /** S-40: "Aceitar". */
    override fun onConsentAccept() = resolveConsent { consent.setConsent(AnalyticsConsent.GRANTED) }

    /** S-40: "Agora não". */
    override fun onConsentDecline() = resolveConsent { consent.setConsent(AnalyticsConsent.DENIED) }

    /** S-40 fechada sem escolher (arrastar, tocar fora, voltar): conta como "Agora não" e gasta uma aparição (L3). */
    override fun onConsentDismiss() = resolveConsent { consent.recordDismissal() }

    /**
     * Voltar na S-03: a S-02 na hora (spec H2), e o teste é descartado (o servidor descarta o dele ao começar
     * outro). A gravação em andamento deixa de importar para a tela.
     */
    override fun onPlacementBack() {
        if (_uiState.value !is OnboardingUiState.Placement) return
        job?.cancel()
        test.discard()
        _uiState.value = OnboardingUiState.Welcome()
    }

    override fun onPlacementSelect(optionId: String) {
        if (placementIdle()) test.select(optionId)
    }

    /** "Responder" e, depois de uma falha ao enviar, o "Tentar de novo" no lugar dele (a mesma resposta). */
    override fun onPlacementAnswer() {
        if (placementIdle()) test.answer()
    }

    /** "Tentar de novo" do teste que não começou ou do trecho que não carregou. */
    override fun onPlacementRetry() {
        if (_uiState.value is OnboardingUiState.Placement) test.retry()
    }

    override fun onPlacementTogglePlay() {
        if (placementIdle()) test.togglePlay()
    }

    override fun onPlacementReplay() {
        if (placementIdle()) test.replay()
    }

    override fun onPlacementOptionsVisible(visible: Boolean) = holdPlacement(PlacementHold.OPTIONS, visible)

    override fun onPlacementForeground(foreground: Boolean) = holdPlacement(PlacementHold.BACKGROUND, !foreground)

    override fun onPlacementScreenReader(enabled: Boolean) {
        test.screenReader = enabled
    }

    override fun onPlacementItemSettled(itemId: String) {
        if (_uiState.value is OnboardingUiState.Placement) test.onItemSettled(itemId)
    }

    /** "Sou iniciante, começar do A1": a confirmação (L4). O trecho para. */
    override fun onBeginner() {
        val state = _uiState.value as? OnboardingUiState.Placement ?: return
        if (state.saving) return
        test.hold(PlacementHold.BEGINNER)
        _uiState.value = state.copy(confirming = true)
    }

    /** "Continuar o teste", tocar fora ou voltar: a confirmação fecha e nada é gravado; nada toca sozinho. */
    override fun onBeginnerCancel() {
        val state = _uiState.value as? OnboardingUiState.Placement ?: return
        test.release(PlacementHold.BEGINNER)
        _uiState.value = state.copy(confirming = false)
    }

    /** "Começar do A1" na confirmação. */
    override fun onBeginnerConfirm() {
        val state = _uiState.value as? OnboardingUiState.Placement ?: return
        if (!state.confirming) return
        _uiState.value = state.copy(confirming = false)
        saveBeginner()
    }

    /** "Tentar de novo" na faixa do "Sou iniciante": grava de novo, sem a confirmação. */
    override fun onBeginnerRetry() = saveBeginner()

    /**
     * Tocar numa meta na S-04: nada é gravado até "Continuar". O balão reage ao primeiro toque (também na meta 3, que
     * já vem marcada) e a cada meta diferente; tocar de novo na mesma meta não faz nada.
     */
    override fun onGoalSelected(goal: Int) {
        val state = _uiState.value as? OnboardingUiState.LevelResult ?: return
        if (state.saving || goal !in DailyGoalRules.GOAL_OPTIONS || state.reactedGoal == goal) return
        _uiState.value = state.copy(goal = goal, reactedGoal = goal, reactionCount = state.reactionCount + 1)
    }

    /** "Continuar" e o "Tentar de novo" da S-04. */
    override fun onStartLesson() {
        val state = _uiState.value as? OnboardingUiState.LevelResult ?: return
        if (state.saving) return
        val request = lastGoalRequest?.takeIf { it.dailyGoal == state.goal } ?: repository.goalRequest(state.goal)
        lastGoalRequest = request
        _uiState.value = state.copy(saving = true)
        job =
            viewModelScope.launch {
                when (val outcome = repository.completeOnboarding(request)) {
                    GoalOutcome.Saved -> openHabit(state.goal)
                    GoalOutcome.NoLevel -> {
                        lastGoalRequest = null
                        routeKnown = true
                        _uiState.value = OnboardingUiState.Welcome()
                    }
                    is GoalOutcome.Failed -> {
                        val current = _uiState.value as? OnboardingUiState.LevelResult ?: return@launch
                        _uiState.value =
                            current.copy(
                                saving = false,
                                notice = if (outcome.offline) FailureNotice.OFFLINE else FailureNotice.ERROR,
                                noticeCount = current.noticeCount + 1,
                            )
                    }
                }
            }
    }

    /** "Adicionar widget" na S-43 (a tela abre a S-42), com [hadWidget]: se já havia widget na tela. */
    override fun onHabitAddWidget(hadWidget: Boolean) {
        if (_uiState.value !is OnboardingUiState.Habit) return
        if (!widgetAsked) hadWidgetWhenAsked = hadWidget
        widgetAsked = true
        events.capture(OnboardingEvents.HABIT_ADD_WIDGET_TAPPED, emptyMap())
    }

    /** O sistema confirmou o widget pedido pela S-42 aberta na S-43. */
    override fun onHabitWidgetPinned() {
        if (widgetAsked) updateHabit { it.copy(widgetDone = true) }
    }

    /**
     * O app leu os widgets na tela ([hasWidget]). Pelo passo a passo da S-42 (launcher sem o pedido do sistema), o
     * widget só vira marca quando o app o vê, e só se não havia nenhum quando a S-42 abriu daqui.
     */
    override fun onHabitWidgetsOnScreen(hasWidget: Boolean) {
        if (hasWidget && widgetAsked && !hadWidgetWhenAsked) updateHabit { it.copy(widgetDone = true) }
    }

    /** "Ativar lembrete" na S-43 (a tela abre a S-21 com [OnboardingUiState.Habit.suggestedReminderTime]). */
    override fun onHabitEnableReminder() {
        if (_uiState.value !is OnboardingUiState.Habit) return
        reminderAsked = true
        events.capture(OnboardingEvents.HABIT_ENABLE_REMINDER_TAPPED, emptyMap())
    }

    /** A S-21 aberta pela S-43 ligou o lembrete. Recusa ou permissão negada não chegam aqui: nada marca. */
    override fun onHabitReminderEnabled() {
        if (reminderAsked) updateHabit { it.copy(reminderDone = true) }
    }

    /** "Agora não" ou "Continuar" na S-43: a S-45, com o que ficou feito no evento. */
    override fun onHabitNext() {
        val state = _uiState.value as? OnboardingUiState.Habit ?: return
        events.capture(
            OnboardingEvents.HABIT_CONTINUED,
            mapOf(OnboardingEvents.PROP_WIDGET_ADDED to state.widgetDone, OnboardingEvents.PROP_REMINDER_ENABLED to state.reminderDone),
        )
        _uiState.value = OnboardingUiState.HowItWorks
    }

    /** O gesto para cima ([byGesture]) ou "Entendi" no passo 4 da S-45: a primeira lição, em Hoje. */
    override fun onHowItWorksDone(byGesture: Boolean) {
        finishHowItWorks(
            mapOf(OnboardingEvents.PROP_HOW_METHOD to if (byGesture) OnboardingEvents.METHOD_GESTURE else OnboardingEvents.METHOD_BUTTON),
        )
    }

    /** "Pular" no passo [step] (1 a 3) da S-45: a primeira lição, em Hoje, com o passo no evento. */
    override fun onHowItWorksSkipped(step: Int) {
        if (step !in 1 until HOW_IT_WORKS_STEPS) return
        finishHowItWorks(
            mapOf(
                OnboardingEvents.PROP_HOW_METHOD to OnboardingEvents.METHOD_SKIP,
                OnboardingEvents.PROP_HOW_SKIPPED_STEP to step,
            ),
        )
    }

    /** A S-45 terminou: o evento (só com o consentimento, pelo [events]) e Hoje. Uma vez só. */
    private fun finishHowItWorks(properties: Map<String, Any>) {
        if (_uiState.value != OnboardingUiState.HowItWorks) return
        events.capture(OnboardingEvents.HOW_COMPLETED, properties)
        _uiState.value = OnboardingUiState.Today
    }

    /** A meta [goal] gravada: a S-43, sem nada marcado, com o horário sugerido pela S-44. */
    private fun openHabit(goal: Int) {
        widgetAsked = false
        hadWidgetWhenAsked = false
        reminderAsked = false
        _uiState.value = OnboardingUiState.Habit(goal = goal, suggestedReminderTime = suggestedReminderTime())
        events.capture(OnboardingEvents.HABIT_SHOWN, emptyMap())
    }

    /**
     * O horário da S-21 aberta pela S-43: o da resposta da S-44 guardada neste aparelho; se a S-44 não terminou aqui,
     * o da última resposta do progresso ([SuggestedReminderTime]).
     */
    private fun suggestedReminderTime(): LocalTime? {
        val answers = localAnswers
        return SuggestedReminderTime.forPeriod(if (answers != null) answers.period else repository.serverPracticePeriod)
    }

    private fun updateHabit(change: (OnboardingUiState.Habit) -> OnboardingUiState.Habit) {
        val state = _uiState.value as? OnboardingUiState.Habit ?: return
        _uiState.value = change(state)
    }

    private fun saveBeginner() {
        val state = _uiState.value as? OnboardingUiState.Placement ?: return
        if (state.saving) return
        test.hold(PlacementHold.BEGINNER)
        _uiState.value = state.copy(saving = true)
        job =
            viewModelScope.launch {
                when (val outcome = repository.chooseBeginner()) {
                    is BeginnerOutcome.Saved -> {
                        val beginner = outcome.level == PlacementLevel.A1
                        if (beginner) events.capture(PlacementEvents.PLACEMENT_BEGINNER_CHOSEN, emptyMap())
                        test.discard()
                        _uiState.value = levelResult(outcome.level, beginnerChosen = beginner)
                    }
                    BeginnerOutcome.AlreadyCompleted -> {
                        test.discard()
                        _uiState.value = OnboardingUiState.Today
                    }
                    is BeginnerOutcome.Failed -> {
                        val current = _uiState.value as? OnboardingUiState.Placement ?: return@launch
                        test.release(PlacementHold.BEGINNER)
                        _uiState.value =
                            current.copy(
                                saving = false,
                                notice = if (outcome.offline) FailureNotice.OFFLINE else FailureNotice.ERROR,
                                noticeCount = current.noticeCount + 1,
                            )
                    }
                }
            }
    }

    /** Depois do "Começar" com rede: a S-40, se ainda não foi respondida neste processo, ou o passo seguinte. */
    private suspend fun leaveWelcome() {
        if (promptGate.shouldShow()) {
            _uiState.value = OnboardingUiState.Welcome(consentSheet = true)
        } else {
            afterConsent()
        }
    }

    /** Depois da S-40: a S-44, se ainda não terminou neste aparelho, ou a S-03. */
    private suspend fun afterConsent() {
        if (aboutYou.finished()) openPlacement() else _uiState.value = OnboardingUiState.AboutYou()
    }

    /**
     * O fim da S-44: a S-03 abre na hora; as respostas são guardadas e enviadas sem esperar (spec H5: sem rede,
     * guarda e envia depois, sem travar o teste). O evento só sai com o consentimento ([events]).
     */
    private fun finishAboutYou(answers: AboutYouAnswers) {
        localAnswers = answers
        openPlacement()
        events.capture(OnboardingEvents.ABOUT_YOU_COMPLETED, OnboardingEvents.aboutYouProperties(answers))
        // No escopo do processo, não no da tela: fechar o app logo depois não perde as respostas.
        aboutYou.submit(answers)
    }

    /**
     * A S-04 com o nível [level] e os objetivos da S-44 para o balão: os guardados neste aparelho; se a S-44 não
     * terminou aqui, os da última resposta do progresso.
     */
    private fun levelResult(
        level: PlacementLevel,
        beginnerChosen: Boolean = false,
    ): OnboardingUiState.LevelResult {
        val answers = localAnswers
        val goals = if (answers != null) answers.goals else repository.serverLearningGoals
        return OnboardingUiState.LevelResult(level, beginnerChosen = beginnerChosen, learningGoals = goals)
    }

    /** A S-03 abre e o teste começa do item 1, depois da S-40 (nenhum trecho toca antes dela, R1.7). */
    private fun openPlacement() {
        _uiState.value = OnboardingUiState.Placement()
        test.begin()
    }

    /** A S-03 está na tela sem o "Sou iniciante" em andamento (confirmação aberta ou A1 sendo gravado). */
    private fun placementIdle(): Boolean {
        val state = _uiState.value as? OnboardingUiState.Placement ?: return false
        return !state.confirming && !state.saving
    }

    private fun holdPlacement(
        reason: PlacementHold,
        held: Boolean,
    ) {
        if (held) test.hold(reason) else test.release(reason)
    }

    private fun resolveConsent(save: suspend () -> Unit) {
        val state = _uiState.value as? OnboardingUiState.Welcome ?: return
        if (!state.consentSheet) return
        _uiState.value = state.copy(consentSheet = false)
        job =
            viewModelScope.launch {
                promptGate.markResolved()
                try {
                    save()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failed: IOException) {
                    // Como na S-40 sobre Hoje (seção 18.5 da Lição): nesta sessão vale "Agora não" e nada é enviado.
                }
                afterConsent()
            }
    }

    /**
     * A rede voltou: na S-03, o que falhou sem rede tenta de novo uma vez. Na S-02, a faixa "Sem internet" some e,
     * se a rota ainda não saiu, a abertura pergunta de novo.
     */
    private fun onBackOnline() {
        if (_uiState.value is OnboardingUiState.Placement) {
            if (placementIdle()) test.onBackOnline()
            return
        }
        val state = _uiState.value as? OnboardingUiState.Welcome ?: return
        sample.onBackOnline()
        if (state.checking || state.consentSheet || job?.isActive == true) return
        if (state.notice == FailureNotice.OFFLINE) _uiState.value = state.copy(notice = null)
        if (routeKnown) return
        job =
            viewModelScope.launch {
                val resolution = repository.resolveRoute() as? RouteResolution.Resolved ?: return@launch
                if (_uiState.value !is OnboardingUiState.Welcome) return@launch
                if (resolution.route == OpeningRoute.Welcome) routeKnown = true else go(resolution.route)
            }
    }

    private fun go(route: OpeningRoute) {
        _uiState.value =
            when (route) {
                OpeningRoute.Welcome -> {
                    routeKnown = true
                    OnboardingUiState.Welcome()
                }
                is OpeningRoute.LevelResult -> levelResult(route.level)
                OpeningRoute.Today -> OnboardingUiState.Today
            }
    }

    override fun onCleared() {
        test.discard()
        sample.release()
    }

    /** O teste de escuta saindo da S-03: o nível do servidor e a S-04 (ou Hoje, L7). */
    private inner class PlacementListener : PlacementTestController.Listener {
        override suspend fun onLearnerHasLevel(level: PlacementLevel?): Boolean {
            val route = repository.routeForExistingLevel(level) ?: return false
            if (_uiState.value !is OnboardingUiState.Placement) return true
            go(route)
            return true
        }

        override suspend fun onFinished(level: PlacementLevel) {
            repository.rememberLevel(level)
        }

        override fun onShowResult(
            level: PlacementLevel,
            stoppedEarly: Boolean,
        ) {
            if (_uiState.value !is OnboardingUiState.Placement) return
            events.capture(
                PlacementEvents.PLACEMENT_COMPLETED,
                mapOf(PlacementEvents.PROP_CEFR_LEVEL to level.name, PlacementEvents.PROP_STOPPED_EARLY to stoppedEarly),
            )
            _uiState.value = levelResult(level)
        }
    }

    companion object {
        /** Quanto a abertura espera a rota antes de mostrar a S-02 (ou a S-04 com o nível guardado). */
        const val ROUTE_TIMEOUT_MILLIS = 8_000L

        val Factory: ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MoonglishApplication
                    OnboardingViewModel(
                        repository = app.onboarding,
                        connectivity = app.container.connectivity,
                        consent = app.container.consentRepository,
                        promptGate = app.container.consentPromptGate,
                        events = app.analytics,
                        placement = app.container.placementRepository,
                        playerFactory = { Media3ClipPlayer(app) },
                        aboutYou = app.container.aboutYou,
                        welcomeSampleRepository = app.container.welcomeSample,
                        samplePlayerFactory = { Media3ExplanationPlayer(app) },
                    )
                }
            }
    }
}
