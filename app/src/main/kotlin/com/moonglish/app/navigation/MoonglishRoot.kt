package com.moonglish.app.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moonglish.app.feature.about.AppConfigViewModel
import com.moonglish.app.feature.onboarding.OnboardingFlow
import com.moonglish.app.feature.onboarding.OnboardingHabitHost
import com.moonglish.app.feature.onboarding.OnboardingUiState
import com.moonglish.app.feature.onboarding.OnboardingViewModel
import com.moonglish.app.links.WebLinks

/**
 * A raiz da UI: a primeira abertura (S-02, S-40, S-44, S-03, S-04, S-43 e S-45) até ela ser concluída, e depois a
 * casca com as abas ([MoonglishApp]). A casca, e com ela Hoje, só nasce em [OnboardingUiState.Today]: a lista de lições
 * é pedida com o nível do aluno já gravado, e o onboarding não fica na pilha (o voltar em Hoje não volta à S-04). Na
 * S-43, a S-42 e a S-21 abrem por cima dela pelo [OnboardingHabitHost], com os mesmos ViewModels da casca.
 *
 * [privacyPolicyUrl] é o endereço da Política do build; com a configuração do app recebida ([appConfigViewModel]), a
 * S-40 da primeira abertura usa o do servidor.
 */
@Composable
fun MoonglishRoot(
    privacyPolicyUrl: String,
    modifier: Modifier = Modifier,
    /** Sobe a cada toque na notificação do lembrete ou no widget com a meta: Hoje na próxima lição. */
    todayOpens: Int = 0,
    onboardingViewModel: OnboardingViewModel = viewModel(factory = OnboardingViewModel.Factory),
    appConfigViewModel: AppConfigViewModel = viewModel(factory = AppConfigViewModel.Factory),
    /** A conta acabou de ser excluída: a S-02 mostra "Conta e dados excluídos." (P6) e avisa [onAccountDeletedNoticeShown]. */
    accountDeletedNotice: Boolean = false,
    onAccountDeletedNoticeShown: () -> Unit = {},
) {
    val state by onboardingViewModel.uiState.collectAsStateWithLifecycle()
    if (state == OnboardingUiState.Today) {
        MoonglishApp(
            privacyPolicyUrl = privacyPolicyUrl,
            modifier = modifier,
            todayOpens = todayOpens,
            appConfigViewModel = appConfigViewModel,
        )
    } else {
        val appConfig by appConfigViewModel.config.collectAsStateWithLifecycle()
        val placementTest by onboardingViewModel.placementTest.collectAsStateWithLifecycle()
        val placementPlayer by onboardingViewModel.placementSurface.collectAsStateWithLifecycle()
        val welcomeSample by onboardingViewModel.welcomeSample.collectAsStateWithLifecycle()
        val snackbarHostState = remember { SnackbarHostState() }
        OnboardingHabitHost(state = state, actions = onboardingViewModel, snackbarHostState = snackbarHostState) { habitSheets ->
            OnboardingFlow(
                state = state,
                placementTest = placementTest,
                welcomeSample = welcomeSample,
                actions = onboardingViewModel,
                privacyPolicyUrl = WebLinks.from(appConfig, privacyPolicyUrl).privacyPolicyUrlOr(privacyPolicyUrl),
                modifier = modifier,
                placementPlayer = placementPlayer,
                accountDeletedNotice = accountDeletedNotice,
                onAccountDeletedNoticeShown = onAccountDeletedNoticeShown,
                habitSheets = habitSheets,
                snackbarHostState = snackbarHostState,
            )
        }
    }
}
