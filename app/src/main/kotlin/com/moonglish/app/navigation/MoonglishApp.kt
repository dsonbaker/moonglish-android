package com.moonglish.app.navigation

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarDefaults
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuite
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteColors
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldLayout
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowSizeClass
import com.moonglish.app.BuildConfig
import com.moonglish.app.R
import com.moonglish.app.data.reminder.ReminderSource
import com.moonglish.app.designsystem.component.MoonglishTabIndicatorHost
import com.moonglish.app.designsystem.component.MoonglishTabIndicatorState
import com.moonglish.app.designsystem.component.moonglishTabFocusRing
import com.moonglish.app.designsystem.component.moonglishTabIcon
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.about.AboutScreen
import com.moonglish.app.feature.about.AppConfigViewModel
import com.moonglish.app.feature.about.AppVersion
import com.moonglish.app.feature.about.LicenseScreen
import com.moonglish.app.feature.about.LicensesScreen
import com.moonglish.app.feature.about.LicensesViewModel
import com.moonglish.app.feature.account.AccountScreen
import com.moonglish.app.feature.account.AccountViewModel
import com.moonglish.app.feature.account.AppThemeViewModel
import com.moonglish.app.feature.account.DeleteAccountScreen
import com.moonglish.app.feature.account.DeleteAccountViewModel
import com.moonglish.app.feature.comingsoon.ComingSoonScreen
import com.moonglish.app.feature.comingsoon.comingSoonContentFor
import com.moonglish.app.feature.consent.ConsentSheet
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.lesson.LessonFeedViewModel
import com.moonglish.app.feature.progress.ProgressScreen
import com.moonglish.app.feature.progress.ProgressViewModel
import com.moonglish.app.feature.reminder.NotificationPermissionRequester
import com.moonglish.app.feature.reminder.NotificationsScreen
import com.moonglish.app.feature.reminder.ReminderCardSlot
import com.moonglish.app.feature.reminder.ReminderSheet
import com.moonglish.app.feature.reminder.ReminderViewModel
import com.moonglish.app.feature.reminder.formatReminderTime
import com.moonglish.app.feature.reminder.openNotificationSettings
import com.moonglish.app.feature.reminder.rememberNotificationPermissionRequester
import com.moonglish.app.feature.reminder.rememberNotificationRationale
import com.moonglish.app.feature.support.HelpScreen
import com.moonglish.app.feature.support.SupportOrigin
import com.moonglish.app.feature.support.SupportScreen
import com.moonglish.app.feature.support.SupportViewModel
import com.moonglish.app.feature.today.StreakDayUpOverlay
import com.moonglish.app.feature.today.StreakDayUpSlot
import com.moonglish.app.feature.today.StreakSheet
import com.moonglish.app.feature.today.TodayScreen
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.feature.widget.AddWidgetSheet
import com.moonglish.app.feature.widget.AddWidgetViewModel
import com.moonglish.app.feature.widget.WidgetOrigin
import com.moonglish.app.feature.widget.WidgetSuggestionSlot
import com.moonglish.app.links.EmailOpenResult
import com.moonglish.app.links.EmailOpener
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.links.LinkOpener
import com.moonglish.app.links.WebLink
import com.moonglish.app.links.WebLinks
import com.moonglish.app.links.rememberEmailOpener
import com.moonglish.app.links.rememberLinkOpener
import kotlinx.coroutines.launch

/** Tags estáveis da casca. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object MoonglishAppTestTags {
    const val SNACKBAR_HOST = "app_snackbar_host"
}

/**
 * Casca do app: barra com as 4 abas e o conteúdo da aba atual.
 *
 * Barra curta do M3 (`ShortNavigationBar`, 48 dp acima do inset de navegação, P35f) em telas
 * compactas e médias; NavigationRail em largura expandida; as duas só com ícones
 * (docs/design/licao/estados.md, seções 6 e 9, P35). A
 * barra fica escura sobre `media-background` em todas as abas e nos dois temas (P37a); o conteúdo
 * de Hoje é sempre escuro e o das outras abas segue o tema do app, com os ícones da barra de
 * status acompanhando o conteúdo.
 *
 * A lição da página encaixada de Hoje toca pelo [lessonViewModel] (S-09): trocar de aba sai da
 * lição, ir para segundo plano só pausa, e o trecho espera a resposta à S-40 (Q1).
 *
 * A S-40 aparece por cima de tudo na primeira abertura (seção 18). Links externos abrem pelo
 * [linkOpener] (Custom Tabs, S-29); sem app para o endereço, uma snackbar acima da barra de abas
 * diz o que fazer, e o app segue aberto.
 *
 * Lembrete diário (ticket 04): o card da S-11 e a oferta única da página da meta abrem a S-21
 * ([reminderViewModel]); a Conta leva à S-20. [notificationPermission] pede a POST_NOTIFICATIONS (S-30) e
 * [openNotificationSettings] abre os ajustes do celular (S-38).
 *
 * [todayOpens] sobe a cada pedido de Hoje de fora do app: o toque na notificação do lembrete ou no widget da
 * tela inicial com a meta (S-41). Hoje vem para a tela, na próxima lição.
 *
 * Progresso (ticket 06): a S-07 lê os números pelo [progressViewModel], do mesmo repositório de Hoje; o bloco
 * da sequência abre a mesma S-16 de Hoje.
 *
 * Telas da loja (ticket 02): a Conta leva a Sobre (S-25), que leva às Licenças (S-26). As páginas web (Termos,
 * Política, Pedido de remoção) vêm da configuração do app ([appConfigViewModel]): endereço `null` esconde o item
 * (P-D2); configuração nunca recebida mostra o item, e o toque avisa que não deu para abrir e busca de novo. A
 * Política usa [privacyPolicyUrl] (do build) só até a primeira configuração chegar.
 *
 * Ajuda e suporte (ticket 03): a Conta leva à Ajuda (S-23), com as Perguntas frequentes (S-29), o e-mail do suporte
 * ([emailOpener]; sem app de e-mail, o endereço é copiado e uma snackbar avisa) e a S-24 com o assunto Ajuda. O pedido
 * de dados da Privacidade abre a S-24 com Meus dados. A S-24 é do [supportViewModel]: o voltar fica travado durante o
 * envio, e o rascunho fica guardado ao sair (P7 A).
 *
 * Widget pelo app (spec adicionar-widget): a linha "Widget na tela inicial" da Conta e a sugestão única da S-11 abrem a
 * folha S-42 ([addWidgetViewModel]), no tema do app, por cima da aba. Na volta ao app, os widgets na tela são lidos
 * de novo.
 *
 * Tema do app (spec tema-do-app): o item "Tema" da Conta lê e grava a escolha pelo [appThemeViewModel]; a raiz
 * ([com.moonglish.app.AppThemeRoot]) troca o tema na hora.
 */
@Composable
fun MoonglishApp(
    privacyPolicyUrl: String,
    modifier: Modifier = Modifier,
    linkOpener: LinkOpener = rememberLinkOpener(),
    todayViewModel: TodayViewModel = viewModel(factory = TodayViewModel.Factory),
    consentViewModel: ConsentViewModel = viewModel(factory = ConsentViewModel.Factory),
    lessonViewModel: LessonFeedViewModel = viewModel(factory = LessonFeedViewModel.Factory),
    reminderViewModel: ReminderViewModel = viewModel(factory = ReminderViewModel.Factory),
    progressViewModel: ProgressViewModel = viewModel(factory = ProgressViewModel.Factory),
    accountViewModel: AccountViewModel = viewModel(factory = AccountViewModel.Factory),
    appConfigViewModel: AppConfigViewModel = viewModel(factory = AppConfigViewModel.Factory),
    deleteAccountViewModel: DeleteAccountViewModel = viewModel(factory = DeleteAccountViewModel.Factory),
    supportViewModel: SupportViewModel = viewModel(factory = SupportViewModel.Factory),
    addWidgetViewModel: AddWidgetViewModel = viewModel(factory = AddWidgetViewModel.Factory),
    appThemeViewModel: AppThemeViewModel = viewModel(factory = AppThemeViewModel.Factory),
    emailOpener: EmailOpener = rememberEmailOpener(),
    appVersion: AppVersion = AppVersion(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
    todayOpens: Int = 0,
    notificationRationale: () -> Boolean = rememberNotificationRationale(),
    notificationPermission: NotificationPermissionRequester =
        rememberNotificationPermissionRequester(onResult = { granted ->
            reminderViewModel.onPermissionResult(granted, notificationRationale())
        }),
    openNotificationSettings: () -> Unit = rememberNotificationSettingsOpener(),
) {
    val navigationState = rememberNavigationState()
    val navigator = remember(navigationState) { Navigator(navigationState) }
    // O voltar da barra e o do sistema. Na S-27, o voltar fica travado enquanto a exclusão está em andamento, e sair
    // dela esquece o erro (a próxima visita pede a confirmação de novo, estados.md seção 9). Na S-24, fica travado
    // enquanto a mensagem sai; sair guarda o rascunho, sem diálogo (P7 A).
    val goBack: () -> Unit = {
        val leave =
            when (navigationState.backStacks.getValue(navigationState.currentDestination).lastOrNull()) {
                DeleteAccountRoute -> deleteAccountViewModel.onLeave()
                is SupportRoute -> supportViewModel.onLeave()
                else -> true
            }
        if (leave) navigator.goBack()
    }
    // A S-24 abre com o assunto da origem: Ajuda pela S-23, Meus dados pela S-22 (spec H2 e H3).
    val openSupport: (SupportOrigin) -> Unit = { origin ->
        supportViewModel.open(origin)
        navigator.navigate(SupportRoute(origin))
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val noBrowserMessage = stringResource(R.string.account_privacy_no_browser)
    val webNoBrowserMessage = stringResource(R.string.web_no_browser)
    val webUnavailableMessage = stringResource(R.string.web_unavailable)
    val emailNoAppMessage = stringResource(R.string.help_email_no_app)
    val saveErrorMessage = stringResource(R.string.account_analytics_save_error)
    val appConfig by appConfigViewModel.config.collectAsStateWithLifecycle()
    val webLinks = remember(appConfig, privacyPolicyUrl) { WebLinks.from(appConfig, privacyPolicyUrl) }
    // Um aviso por vez: tocar de novo enquanto ele aparece não empilha outro.
    val showOnce: (String) -> Unit = { message ->
        if (snackbarHostState.currentSnackbarData == null) scope.launch { snackbarHostState.showSnackbar(message) }
    }
    // Navegador no app (S-29). Sem navegador, o aviso [noBrowser]; o app segue aberto e o fechar do Custom Tabs volta
    // para a tela de onde saiu.
    val openUrl: (String, String) -> Unit = { url, noBrowser ->
        if (linkOpener.open(url) == LinkOpenResult.NO_APP) showOnce(noBrowser)
    }
    // A ação de um item de página web: null esconde o item (P-D2).
    val webAction: (WebLink, String) -> (() -> Unit)? = { link, noBrowser ->
        when (link) {
            WebLink.Hidden -> null
            WebLink.NotLoaded -> {
                {
                    showOnce(webUnavailableMessage)
                    appConfigViewModel.refresh()
                }
            }
            is WebLink.Ready -> {
                { openUrl(link.url, noBrowser) }
            }
        }
    }
    // A S-40 sempre leva o link da Política: o do servidor ou, sem ele, o do build.
    val openPrivacyPolicy: () -> Unit = { openUrl(webLinks.privacyPolicyUrlOr(privacyPolicyUrl), noBrowserMessage) }
    val layoutType = navigationSuiteTypeFor(currentWindowAdaptiveInfo().windowSizeClass)

    val todayState by todayViewModel.uiState.collectAsStateWithLifecycle()
    val dailyGoal by todayViewModel.dailyGoal.collectAsStateWithLifecycle()
    val goalStop by todayViewModel.goalStop.collectAsStateWithLifecycle()
    val streak by todayViewModel.streak.collectAsStateWithLifecycle()
    val goalMetConfirm by todayViewModel.goalMetConfirm.collectAsStateWithLifecycle()
    val streakNotice by todayViewModel.notice.collectAsStateWithLifecycle()
    val progressSync by todayViewModel.syncState.collectAsStateWithLifecycle()
    val streakSheetShown by todayViewModel.streakSheetShown.collectAsStateWithLifecycle()
    val dayUp by todayViewModel.dayUp.collectAsStateWithLifecycle()
    // O +1 dia como estado do TodayViewModel (06e): a S-11 avisa que ele é devido e o pede pelo botão.
    val dayUpSlot =
        remember(dayUp, todayViewModel) {
            StreakDayUpSlot(
                current = dayUp,
                onEarned = todayViewModel::onDayUpEarned,
                onButton = todayViewModel::onDayUpButton,
                onClose = todayViewModel::onDayUpClosed,
            )
        }
    // S-16 (sheet sobre Hoje): aberta pela faixa do topo, pela página da meta, pelo aviso da abertura e pelo bloco
    // da sequência na S-07 e pelo cartão da maior sequência na S-08.
    var streakSheetOpen by rememberSaveable { mutableStateOf(false) }
    // Estável entre recomposições: a faixa do topo não recompõe só porque o lambda mudou.
    val openStreak: () -> Unit =
        remember(todayViewModel) {
            {
                streakSheetOpen = true
                todayViewModel.onOpenStreak()
            }
        }
    val consentState by consentViewModel.uiState.collectAsStateWithLifecycle()
    val lessonState by lessonViewModel.state.collectAsStateWithLifecycle()
    // A S-11 na tela, pelo estado da Lição (que sobrevive a girar e a mudar o tema), não pela composição: quando ela
    // sai (deslize, outra aba, fim do feed), o +1 dia devido aparece (06e).
    val s11Visit = lessonState.active?.takeIf { it.result != null }?.visitId
    LaunchedEffect(s11Visit) { todayViewModel.onS11Changed(s11Visit) }
    // Lida só dentro da legenda e da barra de tempo (leitura adiada), não aqui.
    val lessonPosition = lessonViewModel.position.collectAsStateWithLifecycle()
    val pagePlayers by lessonViewModel.pagePlayers.collectAsStateWithLifecycle()
    val explanationPosition = lessonViewModel.explanationPosition.collectAsStateWithLifecycle()
    val explanationSurface by lessonViewModel.explanationSurface.collectAsStateWithLifecycle()
    val firstFramePages by lessonViewModel.firstFramePages.collectAsStateWithLifecycle()
    val reminderState by reminderViewModel.uiState.collectAsStateWithLifecycle()
    val addWidgetState by addWidgetViewModel.uiState.collectAsStateWithLifecycle()
    // Guardado como o feed guarda o último pedido atendido: recriar a tela não vira um pedido novo.
    var todayReselectRequests by rememberSaveable { mutableIntStateOf(0) }
    var todayFocusRequests by remember { mutableIntStateOf(0) }
    var consentSheetWasVisible by remember { mutableStateOf(false) }

    // Q1: o trecho só toca sozinho depois da resposta à S-40 (e 300 ms depois de ela sair).
    LaunchedEffect(consentState.playbackAllowed) { lessonViewModel.setPlaybackAllowed(consentState.playbackAllowed) }
    // Ao fechar a S-40, o foco vai para a obra da página ou o título do estado de Hoje (18.8), antes
    // de o trecho começar.
    LaunchedEffect(consentState.sheetVisible) {
        if (consentState.sheetVisible) {
            consentSheetWasVisible = true
        } else if (consentSheetWasVisible) {
            consentSheetWasVisible = false
            todayFocusRequests++
        }
    }
    // Segundo plano pausa o trecho e, na volta, ele fica pausado; não é saída da lição (Q5).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { lessonViewModel.onAppBackground() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        lessonViewModel.onAppForeground()
        // A volta ao app pode ter passado da meia-noite ou trocado o fuso: "hoje" é recalculado.
        todayViewModel.onForeground()
    }
    // A volta dos ajustes do sistema (S-38) ou de outro app: a permissão de notificação é lida de novo.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        reminderViewModel.refresh(notificationRationale())
        // O aluno pode ter posto ou tirado um widget na tela inicial: a linha da Conta e a sugestão leem de novo.
        addWidgetViewModel.refresh()
    }

    // Lembrete diário (ticket 04). O pedido de POST_NOTIFICATIONS só sai depois do toque em "Ativar lembrete"
    // na S-21, nunca na abertura (OB-02).
    LaunchedEffect(reminderState.permissionRequest) {
        if (reminderState.permissionRequest) {
            reminderViewModel.onPermissionRequestLaunched()
            notificationPermission.request()
        }
    }
    val appContext = LocalContext.current
    val resources = LocalResources.current
    LaunchedEffect(reminderState.confirmation) {
        val time = reminderState.confirmation ?: return@LaunchedEffect
        val message = resources.getString(R.string.reminder_enabled_confirm, formatReminderTime(appContext, time))
        scope.launch { snackbarHostState.showSnackbar(message) }
        reminderViewModel.onConfirmationShown()
    }
    // Conta: a meta baixou para um valor já alcançado hoje (estados.md do Progresso diário, seção 10). O
    // Snackbar do M3 é anunciado como mensagem educada.
    LaunchedEffect(goalMetConfirm) {
        val newStreak = goalMetConfirm ?: return@LaunchedEffect
        val message = resources.getQuantityString(R.plurals.account_goal_met_confirm, newStreak, newStreak)
        scope.launch { snackbarHostState.showSnackbar(message) }
        todayViewModel.onGoalMetConfirmShown()
    }
    val scheduleErrorMessage = stringResource(R.string.notifications_schedule_error)
    LaunchedEffect(reminderState.scheduleError) {
        if (reminderState.scheduleError) {
            scope.launch { snackbarHostState.showSnackbar(scheduleErrorMessage) }
            reminderViewModel.onScheduleErrorShown()
        }
    }
    // O toque na notificação ou no widget abre Hoje na primeira lição não concluída do dia (estados.md do
    // Progresso diário, seção 5), como o toque na aba Hoje estando nela: de outra aba, Hoje volta e o feed
    // atende o pedido ao voltar.
    LaunchedEffect(todayOpens) {
        if (todayOpens > 0) {
            if (navigationState.currentDestination != TopLevelDestination.TODAY) navigator.selectTab(TopLevelDestination.TODAY)
            todayReselectRequests++
        }
    }
    val lessonReminder =
        reminderState.cardTime?.let { time ->
            remember(time, reminderViewModel) {
                ReminderCardSlot(
                    time = time,
                    onEnable = { reminderViewModel.openSheet(ReminderSource.LESSON_CARD, time) },
                    onLater = { reminderViewModel.onCardLater(ReminderSource.LESSON_CARD) },
                    onLeave = reminderViewModel::onCardLeft,
                )
            }
        }
    val goalReminder =
        reminderState.reofferTime?.let { time ->
            remember(time, reminderViewModel) {
                ReminderCardSlot(
                    time = time,
                    onEnable = { reminderViewModel.openSheet(ReminderSource.GOAL_PAGE, time) },
                    onLater = { reminderViewModel.onCardLater(ReminderSource.GOAL_PAGE) },
                    onShown = reminderViewModel::onReofferShown,
                )
            }
        }

    // A sugestão única do widget na S-11 (adicionar-widget, H3): Hoje decide pela visita da S-11 que apareceu.
    val widgetSuggestion =
        remember(addWidgetState.suggestionVisit, addWidgetViewModel) {
            WidgetSuggestionSlot(
                visitId = addWidgetState.suggestionVisit,
                onCompletionShown = addWidgetViewModel::onCompletionShown,
                onOpen = addWidgetViewModel::onSuggestionOpen,
                onLater = addWidgetViewModel::onSuggestionLater,
            )
        }

    LaunchedEffect(consentState.saveFailed) {
        if (consentState.saveFailed) {
            // No escopo da tela: consumir o erro muda a chave deste efeito, e a snackbar não pode
            // ser cancelada junto.
            scope.launch { snackbarHostState.showSnackbar(saveErrorMessage) }
            consentViewModel.onSaveErrorShown()
        }
    }

    val entryProvider =
        entryProvider {
            entry(TopLevelDestination.TODAY.route) {
                TodayScreen(
                    state = todayState,
                    onRetry = todayViewModel::retry,
                    reselectRequests = todayReselectRequests,
                    lessonState = lessonState,
                    lessonActions = lessonViewModel,
                    pagePlayers = pagePlayers,
                    firstFramePages = firstFramePages,
                    focusRequests = todayFocusRequests,
                    positionMs = { lessonPosition.value },
                    explanationPositionMs = { explanationPosition.value },
                    explanationSurface = explanationSurface,
                    dailyGoal = dailyGoal,
                    goalStop = goalStop,
                    onMoreLesson = todayViewModel::onMoreLesson,
                    onRedoLessons = todayViewModel::onRedoLessons,
                    streak = streak.current,
                    streakWeek = streak.week,
                    dayUp = dayUpSlot,
                    onOpenStreak = openStreak,
                    // A S-40 vem antes: o aviso aparece depois da resposta a ela (seção 6).
                    notice = streakNotice.takeIf { consentState.playbackAllowed && !consentState.sheetVisible },
                    onNoticeShown = todayViewModel::onNoticeShown,
                    onNoticeDismiss = todayViewModel::onNoticeDismissed,
                    lessonReminder = lessonReminder,
                    goalReminder = goalReminder,
                    widgetSuggestion = widgetSuggestion,
                )
            }
            entry(TopLevelDestination.FRIENDS.route) {
                ComingSoonScreen(
                    content = comingSoonContentFor(TopLevelDestination.FRIENDS),
                    onSeeTodayLessons = { navigator.selectTab(TopLevelDestination.TODAY) },
                )
            }
            entry(TopLevelDestination.PROGRESS.route) {
                val progressState by progressViewModel.uiState.collectAsStateWithLifecycle()
                val progressStreakShown by progressViewModel.streakShown.collectAsStateWithLifecycle()
                // Cada vez que a aba aparece, os números guardados ficam na tela e o progresso é buscado de novo.
                LaunchedEffect(progressViewModel) { progressViewModel.onShown() }
                ProgressScreen(
                    state = progressState,
                    onRetry = progressViewModel::retry,
                    onOpenStreak = openStreak,
                    onSeeTodayLessons = { navigator.selectTab(TopLevelDestination.TODAY) },
                    streakShown = progressStreakShown,
                    onStreakShown = progressViewModel::onStreakShown,
                )
            }
            entry(TopLevelDestination.ACCOUNT.route) {
                val accountState by accountViewModel.uiState.collectAsStateWithLifecycle()
                val appTheme by appThemeViewModel.theme.collectAsStateWithLifecycle()
                // Como na S-07: cada vez que a aba aparece, os números guardados ficam na tela e o progresso é buscado de novo.
                LaunchedEffect(accountViewModel) { accountViewModel.onShown() }
                AccountScreen(
                    face = accountState,
                    onAvatarSelect = accountViewModel::selectAvatar,
                    onOpenProgress = { navigator.selectTab(TopLevelDestination.PROGRESS) },
                    onOpenStreak = openStreak,
                    onRetryNumbers = accountViewModel::retry,
                    dailyGoal = dailyGoal.goal,
                    onDailyGoalChange = todayViewModel::setDailyGoal,
                    analyticsEnabled = consentState.analyticsEnabled,
                    onAnalyticsToggle = consentViewModel::onAnalyticsToggle,
                    onOpenPrivacyPolicy = webAction(webLinks.privacyPolicy, noBrowserMessage),
                    notifications = reminderState.notificationsValue,
                    onOpenNotifications = { navigator.navigate(NotificationsRoute) },
                    onOpenAbout = { navigator.navigate(AboutRoute) },
                    onOpenDeleteAccount = { navigator.navigate(DeleteAccountRoute) },
                    onOpenHelp = { navigator.navigate(HelpRoute) },
                    onOpenDataRequest = { openSupport(SupportOrigin.MY_DATA) },
                    widgetOnScreen = addWidgetState.hasWidget,
                    onOpenWidget = { addWidgetViewModel.openSheet(WidgetOrigin.ACCOUNT) },
                    theme = appTheme,
                    onThemeSelect = appThemeViewModel::select,
                )
            }
            entry(HelpRoute) {
                HelpScreen(
                    onBack = navigator::goBack,
                    onOpenFaq = webAction(webLinks.faq, webNoBrowserMessage),
                    onOpenSupport = { openSupport(SupportOrigin.HELP) },
                    supportEmail = appConfig?.supportEmail,
                    onOpenEmail = { address ->
                        if (emailOpener.open(address) == EmailOpenResult.COPIED) showOnce(emailNoAppMessage)
                    },
                )
            }
            entry<SupportRoute> { route ->
                SupportScreen(
                    state = supportViewModel.uiState,
                    origin = route.origin,
                    onBack = goBack,
                    onSubjectChange = supportViewModel::onSubjectChange,
                    onMessageChange = supportViewModel::onMessageChange,
                    onEmailChange = supportViewModel::onEmailChange,
                    onSend = supportViewModel::onSend,
                    onFocusRequestHandled = supportViewModel::onFocusRequestHandled,
                )
            }
            entry(DeleteAccountRoute) {
                val deleteState by deleteAccountViewModel.uiState.collectAsStateWithLifecycle()
                DeleteAccountScreen(
                    state = deleteState,
                    onBack = goBack,
                    onDeleteClick = deleteAccountViewModel::onDeleteClick,
                    onConfirm = deleteAccountViewModel::onConfirm,
                    onCancel = deleteAccountViewModel::onCancel,
                )
            }
            entry(AboutRoute) {
                AboutScreen(
                    version = appVersion,
                    onBack = navigator::goBack,
                    onOpenTerms = webAction(webLinks.terms, webNoBrowserMessage),
                    onOpenPrivacyPolicy = webAction(webLinks.privacyPolicy, noBrowserMessage),
                    onOpenContentRemoval = webAction(webLinks.contentRemoval, webNoBrowserMessage),
                    onOpenLicenses = { navigator.navigate(LicensesRoute) },
                )
            }
            entry(LicensesRoute) {
                val licensesViewModel: LicensesViewModel = viewModel(factory = LicensesViewModel.Factory)
                val libraries by licensesViewModel.libraries.collectAsStateWithLifecycle()
                LicensesScreen(
                    libraries = libraries,
                    onBack = navigator::goBack,
                    onOpenLibrary = { navigator.navigate(LicenseRoute(it.coordinates)) },
                )
            }
            entry<LicenseRoute> { route ->
                val licensesViewModel: LicensesViewModel = viewModel(factory = LicensesViewModel.Factory)
                val libraries by licensesViewModel.libraries.collectAsStateWithLifecycle()
                val library = libraries?.firstOrNull { it.coordinates == route.coordinates }
                if (library != null) {
                    LicenseScreen(
                        library = library,
                        onBack = navigator::goBack,
                        onOpenUrl = { openUrl(it, webNoBrowserMessage) },
                    )
                } else if (libraries != null) {
                    // Restaurada depois de uma atualização que tirou a biblioteca da lista: volta para a S-26.
                    LaunchedEffect(route) { navigator.goBack() }
                }
            }
            entry(NotificationsRoute) {
                NotificationsScreen(
                    state = reminderState,
                    onBack = navigator::goBack,
                    onToggle = reminderViewModel::onToggle,
                    onTimeChange = reminderViewModel::onTimeChange,
                    onOpenSettings = openNotificationSettings,
                )
            }
        }

    val onToday = navigationState.currentDestination == TopLevelDestination.TODAY
    // Trocar de aba sai da lição sem confirmação; voltar para Hoje recomeça a lição da página.
    LaunchedEffect(onToday) { lessonViewModel.onTodayVisibilityChanged(onToday) }
    // Hoje é sempre escuro; o conteúdo das outras abas segue o tema do app (F2, estados.md seção 7).
    val contentDark = onToday || MoonglishTheme.isAppDark
    SystemBarIcons(darkStatusBarIcons = !contentDark)

    // Onde fica o ícone de cada aba para o traço; a barra curta e o trilho têm cada um o seu (componentes.md, 2.3).
    val tabIndicator = remember(layoutType) { MoonglishTabIndicatorState() }

    MoonglishTheme(darkTheme = contentDark) {
        val navigationItems: @Composable () -> Unit = {
            TopLevelDestination.entries.forEach { destination ->
                val selected = destination == navigationState.currentDestination
                TabBarItem(
                    destination = destination,
                    selected = selected,
                    navigationSuiteType = layoutType,
                    indicator = tabIndicator,
                    onClick = {
                        if (selected && destination == TopLevelDestination.TODAY) {
                            todayReselectRequests++
                        } else {
                            navigator.selectTab(destination)
                        }
                    },
                )
            }
        }
        // As peças públicas do NavigationSuiteScaffold (Surface + NavigationSuiteScaffoldLayout), para
        // a barra compacta ter 48 dp (P35f); o trilho continua o NavigationSuite padrão.
        Surface(
            // Raiz da UI: as testTags viram resource-id para o Maestro (plano de teste, dependência M1).
            modifier = modifier.semantics { testTagsAsResourceId = true },
            color = NavigationSuiteScaffoldDefaults.containerColor,
            contentColor = NavigationSuiteScaffoldDefaults.contentColor,
        ) {
            NavigationSuiteScaffoldLayout(
                navigationSuite = {
                    ShellNavigation(
                        layoutType = layoutType,
                        selectedIndex = navigationState.currentDestination.ordinal,
                        indicator = tabIndicator,
                        content = navigationItems,
                    )
                },
                navigationSuiteType = layoutType,
            ) {
                Box(Modifier.fillMaxSize().consumeWindowInsets(navigationSuiteInsets(layoutType))) {
                    NavDisplay(
                        entries = navigationState.toDecoratedEntries(entryProvider),
                        onBack = goBack,
                        // Troca de aba por esmaecimento curto (motion.duration.short), sem deslizar.
                        transitionSpec = { tabFade() },
                        popTransitionSpec = { tabFade() },
                        predictivePopTransitionSpec = { tabFade() },
                    )
                    // Snackbar M3 acima da barra de abas, como as outras mensagens curtas (estados.md).
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .testTag(MoonglishAppTestTags.SNACKBAR_HOST),
                    )
                }
            }
        }
    }

    if (streakSheetOpen) {
        StreakSheet(
            summary = streak,
            goal = dailyGoal,
            status = progressSync,
            onRetry = todayViewModel::onStreakRetry,
            onDismiss = { streakSheetOpen = false },
            shown = streakSheetShown,
            onShown = todayViewModel::onStreakSheetShown,
        )
    }

    // O +1 dia depois de a S-11 sair sem o botão, por cima de qualquer aba (06e); o do botão fica na própria S-11.
    StreakDayUpOverlay(dayUp = dayUp, onClose = todayViewModel::onDayUpClosed)

    // S-21 Ativar lembrete, no tema do app, aberta pelo card da S-11, pela oferta única ou pela S-20.
    reminderState.sheet?.let { sheet ->
        ReminderSheet(
            sheet = sheet,
            onEnable = reminderViewModel::onSheetEnable,
            onDismiss = reminderViewModel::onSheetDismiss,
            onOpenSettings = openNotificationSettings,
        )
    }

    // S-42 Adicionar widget, no tema do app, aberta pela Conta ou pela sugestão da S-11.
    addWidgetState.sheet?.let { sheet ->
        AddWidgetSheet(
            sheet = sheet,
            hasWidget = addWidgetState.hasWidget,
            onAdd = addWidgetViewModel::onAdd,
            onDismiss = addWidgetViewModel::onSheetDismiss,
        )
    }

    // A S-40 segue o tema do app, mesmo com Hoje escuro por trás (seção 18.8).
    if (consentState.sheetVisible) {
        ConsentSheet(
            onAccept = consentViewModel::onAccept,
            onDecline = consentViewModel::onDecline,
            onDismiss = consentViewModel::onDismiss,
            onOpenPrivacyPolicy = openPrivacyPolicy,
        )
    }
}

/**
 * Barra de abas ou trilho, sempre na cor de Hoje (P37a, estados.md seção 9, "Cores por lugar"): em
 * todas as abas e nos dois temas, contêiner `media-background` com os papéis do tema escuro, enquanto
 * o conteúdo segue o tema do app. Sem linha entre a barra e o conteúdo (P37-q2). No trilho, a
 * faixa da barra de status acima dele fica na cor do conteúdo, para o relógio seguir o conteúdo e
 * não ficar escuro sobre o trilho escuro (P37-q1, a conferir em largura expandida).
 *
 * O traço sob a aba atual ([selectedIndex]) é desenhado uma vez, na barra ou no trilho, e desliza entre as
 * abas (componentes-cartao-e-abas/componentes.md, seção 2). Sem a onda do Material nas abas: o toque e o
 * foco são o círculo e o anel de [TabBarItem].
 */
@Composable
private fun ShellNavigation(
    layoutType: NavigationSuiteType,
    selectedIndex: Int,
    indicator: MoonglishTabIndicatorState,
    content: @Composable () -> Unit,
) {
    MoonglishTheme(darkTheme = true) {
        val mediaBackground = MoonglishTheme.extendedColors.mediaBackground
        val colors =
            NavigationSuiteDefaults.colors(
                shortNavigationBarContainerColor = mediaBackground,
                navigationRailContainerColor = mediaBackground,
            )
        CompositionLocalProvider(LocalRippleConfiguration provides null) {
            if (layoutType == NavigationSuiteType.NavigationRail) {
                MoonglishTabIndicatorHost(state = indicator, selectedIndex = selectedIndex) {
                    NavigationSuite(
                        navigationSuiteType = layoutType,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top)),
                        colors = colors,
                        content = content,
                    )
                }
            } else {
                CompactTabBar(colors = colors, selectedIndex = selectedIndex, indicator = indicator, content = content)
            }
        }
    }
}

/**
 * Aba da barra só com o ícone (estados.md, seção 9, P35). O nome da aba é o `contentDescription`
 * do ícone e aparece numa dica no toque longo, sem trocar de aba (P35b). Selecionada: ícone
 * preenchido em `brand` (estados.md 2.12; `primary` daria 3,84:1 sobre `media-background`); não
 * selecionada: ícone só com contorno em `on-surface-variant`; sem
 * pílula, com o indicador transparente (P35c). As cores vêm do tema da barra: os papéis do tema
 * escuro em todas as abas (P37a).
 *
 * componentes-cartao-e-abas/componentes.md, seção 2.2: com o dedo em cima, o círculo de 40 dp em `tab-pressed`
 * atrás do ícone; com foco (teclado ou interruptor), o anel de 3 dp em `on-media` por dentro da aba. O ícone se
 * registra no [indicator] para o traço da barra.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabBarItem(
    destination: TopLevelDestination,
    selected: Boolean,
    navigationSuiteType: NavigationSuiteType,
    indicator: MoonglishTabIndicatorState,
    onClick: () -> Unit,
) {
    val name = stringResource(destination.labelRes)
    val colorScheme = MaterialTheme.colorScheme
    val extended = MoonglishTheme.extendedColors
    val interactions = remember { MutableInteractionSource() }
    // Lido só no desenho do círculo ([moonglishTabIcon]): o toque redesenha o ícone sem recompor a aba.
    val pressed = interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    TooltipBox(
        positionProvider =
            TooltipDefaults.rememberTooltipPositionProvider(
                if (navigationSuiteType == NavigationSuiteType.NavigationRail) {
                    TooltipAnchorPosition.End
                } else {
                    TooltipAnchorPosition.Above
                },
            ),
        tooltip = { PlainTooltip { Text(text = name) } },
        state = rememberTooltipState(),
    ) {
        NavigationSuiteItem(
            selected = selected,
            onClick = onClick,
            icon = {
                Icon(
                    painter =
                        painterResource(
                            if (selected) destination.selectedIconRes else destination.unselectedIconRes,
                        ),
                    contentDescription = name,
                    modifier =
                        Modifier.moonglishTabIcon(
                            state = indicator,
                            index = destination.ordinal,
                            pressed = { pressed.value },
                            pressedColor = extended.tabPressed,
                        ),
                )
            },
            label = null,
            // Na barra, a aba ocupa a fatia inteira (um quarto da largura, altura toda) mesmo dentro
            // da caixa da dica; no trilho, fica no tamanho do item.
            modifier =
                if (navigationSuiteType == NavigationSuiteType.NavigationRail) {
                    Modifier.testTag(destination.testTag)
                } else {
                    Modifier.fillMaxSize().testTag(destination.testTag)
                }.moonglishTabFocusRing(focused = focused, color = extended.onMedia),
            navigationSuiteType = navigationSuiteType,
            colors =
                ShortNavigationBarItemDefaults.colors(
                    selectedIconColor = extended.brand,
                    selectedIndicatorColor = Color.Transparent,
                    unselectedIconColor = colorScheme.onSurfaceVariant,
                ),
            interactionSource = interactions,
        )
    }
}

/**
 * Altura da barra de abas compacta acima do inset de navegação do sistema (P35f): a do alvo mínimo
 * de toque, então o ícone de 24 dp fica com 12 dp acima e abaixo e cada aba tem 48 x 48 dp ou mais.
 */
private val TabBarHeight = MoonglishSize.touchMin

/**
 * Barra de abas compacta (estados.md, seção 9, P35f): o mesmo `ShortNavigationBar` do M3 com os
 * mesmos itens, mas com 48 dp em vez dos 64 dp padrão. A altura fixa vale só para a linha das abas;
 * o inset de navegação do sistema fica embaixo, pintado na cor da barra, fora dos 48 dp. O traço da aba
 * [selectedIndex] fica dentro dos 48 dp, de 40 a 43 dp a partir do topo.
 */
@Composable
private fun CompactTabBar(
    colors: NavigationSuiteColors,
    selectedIndex: Int,
    indicator: MoonglishTabIndicatorState,
    content: @Composable () -> Unit,
) {
    Surface(color = colors.shortNavigationBarContainerColor, contentColor = colors.shortNavigationBarContentColor) {
        Column {
            MoonglishTabIndicatorHost(state = indicator, selectedIndex = selectedIndex) {
                ShortNavigationBar(
                    modifier = Modifier.height(TabBarHeight),
                    containerColor = colors.shortNavigationBarContainerColor,
                    contentColor = colors.shortNavigationBarContentColor,
                    windowInsets = ShortNavigationBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal),
                    content = content,
                )
            }
            Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(ShortNavigationBarDefaults.windowInsets))
        }
    }
}

/**
 * Insets que a barra ou o trilho já ocupam e que o conteúdo não deve repetir, como no
 * `NavigationSuiteScaffold`: embaixo, o inset de navegação mais a barra de 48 dp; no trilho, o
 * inset do lado de início.
 */
@Composable
private fun navigationSuiteInsets(navigationSuiteType: NavigationSuiteType): WindowInsets =
    if (navigationSuiteType == NavigationSuiteType.NavigationRail) {
        NavigationRailDefaults.windowInsets.only(WindowInsetsSides.Start)
    } else {
        ShortNavigationBarDefaults.windowInsets
            .only(WindowInsetsSides.Bottom)
            .add(WindowInsets(bottom = TabBarHeight))
    }

/**
 * Ícones da barra de status escuros só sobre conteúdo claro (fora de Hoje, no tema claro); os da
 * faixa de navegação do sistema sempre claros, porque ela fica sobre a barra de abas escura em todas
 * as abas e nos dois temas (P37a).
 */
@Composable
private fun SystemBarIcons(darkStatusBarIcons: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = darkStatusBarIcons
            isAppearanceLightNavigationBars = false
        }
    }
}

private fun tabFade(): ContentTransform =
    fadeIn(tween(MoonglishMotion.SHORT_MILLIS)) togetherWith fadeOut(tween(MoonglishMotion.SHORT_MILLIS))

/**
 * Barra curta (`ShortNavigationBar`, com 48 dp em [CompactTabBar]) até a largura expandida
 * (840 dp); dali em diante, trilho lateral (estados.md, seção 9, P35d e P35f).
 */
fun navigationSuiteTypeFor(windowSizeClass: WindowSizeClass): NavigationSuiteType =
    if (windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)) {
        NavigationSuiteType.NavigationRail
    } else {
        NavigationSuiteType.ShortNavigationBarCompact
    }

/** Abre as notificações do app nos ajustes do celular (S-38). */
@Composable
private fun rememberNotificationSettingsOpener(): () -> Unit {
    val context = LocalContext.current
    return remember(context) { { openNotificationSettings(context) } }
}
