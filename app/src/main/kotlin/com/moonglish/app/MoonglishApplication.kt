package com.moonglish.app

import android.app.Application
import android.content.res.Configuration
import android.util.Log
import com.moonglish.app.analytics.AnalyticsSettings
import com.moonglish.app.analytics.ConsentAwareReminderEvents
import com.moonglish.app.analytics.ConsentAwareWidgetEvents
import com.moonglish.app.analytics.ConsentGatedAnalyticsController
import com.moonglish.app.analytics.PostHogSdk
import com.moonglish.app.analytics.PostHogStoredDistinctId
import com.moonglish.app.analytics.bindAnalyticsToConsent
import com.moonglish.app.data.account.AccountDeletion
import com.moonglish.app.data.account.AccountDeletionMarker
import com.moonglish.app.data.account.AndroidDeviceData
import com.moonglish.app.data.account.LocalDataWipe
import com.moonglish.app.data.account.LocalDataWiper
import com.moonglish.app.data.config.MinAppVersionGate
import com.moonglish.app.data.onboarding.OnboardingRepository
import com.moonglish.app.data.progress.DailyProgressRepository
import com.moonglish.app.data.reminder.ReminderRepository
import com.moonglish.app.di.ApiSettings
import com.moonglish.app.di.AppContainer
import com.moonglish.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.withTimeoutOrNull

open class MoonglishApplication : Application() {
    /**
     * Escopo do processo, para o que acompanha o app inteiro (PostHog seguindo a escolha, filas de
     * Tentativas e de conclusões). Uma falha que escape de uma dessas tarefas fica registrada e o app
     * segue: o registro leva só o tipo da exceção, nunca a mensagem (que pode trazer resposta ou caminho).
     */
    private val appScope =
        CoroutineScope(
            SupervisorJob() +
                Dispatchers.Main.immediate +
                CoroutineExceptionHandler { _, failure -> Log.w(LOG_TAG, "Tarefa do app falhou: ${failure.javaClass.simpleName}") },
        )

    lateinit var container: AppContainer
        private set

    /** Envio de eventos ao PostHog, que só sai com a escolha `granted` (H11). */
    lateinit var analytics: ConsentGatedAnalyticsController
        private set

    /**
     * Meta diária e dia do aluno (Progresso diário), um por processo, ligado na abertura do app ([opening]),
     * não na subida do processo.
     */
    lateinit var dailyProgress: DailyProgressRepository
        private set

    /**
     * Lembrete diário (ticket 04), um por processo: agenda de novo na abertura e recebe os alarmes. O setter é do
     * módulo só para os testes trocarem por um com relógio falso.
     */
    lateinit var reminder: ReminderRepository
        internal set

    /**
     * A abertura do app, na primeira Activity ([MainActivity]): liga a meta diária e as filas de envio. O
     * processo acordado sem Activity (alarme do lembrete, reinício, hora ou fuso) só cuida do lembrete.
     */
    lateinit var opening: AppOpening
        private set

    /**
     * Widget da tela inicial (S-41), um por processo: redesenha quando a meta diária muda, na abertura e na saída
     * do app, e pelos recebedores do sistema e da meia-noite. O setter é do módulo só para os testes trocarem por
     * um com relógio falso e dados em memória.
     */
    lateinit var widget: WidgetUpdater
        internal set

    /**
     * A regra da versão mínima (S-28, telas da loja 05), uma por processo: a [MainActivity] consulta o servidor na
     * abertura e a cada volta do segundo plano, e a S-28 cobre o app só com a resposta daquele momento. O setter é do
     * módulo só para os testes trocarem por uma com a resposta falsa.
     */
    lateinit var minAppVersion: MinAppVersionGate
        internal set

    /** Primeira abertura (Teste de nível): a rota da abertura, o "Sou iniciante" e a meta da S-04. */
    lateinit var onboarding: OnboardingRepository
        private set

    /**
     * O pedido de exclusão da conta (S-27), com o id do PostHog lido do aparelho sem iniciar o SDK (E4). Criado no
     * primeiro uso.
     */
    val accountDeletion: AccountDeletion by lazy {
        container.createAccountDeletion(PostHogStoredDistinctId(this, analyticsSettings.apiKey))
    }

    /** A limpeza do celular depois do 204 da exclusão (S-27). Criada no primeiro uso. */
    val localDataWipe: LocalDataWiper by lazy {
        container.createLocalDataWipe(
            stopBackgroundWork = ::stopBackgroundWork,
            analytics = analytics,
            redrawWidget = { widget.showFreshInstall() },
        )
    }

    private val analyticsSettings by lazy {
        AnalyticsSettings(apiKey = BuildConfig.POSTHOG_API_KEY, host = BuildConfig.POSTHOG_HOST)
    }

    /** A conta foi excluída antes desta subida do processo: a S-02 mostra "Conta e dados excluídos." uma vez (P6). */
    private var accountDeletedNotice = false

    override fun onCreate() {
        super.onCreate()
        // Conta excluída (S-27): antes de abrir qualquer arquivo, o celular é limpo de novo. Termina uma limpeza que o
        // processo anterior não acabou e apaga o que tenha sido gravado entre ela e o fim dele.
        accountDeletedNotice = LocalDataWipe.finishAfterProcessStart(AccountDeletionMarker.of(this), AndroidDeviceData(this))
        container =
            AppContainer(
                context = this,
                apiSettings =
                    ApiSettings(
                        baseUrl = BuildConfig.API_BASE_URL,
                        mockPrefer = if (BuildConfig.DEBUG) BuildConfig.API_MOCK_PREFER else "",
                    ),
                appScope = appScope,
            )
        // A busca da configuração só sai no check() da abertura (MainActivity.onStart), não aqui: o processo acordado
        // pelo alarme do lembrete não pergunta nada ao servidor.
        minAppVersion =
            MinAppVersionGate(
                installedVersionCode = BuildConfig.VERSION_CODE,
                scope = appScope,
                fetchFresh = { container.appConfig.refresh() },
            )
        // O PostHog não é iniciado aqui: só quando a escolha guardada for "granted" (na abertura,
        // no "Aceitar" da S-40 ou no interruptor da Conta). Antes disso, nenhum contato com ele.
        analytics =
            ConsentGatedAnalyticsController(
                PostHogSdk(context = this, settings = analyticsSettings),
            )
        appScope.bindAnalyticsToConsent(container.consentRepository, analytics)
        // A meta diária lê o que ficou guardado e conversa com o servidor na abertura do app e a cada volta da
        // rede. Não começa aqui: o processo também sobe sem Activity, pelo alarme do lembrete (04f).
        dailyProgress = container.createDailyProgress(analytics)
        onboarding = container.createOnboarding(dailyProgress)
        // O widget acompanha a meta de hoje e a sequência na memória: lição concluída, meta mudada, resposta do
        // servidor e a meia-noite com o app aberto. Sem widget na tela, o redesenho não lê nada. Os eventos dele
        // (adicionado, removido, aberto) só saem com o consentimento de análise.
        widget =
            container
                .createWidget(dailyProgress, ConsentAwareWidgetEvents(container.consentRepository, analytics))
                .also { it.watchProgress(dailyProgress) }
        widgetFontScale = resources.configuration.fontScale
        // O lembrete lê o que ficou guardado e agenda de novo (o celular pode ter reiniciado ou mudado de fuso).
        reminder =
            container
                .createReminder(
                    events = ConsentAwareReminderEvents(container.consentRepository, analytics),
                    dailyProgress = dailyProgress,
                ).also(::startReminder)
        opening =
            AppOpening(
                progress = dailyProgress,
                queues = {
                    // Tentativas que ficaram na fila (sem rede ou com o app fechado) saem com a rede, com a mesma chave.
                    container.attemptQueue.keepSending(container.connectivity.online)
                    // Conclusões também: a lição concluída sem rede é registrada uma vez só, com a chave da execução.
                    container.completionQueue.keepSendingAndRemember(container.connectivity.online)
                    // As respostas da S-44 que ficaram sem enviar (sem rede ou com falha) saem quando a rede volta.
                    container.aboutYou.keepSending(container.connectivity.online)
                },
                widget = { widget.refresh() },
            )
    }

    /**
     * Devolve se a S-02 tem de mostrar "Conta e dados excluídos." (P6) e esquece o aviso e a marca da exclusão: uma vez
     * só, na primeira tela depois da exclusão.
     */
    fun takeAccountDeletedNotice(): Boolean {
        if (!accountDeletedNotice) return false
        accountDeletedNotice = false
        AccountDeletionMarker.of(this).clear()
        return true
    }

    /**
     * Para todo o trabalho de fundo do processo antes da limpeza da conta excluída (S-27): filas de envio, meta diária,
     * lembrete, widget e o vínculo da análise com a escolha. Depois disso, nada do que ainda pedir o escopo do processo
     * roda, e o processo termina logo em seguida. Espera as tarefas pararem por até [STOP_TIMEOUT_MILLIS].
     */
    private suspend fun stopBackgroundWork() {
        withTimeoutOrNull(STOP_TIMEOUT_MILLIS) { appScope.coroutineContext.job.cancelAndJoin() }
    }

    /** A escala da fonte do celular no último desenho do widget (pequeno e médio têm um desenho para fonte grande). */
    private var widgetFontScale = 0f

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Fonte do celular mudada com o processo vivo: o widget troca de desenho. Tema e idioma o launcher já
        // resolve sozinho, pelos recursos; outras mudanças não redesenham.
        if (newConfig.fontScale != widgetFontScale) {
            widgetFontScale = newConfig.fontScale
            widget.refresh()
        }
    }

    /**
     * Liga o lembrete na subida do processo: lê o guardado e agenda de novo. Aberto só para a aplicação dos
     * testes do lembrete, que não liga o de verdade: cada teste põe o seu, com relógio falso e arquivo em
     * memória, e a leitura do arquivo de verdade (fora da thread principal) não fica correndo por baixo dele.
     */
    protected open fun startReminder(reminder: ReminderRepository) {
        reminder.start()
    }

    private companion object {
        const val LOG_TAG = "Moonglish"
        const val STOP_TIMEOUT_MILLIS = 2_000L
    }
}
