package com.moonglish.app

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.moonglish.app.data.reminder.ReminderLaunch
import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.feature.onboarding.OnboardingUiState
import com.moonglish.app.feature.onboarding.OnboardingViewModel
import com.moonglish.app.feature.update.ForceUpdateGate
import com.moonglish.app.feature.update.PlayStoreUpdates
import com.moonglish.app.navigation.MoonglishRoot
import com.moonglish.app.widget.WidgetLaunch

class MainActivity : ComponentActivity() {
    /**
     * Sobe a cada toque na notificação do lembrete ou no widget com a meta (S-41): a casca vai para Hoje, com a
     * próxima lição na tela.
     */
    private var todayOpens by mutableIntStateOf(0)

    /**
     * A conta acabou de ser excluída (S-27): a S-02 mostra "Conta e dados excluídos." uma vez (P6). Vem da marca da
     * exclusão, lida na subida do processo, e não de um extra da intenção, que outro app poderia mandar.
     */
    private var accountDeletedNotice by mutableStateOf(false)

    /** A primeira abertura (Teste de nível): decide a primeira tela (L7) e conduz S-02, S-03 e S-04. */
    private val onboarding: OnboardingViewModel by viewModels { OnboardingViewModel.Factory }

    /** O tema do app escolhido na Conta (spec tema-do-app), `null` até ser lido do aparelho. */
    private val appTheme by lazy { (application as MoonglishApplication).container.appTheme }

    /**
     * A tela da atualização imediata da Play (S-28) abre por cima desta Activity. Fechada sem atualizar, a volta é um
     * onStart como outro qualquer: a regra consulta o servidor de novo e a S-28 continua enquanto a versão estiver
     * abaixo da mínima. Nada a fazer com o resultado.
     */
    private val updateFlow = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }

    /** A Play da S-28. O gerenciador do In-App Updates só nasce no primeiro toque em "Atualizar". */
    private val playUpdates by lazy {
        PlayStoreUpdates(activity = this, launcher = updateFlow, manager = { AppUpdateManagerFactory.create(applicationContext) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Splash do sistema (S-01). Fica na frente até a abertura saber a primeira tela (S-02, S-04 ou Hoje, L7);
        // com a primeira abertura concluída guardada no aparelho, sai no primeiro quadro.
        // Fica também até o tema do app ser lido do aparelho (spec tema-do-app): o primeiro quadro já sai no tema escolhido.
        installSplashScreen().setKeepOnScreenCondition {
            onboarding.uiState.value == OnboardingUiState.Opening || appTheme.value == null
        }
        // A faixa de navegação do sistema fica sobre a barra de abas, escura em todas as abas e nos
        // dois temas (P37a): ícones claros e sem o véu de contraste do sistema por cima. A barra de
        // status segue o conteúdo (MoonglishApp), no tema do app; até a primeira tela, ícones pelo tema do app
        // (no Android 12+ a configuração já vem nele, pelo UiModeManager; abaixo, a escolha se já foi lida).
        enableEdgeToEdge(
            statusBarStyle =
                SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { resources ->
                    val systemDark =
                        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
                    (appTheme.value ?: AppTheme.DEFAULT).isDark(systemDark)
                },
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // O rascunho da S-24 (P7 A, F1) vai junto com o estado salvo desta Activity e volta com ele quando o sistema
        // recria o processo. Some quando a última Activity viva termina de verdade (onDestroy); uma instância nova
        // empilhada por cima de outra viva não apaga nada. Depois do super.onCreate (que restaura o estado salvo) e
        // antes do setContent, que o lê.
        (application as MoonglishApplication).container.supportDrafts.bindTo(savedStateRegistry)
        // A abertura do app (uma vez por processo): a meta diária e as filas de envio começam aqui, não na
        // subida do processo, que também acontece sem tela pelo alarme do lembrete (04f).
        (application as MoonglishApplication).opening.onActivityCreated()
        // Recriada (processo restaurado), a mesma intenção não conta como outro toque na notificação.
        if (savedInstanceState == null) onTodayRequest(intent)
        accountDeletedNotice =
            savedInstanceState?.getBoolean(KEY_ACCOUNT_DELETED_NOTICE)
                ?: (application as MoonglishApplication).takeAccountDeletedNotice()
        val minAppVersion = (application as MoonglishApplication).minAppVersion
        setContent {
            // O tema do app (Conta, "Tema"): troca na hora, nesta mesma composição. Até ser lido, a splash está na frente.
            val theme by appTheme.collectAsStateWithLifecycle()
            AppThemeRoot(theme = theme ?: AppTheme.DEFAULT) {
                // A S-28 cobre tudo, também a primeira abertura e as Boas-vindas, só com a versão abaixo da mínima
                // dita pelo servidor agora. O voltar dela leva o app para o segundo plano.
                val mustUpdate by minAppVersion.mustUpdate.collectAsStateWithLifecycle()
                ForceUpdateGate(mustUpdate = mustUpdate, updates = playUpdates, onBack = { moveTaskToBack(true) }) {
                    MoonglishRoot(
                        privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL,
                        todayOpens = todayOpens,
                        onboardingViewModel = onboarding,
                        accountDeletedNotice = accountDeletedNotice,
                        onAccountDeletedNoticeShown = { accountDeletedNotice = false },
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_ACCOUNT_DELETED_NOTICE, accountDeletedNotice)
    }

    override fun onStart() {
        super.onStart()
        // A configuração do app (telas da loja) na abertura e a cada volta do segundo plano, com a regra da versão
        // mínima (S-28) decidida pela resposta. Sem rede, fica a última configuração recebida para as páginas e o
        // app não bloqueia; nada espera pela resposta.
        (application as MoonglishApplication).minAppVersion.check()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        onTodayRequest(intent)
    }

    override fun onStop() {
        super.onStop()
        // De volta à tela inicial: o widget mostra o que mudou com o app aberto. A rotação também para a
        // Activity, mas o aluno não saiu do app: nada a redesenhar.
        if (!isChangingConfigurations) (application as MoonglishApplication).opening.onActivityStopped()
    }

    override fun onDestroy() {
        // O fim de verdade (voltar na raiz, finish) e não uma rotação: sendo a última Activity viva, o rascunho da S-24
        // some (F1). Ligado ao fim e não ao começo de uma Activity nova, que pode ser só outra instância por cima.
        (application as MoonglishApplication).container.supportDrafts.unbind(finishing = isFinishing && !isChangingConfigurations)
        super.onDestroy()
    }

    /** Quantas vezes Hoje foi pedido nesta Activity (teste direto do toque no widget). */
    @get:VisibleForTesting
    internal val todayRequests: Int get() = todayOpens

    /**
     * O toque na notificação do lembrete (`reminder_opened` com o id do modelo) ou no widget com a meta (no
     * corpo ou no botão "Fazer lição"): Hoje na tela, na próxima lição. Todo toque no widget, também antes do
     * teste de nível (que segue a abertura normal), manda o `widget_opened`.
     */
    private fun onTodayRequest(intent: Intent?) {
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (WidgetLaunch.fromWidget(intent)) (application as MoonglishApplication).widget.onOpened()
        if (WidgetLaunch.opensToday(intent)) {
            todayOpens++
            return
        }
        val template = ReminderLaunch.templateFrom(intent) ?: return
        (application as MoonglishApplication).reminder.onNotificationOpened(template)
        todayOpens++
    }

    private companion object {
        const val KEY_ACCOUNT_DELETED_NOTICE = "account_deleted_notice"
    }
}
