package com.moonglish.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.Player
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.analytics.PlacementEvents
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.consent.ConsentRepository
import com.moonglish.app.data.network.ConnectivityMonitor
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.data.onboarding.BeginnerOutcome
import com.moonglish.app.data.onboarding.GoalOutcome
import com.moonglish.app.data.onboarding.OnboardingRepository
import com.moonglish.app.data.onboarding.OpeningRoute
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.data.onboarding.RouteResolution
import com.moonglish.app.data.placement.PlacementRepository
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.media.ClipPlayer
import com.moonglish.app.media.Media3ClipPlayer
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
     * S-04 Resultado do nível: o nível já gravado, a meta (3 marcada ao abrir) e "Fazer a primeira lição".
     * [beginnerChosen] mostra "Você escolheu começar do A1."; [saving] enquanto grava a meta; [notice] quando
     * não gravou (o nível continua salvo).
     */
    data class LevelResult(
        val level: PlacementLevel,
        val beginnerChosen: Boolean = false,
        val goal: Int = DailyGoalRules.DEFAULT_GOAL,
        val saving: Boolean = false,
        val notice: FailureNotice? = null,
        val noticeCount: Int = 0,
    ) : OnboardingUiState

    /** Primeira abertura concluída: Hoje, com as abas. O onboarding sai da pilha. */
    data object Today : OnboardingUiState
}

/**
 * A primeira abertura, da rota da abertura (L7) até Hoje: S-02 → S-40 no "Começar" → S-03 (teste de escuta e
 * "Sou iniciante" com a confirmação) → S-04 → Hoje.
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
 * - S-04: "Fazer a primeira lição" grava a meta com a primeira abertura concluída e abre Hoje; o "Tentar de
 *   novo" manda o mesmo corpo (trocar a meta antes também vale). `learner_has_no_level` volta à S-02.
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

    /** A S-02 está na tela porque o servidor disse (ou porque a abertura não conseguiu perguntar). */
    private var routeKnown = false
    private var job: Job? = null

    /** O último corpo da meta enviado: o "Tentar de novo" com a mesma meta manda o mesmo. */
    private var lastGoalRequest: ProgressSettingsRequestDto? = null

    init {
        job =
            viewModelScope.launch {
                val resolution =
                    withTimeoutOrNull(ROUTE_TIMEOUT_MILLIS) { repository.resolveRoute() }
                        ?: RouteResolution.Unresolved(offline = false, lastKnownLevel = repository.lastKnownLevel())
                when (resolution) {
                    is RouteResolution.Resolved -> go(resolution.route)
                    is RouteResolution.Unresolved -> {
                        val level = resolution.lastKnownLevel
                        _uiState.value =
                            if (level != null) {
                                OnboardingUiState.LevelResult(level)
                            } else {
                                OnboardingUiState.Welcome(notice = FailureNotice.OFFLINE.takeIf { resolution.offline })
                            }
                    }
                }
            }
        viewModelScope.launch {
            connectivity.online.filter { it }.collect { onBackOnline() }
        }
    }

    /** "Começar" e o "Tentar de novo" da faixa da S-02. */
    override fun onStart() {
        val state = _uiState.value as? OnboardingUiState.Welcome ?: return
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

    /** Trocar a meta na S-04: nada é gravado até "Fazer a primeira lição". */
    override fun onGoalSelected(goal: Int) {
        val state = _uiState.value as? OnboardingUiState.LevelResult ?: return
        if (state.saving || goal !in DailyGoalRules.GOAL_OPTIONS) return
        _uiState.value = state.copy(goal = goal)
    }

    /** "Fazer a primeira lição" e o "Tentar de novo" da S-04. */
    override fun onStartLesson() {
        val state = _uiState.value as? OnboardingUiState.LevelResult ?: return
        if (state.saving) return
        val request = lastGoalRequest?.takeIf { it.dailyGoal == state.goal } ?: repository.goalRequest(state.goal)
        lastGoalRequest = request
        _uiState.value = state.copy(saving = true)
        job =
            viewModelScope.launch {
                when (val outcome = repository.completeOnboarding(request)) {
                    GoalOutcome.Saved -> _uiState.value = OnboardingUiState.Today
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
                        _uiState.value = OnboardingUiState.LevelResult(outcome.level, beginnerChosen = beginner)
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

    /** Depois do "Começar" com rede: a S-40, se ainda não foi respondida neste processo, ou a S-03. */
    private suspend fun leaveWelcome() {
        if (promptGate.shouldShow()) {
            _uiState.value = OnboardingUiState.Welcome(consentSheet = true)
        } else {
            openPlacement()
        }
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
                openPlacement()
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
                is OpeningRoute.LevelResult -> OnboardingUiState.LevelResult(route.level)
                OpeningRoute.Today -> OnboardingUiState.Today
            }
    }

    override fun onCleared() {
        test.discard()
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
            _uiState.value = OnboardingUiState.LevelResult(level)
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
                    )
                }
            }
    }
}
