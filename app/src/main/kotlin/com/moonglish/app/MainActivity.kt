package com.moonglish.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.moonglish.app.data.reminder.ReminderLaunch
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.onboarding.OnboardingUiState
import com.moonglish.app.feature.onboarding.OnboardingViewModel
import com.moonglish.app.feature.today.LocalShownNumbers
import com.moonglish.app.navigation.MoonglishRoot

class MainActivity : ComponentActivity() {
    /** Sobe a cada toque na notificação do lembrete: a casca vai para Hoje, com a lição na tela. */
    private var reminderOpens by mutableIntStateOf(0)

    /** A primeira abertura (Teste de nível): decide a primeira tela (L7) e conduz S-02, S-03 e S-04. */
    private val onboarding: OnboardingViewModel by viewModels { OnboardingViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Splash do sistema (S-01). Fica na frente até a abertura saber a primeira tela (S-02, S-04 ou Hoje, L7);
        // com a primeira abertura concluída guardada no aparelho, sai no primeiro quadro.
        installSplashScreen().setKeepOnScreenCondition { onboarding.uiState.value == OnboardingUiState.Opening }
        // A faixa de navegação do sistema fica sobre a barra de abas, escura em todas as abas e nos
        // dois temas (P37a): ícones claros e sem o véu de contraste do sistema por cima. A barra de
        // status segue o conteúdo (MoonglishApp).
        enableEdgeToEdge(navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        // A abertura do app (uma vez por processo): a meta diária e as filas de envio começam aqui, não na
        // subida do processo, que também acontece sem tela pelo alarme do lembrete (04f).
        (application as MoonglishApplication).opening.onActivityCreated()
        // Recriada (processo restaurado), a mesma intenção não conta como outro toque na notificação.
        if (savedInstanceState == null) onReminderTap(intent)
        // O último número de sequência que a S-16 e a S-07 mostraram, guardado no aparelho (06b).
        val shownNumbers = (application as MoonglishApplication).container.shownNumbers
        setContent {
            CompositionLocalProvider(LocalShownNumbers provides shownNumbers) {
                MoonglishTheme {
                    MoonglishRoot(
                        privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL,
                        reminderOpens = reminderOpens,
                        onboardingViewModel = onboarding,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        onReminderTap(intent)
    }

    /** O toque na notificação do lembrete: `reminder_opened` com a variação, e Hoje na tela. */
    private fun onReminderTap(intent: Intent?) {
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val variation = ReminderLaunch.variationFrom(intent) ?: return
        (application as MoonglishApplication).reminder.onNotificationOpened(variation)
        reminderOpens++
    }
}
