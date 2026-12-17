package com.moonglish.app.feature.onboarding

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.onboarding.StoredOnboarding
import com.moonglish.app.data.reminder.ReminderHarness
import com.moonglish.app.data.reminder.ReminderSource
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.reminder.ReminderTestTags
import com.moonglish.app.feature.reminder.ReminderViewModel
import com.moonglish.app.feature.widget.AddWidgetRig
import com.moonglish.app.feature.widget.AddWidgetTestTags
import com.moonglish.app.feature.widget.WidgetOrigin
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.testing.OLD_LEARNER
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.progressDto
import com.moonglish.app.widget.WidgetSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Onboarding 03b, critério C1 (spec H3; estados.md, seções 6, 10 a 12; textos.md, S-43): a tela da S-43 e as folhas
 * por cima dela. Os três botões tonais do mesmo tamanho; a marca no lugar do botão (anunciada, sem toque); "Agora não"
 * vira "Continuar" e diz para onde leva; a S-42 e a S-21 abrem pela S-43 com os ViewModels do app e marcam só com a
 * confirmação; a recusa não marca nem mostra erro; os dois caminhos levam à S-45; a 200%, tudo alcançável.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class OnboardingHabitScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private fun clickLabel(tag: String): String? =
        composeRule
            .onNodeWithTag(tag)
            .fetchSemanticsNode()
            .config[SemanticsActions.OnClick]
            .label

    /** A tela sozinha, com o estado e a folha aberta que o teste muda. */
    private var habit by mutableStateOf(OnboardingUiState.Habit(goal = 2))
    private var open by mutableStateOf<HabitSlot?>(null)
    private var nexts = 0
    private var widgetTaps = 0
    private var reminderTaps = 0

    private fun showScreen(fontScale: Float = 1f) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    OnboardingHabitScreen(
                        state = habit,
                        openSheet = open,
                        onAddWidget = { widgetTaps++ },
                        onEnableReminder = { reminderTaps++ },
                        onNext = { nexts++ },
                        reducedMotion = true,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun nothingDoneShowsTheTitleThePreviewWithTheGoalAndThreeTonalButtonsOfTheSameSize() {
        showScreen()

        composeRule
            .onNodeWithTag(OnboardingHabitTestTags.TITLE)
            .assert(hasText(text(R.string.onboarding_habit_title)))
            .assert(isHeading())
            .assert(isFocused())
        composeRule.onNodeWithTag(OnboardingLumiTestTags.HABIT_BALLOON).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.onboarding_habit_bubble)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.onboarding_habit_body)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.onboarding_habit_preview_label)).assertIsDisplayed()
        // O Lumi é decorativo: fora do leitor de tela.
        composeRule.onNodeWithTag(OnboardingLumiTestTags.HABIT_STILL, useUnmergedTree = true).assert(
            SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription),
        )
        // A prévia: uma imagem só, com 0 e a meta escolhida.
        val goal = context.resources.getQuantityString(R.plurals.widget_goal_a11y, 2, 0, 2)
        composeRule
            .onNodeWithTag(OnboardingHabitTestTags.PREVIEW)
            .assertIsDisplayed()
        composeRule
            .onNode(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(text(R.string.onboarding_habit_preview_a11y, goal)),
                ),
            ).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))

        val buttons =
            listOf(
                OnboardingHabitTestTags.ADD_WIDGET to R.string.onboarding_habit_add_widget,
                OnboardingHabitTestTags.ENABLE_REMINDER to R.string.onboarding_habit_enable_reminder,
                OnboardingHabitTestTags.NEXT to R.string.onboarding_habit_skip,
            ).map { (tag, label) ->
                composeRule
                    .onNodeWithTag(tag)
                    .assertIsDisplayed()
                    .assert(hasText(text(label)))
                    .assert(hasClickAction())
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                    .getUnclippedBoundsInRoot()
            }
        // O mesmo peso: a mesma altura e a mesma largura, 48 dp ou mais, 8 dp entre eles.
        buttons.forEach {
            assertEquals(buttons[0].height, it.height)
            assertEquals(buttons[0].width, it.width)
            assertTrue(it.height >= 48.dp)
        }
        assertEquals(8.dp, buttons[1].top - buttons[0].bottom)
        assertEquals(8.dp, buttons[2].top - buttons[1].bottom)
        // Com a fonte padrão, os botões ficam no pé da tela, sem rolar.
        val screen = composeRule.onNodeWithTag(OnboardingHabitTestTags.SCREEN).getUnclippedBoundsInRoot()
        assertTrue(buttons[2].bottom <= screen.bottom)
        assertEquals(text(R.string.onboarding_habit_next_click_label), clickLabel(OnboardingHabitTestTags.NEXT))
        composeRule.onNodeWithTag(OnboardingHabitTestTags.WIDGET_DONE).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.REMINDER_DONE).assertDoesNotExist()
    }

    @Test
    fun theButtonsCallTheirActionsAndNotNowGoesOn() {
        showScreen()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.ADD_WIDGET).performClick()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.ENABLE_REMINDER).performClick()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(1, 1, 1), listOf(widgetTaps, reminderTaps, nexts))
    }

    @Test
    fun theWidgetDoneTurnsItsButtonIntoAnAnnouncedMarkAndNotNowIntoContinue() {
        showScreen()
        habit = habit.copy(widgetDone = true)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(OnboardingHabitTestTags.ADD_WIDGET).assertDoesNotExist()
        composeRule
            .onNodeWithTag(OnboardingHabitTestTags.WIDGET_DONE)
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(text(R.string.onboarding_habit_widget_done_a11y)),
                ),
            ).assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
        composeRule.onNodeWithText(text(R.string.onboarding_habit_widget_done), useUnmergedTree = true).assertIsDisplayed()
        assertTrue(composeRule.onNodeWithTag(OnboardingHabitTestTags.WIDGET_DONE).getUnclippedBoundsInRoot().height >= 48.dp)
        // O outro continua disponível; "Agora não" vira "Continuar", com o mesmo destino dito.
        composeRule.onNodeWithTag(OnboardingHabitTestTags.ENABLE_REMINDER).assert(hasText(text(R.string.onboarding_habit_enable_reminder)))
        composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).assert(hasText(text(R.string.onboarding_habit_continue)))
        assertEquals(text(R.string.onboarding_habit_next_click_label), clickLabel(OnboardingHabitTestTags.NEXT))
    }

    @Test
    fun bothDoneShowTwoMarksAndContinue() {
        habit = OnboardingUiState.Habit(goal = 3, widgetDone = true, reminderDone = true)
        showScreen()

        composeRule.onNodeWithTag(OnboardingHabitTestTags.WIDGET_DONE).assertIsDisplayed()
        composeRule
            .onNodeWithTag(OnboardingHabitTestTags.REMINDER_DONE)
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(text(R.string.onboarding_habit_reminder_done_a11y)),
                ),
            ).assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).assert(hasText(text(R.string.onboarding_habit_continue))).performClick()
        composeRule.waitForIdle()
        assertEquals(1, nexts)
    }

    @Test
    fun theMarkWaitsForTheSheetToCloseAndTheFocusGoesBackToIt() {
        open = HabitSlot.REMINDER
        showScreen()
        habit = habit.copy(reminderDone = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.ENABLE_REMINDER).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).assert(hasText(text(R.string.onboarding_habit_skip)))

        open = null
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(OnboardingHabitTestTags.REMINDER_DONE).assertIsDisplayed().assert(isFocused())
        composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).assert(hasText(text(R.string.onboarding_habit_continue)))
    }

    @Test
    fun aSheetClosedWithNothingDoneLeavesTheScreenAsItWasWithTheFocusOnTheButton() {
        open = HabitSlot.WIDGET
        showScreen()
        open = null
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(OnboardingHabitTestTags.ADD_WIDGET).assertIsDisplayed().assert(isFocused())
        composeRule.onNodeWithTag(OnboardingHabitTestTags.WIDGET_DONE).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).assert(hasText(text(R.string.onboarding_habit_skip)))
    }

    @Test
    fun atTwiceTheFontEverythingIsReachableByScrolling() {
        habit = OnboardingUiState.Habit(goal = 3, reminderDone = true)
        showScreen(fontScale = 2f)

        listOf(
            OnboardingHabitTestTags.TITLE,
            OnboardingHabitTestTags.PREVIEW,
            OnboardingHabitTestTags.ADD_WIDGET,
            OnboardingHabitTestTags.REMINDER_DONE,
            OnboardingHabitTestTags.NEXT,
        ).forEach { tag ->
            composeRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
        }
        val next = composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).getUnclippedBoundsInRoot()
        val screen = composeRule.onNodeWithTag(OnboardingHabitTestTags.SCREEN).getUnclippedBoundsInRoot()
        assertTrue("o último botão inteiro na tela depois de rolar", next.bottom <= screen.bottom)
        assertTrue(next.height >= 48.dp)
    }

    // A S-43 no app: a S-42 e a S-21 pelos ViewModels de verdade, com o sistema falso.

    private lateinit var vm: OnboardingViewModel
    private lateinit var widgets: AddWidgetRig
    private lateinit var reminder: ReminderViewModel
    private lateinit var reminderRig: ReminderHarness.Rig
    private var permissionGranted = true

    private fun openHabitInTheApp(access: ReminderHarness.FakeAccess = ReminderHarness.FakeAccess()) {
        val rig =
            OnboardingRig().apply {
                sessions.stored = OLD_LEARNER
                store.stored = StoredOnboarding()
                api.progressResponse = { progressDto(cefrLevel = "A2", completed = false) }
                api.settingsResponse = { progressDto(cefrLevel = "A2", completed = true) }
            }
        vm = rig.viewModel()
        widgets = AddWidgetRig()
        reminderRig = ReminderHarness.rig(access = access)
        reminder = ReminderViewModel(reminderRig.repository, access)
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            val placementTest by vm.placementTest.collectAsStateWithLifecycle()
            val snackbar = remember { SnackbarHostState() }
            MoonglishTheme {
                OnboardingHabitHost(
                    state = state,
                    actions = vm,
                    snackbarHostState = snackbar,
                    reminderViewModel = reminder,
                    addWidgetViewModel = widgets.viewModel,
                    notificationRationale = { false },
                    notificationPermission = {
                        if (permissionGranted) {
                            access.allowed = true
                            access.needsRequest = false
                        }
                        reminder.onPermissionResult(permissionGranted, false)
                    },
                    openSettings = {},
                ) { sheets ->
                    OnboardingFlow(
                        state = state,
                        placementTest = placementTest,
                        actions = vm,
                        privacyPolicyUrl = "https://example.com/privacidade",
                        linkOpener = { LinkOpenResult.CUSTOM_TAB },
                        habitSheets = sheets,
                        snackbarHostState = snackbar,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_START).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.SCREEN).assertIsDisplayed()
    }

    @Test
    fun addWidgetOpensTheWidgetSheetAndMarksOnlyAfterTheSystemConfirmsAndTheSheetCloses() {
        openHabitInTheApp()

        composeRule.onNodeWithTag(OnboardingHabitTestTags.ADD_WIDGET).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AddWidgetTestTags.SHEET).assertIsDisplayed()
        assertEquals(
            WidgetOrigin.ONBOARDING,
            widgets.viewModel.uiState.value.sheet
                ?.origin,
        )

        composeRule.onNodeWithTag(AddWidgetTestTags.addButton(WidgetSize.SMALL)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(WidgetSize.SMALL), widgets.widgets.requests)
        // Pedido aberto e ainda sem a confirmação do sistema: nada marcado.
        assertEquals(OnboardingUiState.Habit(goal = 3), vm.uiState.value)

        widgets.widgets.onScreen = true
        widgets.pinned.tryEmit(WidgetSize.SMALL)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AddWidgetTestTags.DONE).assertIsDisplayed()
        assertEquals(OnboardingUiState.Habit(goal = 3, widgetDone = true), vm.uiState.value)
        // A marca espera a folha fechar.
        composeRule.onNodeWithTag(OnboardingHabitTestTags.WIDGET_DONE).assertDoesNotExist()

        composeRule.onNodeWithTag(AddWidgetTestTags.DONE_CLOSE).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AddWidgetTestTags.SHEET).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.WIDGET_DONE).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.ENABLE_REMINDER).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).assert(hasText(text(R.string.onboarding_habit_continue)))
    }

    @Test
    fun aWidgetSheetClosedWithoutConfirmationMarksNothingAndShowsNoError() {
        openHabitInTheApp()

        composeRule.onNodeWithTag(OnboardingHabitTestTags.ADD_WIDGET).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(AddWidgetTestTags.addButton(WidgetSize.MEDIUM)).performClick()
        composeRule.waitForIdle()
        // O aluno cancelou o pedido do sistema e fechou a folha.
        composeRule.runOnUiThread { widgets.viewModel.onSheetDismiss() }
        composeRule.waitForIdle()

        assertEquals(OnboardingUiState.Habit(goal = 3), vm.uiState.value)
        composeRule.onNodeWithTag(OnboardingHabitTestTags.ADD_WIDGET).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).assert(hasText(text(R.string.onboarding_habit_skip)))
        composeRule.onNodeWithText(text(R.string.notifications_schedule_error)).assertDoesNotExist()
    }

    @Test
    fun enableReminderOpensTheReminderSheetAndMarksWhenItComesBackOn() {
        openHabitInTheApp()

        composeRule.onNodeWithTag(OnboardingHabitTestTags.ENABLE_REMINDER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.SHEET).assertIsDisplayed()
        assertEquals(
            ReminderSource.ONBOARDING,
            reminder.uiState.value.sheet
                ?.source,
        )

        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).performClick()
        composeRule.waitForIdle()

        assertTrue(reminder.uiState.value.enabled)
        composeRule.onNodeWithTag(ReminderTestTags.SHEET).assertDoesNotExist()
        assertEquals(OnboardingUiState.Habit(goal = 3, reminderDone = true), vm.uiState.value)
        composeRule.onNodeWithTag(OnboardingHabitTestTags.REMINDER_DONE).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.ADD_WIDGET).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).assert(hasText(text(R.string.onboarding_habit_continue)))
        // A marca é a confirmação: a mensagem curta da casca já foi consumida e não aparece depois, em Hoje.
        assertEquals(null, reminder.uiState.value.confirmation)
    }

    @Test
    fun aDeniedPermissionMarksNothingAndTheHabitScreenShowsNoError() {
        permissionGranted = false
        openHabitInTheApp(ReminderHarness.FakeAccess(allowed = false, needsRequest = true))

        composeRule.onNodeWithTag(OnboardingHabitTestTags.ENABLE_REMINDER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).performClick()
        composeRule.waitForIdle()
        // A S-21 mostra a própria recusa (o aviso de bloqueado); a S-43 continua como estava.
        assertEquals(
            true,
            reminder.uiState.value.sheet
                ?.denied,
        )
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_LATER).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ReminderTestTags.SHEET).assertDoesNotExist()
        assertEquals(OnboardingUiState.Habit(goal = 3), vm.uiState.value)
        composeRule.onNodeWithTag(OnboardingHabitTestTags.ENABLE_REMINDER).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.REMINDER_DONE).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).assert(hasText(text(R.string.onboarding_habit_skip)))
    }

    @Test
    fun notNowGoesToHowItWorks() {
        openHabitInTheApp()

        composeRule.onNodeWithTag(OnboardingHabitTestTags.NEXT).performClick()
        composeRule.waitForIdle()

        assertEquals(OnboardingUiState.HowItWorks, vm.uiState.value)
        composeRule.onNodeWithTag(HowItWorksTestTags.SCREEN).assertIsDisplayed()
    }
}
