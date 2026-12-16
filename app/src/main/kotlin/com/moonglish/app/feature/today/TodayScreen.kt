package com.moonglish.app.feature.today

import android.content.res.Configuration
import android.view.accessibility.AccessibilityManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.GoalStopPage
import com.moonglish.app.data.progress.StreakNotice
import com.moonglish.app.data.progress.StreakWeekDay
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ContentReportState
import com.moonglish.app.feature.lesson.ExplanationMediaState
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonTiming
import com.moonglish.app.feature.reminder.ReminderCardSlot
import com.moonglish.app.feature.widget.WidgetSuggestionSlot
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Tags estáveis de Hoje. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object TodayTestTags {
    const val FEED = "today_feed"
    const val PAGE_ANNOUNCEMENT = "today_page_announcement"
    const val LOADING = "today_loading"
    const val EMPTY = "today_empty"
    const val ERROR = "today_error"
    const val OFFLINE = "today_offline"
    const val STATE_ACTION = "today_state_action"
    const val LESSON_INFO = "today_lesson_info"
    const val END_ITEM = "today_end_item"
    const val END_ACTION = "today_end_action"

    /** A página "Você fez todas as lições novas" de novo, depois da última lição refeita (L32). */
    const val REDO_END_ITEM = "today_redo_end_item"

    fun lessonPage(index: Int): String = "today_lesson_page_$index"
}

/** Mesmo pré-carregamento do design: as 2 lições seguintes ficam prontas (seção 6, H2). */
private const val BEYOND_VIEWPORT_PAGES = 2
private const val END_ITEM_KEY = "today_end_item"
private const val REDO_END_ITEM_KEY = "today_end_item_after_redo"
private const val GOAL_STOP_KEY = "today_goal_stop"

/** As lições refeitas repetem lições do feed: a chave delas leva este prefixo. */
private const val REDO_KEY_PREFIX = "today_redo_"

/**
 * S-05 Hoje (estados.md, seção 8): feed vertical em tela cheia, sempre escuro (F2), com a barra
 * de abas da casca por baixo. Cada página é uma Lição; depois da última vem o item de fim.
 *
 * [reselectRequests] sobe a cada toque na aba Hoje estando em Hoje: o feed volta para a primeira
 * lição não concluída (seção 4.3).
 *
 * [lessonState], [lessonActions] e [pagePlayers] ligam a lição da página encaixada (S-09, ticket 04);
 * [pagePlayers] traz o player de cada página que tem um (a da tela e as vizinhas preparadas, P30b).
 * [firstFramePages] diz em quais páginas o vídeo já mostra o primeiro quadro do trecho; nas outras,
 * a imagem borrada do `poster_blurhash` cobre o vídeo (P31c).
 * [focusRequests] sobe quando a S-40 fecha: o foco do leitor de tela vai para a obra da página ou
 * para o título do estado de Hoje (estados.md 18.8), antes de o trecho começar (Q1).
 *
 * Progresso diário: [dailyGoal] é a faixa da meta no topo das páginas e dos estados (nula some com ela).
 * Com [goalStop] ainda não liberada, o feed termina na página "Meta do dia cumprida", logo depois da lição
 * que cumpriu a meta (Q2); "Mais uma lição" ([onMoreLesson]) libera o resto e segue para a próxima lição.
 * Liberada, a página continua no mesmo lugar, entre a lição que cumpriu a meta e as seguintes.
 *
 * Lições refeitas (ticket 05): depois das lições novas vem a página "Você fez todas as lições novas", um
 * ponto de parada; "Refazer lições" ([onRedoLessons]) põe as refeitas depois dela, na ordem da API, cada uma
 * com o selo "Concluída". Se as novas acabaram na lição que cumpriu a meta, a página da meta faz o papel da
 * de fim: ganha a frase das refeitas e "Mais uma lição" leva à primeira refeita. Depois da última refeita, o
 * feed volta à página "Você fez todas as lições novas", com "Refazer lições" de novo (L32).
 *
 * Sequência (ticket 03): [streak] entra na faixa do topo, que vira o botão da S-16 ([onOpenStreak]). O
 * aviso da abertura ([notice]) aparece abaixo da faixa na página que estava na tela quando ele chegou;
 * [onNoticeShown] avisa que ele apareceu, e fechar, "Ver sequência" ou trocar de página chamam
 * [onNoticeDismiss]. [dayUp] é o +1 dia como estado do TodayViewModel (06e): a S-11 o recebe com a semana
 * [streakWeek]; o que aparece depois de a S-11 sair fica com o app ([StreakDayUpOverlay]).
 *
 * Lembrete diário (ticket 04): [lessonReminder] é o card "Ativar lembrete" da S-11 da 2ª conclusão, e
 * [goalReminder], a oferta única na página "Meta do dia cumprida" de outro dia, para quem recusou.
 *
 * Widget pelo app (spec adicionar-widget): [widgetSuggestion] é a sugestão única do widget na S-11 da meta cumprida.
 */
@Composable
fun TodayScreen(
    state: TodayUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    reselectRequests: Int = 0,
    lessonState: LessonFeedState = LessonFeedState(),
    lessonActions: LessonActions = LessonActions,
    pagePlayers: Map<Int, Player> = emptyMap(),
    firstFramePages: Set<Int> = emptySet(),
    focusRequests: Int = 0,
    positionMs: () -> Long = { lessonState.active?.positionMs ?: 0L },
    explanationPositionMs: () -> Long = { 0L },
    explanationSurface: Player? = null,
    dailyGoal: DailyGoalProgress? = null,
    goalStop: GoalStopPage? = null,
    onMoreLesson: () -> Unit = {},
    onRedoLessons: () -> Unit = {},
    streak: Int? = null,
    streakWeek: List<StreakWeekDay> = emptyList(),
    dayUp: StreakDayUpSlot? = null,
    onOpenStreak: (() -> Unit)? = null,
    notice: StreakNotice? = null,
    onNoticeShown: (StreakNotice) -> Unit = {},
    onNoticeDismiss: () -> Unit = {},
    lessonReminder: ReminderCardSlot? = null,
    goalReminder: ReminderCardSlot? = null,
    widgetSuggestion: WidgetSuggestionSlot? = null,
) {
    val screenReader = rememberScreenReaderEnabled()
    LaunchedEffect(screenReader) { lessonActions.onScreenReaderChanged(screenReader) }
    val actionTimeout = rememberFollowActionTimeout(screenReader)
    LaunchedEffect(actionTimeout) { lessonActions.onActionTimeoutChanged(actionTimeout) }
    val stateTitleFocus = remember { FocusRequester() }
    if (state !is TodayUiState.Feed) {
        LaunchedEffect(focusRequests) { if (focusRequests > 0) stateTitleFocus.requestFocusAfterFrame() }
    }
    val stripStreak = remember(streak, onOpenStreak) { streak?.let { StripStreak(it, onOpenStreak) } }
    val latestOpen by rememberUpdatedState(onOpenStreak)
    val latestDismiss by rememberUpdatedState(onNoticeDismiss)
    val noticeSlot =
        notice?.let {
            NoticeSlot(
                notice = it,
                onShown = onNoticeShown,
                onSeeStreak = {
                    latestDismiss()
                    latestOpen?.invoke()
                },
                onClose = { latestDismiss() },
            )
        }
    MoonglishTheme(darkTheme = true) {
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(MoonglishTheme.extendedColors.mediaBackground),
        ) {
            when (state) {
                is TodayUiState.Feed ->
                    TodayFeed(
                        feed = state,
                        reselectRequests = reselectRequests,
                        lessonState = lessonState,
                        lessonActions = lessonActions,
                        pagePlayers = pagePlayers,
                        firstFramePages = firstFramePages,
                        focusRequests = focusRequests,
                        positionMs = positionMs,
                        explanationPositionMs = explanationPositionMs,
                        explanationSurface = explanationSurface,
                        dailyGoal = dailyGoal,
                        goalStop = goalStop,
                        onMoreLesson = onMoreLesson,
                        onRedoLessons = onRedoLessons,
                        streak = stripStreak,
                        streakWeek = streakWeek,
                        dayUp = dayUp,
                        notice = noticeSlot,
                        onNoticeDismiss = onNoticeDismiss,
                        lessonReminder = lessonReminder,
                        goalReminder = goalReminder,
                        widgetSuggestion = widgetSuggestion,
                    )
                // Nos estados de Hoje, a faixa da meta com os números da última vez, e o estado abaixo dela
                // (no feed, cada página tem a sua).
                else ->
                    GoalStripColumn(dailyGoal, streak = stripStreak, notice = noticeSlot) {
                        TodayStateContent(state, onRetry, stateTitleFocus)
                    }
            }
        }
    }
}

/** Carregando, vazio, erro e offline: o que fica abaixo da faixa da meta. */
@Composable
private fun TodayStateContent(
    state: TodayUiState,
    onRetry: () -> Unit,
    stateTitleFocus: FocusRequester,
) {
    when (state) {
        TodayUiState.Loading ->
            TodaySkeleton(
                modifier = Modifier.focusRequester(stateTitleFocus).focusable(),
            )
        TodayUiState.Empty ->
            TodayMessage(
                iconRes = R.drawable.ic_state_empty,
                titleRes = R.string.today_empty_title,
                bodyRes = R.string.today_empty_body,
                actionRes = R.string.today_empty_action,
                isAlert = false,
                onAction = onRetry,
                titleFocus = stateTitleFocus,
                modifier = Modifier.testTag(TodayTestTags.EMPTY),
            )
        TodayUiState.Error ->
            TodayMessage(
                iconRes = R.drawable.ic_sym_aviso,
                titleRes = R.string.today_error_title,
                bodyRes = R.string.today_error_body,
                actionRes = R.string.common_retry,
                isAlert = true,
                onAction = onRetry,
                titleFocus = stateTitleFocus,
                modifier = Modifier.testTag(TodayTestTags.ERROR),
            )
        TodayUiState.Offline ->
            TodayMessage(
                iconRes = R.drawable.ic_sym_sem_internet,
                titleRes = R.string.common_offline_title,
                bodyRes = R.string.today_offline_body,
                actionRes = R.string.common_retry,
                isAlert = true,
                onAction = onRetry,
                titleFocus = stateTitleFocus,
                modifier = Modifier.testTag(TodayTestTags.OFFLINE),
            )
        is TodayUiState.Feed -> Unit
    }
}

@Composable
private fun TodayFeed(
    feed: TodayUiState.Feed,
    reselectRequests: Int,
    lessonState: LessonFeedState,
    lessonActions: LessonActions,
    pagePlayers: Map<Int, Player>,
    firstFramePages: Set<Int>,
    focusRequests: Int,
    positionMs: () -> Long,
    explanationPositionMs: () -> Long,
    explanationSurface: Player?,
    dailyGoal: DailyGoalProgress?,
    goalStop: GoalStopPage?,
    onMoreLesson: () -> Unit,
    onRedoLessons: () -> Unit,
    streak: StripStreak?,
    notice: NoticeSlot?,
    onNoticeDismiss: () -> Unit,
    lessonReminder: ReminderCardSlot?,
    goalReminder: ReminderCardSlot?,
    modifier: Modifier = Modifier,
    widgetSuggestion: WidgetSuggestionSlot? = null,
    streakWeek: List<StreakWeekDay> = emptyList(),
    dayUp: StreakDayUpSlot? = null,
) {
    // A página encaixada é uma lição refeita: decide onde fica a página da meta que aparecer agora.
    var onRedoPage by rememberSaveable { mutableStateOf(false) }
    // Onde a página da meta fica é decidido quando ela aparece e não muda mais (as páginas de antes dela
    // nunca mudam de lugar), nem depois de "Mais uma lição" pôr as lições refeitas no feed.
    val stopPlacement by rememberSaveable(goalStop?.lessonId) {
        mutableStateOf(goalStop?.let { stopPlacementOf(feed, it, onRedoPage) })
    }
    // Até "Mais uma lição", o feed termina na página "Meta do dia cumprida", logo depois da lição que
    // cumpriu a meta (Q2). Liberada, ela fica no mesmo lugar e as lições seguintes e o item de fim
    // voltam depois dela: as páginas de antes não mudam, e o pager não sai do lugar.
    val pages = remember(feed, goalStop, stopPlacement) { FeedPages.of(feed, goalStop, stopPlacement) }
    val pagerState = rememberPagerState(initialPage = pages.clamp(pages.pageOf(feed.initialPage))) { pages.count }
    val scope = rememberCoroutineScope()
    // O mesmo limite de troca de página no pager e no gesto que começa no painel do exercício (P29b).
    val flingBehavior = PagerDefaults.flingBehavior(state = pagerState)
    val exerciseGesture = remember(pagerState, flingBehavior, scope) { ExercisePanelGesture(pagerState, flingBehavior, scope) }
    // Como o aluno chegou à próxima página encaixada, para o `lesson_started`; sem valor, foi o gesto.
    var pendingArrival by remember { mutableStateOf<LessonArrival?>(null) }
    val goTo: (Int, LessonArrival) -> Unit = { page, arrival ->
        if (page != pagerState.currentPage) pendingArrival = arrival
        scope.launch { pagerState.animateScrollToPage(page) }
    }
    // "Mais uma lição" e "Refazer lições": o feed ganha páginas e segue para a de [pendingTarget], que só
    // existe depois que elas entram (a rolagem espera a próxima composição). Limpar o pedido não corta a rolagem.
    var pendingTarget by remember { mutableStateOf<FeedTarget?>(null) }
    val goToTarget: (FeedTarget) -> Unit = { target ->
        pendingArrival = LessonArrival.BUTTON
        pendingTarget = target
    }
    val moreLesson: (FeedTarget?) -> Unit = { target ->
        target?.let(goToTarget)
        onMoreLesson()
    }
    // As lições refeitas entram depois da página de fim (ou da página da meta, com as novas esgotadas nela).
    val redoLessons: () -> Unit = {
        goToTarget(FeedTarget.FirstRedo)
        onRedoLessons()
    }
    val latestPages by rememberUpdatedState(pages)
    LaunchedEffect(pagerState) {
        snapshotFlow { pendingTarget?.let { latestPages.resolve(it) }?.takeIf { it < latestPages.count } }.filterNotNull().collect { page ->
            pendingTarget = null
            pagerState.animateScrollToPage(page)
        }
    }

    val latestReselect by rememberUpdatedState(reselectRequests)
    // O último pedido atendido fica guardado com o feed: voltar para Hoje recompõe sem disparar a rolagem, mas
    // um pedido feito de outra aba (o toque na notificação do lembrete, estados.md seção 5) é atendido na volta.
    var handledReselect by rememberSaveable { mutableIntStateOf(reselectRequests) }
    LaunchedEffect(pagerState, feed.initialPage) {
        snapshotFlow { latestReselect }.filter { it != handledReselect }.collect { request ->
            handledReselect = request
            val target = latestPages.clamp(latestPages.pageOf(feed.initialPage))
            if (target != pagerState.currentPage) pendingArrival = LessonArrival.BUTTON
            pagerState.animateScrollToPage(target)
        }
    }

    // Só a página encaixada toca (estados.md seção 6: `settledPage`). A que sai toca durante o arrasto
    // e para quando a próxima encaixa (P29a, estados.md 4.3).
    val fingerDown = remember { mutableStateOf(false) }
    val settledPage = rememberFeedSettledPage(pagerState, fingerDown)
    // O aviso da abertura fica na página que estava na tela quando ele chegou; deslizar para outra o fecha.
    var noticePage by remember { mutableStateOf<Int?>(null) }
    val noticeKey = notice?.notice?.key
    LaunchedEffect(noticeKey) { noticePage = if (noticeKey != null) settledPage.intValue else null }
    val latestNoticeDismiss by rememberUpdatedState(onNoticeDismiss)
    LaunchedEffect(settledPage) {
        snapshotFlow { settledPage.intValue }.collect { page ->
            val shownOn = noticePage
            if (shownOn != null && page != shownOn) {
                noticePage = null
                latestNoticeDismiss()
            }
        }
    }
    val lessonIds = pages.lessonIds
    val latestActions by rememberUpdatedState(lessonActions)
    // Arrastar o feed pausa a contagem do círculo Seguir; se a mesma lição volta ao lugar, ela retoma
    // de onde parou (seção 5, P39). O trecho continua tocando (P29a).
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }.collect { latestActions.onFeedDragChanged(it) }
    }
    // A última página avisada, entre as voltas do efeito abaixo: quando as lições do feed mudam (as refeitas
    // entram), a mesma página é avisada de novo e não gasta o "como chegou" da página para onde o feed vai.
    val lastSettledPage = remember { mutableIntStateOf(-1) }
    LaunchedEffect(pagerState, lessonIds) {
        var previous = -1
        // As páginas da meta e de fim com lições refeitas depois contam como paradas; as outras avisam o
        // índice da lição (ou o do fim).
        snapshotFlow {
            val page = settledPage.intValue
            Triple(page, latestPages.stopAfter(page), latestPages.feedIndex(page))
        }.collect { (page, stopAfter, index) ->
            val arrival =
                pendingArrival ?: when {
                    previous < 0 -> LessonArrival.OPEN
                    page > previous -> LessonArrival.SWIPE_UP
                    else -> LessonArrival.SWIPE_DOWN
                }
            if (page != lastSettledPage.intValue) pendingArrival = null
            lastSettledPage.intValue = page
            previous = page
            onRedoPage = latestPages.isRedo(page)
            if (stopAfter != null) {
                latestActions.onStopPageSettled(stopAfter, lessonIds)
            } else {
                latestActions.onPageSettled(index, lessonIds, arrival)
            }
        }
    }

    // Ao fechar a S-40, o foco vai para a obra da página (ou para o título do item de fim).
    val infoFocus = remember { FocusRequester() }
    val endTitleFocus = remember { FocusRequester() }
    val goalTitleFocus = remember { FocusRequester() }
    LaunchedEffect(focusRequests) {
        if (focusRequests > 0) {
            val page = settledPage.intValue
            when {
                latestPages.isGoalStop(page) -> goalTitleFocus.requestFocusAfterFrame()
                latestPages.lessonAt(page) != null -> infoFocus.requestFocusAfterFrame()
                else -> endTitleFocus.requestFocusAfterFrame()
            }
        }
    }
    // Chegando a uma página de fim (a da meta ou a das lições novas), o foco vai para o título (estados.md
    // do Progresso diário, seção 5).
    val onGoalStop = pages.isGoalStop(settledPage.intValue)
    LaunchedEffect(onGoalStop) { if (onGoalStop) goalTitleFocus.requestFocusAfterFrame() }
    // A oferta única do lembrete conta como mostrada quando a página da meta encaixa com ela (Q7), não quando
    // a página é só preparada ao lado.
    val latestGoalReminder by rememberUpdatedState(goalReminder)
    val goalReminderShown = goalReminder != null
    LaunchedEffect(onGoalStop, goalReminderShown) { if (onGoalStop && goalReminderShown) latestGoalReminder?.onShown?.invoke() }
    val onEnd = pages.isEnd(settledPage.intValue)
    LaunchedEffect(onEnd) { if (onEnd) endTitleFocus.requestFocusAfterFrame() }

    // Os sons de acerto e de conclusão, carregados uma vez para todas as páginas do feed.
    val reactionSounds = rememberReactionSounds()

    val feedLabel = stringResource(R.string.today_feed_a11y)
    val settled = settledPage.intValue
    val settledLesson = pages.lessonAt(settled)
    val feedLessons = pages.lessons

    // Imagens borradas da página encaixada e das 3 de cada lado (P31c), decodificadas fora da
    // thread principal.
    val posters = rememberLessonPosters()
    val settledIndex = pages.feedIndex(settled)
    LaunchedEffect(posters, settledIndex, feedLessons) { posters.keepAround(settledIndex, feedLessons) }
    val posterImages by posters.images.collectAsStateWithLifecycle()
    val announcement =
        when {
            // Liberada, a página da meta não é mais o fim: o anúncio é o título dela.
            pages.isGoalStop(settled) ->
                stringResource(if (pages.stopReleased) R.string.today_goal_title else R.string.today_goal_end_a11y)
            settledLesson != null -> {
                val (number, total) = pages.lessonNumber(settledLesson)
                stringResource(R.string.today_page_a11y, number, total)
            }
            // Sem as lições refeitas depois dela, a página de fim é um ponto de parada, anunciado como tal.
            pages.isStopEnd(settled) -> stringResource(R.string.today_end_a11y)
            else -> stringResource(R.string.today_end_title)
        }

    Box(modifier = modifier.fillMaxSize()) {
        VerticalPager(
            state = pagerState,
            beyondViewportPageCount = BEYOND_VIEWPORT_PAGES,
            flingBehavior = flingBehavior,
            // Feed travado com a S-10 ou a S-12 aberta (seções 11 e 13): só fechar volta à página.
            userScrollEnabled = lessonState.active?.explanation == null && lessonState.report.form == null,
            key = { page -> pages.key(page) },
            modifier =
                Modifier
                    .fillMaxSize()
                    .trackFingerDown(fingerDown)
                    .semantics { contentDescription = feedLabel }
                    .testTag(TodayTestTags.FEED),
        ) { page ->
            val index = pages.lessonAt(page)
            val lesson = index?.let { feedLessons[it] }
            if (pages.isGoalStop(page)) {
                val stopLesson = pages.feedIndex(page)
                GoalStopPageContent(
                    progress = dailyGoal,
                    streak = streak,
                    notice = notice.takeIf { page == noticePage },
                    newLessonsEnded = pages.stopEndsNewLessons,
                    onMoreLesson = {
                        when {
                            // As lições novas acabaram com a meta: "Mais uma lição" leva à primeira refeita.
                            pages.stopEndsNewLessons -> {
                                moreLesson(FeedTarget.FirstRedo)
                                onRedoLessons()
                            }
                            // Na fila de refazer, a refeita seguinte; depois da última, a página de fim de novo (L32).
                            pages.isRedo(page - 1) -> moreLesson(FeedTarget.Page(page + 1))
                            else -> {
                                val next = moreLessonPage(feed, stopLesson, lessonState.details[feedLessons[stopLesson].id])
                                moreLesson(FeedTarget.Page(next?.let(pages::pageOf) ?: (page + 1)))
                            }
                        }
                    },
                    titleFocus = goalTitleFocus,
                    reminder = goalReminder,
                    modifier = Modifier.graphicsLayer(),
                )
            } else if (index != null && lesson != null) {
                val active = lesson.id == lessonState.activeLessonId && page == settled
                LessonPage(
                    lesson = lesson,
                    onNext = { goTo(page + 1, LessonArrival.ACCESSIBILITY_ACTION) },
                    onPrevious = if (page > 0) ({ goTo(page - 1, LessonArrival.ACCESSIBILITY_ACTION) }) else null,
                    // Camada própria: ao deslizar, a página só muda de posição, sem redesenhar o
                    // conteúdo a cada quadro.
                    modifier = Modifier.graphicsLayer().testTag(TodayTestTags.lessonPage(index)),
                    detail = lessonState.details[lesson.id],
                    isActive = active,
                    session = lessonState.active?.takeIf { active && it.lessonId == lesson.id },
                    player = pagePlayers[index],
                    poster = posterImages[lesson.id],
                    firstFrameShown = index in firstFramePages,
                    actions = lessonActions,
                    infoFocusRequester = infoFocus.takeIf { page == settled },
                    onErrorNext = { goTo(page + 1, LessonArrival.BUTTON) },
                    positionMs = positionMs,
                    exerciseGesture = exerciseGesture,
                    offline = lessonState.offline,
                    onNextLesson =
                        nextLessonTarget(feed, pages, index, lessonState.details[lesson.id])?.let { target ->
                            {
                                // Na lição que cumpriu a meta, "Mais uma lição" libera o resto do feed; com as
                                // lições novas esgotadas nela, também põe as refeitas.
                                val stops = pages.stopsAfter(index)
                                if (stops) moreLesson(target) else goToTarget(target)
                                if (stops && pages.stopEndsNewLessons) onRedoLessons()
                            }
                        },
                    lastLessonNote = !pages.isRedo(page),
                    sounds = reactionSounds,
                    explanationMedia = if (active) lessonState.explanationMedia else ExplanationMediaState(),
                    explanationPosition = explanationPositionMs,
                    explanationSurface = explanationSurface.takeIf { active },
                    report = if (active) lessonState.report else ContentReportState(),
                    dailyGoal = dailyGoal,
                    streak = streak,
                    notice = notice.takeIf { page == noticePage },
                    reminder = lessonReminder,
                    widgetSuggestion = widgetSuggestion,
                    noLessonCompletedYet = feed.lessons.noneCompleted(),
                    streakWeek = streakWeek,
                    dayUp = dayUp,
                )
            } else {
                // Com as refeitas no feed, a página de fim aparece duas vezes (antes e depois delas, L32): o foco
                // pedido vai só para a da tela.
                FeedEndItem(
                    onRedoLessons = redoLessons,
                    titleFocus = if (page == settled) endTitleFocus else remember { FocusRequester() },
                    dailyGoal = dailyGoal,
                    streak = streak,
                    notice = notice.takeIf { page == noticePage },
                    modifier = if (pages.isRedoEnd(page)) Modifier.testTag(TodayTestTags.REDO_END_ITEM) else Modifier,
                )
            }
        }
        // "Lição 3 de 10" anunciado ao chegar em cada página (LiveRegion educada, seção 8).
        Box(
            modifier =
                Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .size(MoonglishSpacing.xs)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = announcement
                    }.testTag(TodayTestTags.PAGE_ANNOUNCEMENT),
        )
    }
}

/** Para onde o feed vai quando as páginas pedidas entrarem. */
internal sealed interface FeedTarget {
    /** A página [page] do feed, como ele fica depois de liberado. */
    data class Page(
        val page: Int,
    ) : FeedTarget

    /** A primeira lição refeita, que só entra no feed depois de "Refazer lições". */
    data object FirstRedo : FeedTarget
}

/**
 * Onde fica a página "Meta do dia cumprida", decidido quando ela aparece: depois da lição na ordem do
 * catálogo ou depois da mesma lição na fila de refazer.
 */
internal enum class StopPlacement {
    /** Depois da lição na ordem do catálogo, com lições novas (ou a página de fim) depois dela. */
    CATALOG,

    /**
     * Depois da última lição nova, com a página de fim ainda não passada: as lições novas acabaram junto
     * com a meta. A página de fim não aparece; a da meta ganha a frase das refeitas, e "Mais uma lição"
     * leva à primeira lição refeita (estados.md do Progresso diário, seção 5).
     */
    ENDS_NEW_LESSONS,

    /** Depois da lição na fila de refazer. */
    REDO,
}

/** Onde a página da meta de [goalStop] fica no [feed], com o aluno numa lição refeita ([onRedoPage]) ou não. */
internal fun stopPlacementOf(
    feed: TodayUiState.Feed,
    goalStop: GoalStopPage,
    onRedoPage: Boolean,
): StopPlacement =
    when {
        onRedoPage && feed.redoStarted && feed.redo.any { it.id == goalStop.lessonId } -> StopPlacement.REDO
        !feed.redoStarted && newLessonsEndAt(feed, goalStop.lessonId) -> StopPlacement.ENDS_NEW_LESSONS
        else -> StopPlacement.CATALOG
    }

/**
 * As lições novas acabam na lição [lessonId]: ela é a última do catálogo e todas as outras novas já foram
 * concluídas. Ela mesma conta como concluída, porque a lista pode ainda não trazer a conclusão que acabou
 * de cumprir a meta. Com uma nova pulada antes dela, as novas não acabaram (estados.md do Progresso diário,
 * seção 5).
 */
private fun newLessonsEndAt(
    feed: TodayUiState.Feed,
    lessonId: String,
): Boolean = feed.lessons.lastOrNull()?.id == lessonId && feed.lessons.all { it.completed || it.id == lessonId }

/**
 * Nenhuma lição concluída: nem pelo servidor (`status` `completed`), nem no aparelho. É o que faz a S-11 da
 * visita que começa agora ser a da primeira lição do app (identidade nova, 05d), sem dado novo da API.
 */
internal fun List<TodayLesson>.noneCompleted(): Boolean = none { it.completed }

/**
 * Para onde vai "Mais uma lição" na lição [index] que cumpriu a meta, com lições novas ainda abertas: a
 * seguinte na ordem fixa ([nextLessonPage]) ou, na última do catálogo, a primeira lição nova ainda não
 * concluída, que o aluno pulou ("Fim na meta", estados.md do Progresso diário, seção 5). Nula sem nenhuma.
 */
internal fun moreLessonPage(
    feed: TodayUiState.Feed,
    index: Int,
    detail: LessonDetailState?,
): Int? {
    val next = nextLessonPage(feed, index, detail)
    return when {
        next != null -> next
        index == feed.lessons.lastIndex -> feed.lessons.indices.firstOrNull { it != index && !feed.lessons[it].completed }
        else -> null
    }
}

/**
 * As páginas do feed de Hoje: as lições novas, na ordem do catálogo, a página de fim e, depois de
 * "Refazer lições", as lições refeitas, na ordem da API (Progresso diário H5). Com a meta do dia cumprida
 * numa lição ([GoalStopPage]), a página "Meta do dia cumprida" logo depois dela: até "Mais uma lição", é a
 * última página (Q2); liberada, fica no mesmo lugar, com as páginas seguintes depois dela (estados.md do
 * Progresso diário, seção 5). As páginas até a da meta nunca mudam de índice nem de chave.
 *
 * O índice da lição (o que a lição e o player usam) é o da lista [lessons]: as novas e, depois delas, as
 * refeitas que já entraram no feed. A mesma lição pode estar nas duas partes, com chaves diferentes.
 */
internal class FeedPages private constructor(
    /** As lições do feed: as novas e as refeitas que já entraram. */
    val lessons: List<TodayLesson>,
    private val newCount: Int,
    private val entries: List<Entry>,
    /** As páginas na tela agora: até a da meta, enquanto ela não foi liberada. */
    val count: Int,
    /** "Mais uma lição" já liberou o resto do feed. */
    val stopReleased: Boolean,
    /** A página da meta vem com as lições novas esgotadas nela ([StopPlacement.ENDS_NEW_LESSONS]). */
    val stopEndsNewLessons: Boolean,
) {
    private sealed interface Entry {
        data class Lesson(
            val index: Int,
        ) : Entry

        data class GoalStop(
            val afterIndex: Int,
        ) : Entry

        data object End : Entry

        /** A página de fim de novo, depois da última lição refeita (L32). */
        data object RedoEnd : Entry
    }

    /** Os ids das lições do feed, para a lição e a pré-carga. */
    val lessonIds: List<String> = lessons.map { it.id }

    private val endPage: Int? = entries.indexOf(Entry.End).takeIf { it >= 0 }

    /**
     * A página [page] é uma página de fim e a última do feed: ponto de parada (antes de as refeitas entrarem,
     * ou depois da última refeita).
     */
    fun isStopEnd(page: Int): Boolean = isEnd(page) && page == count - 1

    /** A primeira lição refeita no feed; nula antes de "Refazer lições". */
    val firstRedoPage: Int? = entries.indexOfFirst { it is Entry.Lesson && it.index >= newCount }.takeIf { it >= 0 }

    private fun entry(page: Int): Entry? = entries.getOrNull(page)?.takeIf { page < count }

    fun isGoalStop(page: Int): Boolean = entry(page) is Entry.GoalStop

    fun isEnd(page: Int): Boolean = entry(page).let { it == Entry.End || it == Entry.RedoEnd }

    /** A página [page] é a de fim depois da última lição refeita (L32). */
    fun isRedoEnd(page: Int): Boolean = entry(page) == Entry.RedoEnd

    /** A página de fim depois da última refeita, como o feed fica depois de liberado; nula sem refeitas. */
    val redoEndPage: Int? = entries.indexOf(Entry.RedoEnd).takeIf { it >= 0 }

    /** A página [page] é de uma lição refeita. */
    fun isRedo(page: Int): Boolean = (entry(page) as? Entry.Lesson)?.let { it.index >= newCount } == true

    /**
     * O índice na lista do feed do que está em [page]: a lição, o fim (o número de lições novas; depois da
     * última refeita, o de todas as lições, fora da lista) ou, na página da meta, a lição que cumpriu a meta.
     */
    fun feedIndex(page: Int): Int =
        when (val entry = entry(page)) {
            is Entry.Lesson -> entry.index
            is Entry.GoalStop -> entry.afterIndex
            Entry.RedoEnd -> lessons.size
            Entry.End, null -> newCount
        }

    /**
     * A lição antes de uma página de parada que não é lição: a da meta, ou a última nova quando as
     * refeitas já vêm depois da página de fim. Nula nas outras páginas.
     */
    fun stopAfter(page: Int): Int? =
        when (val entry = entry(page)) {
            is Entry.GoalStop -> entry.afterIndex
            Entry.End -> if (firstRedoPage != null) newCount - 1 else null
            else -> null
        }

    /** O índice da lição da página [page]; nulo nas páginas da meta e de fim. */
    fun lessonAt(page: Int): Int? = (entry(page) as? Entry.Lesson)?.index

    /**
     * A página da lição de índice [index], como o feed fica depois de liberado. O índice do número de lições
     * novas ([TodayUiState.Feed.initialPage] com todas concluídas) é a página de fim, se ela existir.
     */
    fun pageOf(index: Int): Int {
        if (index == newCount && endPage != null) return endPage
        val lesson = entries.indexOf(Entry.Lesson(index))
        return if (lesson >= 0) lesson else entries.size
    }

    /** Para onde ir: a página pedida ou a primeira lição refeita, quando ela existir. */
    fun resolve(target: FeedTarget): Int? =
        when (target) {
            is FeedTarget.Page -> target.page
            FeedTarget.FirstRedo -> firstRedoPage
        }

    /** O número da lição [index] e o total da parte dela (novas ou refeitas), para "Lição 3 de 10". */
    fun lessonNumber(index: Int): Pair<Int, Int> =
        if (index < newCount) index + 1 to newCount else index - newCount + 1 to lessons.size - newCount

    /** A lição [index] é a que cumpriu a meta, com o feed ainda parado na página da meta. */
    fun stopsAfter(index: Int): Boolean = !stopReleased && entries.getOrNull(count - 1) == Entry.GoalStop(index)

    fun clamp(page: Int): Int = page.coerceIn(0, count - 1)

    fun key(page: Int): String =
        when (val entry = entry(page)) {
            is Entry.GoalStop -> GOAL_STOP_KEY
            is Entry.Lesson -> if (entry.index < newCount) lessonIds[entry.index] else REDO_KEY_PREFIX + lessonIds[entry.index]
            Entry.RedoEnd -> REDO_END_ITEM_KEY
            Entry.End, null -> END_ITEM_KEY
        }

    companion object {
        fun of(
            feed: TodayUiState.Feed,
            goalStop: GoalStopPage?,
            placement: StopPlacement? = goalStop?.let { stopPlacementOf(feed, it, onRedoPage = false) },
        ): FeedPages {
            val newLessons = feed.lessons
            val redo = if (feed.redoStarted) feed.redo else emptyList()
            val newCount = newLessons.size
            val stopAfter =
                when {
                    goalStop == null || placement == null -> null
                    placement == StopPlacement.REDO ->
                        redo.indexOfFirst { it.id == goalStop.lessonId }.takeIf { it >= 0 }?.plus(newCount)
                    else -> newLessons.indexOfFirst { it.id == goalStop.lessonId }.takeIf { it >= 0 }
                }
            val endsNewLessons = stopAfter != null && placement == StopPlacement.ENDS_NEW_LESSONS
            val entries = mutableListOf<Entry>()

            fun addLesson(index: Int) {
                entries += Entry.Lesson(index)
                if (index == stopAfter) entries += Entry.GoalStop(index)
            }
            newLessons.indices.forEach(::addLesson)
            // Com as lições novas esgotadas junto com a meta, a página da meta faz o papel da de fim.
            if (!endsNewLessons) entries += Entry.End
            redo.indices.forEach { addLesson(newCount + it) }
            // Depois da última refeita, o feed volta à página de fim, com "Refazer lições" de novo (L32).
            if (redo.isNotEmpty()) entries += Entry.RedoEnd
            val released = stopAfter != null && goalStop?.released == true
            val stopPage = stopAfter?.let { entries.indexOf(Entry.GoalStop(it)) }
            return FeedPages(
                lessons = newLessons + redo,
                newCount = newCount,
                entries = entries,
                count = if (stopPage != null && !released) stopPage + 1 else entries.size,
                stopReleased = released,
                stopEndsNewLessons = endsNewLessons,
            )
        }
    }
}

/**
 * Para onde vai "Próxima lição" (ou "Mais uma lição") na S-11 da lição [index]. Nas lições novas, a
 * `next_lesson_id` do detalhe ([nextLessonPage]); na última, só "Mais uma lição" (a que cumpriu a meta), que
 * leva à primeira refeita com as novas esgotadas ou, com uma nova pulada, a ela ([moreLessonPage]). Nas
 * refeitas, a seguinte da fila e, depois da última, a página de fim de novo (L32). Nula sem destino.
 */
internal fun nextLessonTarget(
    feed: TodayUiState.Feed,
    pages: FeedPages,
    index: Int,
    detail: LessonDetailState?,
): FeedTarget? {
    val newCount = feed.lessons.size
    return when {
        // Nas refeitas, a seguinte da fila; depois da última, a página de fim de novo (L32).
        index >= newCount ->
            if (index + 1 < pages.lessons.size) FeedTarget.Page(pages.pageOf(index + 1)) else pages.redoEndPage?.let(FeedTarget::Page)
        pages.stopsAfter(index) && pages.stopEndsNewLessons -> FeedTarget.FirstRedo
        // "Mais uma lição" na que cumpriu a meta: na última do catálogo, a nova que ficou para trás.
        pages.stopsAfter(index) -> moreLessonPage(feed, index, detail)?.let { FeedTarget.Page(pages.pageOf(it)) }
        else -> nextLessonPage(feed, index, detail)?.let { FeedTarget.Page(pages.pageOf(it)) }
    }
}

/**
 * O índice da próxima lição na ordem fixa, para "Próxima lição" da S-11 (D5): a `next_lesson_id` do
 * detalhe, mesmo refazendo uma lição. Nula na última lição (o botão não aparece) e enquanto o detalhe
 * não chegou; um id fora da lista de Hoje leva à página seguinte.
 */
internal fun nextLessonPage(
    feed: TodayUiState.Feed,
    page: Int,
    detail: LessonDetailState?,
): Int? {
    val nextId = (detail as? LessonDetailState.Loaded)?.detail?.nextLessonId ?: return null
    val index = feed.lessons.indexOfFirst { it.id == nextId }
    return when {
        index >= 0 -> index
        page + 1 < feed.lessons.size -> page + 1
        else -> null
    }
}

/**
 * Página encaixada do feed para a lição: a [PagerState.settledPage] só quando o feed parou de vez,
 * sem dedo na tela ([fingerDown]), sem rolagem em andamento e sem deslocamento.
 *
 * O `settledPage` sozinho não basta quando o arrasto começa num filho que rola na mesma direção (o
 * painel do exercício, estados.md 4.3): o feed anda pela rolagem aninhada com `dispatchRawDelta`,
 * fora de uma rolagem do pager, e o `settledPage` passa para a página seguinte assim que ela cruza
 * a metade, ainda com o dedo na tela. A página que sai trocava o exercício pelo modo assistindo e
 * tirava da tela o painel dono do gesto e do encaixe: o feed ficava parado entre as páginas ou, com
 * o gesto lento, o pager assumia o resto do arrasto e pulava uma lição.
 */
@Composable
private fun rememberFeedSettledPage(
    pagerState: PagerState,
    fingerDown: State<Boolean>,
): IntState {
    val settled = remember(pagerState) { mutableIntStateOf(pagerState.settledPage) }
    LaunchedEffect(pagerState, fingerDown) {
        snapshotFlow {
            val atRest =
                !fingerDown.value &&
                    !pagerState.isScrollInProgress &&
                    abs(pagerState.currentPageOffsetFraction) < SETTLED_OFFSET_TOLERANCE
            if (atRest) pagerState.settledPage else null
        }.filterNotNull().collect { settled.intValue = it }
    }
    return settled
}

/**
 * Marca em [fingerDown] se há algum dedo na tela do feed, sem consumir o gesto (o pager e os filhos
 * recebem tudo igual). A chave é o próprio estado, estável: recompor a tela no meio do arrasto não
 * reinicia a leitura.
 */
private fun Modifier.trackFingerDown(fingerDown: MutableState<Boolean>): Modifier =
    pointerInput(fingerDown) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            fingerDown.value = true
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
            } finally {
                fingerDown.value = false
            }
        }
    }

/**
 * Página "Você fez todas as lições novas" (estados.md do Progresso diário, seção 5), no lugar do item de
 * fim: não há rolagem infinita. É um ponto de parada: deslizar para cima não passa dela; "Refazer lições"
 * ([onRedoLessons], ou a ação "Próxima lição" do leitor de tela) põe as lições refeitas depois dela e vai
 * para a primeira.
 */
@Composable
internal fun FeedEndItem(
    onRedoLessons: () -> Unit,
    titleFocus: FocusRequester,
    dailyGoal: DailyGoalProgress?,
    modifier: Modifier = Modifier,
    streak: StripStreak? = null,
    notice: NoticeSlot? = null,
) {
    val nextAction = stringResource(R.string.lesson_menu_next)
    GoalStripColumn(
        dailyGoal,
        modifier.semantics {
            isTraversalGroup = true
            customActions =
                listOf(
                    CustomAccessibilityAction(nextAction) {
                        onRedoLessons()
                        true
                    },
                )
        },
        streak = streak,
        notice = notice,
    ) {
        FeedEndContent(onRedoLessons, titleFocus, Modifier.windowInsetsPadding(WindowInsets.statusBars))
    }
}

@Composable
private fun FeedEndContent(
    onRedoLessons: () -> Unit,
    titleFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    StateLayout(modifier = modifier.testTag(TodayTestTags.END_ITEM)) {
        Icon(
            painter = painterResource(R.drawable.ic_feed_end),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(MoonglishSize.touchMin),
        )
        Text(
            text = stringResource(R.string.today_end_title),
            style = MoonglishTypography.sectionTitle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .focusRequester(titleFocus)
                    .focusable()
                    .semantics { heading() },
        )
        Text(
            text = stringResource(R.string.today_end_body),
            style = MoonglishTypography.body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = MoonglishSpacing.sm),
        )
        MoonglishPrimaryButton(
            text = stringResource(R.string.today_end_action),
            onClick = onRedoLessons,
            modifier = Modifier.testTag(TodayTestTags.END_ACTION),
        )
    }
}

/** Vazio, erro e offline: ícone, título, apoio e uma ação, sobre `media-background`. */
@Composable
private fun TodayMessage(
    @DrawableRes iconRes: Int,
    @StringRes titleRes: Int,
    @StringRes bodyRes: Int,
    @StringRes actionRes: Int,
    isAlert: Boolean,
    onAction: () -> Unit,
    titleFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    // Com a faixa da meta acima ([GoalStripColumn]), a barra de status já foi ocupada por ela.
    StateLayout(modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(MoonglishSize.touchMin),
        )
        Text(
            text = stringResource(titleRes),
            style = MoonglishTypography.sectionTitle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .focusRequester(titleFocus)
                    .focusable()
                    .semantics {
                        heading()
                        // Erro e offline são anunciados como alerta; o vazio, de forma educada.
                        liveRegion = if (isAlert) LiveRegionMode.Assertive else LiveRegionMode.Polite
                    },
        )
        Text(
            text = stringResource(bodyRes),
            style = MoonglishTypography.body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = MoonglishSpacing.sm),
        )
        // Erro, offline e vazio ("Atualizar") com o botão principal (componentes.md, seção 4), no tamanho do texto.
        MoonglishPrimaryButton(
            text = stringResource(actionRes),
            onClick = onAction,
            modifier = Modifier.testTag(TodayTestTags.STATE_ACTION),
        )
    }
}

/** Coluna centralizada que rola com fonte grande, para nenhum texto ser cortado. */
@Composable
private fun StateLayout(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .fillMaxWidth()
                    .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm, Alignment.CenterVertically),
        ) {
            content()
        }
    }
}

/**
 * Carregando: esqueleto da página da lição (rótulo da etapa, coluna de controles, obra e
 * seletor), sem brilho animado, então nada muda com "Remover animações".
 */
@Composable
private fun TodaySkeleton(modifier: Modifier = Modifier) {
    val loading = stringResource(R.string.today_loading_a11y)
    val skeleton = MoonglishTheme.extendedColors.skeleton
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .testTag(TodayTestTags.LOADING)
                .clearAndSetSemantics {
                    contentDescription = loading
                    liveRegion = LiveRegionMode.Polite
                },
    ) {
        // O rótulo da etapa fica abaixo da faixa da meta ([GoalStripColumn]), como na página da lição.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(MoonglishSpacing.md)
                .fillMaxWidth(SKELETON_CHIP_WIDTH)
                .height(MoonglishSpacing.xl)
                .clip(MoonglishRadius.full)
                .background(skeleton),
        )
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = MoonglishSpacing.md)
                .width(MoonglishSize.touchMin)
                .height(MoonglishSize.touchMin * SKELETON_RAIL_BUTTONS)
                .clip(MoonglishRadius.full)
                .background(skeleton),
        )
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(MoonglishSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(SKELETON_WORK_WIDTH)
                    .height(MoonglishSpacing.lg)
                    .clip(MoonglishShapes.medium)
                    .background(skeleton),
            )
            Box(
                Modifier
                    .fillMaxWidth(SKELETON_SOURCE_WIDTH)
                    .height(MoonglishSpacing.md)
                    .clip(MoonglishShapes.medium)
                    .background(skeleton),
            )
            Box(
                Modifier
                    .padding(top = MoonglishSpacing.md)
                    .fillMaxWidth()
                    .height(MoonglishSize.touchMin)
                    .clip(MoonglishShapes.medium)
                    .background(skeleton),
            )
        }
    }
}

/**
 * Leitor de tela ligado (exploração por toque): a contagem dobra e o trecho espera o anúncio da
 * página (estados.md seção 5).
 */
@Composable
internal fun rememberScreenReaderEnabled(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var enabled by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return enabled
}

/**
 * "Tempo para agir" das configurações de acessibilidade para a contagem de 5 s do círculo Seguir
 * (P39d, estados.md seção 10): `calculateRecommendedTimeoutMillis` com ícones e controles. Abaixo da
 * API 29 não há esse ajuste, e o Compose devolve "sem limite" com o TalkBack e controles na tela; aí
 * vale a regra dos 10 s com leitor de tela, que a lição já aplica.
 */
@Composable
private fun rememberFollowActionTimeout(screenReader: Boolean): Long {
    val manager = LocalAccessibilityManager.current
    return remember(manager, screenReader) {
        val base = LessonTiming.FOLLOW_COUNTDOWN_MILLIS
        val recommended = manager?.calculateRecommendedTimeoutMillis(base, containsIcons = true, containsControls = true) ?: base
        if (recommended >= Int.MAX_VALUE) base else recommended
    }
}

/**
 * Pede o foco depois do próximo quadro: a S-40 acabou de sair da tela e o nó de destino pode ainda
 * não estar ligado. Sem o nó (a página mudou no meio), não há para onde levar o foco.
 */
internal suspend fun FocusRequester.requestFocusAfterFrame() {
    withFrameNanos { }
    try {
        requestFocus()
    } catch (notAttached: IllegalStateException) {
        // O FocusRequester não está em nenhum nó agora.
    }
}

/** Deslocamento da página (fração da altura) abaixo do qual o feed conta como encaixado. */
internal const val SETTLED_OFFSET_TOLERANCE = 0.001f

private const val SKELETON_CHIP_WIDTH = 0.55f
private const val SKELETON_WORK_WIDTH = 0.5f
private const val SKELETON_SOURCE_WIDTH = 0.65f
private const val SKELETON_RAIL_BUTTONS = 5

private val previewLessons =
    listOf(
        TodayLesson(id = "1", workTitle = "Curta de exemplo 1", cefrLevel = "A2", completed = true),
        TodayLesson(id = "2", workTitle = "Curta de exemplo 2", cefrLevel = "A2", completed = true),
        TodayLesson(id = "3", workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false),
        TodayLesson(id = "4", workTitle = "Curta de exemplo 4", cefrLevel = "B1", completed = false),
    )

private val previewDoneLessons = previewLessons.map { it.copy(completed = true) }

/** A fila de refazer na ordem da API: a lição com erro primeiro. */
private val previewRedo = listOf(previewDoneLessons[1], previewDoneLessons[0], previewDoneLessons[2], previewDoneLessons[3])

@Preview(name = "Feed, claro", showBackground = true)
@Preview(name = "Feed, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Feed, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun TodayFeedPreview() {
    MoonglishTheme {
        TodayScreen(state = TodayUiState.Feed(previewLessons, initialPage = 2), onRetry = {})
    }
}

@Preview(name = "Lição concluída", showBackground = true)
@Composable
private fun TodayDoneLessonPreview() {
    MoonglishTheme {
        TodayScreen(state = TodayUiState.Feed(previewLessons, initialPage = 0), onRetry = {})
    }
}

/** Página "Você fez todas as lições novas", o ponto de parada com "Refazer lições". */
@Preview(name = "Lições novas esgotadas", showBackground = true)
@Preview(name = "Lições novas esgotadas, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun TodayEndPreview() {
    MoonglishTheme {
        TodayScreen(
            state = TodayUiState.Feed(previewDoneLessons, initialPage = previewDoneLessons.size, redo = previewRedo),
            onRetry = {},
            dailyGoal = DailyGoalProgress(completed = 2, goal = 3, dayMet = false),
            streak = 5,
        )
    }
}

/** Lição refeita depois de "Refazer lições": a página da lição com o selo "Concluída". */
@Preview(name = "Lição refeita", showBackground = true)
@Preview(name = "Lição refeita, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun TodayRedoLessonPreview() {
    MoonglishTheme(darkTheme = true) {
        LessonPage(
            lesson = previewRedo.first(),
            onNext = {},
            onPrevious = {},
            dailyGoal = DailyGoalProgress(completed = 2, goal = 3, dayMet = false),
            streak = StripStreak(5),
        )
    }
}

@Preview(name = "Carregando", showBackground = true)
@Composable
private fun TodayLoadingPreview() {
    MoonglishTheme { TodayScreen(state = TodayUiState.Loading, onRetry = {}) }
}

@Preview(name = "Vazio", showBackground = true)
@Composable
private fun TodayEmptyPreview() {
    MoonglishTheme { TodayScreen(state = TodayUiState.Empty, onRetry = {}) }
}

@Preview(name = "Erro", showBackground = true)
@Preview(name = "Erro, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun TodayErrorPreview() {
    MoonglishTheme { TodayScreen(state = TodayUiState.Error, onRetry = {}) }
}

@Preview(name = "Offline", showBackground = true)
@Composable
private fun TodayOfflinePreview() {
    MoonglishTheme { TodayScreen(state = TodayUiState.Offline, onRetry = {}) }
}
