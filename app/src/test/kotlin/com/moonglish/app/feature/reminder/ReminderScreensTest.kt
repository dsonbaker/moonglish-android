package com.moonglish.app.feature.reminder

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.analytics.ReminderEvents
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.reminder.OfferStage
import com.moonglish.app.data.reminder.ReminderHarness
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import com.moonglish.app.data.reminder.ReminderRules
import com.moonglish.app.data.reminder.ReminderSource
import com.moonglish.app.data.reminder.ReminderState
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.account.AccountScreen
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.today.LessonCompletedTestTags
import com.moonglish.app.feature.today.LessonPage
import com.moonglish.app.feature.today.TodayLesson
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.navigation.MoonglishApp
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.fakeLessonFeedViewModel
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalTime

/**
 * Ticket 04 do Progresso diário, critério C3: as telas do lembrete. Card na S-11 abaixo de "Meta do dia
 * cumprida" (L9); S-21 com a hora sugerida; POST_NOTIFICATIONS só no toque em "Ativar lembrete" do
 * Android 13+, nunca na abertura; recusa com aviso e atalho para os ajustes; "Notificações" na Conta com
 * o estado; S-20 liga, desliga e muda o horário, e com o bloqueio mostra o aviso e "Abrir ajustes" (S-38).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ReminderScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
    private val seven30 = LocalTime.of(19, 30)

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    /** A hora como o celular mostra ("19:30" em 24 h). */
    private fun clock(time: LocalTime): String = formatReminderTime(context, time)

    @Before
    fun setUp() {
        // Celular em 24 h, como o padrão do Brasil: a hora aparece "19:30".
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
    }

    private fun finishedSession(dailyGoal: DailyGoalOutcome) =
        LessonStageState(
            lessonId = detail.id,
            durationMs = 6_000,
            visitId = "visita-1",
            clipStatus = ClipStatus.Ready,
            started = true,
            stage3Available = true,
            exercise =
                ExerciseProgress(
                    index = 1,
                    total = 2,
                    attemptNumber = 2,
                    phase = ExercisePhase.FINISHED,
                    result = LessonResult(correctCount = 2, total = 2),
                    xpEarned = 20,
                ),
            dailyGoal = dailyGoal,
        )

    private fun showS11(
        dailyGoal: DailyGoalOutcome,
        slot: ReminderCardSlot,
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme(darkTheme = true) {
                    LessonPage(
                        lesson = lesson,
                        onNext = {},
                        onPrevious = null,
                        detail = LessonDetailState.Loaded(detail),
                        isActive = true,
                        session = finishedSession(dailyGoal),
                        haptics = {},
                        onNextLesson = {},
                        dailyGoal =
                            DailyGoalProgress(
                                completed = dailyGoal.completedToday,
                                goal = dailyGoal.goal,
                                dayMet = dailyGoal.metNow,
                            ),
                        reminder = slot,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** O app inteiro com o lembrete do teste, o pedido de permissão e os ajustes falsos. */
    private class Shell(
        val viewModel: ReminderViewModel,
        val rig: ReminderHarness.Rig,
        val access: ReminderHarness.FakeAccess,
    ) {
        var requests = 0
        var settingsOpened = 0

        /** O que o sistema responde ao pedido (S-30). */
        var grant = false
    }

    private fun showApp(
        access: ReminderHarness.FakeAccess,
        stored: ReminderState = ReminderState(),
    ): Shell {
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val rig = rig(stored = stored, access = access)
        val shell = Shell(ReminderViewModel(rig.repository, access), rig, access)
        val todayViewModel = TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor())
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        val lessonViewModel = fakeLessonFeedViewModel()
        composeRule.setContent {
            MoonglishTheme {
                MoonglishApp(
                    privacyPolicyUrl = "https://moonglish.example/privacidade",
                    todayViewModel = todayViewModel,
                    consentViewModel = consentViewModel,
                    lessonViewModel = lessonViewModel,
                    reminderViewModel = shell.viewModel,
                    notificationPermission = {
                        shell.requests++
                        access.needsRequest = false
                        access.allowed = shell.grant
                        shell.viewModel.onPermissionResult(shell.grant)
                    },
                    openNotificationSettings = { shell.settingsOpened++ },
                )
            }
        }
        composeRule.waitForIdle()
        return shell
    }

    private fun openNotifications() {
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(ReminderTestTags.ACCOUNT_ROW).performScrollTo().performClick()
        composeRule.onNodeWithTag(ReminderTestTags.NOTIFICATIONS).assertIsDisplayed()
    }

    /** O campo editável de hora ou de minuto do `TimeInput` da S-21. */
    private fun sheetTime(value: String) = hasText(value) and hasSetTextAction() and hasAnyAncestor(hasTestTag(ReminderTestTags.SHEET_TIME))

    // Card da S-11 (L9)

    @Test
    fun theCardSitsBelowGoalMetWhenBothAppear() {
        var enabled = 0
        var later = 0
        showS11(
            DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, reminderOffer = seven30),
            ReminderCardSlot(time = seven30, onEnable = { enabled++ }, onLater = { later++ }),
        )

        val title = composeRule.onNodeWithTag(LessonCompletedTestTags.TITLE).assert(hasText(text(R.string.done_goal_met_title)))
        val card = composeRule.onNodeWithTag(ReminderTestTags.CARD).performScrollTo().assertIsDisplayed()
        assertTrue(card.getUnclippedBoundsInRoot().top >= title.getUnclippedBoundsInRoot().bottom)
        composeRule.onNode(hasText(text(R.string.done_reminder_title)) and isHeading()).assertExists()
        composeRule.onNode(hasText(text(R.string.done_reminder_body, "19:30"))).assertExists()

        composeRule
            .onNodeWithTag(ReminderTestTags.CARD_ENABLE)
            .assert(hasText(text(R.string.done_reminder_enable)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()
        composeRule
            .onNodeWithTag(ReminderTestTags.CARD_LATER)
            .assert(hasText(text(R.string.done_reminder_later)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()
        assertEquals(1 to 1, enabled to later)
    }

    @Test
    fun theCardOnlyShowsOnTheCompletionThatOpensItAndFitsLargeFont() {
        val slot = ReminderCardSlot(time = seven30, onEnable = {}, onLater = {})
        showS11(DailyGoalOutcome(completedToday = 1, goal = 3, metNow = false, reminderOffer = seven30), slot, fontScale = 2f)

        // Com fonte em 200%, os botões empilham e cabem.
        composeRule.onNodeWithTag(ReminderTestTags.CARD_ENABLE).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(ReminderTestTags.CARD_LATER).performScrollTo().assertIsDisplayed()
        val enable = composeRule.onNodeWithTag(ReminderTestTags.CARD_ENABLE).getUnclippedBoundsInRoot()
        val later = composeRule.onNodeWithTag(ReminderTestTags.CARD_LATER).getUnclippedBoundsInRoot()
        assertTrue("empilhados com fonte grande", later.top >= enable.bottom)
    }

    /** O rótulo do botão [tag] numa linha só, sem cortar: o botão não ficou espremido. */
    private fun assertLabelFits(
        tag: String,
        label: String,
    ) {
        val node =
            composeRule
                .onNode(hasText(label) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
                .fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val layout = layouts.single()
        assertEquals("$label numa linha", 1, layout.lineCount)
        assertFalse("$label com reticências", layout.isLineEllipsized(0))
        assertFalse("$label cortado embaixo", layout.didOverflowHeight)
        // A largura que o rótulo ganhou cabe o texto inteiro (a de uma linha sem limite).
        val needed = kotlin.math.ceil(layout.multiParagraph.intrinsics.maxIntrinsicWidth).toInt()
        assertTrue("$label espremido: $needed > ${layout.size.width}", needed <= layout.size.width)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    // Medida de texto de verdade, como nos outros testes de fonte grande.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun withFontAt130PercentOn360dpTheCardButtonsWrapWithoutSqueezing() {
        val slot = ReminderCardSlot(time = seven30, onEnable = {}, onLater = {})
        showS11(DailyGoalOutcome(completedToday = 1, goal = 3, metNow = false, reminderOffer = seven30), slot, fontScale = 1.3f)

        composeRule.onNodeWithTag(ReminderTestTags.CARD_ENABLE).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(ReminderTestTags.CARD_LATER).performScrollTo().assertIsDisplayed()
        assertLabelFits(ReminderTestTags.CARD_ENABLE, text(R.string.done_reminder_enable))
        assertLabelFits(ReminderTestTags.CARD_LATER, text(R.string.done_reminder_later))
        val card = composeRule.onNodeWithTag(ReminderTestTags.CARD).getUnclippedBoundsInRoot()
        val enable = composeRule.onNodeWithTag(ReminderTestTags.CARD_ENABLE).getUnclippedBoundsInRoot()
        val later = composeRule.onNodeWithTag(ReminderTestTags.CARD_LATER).getUnclippedBoundsInRoot()
        // Os dois dentro do card, sem se sobrepor: lado a lado ou um embaixo do outro.
        listOf(enable, later).forEach { assertTrue("dentro do card", it.left >= card.left && it.right <= card.right) }
        assertTrue("sem sobrepor", later.left >= enable.right || later.top >= enable.bottom)
        composeRule.onNodeWithTag(ReminderTestTags.CARD_ENABLE).assertHeightIsAtLeast(MoonglishSize.touchMin)
        composeRule.onNodeWithTag(ReminderTestTags.CARD_LATER).assertHeightIsAtLeast(MoonglishSize.touchMin)
    }

    /** A S-11 da 2ª conclusão com o card do lembrete de verdade (ViewModel e repositório do teste). */
    private fun showS11WithReminder(
        viewModel: ReminderViewModel,
        session: () -> LessonStageState?,
    ) {
        composeRule.setContent {
            val ui by viewModel.uiState.collectAsState()
            val slot =
                ui.cardTime?.let { time ->
                    ReminderCardSlot(
                        time = time,
                        onEnable = { viewModel.openSheet(ReminderSource.LESSON_CARD, time) },
                        onLater = { viewModel.onCardLater(ReminderSource.LESSON_CARD) },
                        onLeave = viewModel::onCardLeft,
                    )
                }
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = session(),
                    haptics = {},
                    onNextLesson = {},
                    reminder = slot,
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun leavingTheS11WithoutAnsweringTheCardCountsAsLater() {
        val access = ReminderHarness.FakeAccess(allowed = true)
        val rig = rig(access = access)
        val viewModel = ReminderViewModel(rig.repository, access)
        val offer = rig.repository.run { recordCompletion() ?: recordCompletion() }
        var session by mutableStateOf<LessonStageState?>(
            finishedSession(DailyGoalOutcome(completedToday = 2, goal = 3, metNow = false, reminderOffer = offer)),
        )
        showS11WithReminder(viewModel) { session }
        composeRule.onNodeWithTag(ReminderTestTags.CARD).performScrollTo().assertIsDisplayed()

        // Deslizou para a próxima lição: a página fica inativa e perde a sessão, sem tocar no card (L28).
        session = null
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ReminderTestTags.CARD).assertDoesNotExist()
        assertEquals(OfferStage.DECLINED, rig.store.stored.offer)
        assertEquals(today.toString(), rig.store.stored.declinedOn)
        // A oferta única de quem tocou "Agora não": em outro dia, na página "Meta do dia cumprida".
        assertTrue(ReminderRules.reofferVisible(rig.store.stored, today.plusDays(1)))
    }

    @Test
    fun laterOnTheCardIsOneDeclineEvenWhenThePageIsLeftAfterwards() {
        val access = ReminderHarness.FakeAccess(allowed = true)
        val rig = rig(access = access)
        val viewModel = ReminderViewModel(rig.repository, access)
        val offer = rig.repository.run { recordCompletion() ?: recordCompletion() }
        var session by mutableStateOf<LessonStageState?>(
            finishedSession(DailyGoalOutcome(completedToday = 2, goal = 3, metNow = false, reminderOffer = offer)),
        )
        showS11WithReminder(viewModel) { session }

        composeRule.onNodeWithTag(ReminderTestTags.CARD_LATER).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.CARD).assertDoesNotExist()
        session = null
        composeRule.waitForIdle()

        // Uma recusa só: a oferta única continua de pé para outro dia.
        assertEquals(OfferStage.DECLINED, rig.store.stored.offer)
        assertTrue(ReminderRules.reofferVisible(rig.store.stored, today.plusDays(1)))
    }

    @Test
    fun withoutTheOfferTheS11HasNoCard() {
        showS11(
            DailyGoalOutcome(completedToday = 1, goal = 3, metNow = false),
            ReminderCardSlot(time = seven30, onEnable = {}, onLater = {}),
        )

        composeRule.onNodeWithTag(LessonCompletedTestTags.TITLE).assertIsDisplayed()
        composeRule.onNodeWithTag(ReminderTestTags.CARD).assertDoesNotExist()
    }

    // S-21 e o pedido de permissão

    @Test
    fun theSheetOpensWithTheSuggestedTimeAndNoPermissionRequestOnFirstOpen() {
        val shell = showApp(ReminderHarness.FakeAccess(allowed = false, needsRequest = true))
        // Abrir o app não pede nada (OB-02).
        assertEquals(0, shell.requests)

        composeRule.runOnIdle { shell.viewModel.openSheet(ReminderSource.LESSON_CARD, seven30) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ReminderTestTags.SHEET_TITLE).assert(hasText(text(R.string.reminder_title))).assert(isHeading())
        composeRule.onNode(hasText(text(R.string.reminder_body))).assertIsDisplayed()
        composeRule.onNode(sheetTime("19")).assertExists()
        composeRule.onNode(sheetTime("30")).assertExists()
        composeRule
            .onNodeWithTag(ReminderTestTags.SHEET_ENABLE)
            .assert(hasText(text(R.string.reminder_enable)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
        composeRule
            .onNodeWithTag(ReminderTestTags.SHEET_LATER)
            .assert(hasText(text(R.string.reminder_later)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
        assertEquals(0, shell.requests)
    }

    @Test
    fun onAndroid13TheRequestComesOnlyFromEnableAndAGrantTurnsTheReminderOn() {
        val shell = showApp(ReminderHarness.FakeAccess(allowed = false, needsRequest = true))
        shell.grant = true
        composeRule.runOnIdle { shell.viewModel.openSheet(ReminderSource.LESSON_CARD, seven30) }
        composeRule.waitForIdle()
        assertEquals(0, shell.requests)

        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).performClick()
        composeRule.waitForIdle()

        assertEquals(1, shell.requests)
        assertEquals(true, shell.rig.store.stored.enabled)
        assertEquals("19:30", shell.rig.store.stored.time)
        composeRule.onNodeWithTag(ReminderTestTags.SHEET).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.reminder_enabled_confirm, "19:30")).assertIsDisplayed()
    }

    @Test
    fun belowAndroid13EnableTurnsTheReminderOnWithoutAnyRequest() {
        val shell = showApp(ReminderHarness.FakeAccess(allowed = true, needsRequest = false))
        composeRule.runOnIdle { shell.viewModel.openSheet(ReminderSource.GOAL_PAGE, seven30) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).performClick()
        composeRule.waitForIdle()

        assertEquals(0, shell.requests)
        assertEquals(true, shell.rig.store.stored.enabled)
        assertEquals(OfferStage.CLOSED, shell.rig.store.stored.offer)
    }

    @Test
    fun aDenialShowsTheNoticeAndTheShortcutToSettings() {
        val shell = showApp(ReminderHarness.FakeAccess(allowed = false, needsRequest = true))
        shell.grant = false
        composeRule.runOnIdle { shell.viewModel.openSheet(ReminderSource.LESSON_CARD, seven30) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).performClick()
        composeRule.waitForIdle()

        assertEquals(1, shell.requests)
        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.reminder_denied_body))).assertIsDisplayed()
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).assertDoesNotExist()
        composeRule
            .onNodeWithTag(ReminderTestTags.OPEN_SETTINGS)
            .assert(hasText(text(R.string.notifications_open_settings)))
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .performClick()
        assertEquals(1, shell.settingsOpened)
        assertEquals(false, shell.rig.store.stored.enabled)
        assertEquals(listOf(ReminderEvents.REMINDER_PERMISSION_DENIED), shell.rig.events.names)

        // Permitido nos ajustes e de volta ao app: a S-21 volta para a escolha da hora.
        shell.access.allowed = true
        composeRule.runOnIdle { shell.viewModel.refresh() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).assertIsDisplayed()
    }

    @Test
    fun aBlockedPhoneShowsTheNoticeWithoutAnySystemPrompt() {
        // Já negado antes (ou bloqueado no Android 12): o sistema não mostra pedido (L5).
        val shell = showApp(ReminderHarness.FakeAccess(allowed = false, needsRequest = false))
        composeRule.runOnIdle { shell.viewModel.openSheet(ReminderSource.LESSON_CARD, seven30) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).performClick()
        composeRule.waitForIdle()

        assertEquals(0, shell.requests)
        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertIsDisplayed()
    }

    // Conta

    @Test
    fun accountShowsNotificationsWithItsState() {
        var value by mutableStateOf<NotificationsValue>(NotificationsValue.Off)
        var opened = 0
        composeRule.setContent {
            MoonglishTheme {
                AccountScreen(
                    dailyGoal = 1,
                    onDailyGoalChange = {},
                    analyticsEnabled = false,
                    onAnalyticsToggle = {},
                    onOpenPrivacyPolicy = {},
                    onSeeTodayLessons = {},
                    notifications = value,
                    onOpenNotifications = { opened++ },
                )
            }
        }

        val row =
            composeRule
                .onNodeWithTag(ReminderTestTags.ACCOUNT_ROW)
                .performScrollTo()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assertHeightIsAtLeast(MoonglishSize.touchMin)
        row.assert(hasText(text(R.string.account_notifications_title)) and hasText(text(R.string.account_notifications_off)))

        value = NotificationsValue.On(seven30)
        composeRule.waitForIdle()
        row.assert(hasText(text(R.string.account_notifications_on, clock(seven30))))

        value = NotificationsValue.Blocked
        composeRule.waitForIdle()
        row.assert(hasText(text(R.string.account_notifications_blocked)))

        row.performClick()
        assertEquals(1, opened)
    }

    // S-20

    @Test
    fun settingsTurnsTheReminderOnAndOffAndChangesTheTime() {
        val shell = showApp(ReminderHarness.FakeAccess(allowed = true, needsRequest = false))
        openNotifications()
        composeRule.onNode(hasText(text(R.string.notifications_title)) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithTag(ReminderTestTags.NOTIFICATIONS_BACK).assert(hasContentDescription(text(R.string.notifications_back_a11y)))
        composeRule.onNodeWithTag(ReminderTestTags.DELAY_NOTE).assert(hasText(text(R.string.notifications_delay_note)))
        val toggle =
            composeRule
                .onNodeWithTag(ReminderTestTags.TOGGLE)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
                .assertHeightIsAtLeast(MoonglishSize.touchMin)
                .assertIsOff()
        composeRule.onNodeWithTag(ReminderTestTags.TIME_ROW).assertDoesNotExist()

        // Ligar com a permissão já dada: liga na hora, com a hora proposta (18:00 agora, sem sugestão).
        toggle.performClick()
        composeRule.waitForIdle()
        toggle.assertIsOn()
        assertEquals(true, shell.rig.store.stored.enabled)
        assertEquals("18:00", shell.rig.store.stored.time)

        // Horário: o seletor do M3 abre com a hora atual; trocar para digitar e salvar reagenda.
        composeRule.onNodeWithTag(ReminderTestTags.TIME_ROW).assert(hasText(clock(LocalTime.of(18, 0)))).performClick()
        composeRule.onNode(hasText(text(R.string.notifications_time_dialog_title))).assertIsDisplayed()
        composeRule
            .onNodeWithTag(ReminderTestTags.TIME_MODE)
            .assert(hasContentDescription(text(R.string.notifications_time_mode_keyboard)))
            .performClick()
        composeRule.onNodeWithTag(ReminderTestTags.TIME_MODE).assert(hasContentDescription(text(R.string.notifications_time_mode_clock)))
        composeRule.onNodeWithTag(ReminderTestTags.TIME_SAVE).assert(hasText(text(R.string.notifications_time_save))).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.TIME_DIALOG).assertDoesNotExist()
        composeRule.runOnIdle { shell.viewModel.onTimeChange(LocalTime.of(21, 0)) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.TIME_ROW).assert(hasText(clock(LocalTime.of(21, 0))))
        assertEquals("21:00", shell.rig.store.stored.time)

        // Desligar: na hora, sem confirmação.
        toggle.performClick()
        composeRule.waitForIdle()
        toggle.assertIsOff()
        assertEquals(false, shell.rig.store.stored.enabled)
        composeRule.onNodeWithTag(ReminderTestTags.TIME_ROW).assertDoesNotExist()

        // Voltar leva à Conta, com o estado novo.
        composeRule.onNodeWithTag(ReminderTestTags.NOTIFICATIONS_BACK).performClick()
        composeRule.onNodeWithTag(ReminderTestTags.ACCOUNT_ROW).performScrollTo().assert(hasText(text(R.string.account_notifications_off)))
    }

    @Test
    fun settingsWithoutThePermissionOpensTheSheetFirst() {
        val shell = showApp(ReminderHarness.FakeAccess(allowed = false, needsRequest = true))
        openNotifications()
        assertEquals(0, shell.requests)

        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).performClick()
        composeRule.waitForIdle()

        // A S-21 abre por cima da S-20; o pedido do sistema só sai no "Ativar lembrete".
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_TITLE).assertIsDisplayed()
        assertEquals(0, shell.requests)
        // Fechar a S-21 vinda da S-20 não é recusa de oferta.
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_LATER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.SHEET).assertDoesNotExist()
        assertEquals(OfferStage.WAITING, shell.rig.store.stored.offer)
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsOff()
    }

    @Test
    fun aBlockedPhoneShowsTheNoticeAndOpenSettingsOnS20() {
        val shell =
            showApp(
                ReminderHarness.FakeAccess(allowed = false, needsRequest = true),
                stored = ReminderState(enabled = true, time = "19:30", enabledOn = today.toString(), permissionAsked = true),
            )
        openNotifications()

        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.notifications_blocked_body))).assertIsDisplayed()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsNotEnabled().assertIsOff()
        composeRule.onNodeWithTag(ReminderTestTags.TIME_ROW).assertDoesNotExist()
        composeRule.onNodeWithTag(ReminderTestTags.DELAY_NOTE).assertDoesNotExist()
        composeRule.onNodeWithTag(ReminderTestTags.OPEN_SETTINGS).performClick()
        assertEquals(1, shell.settingsOpened)

        // Permitido nos ajustes: de volta, o aviso some e o interruptor funciona desligado, para o aluno ligar
        // (estados.md seção 11, 04d).
        shell.access.allowed = true
        shell.access.needsRequest = false
        composeRule.runOnIdle { shell.viewModel.refresh() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertDoesNotExist()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsEnabled().assertIsOff()
        composeRule.onNodeWithTag(ReminderTestTags.TIME_ROW).assertDoesNotExist()
        assertEquals(false, shell.rig.store.stored.enabled)
        assertTrue(
            shell.rig.events.names
                .none { it == ReminderEvents.REMINDER_DISABLED },
        )
        // Ligar de novo volta ao horário guardado.
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsOn()
        composeRule.onNodeWithTag(ReminderTestTags.TIME_ROW).assert(hasText(clock(seven30)))
    }

    @Test
    fun aSchedulingErrorKeepsTheReminderOffAndSaysWhatToDo() {
        val scheduler = ReminderHarness.RecordingScheduler()
        val access = ReminderHarness.FakeAccess(allowed = true)
        val rig = rig(scheduler = scheduler, access = access)
        val viewModel = ReminderViewModel(rig.repository, access)
        scheduler.refuse = true
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val todayViewModel = TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor())
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        val lessonViewModel = fakeLessonFeedViewModel()
        composeRule.setContent {
            MoonglishTheme {
                MoonglishApp(
                    privacyPolicyUrl = "https://moonglish.example/privacidade",
                    todayViewModel = todayViewModel,
                    consentViewModel = consentViewModel,
                    lessonViewModel = lessonViewModel,
                    reminderViewModel = viewModel,
                    notificationPermission = {},
                    openNotificationSettings = {},
                )
            }
        }
        openNotifications()

        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsOff()
        composeRule.onNodeWithText(text(R.string.notifications_schedule_error)).assertIsDisplayed()
        assertEquals(false, rig.store.stored.enabled)
    }
}
