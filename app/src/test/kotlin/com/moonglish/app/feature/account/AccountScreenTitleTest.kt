package com.moonglish.app.feature.account

import android.content.Context
import android.view.View
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.account.AvatarPhase
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.progress.ProgressTestTags
import com.moonglish.app.feature.progress.ProgressViewModel
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.navigation.MoonglishApp
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeDailyProgressSource
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.InMemoryAvatarStore
import com.moonglish.app.testing.ViewModelsRule
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.fakeLessonFeedViewModel
import com.moonglish.app.testing.hasTextLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Componentes, ticket 06 (P7), C2: na S-08 o título "Conta" fica dentro da tela, sem a `LargeTopAppBar`. É o primeiro
 * item do conteúdo que rola, no estilo do título expandido de antes (`headlineMedium`), lido como cabeçalho, com o topo
 * `space.md` abaixo da barra de status (com a barra grande eram uns 100 dp) e sem somar o inset duas vezes, também
 * dentro do app; ao rolar, sobe e sai da tela junto com o conteúdo.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class AccountScreenTitleTest {
    @get:Rule(order = 0)
    val viewModels = ViewModelsRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val used = ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 9)
    private val withUse =
        AccountUiState(avatar = AvatarPhase.QUARTO_CRESCENTE, longestStreak = 12, numbers = AccountNumbers.Shown(used))

    private lateinit var composeView: View
    private lateinit var screenTitleStyle: TextStyle

    private fun setAccount() {
        composeRule.setContent {
            composeView = LocalView.current
            MoonglishTheme {
                screenTitleStyle = MaterialTheme.typography.headlineMedium
                AccountScreen(
                    dailyGoal = 3,
                    onDailyGoalChange = {},
                    analyticsEnabled = false,
                    onAnalyticsToggle = {},
                    onOpenPrivacyPolicy = {},
                    face = withUse,
                )
            }
        }
        composeRule.waitForIdle()
    }

    /** Uma barra de status de [STATUS_BAR] no topo, como no aparelho em tela cheia (edge-to-edge). */
    private fun applyStatusBar() {
        val statusPx = with(composeRule.density) { STATUS_BAR.roundToPx() }
        composeRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                composeView,
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusPx, 0, 0))
                    .build(),
            )
        }
        composeRule.waitForIdle()
    }

    private fun bounds(tag: String): DpRect = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    /** O estilo com que o texto de [tag] foi desenhado. */
    private fun drawnStyle(tag: String): TextStyle {
        val layout = mutableListOf<TextLayoutResult>()
        val getLayout = composeRule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        getLayout.action?.invoke(layout)
        return layout.single().layoutInput.style
    }

    @Test
    fun theTitleIsAHeadingInTheStyleOfTheExpandedBarTitle() {
        setAccount()

        composeRule
            .onNodeWithTag(AccountScreenTestTags.TITLE)
            .assertIsDisplayed()
            .assert(isHeading())
            .assert(hasTextLabel(context.getString(TopLevelDestination.ACCOUNT.labelRes)))
        val drawn = drawnStyle(AccountScreenTestTags.TITLE)
        assertEquals(screenTitleStyle.fontSize, drawn.fontSize)
        assertEquals(screenTitleStyle.fontWeight, drawn.fontWeight)
        // Só um cabeçalho "Conta": não sobrou título numa barra.
        val headings = composeRule.onAllNodes(isHeading() and hasText(context.getString(TopLevelDestination.ACCOUNT.labelRes)))
        assertEquals(1, headings.fetchSemanticsNodes().size)
    }

    @Test
    fun theTitleTopIs16DpBelowTheStatusBarAndTheContentFollowsIt() {
        setAccount()
        applyStatusBar()

        val title = bounds(AccountScreenTestTags.TITLE)
        val screen = bounds(AccountScreenTestTags.SCREEN)
        assertEquals((screen.top + STATUS_BAR + MoonglishSpacing.md).value, title.top.value, DP_TOLERANCE)
        assertTrue("o título no máximo 16 dp abaixo da barra de status", title.top - (screen.top + STATUS_BAR) <= MAX_GAP)
        // Margem lateral igual à do conteúdo, e o topo da Conta logo abaixo do título.
        val top = bounds(AccountFaceTestTags.TOP)
        assertEquals((screen.left + MoonglishSpacing.md).value, title.left.value, DP_TOLERANCE)
        assertEquals(top.left.value, title.left.value, DP_TOLERANCE)
        assertEquals((title.bottom + MoonglishSpacing.md).value, top.top.value, DP_TOLERANCE)
    }

    @Test
    fun scrollingTakesTheTitleOffScreenWithTheContent() {
        setAccount()
        applyStatusBar()
        val titleBefore = bounds(AccountScreenTestTags.TITLE)
        val topBefore = bounds(AccountFaceTestTags.TOP)

        composeRule.onNodeWithTag(AccountTestTags.DELETE).performScrollTo()
        composeRule.waitForIdle()

        val titleAfter = bounds(AccountScreenTestTags.TITLE)
        val topAfter = bounds(AccountFaceTestTags.TOP)
        val moved = titleBefore.top - titleAfter.top
        assertTrue("a tela rolou ($moved)", moved > 0.dp)
        assertEquals("o título sobe junto com o conteúdo", (topBefore.top - topAfter.top).value, moved.value, DP_TOLERANCE)
        composeRule.onNodeWithTag(AccountScreenTestTags.TITLE).assertIsNotDisplayed()
    }

    @Test
    fun inTheAppTheAccountAndProgressTitlesSit16DpBelowTheStatusBarWithoutDoublingTheInset() {
        val progress =
            FakeDailyProgressSource(streak = StreakSummary(current = 2, longest = 12, freezes = 1), totals = used)
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val todayViewModel =
            viewModels.add {
                TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor(), progress = progress)
            }
        val accountViewModel = viewModels.add { AccountViewModel(progress, InMemoryAvatarStore()) }
        val consentViewModel = viewModels.add { ConsentViewModel(consent, ConsentPromptGate(consent)) }
        val lessonViewModel = viewModels.add { fakeLessonFeedViewModel() }
        val progressViewModel = viewModels.add { ProgressViewModel(progress) }
        composeRule.setContent {
            composeView = LocalView.current
            MoonglishTheme {
                MoonglishApp(
                    privacyPolicyUrl = "https://moonglish.example/privacidade",
                    todayViewModel = todayViewModel,
                    consentViewModel = consentViewModel,
                    lessonViewModel = lessonViewModel,
                    progressViewModel = progressViewModel,
                    accountViewModel = accountViewModel,
                    notificationPermission = {},
                    openNotificationSettings = {},
                )
            }
        }
        composeRule.waitForIdle()
        applyStatusBar()

        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.waitForIdle()
        val account = bounds(AccountScreenTestTags.TITLE)
        assertEquals((STATUS_BAR + MoonglishSpacing.md).value, account.top.value, DP_TOLERANCE)

        composeRule.onNodeWithTag(TopLevelDestination.PROGRESS.testTag).performClick()
        composeRule.waitForIdle()
        val progressTitle = bounds(ProgressTestTags.TITLE)
        assertEquals((STATUS_BAR + MoonglishSpacing.md).value, progressTitle.top.value, DP_TOLERANCE)
    }

    private companion object {
        /** Uma barra de status de aparelho com câmera no topo. */
        val STATUS_BAR = 32.dp

        /** O vão máximo entre a barra de status e o título (P7). */
        val MAX_GAP: Dp = 16.dp

        const val DP_TOLERANCE = 0.5f
    }
}
