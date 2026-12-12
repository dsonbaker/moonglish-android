package com.moonglish.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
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
import com.moonglish.app.data.progress.DailyGoalRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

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
     * S-03 Teste de nível, neste ticket só com "Sou iniciante, começar do A1". [confirming] é a confirmação
     * "Começar do A1?" (L4); [saving] enquanto o A1 é gravado; [notice] quando não gravou.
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
 * A primeira abertura, da rota da abertura (L7) até Hoje: S-02 → S-40 no "Começar" → S-03 com "Sou iniciante" e
 * a confirmação → S-04 → Hoje.
 *
 * - Abertura: a rota sai do [repository] (primeira abertura concluída guardada, aluno novo, ou o progresso). Sem
 *   resposta em [ROUTE_TIMEOUT_MILLIS], sem rede ou com falha, a S-04 com o nível guardado (L2) ou a S-02, que
 *   pergunta de novo no "Começar" e quando a rede volta. Sem rede, a S-02 já abre com "Sem internet".
 * - S-02: "Começar" sem rede mostra "Sem internet" e nada avança; com rede, a S-40 se ela ainda não foi
 *   respondida neste processo ([promptGate]) e depois a S-03. Fechar a S-40 sem escolher conta como "Agora não"
 *   e segue (L3). A rede que volta tira a faixa sem avançar.
 * - S-03: voltar leva à S-02. "Sou iniciante" pede a confirmação; confirmar grava A1 e abre a S-04. O "Tentar de
 *   novo" da falha grava de novo sem pedir a confirmação outra vez. O evento `placement_beginner_chosen` sai
 *   quando a API confirma o A1, pelo [events], que só envia com consentimento.
 * - S-04: "Fazer a primeira lição" grava a meta com a primeira abertura concluída e abre Hoje; o "Tentar de
 *   novo" manda o mesmo corpo (trocar a meta antes também vale). `learner_has_no_level` volta à S-02.
 */
class OnboardingViewModel(
    private val repository: OnboardingRepository,
    private val connectivity: ConnectivityMonitor,
    private val consent: ConsentRepository,
    private val promptGate: ConsentPromptGate,
    private val events: AnalyticsEvents,
) : ViewModel(),
    OnboardingActions {
    private val _uiState = MutableStateFlow<OnboardingUiState>(OnboardingUiState.Opening)
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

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

    /** Voltar na S-03: a S-02 na hora (spec H2). A gravação em andamento deixa de importar para a tela. */
    override fun onPlacementBack() {
        if (_uiState.value !is OnboardingUiState.Placement) return
        job?.cancel()
        _uiState.value = OnboardingUiState.Welcome()
    }

    /** "Sou iniciante, começar do A1": a confirmação (L4). */
    override fun onBeginner() {
        val state = _uiState.value as? OnboardingUiState.Placement ?: return
        if (state.saving) return
        _uiState.value = state.copy(confirming = true)
    }

    /** "Continuar o teste", tocar fora ou voltar: a confirmação fecha e nada é gravado. */
    override fun onBeginnerCancel() {
        val state = _uiState.value as? OnboardingUiState.Placement ?: return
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
        _uiState.value = state.copy(saving = true)
        job =
            viewModelScope.launch {
                when (val outcome = repository.chooseBeginner()) {
                    is BeginnerOutcome.Saved -> {
                        val beginner = outcome.level == PlacementLevel.A1
                        if (beginner) events.capture(PlacementEvents.PLACEMENT_BEGINNER_CHOSEN, emptyMap())
                        _uiState.value = OnboardingUiState.LevelResult(outcome.level, beginnerChosen = beginner)
                    }
                    BeginnerOutcome.AlreadyCompleted -> _uiState.value = OnboardingUiState.Today
                    is BeginnerOutcome.Failed -> {
                        val current = _uiState.value as? OnboardingUiState.Placement ?: return@launch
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
        _uiState.value =
            if (promptGate.shouldShow()) {
                OnboardingUiState.Welcome(consentSheet = true)
            } else {
                OnboardingUiState.Placement()
            }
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
                _uiState.value = OnboardingUiState.Placement()
            }
    }

    /** A rede voltou: a faixa "Sem internet" da S-02 some e, se a rota ainda não saiu, a abertura pergunta de novo. */
    private fun onBackOnline() {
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
                    )
                }
            }
    }
}
