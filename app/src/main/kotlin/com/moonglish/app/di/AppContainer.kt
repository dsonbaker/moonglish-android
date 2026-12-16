package com.moonglish.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.moonglish.app.analytics.AnalyticsDistinctIdSource
import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.analytics.AnalyticsForget
import com.moonglish.app.analytics.ReminderEventSink
import com.moonglish.app.analytics.WidgetEventSink
import com.moonglish.app.data.account.AccountDeletion
import com.moonglish.app.data.account.AccountDeletionMarker
import com.moonglish.app.data.account.AndroidDeviceData
import com.moonglish.app.data.account.AvatarStore
import com.moonglish.app.data.account.DataStoreAvatarStore
import com.moonglish.app.data.account.LocalDataWipe
import com.moonglish.app.data.account.NetworkAccountDeletion
import com.moonglish.app.data.attempts.AttemptQueue
import com.moonglish.app.data.attempts.CorrectExercises
import com.moonglish.app.data.attempts.DataStoreAttemptQueueStore
import com.moonglish.app.data.attempts.NetworkAttemptSender
import com.moonglish.app.data.completions.DataStoreCompletionQueueStore
import com.moonglish.app.data.completions.LessonCompletionQueue
import com.moonglish.app.data.completions.NetworkCompletionSender
import com.moonglish.app.data.config.AppConfigRepository
import com.moonglish.app.data.config.AppConfigSource
import com.moonglish.app.data.config.DataStoreAppConfigStore
import com.moonglish.app.data.config.NetworkAppConfigRemote
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.consent.ConsentRepository
import com.moonglish.app.data.consent.DataStoreConsentRepository
import com.moonglish.app.data.learner.DataStoreLearnerSessionStore
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.lessons.LessonsRepository
import com.moonglish.app.data.lessons.NetworkLessonsRepository
import com.moonglish.app.data.licenses.AssetOssLicensesSource
import com.moonglish.app.data.licenses.OssLicensesSource
import com.moonglish.app.data.network.AndroidConnectivityMonitor
import com.moonglish.app.data.network.ConnectivityMonitor
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.onboarding.AboutYouRepository
import com.moonglish.app.data.onboarding.DataStoreAboutYouStore
import com.moonglish.app.data.onboarding.DataStoreOnboardingStore
import com.moonglish.app.data.onboarding.DataStoreWelcomeSampleStore
import com.moonglish.app.data.onboarding.NetworkAboutYouRemote
import com.moonglish.app.data.onboarding.NetworkOnboardingRemote
import com.moonglish.app.data.onboarding.NetworkWelcomeSampleRemote
import com.moonglish.app.data.onboarding.OnboardingRepository
import com.moonglish.app.data.onboarding.WelcomeSampleRepository
import com.moonglish.app.data.placement.PlacementRepository
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.data.progress.DailyProgressRepository
import com.moonglish.app.data.progress.DataStoreAnsweredExercisesStore
import com.moonglish.app.data.progress.DataStoreDailyProgressStore
import com.moonglish.app.data.progress.DataStoreInARowStore
import com.moonglish.app.data.progress.DataStoreSwipeHintStore
import com.moonglish.app.data.progress.NetworkProgressRemote
import com.moonglish.app.data.progress.ShownNumbers
import com.moonglish.app.data.progress.StoredShownNumbers
import com.moonglish.app.data.reminder.AlarmReminderScheduler
import com.moonglish.app.data.reminder.DataStoreReminderStore
import com.moonglish.app.data.reminder.NotificationAccess
import com.moonglish.app.data.reminder.ReminderDayProgress
import com.moonglish.app.data.reminder.ReminderRepository
import com.moonglish.app.data.reminder.ResourceReminderTexts
import com.moonglish.app.data.reminder.SystemReminderNotifier
import com.moonglish.app.data.reports.ContentReportSender
import com.moonglish.app.data.reports.NetworkContentReportSender
import com.moonglish.app.data.security.KeystoreSecretCipher
import com.moonglish.app.data.support.NetworkSupportMessageSender
import com.moonglish.app.data.support.SupportDrafts
import com.moonglish.app.data.support.SupportMessageSender
import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.data.theme.AppThemeStore
import com.moonglish.app.data.theme.DataStoreAppThemeStore
import com.moonglish.app.data.theme.SystemAppNightMode
import com.moonglish.app.data.theme.appliedTo
import com.moonglish.app.feature.lesson.DailyInARowCounter
import com.moonglish.app.feature.lesson.DeviceFirstAnswers
import com.moonglish.app.feature.lesson.DeviceSwipeHintCounter
import com.moonglish.app.feature.lesson.FirstAnswers
import com.moonglish.app.feature.lesson.InARowCounter
import com.moonglish.app.feature.lesson.SwipeHintCounter
import com.moonglish.app.widget.AndroidHomeWidgets
import com.moonglish.app.widget.DataStoreWidgetIdsStore
import com.moonglish.app.widget.DataStoreWidgetSuggestionStore
import com.moonglish.app.widget.DeviceWidgetInputs
import com.moonglish.app.widget.HomeWidgets
import com.moonglish.app.widget.WidgetPinResults
import com.moonglish.app.widget.WidgetPresence
import com.moonglish.app.widget.WidgetSuggestionStore
import com.moonglish.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull

/** Configuração da API vinda do build (BuildConfig), nunca fixa no código. */
data class ApiSettings(
    val baseUrl: String,
    val mockPrefer: String = "",
)

private val Context.learnerSessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreLearnerSessionStore.FILE_NAME,
)

private val Context.consentDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreConsentRepository.FILE_NAME,
)

private val Context.attemptQueueDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreAttemptQueueStore.FILE_NAME,
)

private val Context.completionQueueDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreCompletionQueueStore.FILE_NAME,
)

private val Context.dailyProgressDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreDailyProgressStore.FILE_NAME,
)

private val Context.reminderDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreReminderStore.FILE_NAME,
)

private val Context.inARowDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreInARowStore.FILE_NAME,
)

private val Context.answeredExercisesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreAnsweredExercisesStore.FILE_NAME,
)

private val Context.swipeHintDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreSwipeHintStore.FILE_NAME,
    produceMigrations = { DataStoreSwipeHintStore.migrations },
)

private val Context.shownNumbersDataStore: DataStore<Preferences> by preferencesDataStore(
    name = StoredShownNumbers.FILE_NAME,
)

private val Context.onboardingDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreOnboardingStore.FILE_NAME,
)

private val Context.appConfigDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreAppConfigStore.FILE_NAME,
)

private val Context.widgetDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreWidgetIdsStore.FILE_NAME,
)

// Interno só para o teste conferir que a exclusão da conta recebe este arquivo (WidgetSuggestionTest).
internal val Context.widgetSuggestionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreWidgetSuggestionStore.FILE_NAME,
)

private val Context.avatarDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreAvatarStore.FILE_NAME,
    corruptionHandler = DataStoreAvatarStore.CORRUPTION_HANDLER,
)

// Interno só para o teste conferir que a exclusão da conta recebe este arquivo (BackupRulesTest).
internal val Context.appThemeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DataStoreAppThemeStore.FILE_NAME,
    corruptionHandler = DataStoreAppThemeStore.CORRUPTION_HANDLER,
)

/**
 * Dependências do app, uma instância por processo (injeção manual: o projeto não usa Hilt).
 * Tudo é criado sob demanda, para os testes que não usam rede nem Keystore não tocarem nelas.
 * [appScope] é o escopo do processo, para o que não pode parar com a tela (as filas de Tentativas e de
 * conclusões).
 */
class AppContainer(
    context: Context,
    apiSettings: ApiSettings,
    private val appScope: CoroutineScope,
) {
    private val appContext = context.applicationContext

    val connectivity: ConnectivityMonitor by lazy { AndroidConnectivityMonitor(appContext) }

    val consentRepository: ConsentRepository by lazy { DataStoreConsentRepository(appContext.consentDataStore) }

    val consentPromptGate: ConsentPromptGate by lazy { ConsentPromptGate(consentRepository) }

    private val api by lazy {
        NetworkModule.api(
            baseUrl = apiSettings.baseUrl,
            client = NetworkModule.okHttpClient(mockPrefer = apiSettings.mockPrefer),
        )
    }

    private val learnerRepository by lazy {
        LearnerRepository(
            api = api,
            store =
                DataStoreLearnerSessionStore(
                    dataStore = appContext.learnerSessionDataStore,
                    cipher = KeystoreSecretCipher(),
                    ioDispatcher = Dispatchers.IO,
                ),
        )
    }

    val lessonsRepository: LessonsRepository by lazy {
        NetworkLessonsRepository(api = api, learner = learnerRepository, json = NetworkModule.json)
    }

    /** Os exercícios acertados neste aparelho, para o XP da lição refeita (Progresso diário, L10 e L26). */
    val correctExercises: CorrectExercises by lazy { CorrectExercises() }

    /** Tentativas guardadas no aparelho até o servidor confirmar (D4, Q6). */
    val attemptQueue: AttemptQueue by lazy {
        AttemptQueue(
            store = DataStoreAttemptQueueStore(appContext.attemptQueueDataStore, NetworkModule.json),
            sender = NetworkAttemptSender(api = api, learner = learnerRepository, json = NetworkModule.json),
            scope = appScope,
            correct = correctExercises,
        )
    }

    /** Conclusões de lição guardadas no aparelho até o servidor confirmar (H8, D4). */
    val completionQueue: LessonCompletionQueue by lazy {
        LessonCompletionQueue(
            store = DataStoreCompletionQueueStore(appContext.completionQueueDataStore, NetworkModule.json),
            sender = NetworkCompletionSender(api = api, learner = learnerRepository, json = NetworkModule.json),
            scope = appScope,
            isOnline = connectivity::isOnline,
        )
    }

    /**
     * As seguidas do dia na Lição (identidade nova, 05f): acertos de primeira em sequência ao longo das lições
     * do dia, guardados só no aparelho.
     */
    val dailyInARow: InARowCounter by lazy { DailyInARowCounter(DataStoreInARowStore(appContext.inARowDataStore), appScope) }

    /**
     * Os exercícios já respondidos no aparelho (identidade nova, 08b): só a primeira resposta a cada um conta para
     * as seguidas. Só no aparelho.
     */
    val firstAnswers: FirstAnswers by lazy {
        DeviceFirstAnswers(DataStoreAnsweredExercisesStore(appContext.answeredExercisesDataStore), appScope)
    }

    /** As lições concluídas no app, para a dica de deslizar na S-11 das duas primeiras (08b). Só no aparelho. */
    val swipeHints: SwipeHintCounter by lazy { DeviceSwipeHintCounter(DataStoreSwipeHintStore(appContext.swipeHintDataStore), appScope) }

    /**
     * O último número de sequência que a S-16 e a S-07 mostraram (06b): elas só animam quando ele subiu.
     * Só no aparelho. O [com.moonglish.app.feature.today.TodayViewModel] e o
     * [com.moonglish.app.feature.progress.ProgressViewModel] leem por Flow e as telas esperam a leitura (06e).
     */
    val shownNumbers: ShownNumbers by lazy { StoredShownNumbers(appContext.shownNumbersDataStore, appScope) }

    /** A meta diária guardada no aparelho; o lembrete lê dela se a meta de hoje já foi cumprida. */
    private val dailyProgressStore by lazy { DataStoreDailyProgressStore(appContext.dailyProgressDataStore, NetworkModule.json) }

    /**
     * Meta diária e dia do aluno (Progresso diário): calcula no aparelho, guarda no DataStore e conversa
     * com `/v1/progress`. Recebe a resposta de cada conclusão da [completionQueue]. [events] é o envio de
     * eventos que só sai com consentimento. Criado uma vez, pelo [com.moonglish.app.MoonglishApplication].
     */
    fun createDailyProgress(events: AnalyticsEvents): DailyProgressRepository =
        DailyProgressRepository(
            store = dailyProgressStore,
            remote = NetworkProgressRemote(api = api, learner = learnerRepository, json = NetworkModule.json),
            events = events,
            scope = appScope,
            isOnline = connectivity::isOnline,
            queuedCompletionKeys = { completionQueue.pending().mapTo(HashSet()) { it.idempotencyKey } },
            online = connectivity.online,
        ).also { completionQueue.listener = it }

    /** A notificação do lembrete e o que o celular deixa sair (permissão, app e canal). */
    private val reminderNotifier by lazy { SystemReminderNotifier(appContext) }

    /** Se o celular deixa o lembrete sair e se falta o pedido do Android 13+ (S-20, S-21). */
    val notificationAccess: NotificationAccess get() = reminderNotifier

    /**
     * Lembrete diário (ticket 04): agendado no celular pelo `AlarmManager`, sem rede; não sai no dia em que
     * a meta já foi cumprida, pelo que [dailyProgress] tem na memória ou guardou no aparelho. O aviso na
     * bandeja sai quando a meta de hoje em [dailyProgress] passa a cumprida, venha de uma lição concluída, da
     * sincronização ou da meta mudada (lembrete novo, H3). O texto usa as lições feitas e a meta de hoje do
     * mesmo [dailyProgress], sem rede (H2). [events] só envia com consentimento. Criado uma vez, pelo
     * [com.moonglish.app.MoonglishApplication].
     */
    fun createReminder(
        events: ReminderEventSink,
        dailyProgress: DailyProgressRepository,
    ): ReminderRepository =
        ReminderRepository(
            store = DataStoreReminderStore(appContext.reminderDataStore),
            scheduler = AlarmReminderScheduler(appContext),
            notifier = reminderNotifier,
            access = reminderNotifier,
            events = events,
            goalMet = { date ->
                DailyGoalRules.dayProgress(dailyProgress.current, date).dayMet ||
                    DailyGoalRules.dayProgress(dailyProgressStore.read(), date).dayMet
            },
            texts = ResourceReminderTexts(appContext),
            scope = appScope,
            dayProgress = { date ->
                // O que tem mais lições do dia: a memória, ou o guardado quando a memória ainda não leu.
                val inMemory = DailyGoalRules.dayProgress(dailyProgress.current, date)
                val stored = DailyGoalRules.dayProgress(dailyProgressStore.read(), date)
                val known = if (stored.completed > inMemory.completed) stored else inMemory
                ReminderDayProgress(done = known.completed, goal = known.goal)
            },
            goalMetToday = dailyProgress.todayGoalMet.filterNotNull(),
        )

    /**
     * Primeira abertura (Teste de nível): a rota da abertura (L7), o "Sou iniciante" e a meta da S-04, que vai
     * para a meta diária ([dailyProgress]). Criado uma vez, pelo [com.moonglish.app.MoonglishApplication].
     */
    fun createOnboarding(dailyProgress: DailyProgressRepository): OnboardingRepository =
        OnboardingRepository(
            remote = NetworkOnboardingRemote(api = api, learner = learnerRepository, json = NetworkModule.json),
            store = DataStoreOnboardingStore(appContext.onboardingDataStore),
            isOnline = connectivity::isOnline,
            onProgressSaved = dailyProgress::onServerProgress,
        )

    /**
     * As respostas da S-44 (onboarding H5): no arquivo da primeira abertura, que sai na exclusão da conta, e enviadas
     * por `PATCH /v1/progress/settings` no escopo do processo, sem travar o teste de nível; o que ficou pendente sai
     * quando a rede volta ([AboutYouRepository.keepSending], ligado na abertura do app).
     */
    val aboutYou: AboutYouRepository by lazy {
        AboutYouRepository(
            remote = NetworkAboutYouRemote(api = api, learner = learnerRepository, json = NetworkModule.json),
            store = DataStoreAboutYouStore(appContext.onboardingDataStore),
            isOnline = connectivity::isOnline,
            scope = appScope,
        )
    }

    /**
     * A amostra do cartão das Boas-vindas (`GET /v1/welcome-sample`, onboarding H1): o texto da última fica no arquivo
     * da primeira abertura, para o cartão aparecer sem rede.
     */
    val welcomeSample: WelcomeSampleRepository by lazy {
        WelcomeSampleRepository(
            remote = NetworkWelcomeSampleRemote(api = api, learner = learnerRepository, json = NetworkModule.json),
            store = DataStoreWelcomeSampleStore(appContext.onboardingDataStore, NetworkModule.json),
            isOnline = connectivity::isOnline,
        )
    }

    /**
     * Widget da tela inicial (S-41): redesenha com o que está no aparelho, sem rede. A primeira abertura concluída
     * vem do arquivo da abertura; a meta diária, da memória de [dailyProgress] quando ele já leu o arquivo nesta
     * abertura, e do arquivo nos outros casos (processo acordado pelo sistema, sem a tela). A sequência sai da
     * mesma meta guardada. Os eventos do widget saem por [events], só com o consentimento; os ids dos widgets já
     * vistos ficam no arquivo `widget`. Criado uma vez, pelo [com.moonglish.app.MoonglishApplication].
     */
    fun createWidget(
        dailyProgress: DailyProgressRepository,
        events: WidgetEventSink,
    ): WidgetUpdater {
        val onboardingStore = DataStoreOnboardingStore(appContext.onboardingDataStore)
        return WidgetUpdater(
            context = appContext,
            inputs =
                DeviceWidgetInputs(
                    placementDone = { onboardingStore.read()?.completed == true },
                    progressInMemory = { dailyProgress.loadedSnapshot },
                    progressOnDisk = { dailyProgressStore.readOrNull() },
                ),
            scope = appScope,
            // O appScope roda na thread principal: o redesenho conversa com o sistema fora dela.
            ioDispatcher = Dispatchers.IO,
            presence = WidgetPresence(DataStoreWidgetIdsStore(appContext.widgetDataStore), events),
        )
    }

    /** O pedido do sistema para pôr o widget e os widgets na tela (folha S-42, spec adicionar-widget). */
    val homeWidgets: HomeWidgets by lazy { AndroidHomeWidgets(appContext) }

    /** Os avisos de widget que entrou pela S-42, do [com.moonglish.app.widget.WidgetPinnedReceiver] para a folha. */
    val widgetPins: WidgetPinResults by lazy { WidgetPinResults() }

    /**
     * A marca da sugestão do widget já mostrada na S-11 (spec adicionar-widget, H3): só no aparelho, num arquivo próprio;
     * sai na exclusão da conta com os [localDataStores].
     */
    val widgetSuggestionStore: WidgetSuggestionStore by lazy { DataStoreWidgetSuggestionStore(appContext.widgetSuggestionDataStore) }

    /**
     * Teste de nível da S-03: começar, responder e renovar a reprodução do trecho de um item. Nada fica guardado
     * no aparelho: o teste vive só na memória da primeira abertura.
     */
    val placementRepository: PlacementRepository by lazy {
        PlacementRepository(api = api, learner = learnerRepository, json = NetworkModule.json, isOnline = connectivity::isOnline)
    }

    /**
     * Configuração do app (`GET /v1/app-config`, telas da loja): a última recebida fica no arquivo `app_config` e vale
     * sem rede. As telas leem por [AppConfigSource.config]; a busca sai na abertura e na volta do segundo plano.
     */
    val appConfig: AppConfigSource by lazy {
        AppConfigRepository(
            remote = NetworkAppConfigRemote(api = api, json = NetworkModule.json),
            store = DataStoreAppConfigStore(appContext.appConfigDataStore, NetworkModule.json),
            scope = appScope,
        )
    }

    /**
     * O avatar de fase da lua da Conta (componentes-cartao-e-abas, P2 e P6): só no aparelho, num arquivo próprio.
     * Não vai para o servidor nem para a análise de uso; sai na exclusão da conta com os [localDataStores].
     */
    val avatarStore: AvatarStore by lazy { DataStoreAvatarStore(appContext.avatarDataStore) }

    /**
     * O tema do app escolhido na Conta (spec tema-do-app): só no aparelho, num arquivo próprio, fora do backup. Não vai
     * para o servidor nem para a análise de uso; sai na exclusão da conta com os [localDataStores].
     */
    val appThemeStore: AppThemeStore by lazy { DataStoreAppThemeStore(appContext.appThemeDataStore) }

    /**
     * O tema do app para a raiz da [com.moonglish.app.MainActivity], `null` até o arquivo ser lido (a splash fica na
     * frente até lá). Começa no primeiro uso, na abertura do app, e não na subida do processo pelo alarme do lembrete. A
     * cada valor (o lido na abertura e cada troca), o sistema fica sabendo ([SystemAppNightMode]), para a próxima
     * abertura já sair no tema escolhido.
     */
    val appTheme: StateFlow<AppTheme?> by lazy { appThemeStore.appliedTo(SystemAppNightMode(appContext), appScope) }

    /** A lista de licenças de código aberto gerada no build (S-26), lida dos assets fora da thread principal. */
    val ossLicenses: OssLicensesSource by lazy { AssetOssLicensesSource(appContext.assets, Dispatchers.IO) }

    /**
     * Todos os arquivos DataStore do app, para a exclusão da conta (S-27) esvaziar cada um. Um DataStore novo entra
     * aqui; os arquivos de um que fique de fora são apagados mesmo assim pela limpeza de `files/`.
     */
    internal val localDataStores: List<DataStore<Preferences>>
        get() =
            with(appContext) {
                listOf(
                    learnerSessionDataStore,
                    consentDataStore,
                    attemptQueueDataStore,
                    completionQueueDataStore,
                    dailyProgressDataStore,
                    reminderDataStore,
                    inARowDataStore,
                    answeredExercisesDataStore,
                    swipeHintDataStore,
                    shownNumbersDataStore,
                    onboardingDataStore,
                    appConfigDataStore,
                    widgetDataStore,
                    avatarDataStore,
                    widgetSuggestionDataStore,
                    appThemeDataStore,
                )
            }

    /**
     * O pedido de exclusão da conta (S-27): `DELETE /v1/learners/me` com o id do PostHog lido por [distinctId], sem
     * iniciar o SDK (E4). Criado uma vez, pelo [com.moonglish.app.MoonglishApplication].
     */
    fun createAccountDeletion(distinctId: AnalyticsDistinctIdSource): AccountDeletion =
        NetworkAccountDeletion(
            api = api,
            learner = learnerRepository,
            json = NetworkModule.json,
            distinctId = distinctId,
            isOnline = connectivity::isOnline,
            ioDispatcher = Dispatchers.IO,
        )

    /**
     * A limpeza do celular depois da exclusão (S-27): para o trabalho de fundo ([stopBackgroundWork]), apaga o rascunho
     * da S-24 da memória ([supportDrafts]), esquece o aparelho na análise de uso ([analytics]), esvazia os
     * [localDataStores], apaga alarmes, avisos, arquivos e a chave do Keystore, e redesenha o widget como instalação nova
     * ([redrawWidget]).
     */
    fun createLocalDataWipe(
        stopBackgroundWork: suspend () -> Unit,
        analytics: AnalyticsForget,
        redrawWidget: suspend () -> Unit,
    ): LocalDataWipe =
        LocalDataWipe(
            marker = AccountDeletionMarker.of(appContext),
            stopBackgroundWork = stopBackgroundWork,
            forgetSupportDraft = supportDrafts::clear,
            analytics = analytics,
            dataStores = localDataStores,
            device = AndroidDeviceData(appContext),
            redrawWidget = redrawWidget,
            ioDispatcher = Dispatchers.IO,
        )

    /**
     * Envio da mensagem da S-24 (`POST /v1/support-messages`), sem fila: a tela guarda o texto, diz o que aconteceu e o
     * aluno tenta de novo.
     */
    val supportMessageSender: SupportMessageSender by lazy {
        NetworkSupportMessageSender(api = api, learner = learnerRepository, json = NetworkModule.json, isOnline = connectivity::isOnline)
    }

    /**
     * O rascunho da S-24 (P7 A, F1), só na memória deste processo e no estado salvo da Activity (a
     * [com.moonglish.app.MainActivity] liga um ao outro): volta com o app aberto e depois de o sistema encerrar o
     * processo; some quando o aluno fecha o app, depois do 201 e na exclusão da conta. Nenhum arquivo.
     */
    val supportDrafts: SupportDrafts by lazy { SupportDrafts() }

    /** Envio do Reporte da S-12, sem fila: a S-12 mostra o erro e o aluno tenta de novo (seção 13). */
    val contentReportSender: ContentReportSender by lazy {
        NetworkContentReportSender(api = api, learner = learnerRepository, json = NetworkModule.json)
    }
}
