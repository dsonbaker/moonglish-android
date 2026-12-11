package com.moonglish.app

import android.app.Application
import android.util.Log
import com.moonglish.app.analytics.AnalyticsSettings
import com.moonglish.app.analytics.ConsentAwareReminderEvents
import com.moonglish.app.analytics.ConsentGatedAnalyticsController
import com.moonglish.app.analytics.PostHogSdk
import com.moonglish.app.analytics.bindAnalyticsToConsent
import com.moonglish.app.data.progress.DailyProgressRepository
import com.moonglish.app.data.reminder.ReminderRepository
import com.moonglish.app.di.ApiSettings
import com.moonglish.app.di.AppContainer
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class MoonglishApplication : Application() {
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
     * Meta diária e dia do aluno (Progresso diário), um por processo, ligado na abertura
     * ([DailyProgressRepository.start]).
     */
    lateinit var dailyProgress: DailyProgressRepository
        private set

    /**
     * Lembrete diário (ticket 04), um por processo: agenda de novo na abertura e recebe os alarmes. O setter é do
     * módulo só para os testes trocarem por um com relógio falso.
     */
    lateinit var reminder: ReminderRepository
        internal set

    override fun onCreate() {
        super.onCreate()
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
        // O PostHog não é iniciado aqui: só quando a escolha guardada for "granted" (na abertura,
        // no "Aceitar" da S-40 ou no interruptor da Conta). Antes disso, nenhum contato com ele.
        analytics =
            ConsentGatedAnalyticsController(
                PostHogSdk(
                    context = this,
                    settings =
                        AnalyticsSettings(
                            apiKey = BuildConfig.POSTHOG_API_KEY,
                            host = BuildConfig.POSTHOG_HOST,
                        ),
                ),
            )
        appScope.bindAnalyticsToConsent(container.consentRepository, analytics)
        // A meta diária lê o que ficou guardado e conversa com o servidor na abertura e a cada volta da rede,
        // antes de a fila de conclusões começar a enviar (ela avisa a meta de cada conclusão confirmada).
        dailyProgress = container.createDailyProgress(analytics).also { it.start() }
        // O lembrete lê o que ficou guardado e agenda de novo (o celular pode ter reiniciado ou mudado de fuso).
        reminder =
            container
                .createReminder(
                    events = ConsentAwareReminderEvents(container.consentRepository, analytics),
                    dailyProgress = dailyProgress,
                ).also { it.start() }
        // Tentativas que ficaram na fila (sem rede ou com o app fechado) saem com a rede, com a mesma chave.
        container.attemptQueue.keepSending(container.connectivity.online)
        // Conclusões também: a lição concluída sem rede é registrada uma vez só, com a chave da execução.
        container.completionQueue.keepSendingAndRemember(container.connectivity.online)
    }

    private companion object {
        const val LOG_TAG = "Moonglish"
    }
}
