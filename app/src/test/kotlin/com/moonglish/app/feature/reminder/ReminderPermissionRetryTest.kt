package com.moonglish.app.feature.reminder

import android.content.Context
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.analytics.ReminderEvents
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.reminder.OfferStage
import com.moonglish.app.data.reminder.ReminderHarness
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import com.moonglish.app.data.reminder.ReminderRules
import com.moonglish.app.data.reminder.ReminderSource
import com.moonglish.app.data.reminder.ReminderState
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.navigation.MoonglishApp
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.fakeLessonFeedViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalTime

/**
 * Ticket 04 do Progresso diário, subtarefa d, critério C2 (estados.md seção 12): no Android 13+, depois de
 * 1 recusa, um novo toque em "Ativar lembrete" (S-21 ou S-20) chama o pedido do sistema de novo; só quando
 * o sistema não mostra mais o pedido (2 recusas) o app vai direto ao aviso de bloqueado.
 * `reminder_permission_denied` sai nos dois casos (L5), e o card de oferta não volta depois de negar (Q7).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ReminderPermissionRetryTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int): String = context.getString(id)

    @Before
    fun setUp() {
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
    }

    /** O sistema falso do Android 13+: o pedido, a resposta e o `shouldShowRequestPermissionRationale`. */
    private class AndroidSystem(
        val access: ReminderHarness.FakeAccess,
    ) {
        var requests = 0

        /** O que o próximo pedido responde. */
        var grant = false

        /** Se o sistema ainda mostra o pedido num novo toque (depois de 1 recusa sim, depois de 2 não). */
        var rationale = false

        /** O pedido do sistema: conta as recusas como o Android 13+ (a 2ª encerra os pedidos). */
        fun answer(): Boolean {
            requests++
            if (grant) {
                access.allowed = true
                access.needsRequest = false
            } else {
                rationale = requests == 1
            }
            return grant
        }
    }

    private class Shell(
        val viewModel: ReminderViewModel,
        val rig: ReminderHarness.Rig,
        val system: AndroidSystem,
    )

    private fun showApp(stored: ReminderState = ReminderState()): Shell {
        val access = ReminderHarness.FakeAccess(allowed = false, needsRequest = true)
        val system = AndroidSystem(access)
        val rig = rig(stored = stored, access = access)
        val viewModel = ReminderViewModel(rig.repository, access)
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
                    notificationRationale = { system.rationale },
                    notificationPermission = {
                        val granted = system.answer()
                        viewModel.onPermissionResult(granted, system.rationale)
                    },
                    openNotificationSettings = {},
                )
            }
        }
        composeRule.waitForIdle()
        return Shell(viewModel, rig, system)
    }

    private fun openNotifications() {
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(ReminderTestTags.ACCOUNT_ROW).performScrollTo().performClick()
        composeRule.onNodeWithTag(ReminderTestTags.NOTIFICATIONS).assertIsDisplayed()
    }

    private fun tapEnableOnS21() {
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).performClick()
        composeRule.waitForIdle()
    }

    private fun closeS21() {
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_LATER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.SHEET).assertDoesNotExist()
    }

    @Test
    fun afterOneDenialATapFromS20AsksTheSystemAgain() {
        val shell = showApp()
        openNotifications()

        // 1ª vez: S-20, S-21 e o pedido do sistema; o aluno nega.
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).performClick()
        composeRule.waitForIdle()
        tapEnableOnS21()
        assertEquals(1, shell.system.requests)
        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertIsDisplayed()
        closeS21()

        // Depois de 1 recusa a S-20 não está bloqueada: o interruptor segue disponível, sem o aviso.
        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertDoesNotExist()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsEnabled().assertIsOff()
        composeRule.onNodeWithTag(ReminderTestTags.DELAY_NOTE).assertIsDisplayed()

        // 2ª vez: o toque chama o pedido do sistema de novo; agora o aluno permite.
        shell.system.grant = true
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_TITLE).assertIsDisplayed()
        tapEnableOnS21()

        assertEquals(2, shell.system.requests)
        composeRule.onNodeWithTag(ReminderTestTags.SHEET).assertDoesNotExist()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsOn()
        assertEquals(true, shell.rig.store.stored.enabled)
        assertEquals(
            listOf(ReminderEvents.REMINDER_PERMISSION_DENIED, ReminderEvents.REMINDER_ENABLED),
            shell.rig.events.names,
        )
    }

    @Test
    fun afterOneDenialATapOnANewS21AsksAgainAndTheSecondDenialEndsTheRequests() {
        val shell = showApp()
        composeRule.runOnIdle { shell.viewModel.openSheet(ReminderSource.SETTINGS, LocalTime.of(19, 30)) }
        composeRule.waitForIdle()
        tapEnableOnS21()
        closeS21()

        // A S-21 aberta de novo: "Ativar lembrete" pede ao sistema outra vez, e o aluno nega de novo.
        composeRule.runOnIdle { shell.viewModel.openSheet(ReminderSource.SETTINGS, LocalTime.of(19, 30)) }
        composeRule.waitForIdle()
        tapEnableOnS21()

        assertEquals(2, shell.system.requests)
        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.reminder_denied_body))).assertIsDisplayed()
        composeRule.onNodeWithTag(ReminderTestTags.OPEN_SETTINGS).assertIsDisplayed()
        // L5: um evento por toque que termina negado.
        assertEquals(
            listOf(ReminderEvents.REMINDER_PERMISSION_DENIED, ReminderEvents.REMINDER_PERMISSION_DENIED),
            shell.rig.events.names,
        )
        closeS21()

        // Com 2 recusas, a S-20 mostra o aviso de bloqueado e o interruptor indisponível.
        openNotifications()
        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertIsDisplayed()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsNotEnabled()
    }

    @Test
    fun whenTheSystemNoLongerShowsTheRequestTheAppGoesStraightToTheNotice() {
        // Já negado 2 vezes antes: o sistema não mostra mais o pedido.
        val shell = showApp(stored = ReminderState(permissionAsked = true))
        shell.system.requests = 2
        composeRule.runOnIdle { shell.viewModel.openSheet(ReminderSource.SETTINGS, LocalTime.of(19, 30)) }
        composeRule.waitForIdle()

        tapEnableOnS21()

        // Nenhum pedido novo; direto ao aviso, com o evento (L5).
        assertEquals(2, shell.system.requests)
        composeRule.onNodeWithTag(ReminderTestTags.BLOCKED).assertIsDisplayed()
        composeRule.onNodeWithTag(ReminderTestTags.SHEET_ENABLE).assertDoesNotExist()
        assertEquals(listOf(ReminderEvents.REMINDER_PERMISSION_DENIED), shell.rig.events.names)
        assertEquals(
            mapOf(ReminderEvents.PROP_SOURCE to "notifications_settings"),
            shell.rig.events.events
                .single()
                .second,
        )
    }

    @Test
    fun afterDenyingFromTheCardTheOfferDoesNotComeBackButS20StillAsks() {
        val shell = showApp()
        composeRule.runOnIdle {
            shell.rig.repository.recordCompletion()
            shell.rig.repository.recordCompletion()
        }
        composeRule.waitForIdle()
        assertEquals(LocalTime.of(18, 0), shell.viewModel.uiState.value.cardTime)

        composeRule.runOnIdle { shell.viewModel.openSheet(ReminderSource.LESSON_CARD, LocalTime.of(18, 0)) }
        composeRule.waitForIdle()
        tapEnableOnS21()
        closeS21()

        // Q7: negou no sistema, o card e a oferta única não voltam.
        val state = shell.rig.store.stored
        assertEquals(OfferStage.CLOSED, state.offer)
        assertNull(shell.viewModel.uiState.value.cardTime)
        assertFalse(ReminderRules.reofferVisible(state, today.plusDays(1)))
        assertEquals(listOf(ReminderEvents.REMINDER_PERMISSION_DENIED), shell.rig.events.names)
        assertEquals(
            mapOf(ReminderEvents.PROP_SOURCE to "lesson_done_card"),
            shell.rig.events.events
                .single()
                .second,
        )

        // O caminho pela S-20 segue: um novo toque pede ao sistema de novo.
        openNotifications()
        composeRule.onNodeWithTag(ReminderTestTags.TOGGLE).assertIsEnabled().performClick()
        composeRule.waitForIdle()
        tapEnableOnS21()
        assertEquals(2, shell.system.requests)
    }

    @Test
    fun theRulesAskOnTheFirstTimeAndAfterOneDenialOnly() {
        val fresh = ReminderState()
        val askedOnce = ReminderState(permissionAsked = true)
        // Android 13+ sem a permissão: primeira vez pede; depois de 1 recusa, pede enquanto o sistema mostra.
        assertTrue(ReminderRules.asksSystem(fresh, needsRequest = true, canAskAgain = false))
        assertTrue(ReminderRules.asksSystem(askedOnce, needsRequest = true, canAskAgain = true))
        assertFalse(ReminderRules.asksSystem(askedOnce, needsRequest = true, canAskAgain = false))
        // Android 12 ou menos não tem pedido.
        assertFalse(ReminderRules.asksSystem(fresh, needsRequest = false, canAskAgain = true))
        // Bloqueado só quando o sistema não mostra mais o pedido.
        assertFalse(ReminderRules.blocked(askedOnce, allowed = false, needsRequest = true, canAskAgain = true))
        assertTrue(ReminderRules.blocked(askedOnce, allowed = false, needsRequest = true, canAskAgain = false))
        assertFalse(ReminderRules.blocked(fresh, allowed = false, needsRequest = true, canAskAgain = false))
    }
}
