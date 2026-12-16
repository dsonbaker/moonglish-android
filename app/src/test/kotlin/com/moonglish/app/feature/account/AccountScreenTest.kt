package com.moonglish.app.feature.account

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.account.AvatarPhase
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.component.SettingsRowTestTags
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.comingsoon.ComingSoonTestTags
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.progress.ProgressStaleNotice
import com.moonglish.app.feature.progress.ProgressTestTags
import com.moonglish.app.feature.progress.ProgressUiState
import com.moonglish.app.feature.progress.ProgressViewModel
import com.moonglish.app.feature.reminder.ReminderTestTags
import com.moonglish.app.feature.today.StreakTestTags
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.feature.widget.AddWidgetTestTags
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Componentes 04d, C1: a S-08 Conta com rosto (conta/estados.md; spec H3 e P6). O topo (avatar, "Aluno Moonglish",
 * "Plano grátis"), o cartão tocável dos 3 números que abre a S-07, o cartão tocável da maior sequência que abre a S-16 e
 * os ajustes de sempre em lista segmentada com o disco do ícone, nos estados aluno novo, com uso, carregando e sem rede.
 * A lista não tem divisória entre as linhas, e o TalkBack lê o topo como grupo, o avatar como botão com a fase e os
 * números com os rótulos num item só.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class AccountScreenTest {
    @get:Rule(order = 0)
    val viewModels = ViewModelsRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int) = context.getString(id)

    private val zero = ProgressTotals(xpWeek = 0, xpTotal = 0, lessonsCompleted = 0, reductionsUnderstood = 0)
    private val used = ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 9)
    private val withUse =
        AccountUiState(avatar = AvatarPhase.QUARTO_CRESCENTE, longestStreak = 12, numbers = AccountNumbers.Shown(used))

    private val opened = mutableListOf<String>()

    private fun setAccount(
        face: AccountUiState,
        fontScale: Float = 1f,
        onAvatarSelect: (AvatarPhase) -> Unit = {},
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    AccountScreen(
                        dailyGoal = 3,
                        onDailyGoalChange = {},
                        analyticsEnabled = false,
                        onAnalyticsToggle = {},
                        onOpenPrivacyPolicy = { opened += "S-29" },
                        face = face,
                        onAvatarSelect = onAvatarSelect,
                        onOpenProgress = { opened += "S-07" },
                        onOpenStreak = { opened += "S-16" },
                        onRetryNumbers = { opened += "retry" },
                        onOpenNotifications = { opened += "S-20" },
                        onOpenAbout = { opened += "S-25" },
                        onOpenDeleteAccount = { opened += "S-27" },
                        onOpenHelp = { opened += "S-23" },
                        onOpenDataRequest = { opened += "S-24" },
                        onOpenWidget = { opened += "S-42" },
                    )
                }
            }
        }
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    // Estados

    @Test
    fun newLearnerSeesFullMoonTheGenericNameTheFreePlanAndZerosWithoutGuilt() {
        setAccount(AccountUiState(numbers = AccountNumbers.Shown(zero)))

        node(AccountFaceTestTags.AVATAR)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.account_avatar_phase_cheia)))
        node(AccountFaceTestTags.NAME)
            .assert(hasTextLabel("Aluno Moonglish"))
            .assert(hasTextLabel("Plano grátis"))
        node(AccountFaceTestTags.NUMBERS)
            .assert(hasContentDescription("0 XP no total, 0 lições concluídas, 0 reduções entendidas."))
            .assert(hasClickLabel("abrir o Progresso"))
        node(AccountFaceTestTags.RECORD)
            .assert(hasContentDescription("Maior sequência: 0 dias. Conta os dias seguidos com a meta cumprida."))
            .assert(hasClickLabel("abrir a sequência"))
        // O zero é só o número: nada de "ainda", "comece já" ou cobrança na tela.
        val shown = composeRule.onRoot(useUnmergedTree = true).captureSemanticsTexts()
        listOf("ainda", "comece", "Comece").forEach { word -> assertFalse(word, shown.any { it.contains(word) }) }
        node(AccountFaceTestTags.NUMBERS_NOTICE).assertDoesNotExist()
    }

    @Test
    fun withUseShowsTheChosenAvatarThePtBrNumbersAndTheRecord() {
        setAccount(withUse)

        node(AccountFaceTestTags.AVATAR)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Quarto crescente"))
        node(AccountFaceTestTags.NUMBERS)
            .assert(hasContentDescription("1.240 XP no total, 23 lições concluídas, 9 reduções entendidas."))
            .assert(hasClickLabel("abrir o Progresso"))
        node(AccountFaceTestTags.RECORD)
            .assert(hasContentDescription("Maior sequência: 12 dias. Fica guardada mesmo quando a sequência recomeça."))
        node(AccountFaceTestTags.NUMBERS_SKELETON).assertDoesNotExist()
    }

    @Test
    fun talkBackReadsEachCardActionOnceAsTheClickLabel() {
        setAccount(withUse)

        listOf(
            AccountFaceTestTags.NUMBERS to "abrir o Progresso",
            AccountFaceTestTags.RECORD to "abrir a sequência",
        ).forEach { (tag, action) ->
            val card = node(tag).assert(isButton).assert(hasClickLabel(action)).fetchSemanticsNode()
            // A ação fica só no rótulo do clique: o nome do cartão não a repete ("Abre o Progresso." saiu dele).
            val name = card.config[SemanticsProperties.ContentDescription].joinToString()
            listOf("Abre", "abrir").forEach { word -> assertFalse("$tag: $name", name.contains(word)) }
        }
    }

    @Test
    fun loadingShowsTheTopRecordAndSettingsWithASkeletonThatIsNotAButton() {
        setAccount(AccountUiState(longestStreak = 4, numbers = AccountNumbers.Loading))

        node(AccountFaceTestTags.TOP).assertIsDisplayed()
        node(AccountFaceTestTags.RECORD).assertIsDisplayed()
        node(AccountGoalTestTags.GOAL_ROW).assertExists()
        node(AccountFaceTestTags.NUMBERS).assertDoesNotExist()
        node(AccountFaceTestTags.NUMBERS_NOTICE).assertDoesNotExist()
        node(AccountFaceTestTags.NUMBERS_SKELETON)
            .assertIsDisplayed()
            .assert(hasContentDescription(text(R.string.progress_loading_a11y)))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
    }

    @Test
    fun theSkeletonHasTheHeightOfTheCardSoTheScreenDoesNotJump() {
        val face = mutableStateOf(AccountUiState(numbers = AccountNumbers.Loading))
        composeRule.setContent {
            MoonglishTheme {
                AccountScreen(
                    dailyGoal = 3,
                    onDailyGoalChange = {},
                    analyticsEnabled = false,
                    onAnalyticsToggle = {},
                    onOpenPrivacyPolicy = {},
                    face = face.value,
                )
            }
        }
        val skeleton = node(AccountFaceTestTags.NUMBERS_SKELETON).getUnclippedBoundsInRoot()

        face.value = AccountUiState(numbers = AccountNumbers.Shown(zero))
        composeRule.waitForIdle()

        val card = node(AccountFaceTestTags.NUMBERS).getUnclippedBoundsInRoot()
        assertEquals(skeleton.top.value, card.top.value, 0.5f)
        assertEquals(skeleton.bottom.value, card.bottom.value, 0.5f)
    }

    @Test
    fun offlineWithSavedNumbersShowsTheS07NoticeAboveTheStillTappableCard() {
        setAccount(withUse.copy(numbers = AccountNumbers.Shown(used, ProgressStaleNotice.OFFLINE)))

        val notice =
            node(AccountFaceTestTags.NUMBERS_NOTICE)
                .assertIsDisplayed()
                .assert(hasTextLabel(text(R.string.progress_stale_offline)))
                .getUnclippedBoundsInRoot()
        node(AccountFaceTestTags.NUMBERS_RETRY).assertDoesNotExist()
        val card = node(AccountFaceTestTags.NUMBERS).assert(isButton).getUnclippedBoundsInRoot()
        assertTrue("a faixa fica entre o topo e o cartão", notice.bottom <= card.top)
        assertTrue(notice.top >= node(AccountFaceTestTags.TOP).getUnclippedBoundsInRoot().bottom)
    }

    @Test
    fun serverErrorWithSavedNumbersShowsTheNoticeWithRetry() {
        setAccount(withUse.copy(numbers = AccountNumbers.Shown(used, ProgressStaleNotice.ERROR)))

        node(AccountFaceTestTags.NUMBERS_NOTICE).assert(hasTextLabel(text(R.string.progress_stale_error)))
        node(AccountFaceTestTags.NUMBERS_RETRY).performClick()

        assertEquals(listOf("retry"), opened)
    }

    @Test
    fun offlineWithoutSavedNumbersShowsTheStillSkeletonAndTheNewNotice() {
        setAccount(AccountUiState(longestStreak = 3, numbers = AccountNumbers.Unavailable(offline = true)))

        node(AccountFaceTestTags.NUMBERS_NOTICE)
            .assert(hasTextLabel("Sem internet. Os números aparecem quando a conexão voltar."))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        node(AccountFaceTestTags.NUMBERS_RETRY).assertDoesNotExist()
        node(AccountFaceTestTags.NUMBERS_SKELETON)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        // O recorde e os ajustes vêm do aparelho e continuam lá.
        node(
            AccountFaceTestTags.RECORD,
        ).assert(hasContentDescription("Maior sequência: 3 dias. Fica guardada mesmo quando a sequência recomeça."))
        node(AccountTestTags.ANALYTICS_TOGGLE).assertExists()
    }

    @Test
    fun serverErrorWithoutSavedNumbersShowsTheNewNoticeWithRetry() {
        setAccount(AccountUiState(numbers = AccountNumbers.Unavailable(offline = false)))

        node(AccountFaceTestTags.NUMBERS_NOTICE).assert(hasTextLabel("Não deu para carregar os números. Toque em Tentar de novo."))
        node(AccountFaceTestTags.NUMBERS_RETRY).performClick()

        assertEquals(listOf("retry"), opened)
    }

    @Test
    fun theNumbersFollowTheS07States() {
        val streak = StreakSummary(current = 2, longest = 9, freezes = 1)
        assertEquals(AccountNumbers.Loading, accountNumbersOf(ProgressUiState.Loading, ProgressSyncState.LOADING))
        assertEquals(AccountNumbers.Unavailable(offline = true), accountNumbersOf(ProgressUiState.Error, ProgressSyncState.OFFLINE))
        assertEquals(AccountNumbers.Unavailable(offline = false), accountNumbersOf(ProgressUiState.Error, ProgressSyncState.FAILED))
        assertEquals(
            AccountNumbers.Shown(used, ProgressStaleNotice.ERROR),
            accountNumbersOf(ProgressUiState.Numbers(streak, used, ProgressStaleNotice.ERROR), ProgressSyncState.FAILED),
        )
    }

    // Destinos

    @Test
    fun theNumbersCardOpensProgressAndTheRecordCardOpensTheStreak() {
        setAccount(withUse)

        node(AccountFaceTestTags.NUMBERS).assert(isButton).performClick()
        node(AccountFaceTestTags.RECORD).assert(isButton).performClick()

        assertEquals(listOf("S-07", "S-16"), opened)
    }

    @Test
    fun everySettingStaysInTheSameOrderWithTheSameDestinationAndAnIconDisc() {
        setAccount(withUse)
        val rows =
            listOf(
                AccountGoalTestTags.GOAL_ROW to null,
                ReminderTestTags.ACCOUNT_ROW to "S-20",
                AddWidgetTestTags.ACCOUNT_ROW to "S-42",
                AccountTestTags.ANALYTICS_TOGGLE to null,
                AccountTestTags.DATA_REQUEST to "S-24",
                ComingSoonTestTags.PRIVACY_POLICY to "S-29",
                AccountTestTags.HELP to "S-23",
                AccountTestTags.ABOUT to "S-25",
                AccountTestTags.DELETE to "S-27",
            )

        // A Meta diária continua abrindo a folha dela (com a tela no topo, sem a barra por cima); escolher fecha a folha.
        node(AccountGoalTestTags.GOAL_ROW).performClick()
        node(AccountGoalTestTags.GOAL_SHEET).assertExists()
        node(AccountGoalTestTags.option(3)).performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodes(hasTestTag(AccountGoalTestTags.GOAL_SHEET)).fetchSemanticsNodes().isEmpty())

        // A ordem, lida toda na mesma rolagem e sem o corte da janela.
        val tops = rows.map { (tag, _) -> node(tag).getUnclippedBoundsInRoot().top }
        tops.zipWithNext().forEachIndexed { index, (upper, lower) -> assertTrue("${rows[index + 1].first} fora de ordem", lower > upper) }
        rows.forEach { (tag, destination) ->
            val row = node(tag).performScrollTo().assertHeightIsAtLeast(MoonglishSize.touchMin)
            composeRule
                .onNode(hasTestTag(SettingsRowTestTags.LEADING_ICON) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
                .assertExists()
            if (destination != null) row.performClick()
        }

        assertEquals(listOf("S-20", "S-42", "S-24", "S-29", "S-23", "S-25", "S-27"), opened)
    }

    // Seta no fim da linha

    @Test
    fun theDailyGoalRowEndsWithTheSameChevronAsTheOtherRowsThatOpenSomething() {
        setAccount(withUse)

        // Notificações já tem a seta: serve de régua para o que a seta desenha no fim da linha.
        val reference = trailingInk(ReminderTestTags.ACCOUNT_ROW)
        assertTrue("a seta das Notificações aparece no fim da linha", reference > 0)
        val goal = trailingInk(AccountGoalTestTags.GOAL_ROW)
        assertEquals("a Meta diária termina com a mesma seta das Notificações", reference.toFloat(), goal.toFloat(), reference * 0.1f)
    }

    /**
     * Quantos pixels do fim da linha (a faixa de 24 dp centrada na altura, onde ficam seta, interruptor e `open_in_new`)
     * fogem da cor do fundo da peça. O ícone da seta não tem semântica (é decorativo), então a prova é pelo desenho.
     */
    private fun trailingInk(tag: String): Int {
        val image = node(tag).performScrollTo().captureToImage().toPixelMap()
        val density = context.resources.displayMetrics.density
        val centerY = image.height / 2
        val half = (TRAILING_ICON.value * density / 2).toInt()
        val background = image[image.width - (EDGE_SAMPLE.value * density).toInt(), centerY]
        val start = image.width - (TRAILING_SLOT.value * density).toInt()
        val end = image.width - (EDGE_SAMPLE.value * density).toInt()
        var ink = 0
        for (x in start until end) {
            for (y in centerY - half until centerY + half) {
                if (!image[x, y].closeTo(background)) ink++
            }
        }
        return ink
    }

    // Sem divisória

    @Test
    fun theSettingsAreSegmentsTwoDpApartWithNoDividerLineBetweenThem() {
        setAccount(withUse)
        val groups =
            listOf(
                listOf(AccountGoalTestTags.GOAL_ROW, ReminderTestTags.ACCOUNT_ROW, AddWidgetTestTags.ACCOUNT_ROW),
                listOf(AccountTestTags.ANALYTICS_TOGGLE, AccountTestTags.DATA_REQUEST, ComingSoonTestTags.PRIVACY_POLICY),
                listOf(AccountTestTags.HELP, AccountTestTags.ABOUT),
            )
        groups.forEach { group ->
            group.zipWithNext().forEach { (upper, lower) ->
                node(lower).performScrollTo()
                composeRule.waitForIdle()
                val a = node(upper).getUnclippedBoundsInRoot()
                val b = node(lower).getUnclippedBoundsInRoot()
                assertEquals("vão entre $upper e $lower", SEGMENT_GAP.value, (b.top - a.bottom).value, 0.5f)
                // No meio do vão aparece o fundo da tela, não uma linha em `outline`.
                val image = composeRule.onRoot().captureToImage().toPixelMap()
                val density = context.resources.displayMetrics.density
                val x = ((a.left + a.right) / 2).value * density
                val y = (a.bottom.value + SEGMENT_GAP.value / 2) * density
                val gapColor = image[x.toInt(), y.toInt()]
                val surface = image[(a.left.value * density / 2).toInt(), y.toInt()]
                assertTrue("linha entre $upper e $lower: $gapColor", gapColor.closeTo(surface))
            }
        }
    }

    // TalkBack, alvos e fonte grande

    @Test
    fun talkBackReadsTheTopAsAGroupTheAvatarAsAButtonWithThePhaseAndTheNameAsAHeading() {
        setAccount(withUse)

        node(AccountFaceTestTags.TOP).assert(SemanticsMatcher.expectValue(SemanticsProperties.IsTraversalGroup, true))
        node(AccountFaceTestTags.AVATAR)
            .assert(isButton)
            .assert(hasContentDescription(text(R.string.account_avatar_change)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Quarto crescente"))
        node(AccountFaceTestTags.NAME)
            .assert(isHeading())
            .assert(hasTextLabel(text(R.string.account_name_default)))
            .assert(hasTextLabel(text(R.string.account_plan_free)))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        // Os números e o recorde: um item só cada, com papel de botão; os textos de dentro não são lidos à parte.
        listOf("1.240", "XP no total", "Ver progresso", "12 dias", "Ver sequência").forEach { shown ->
            assertEquals(shown, 0, composeRule.onAllNodes(hasText(shown), useUnmergedTree = true).fetchSemanticsNodes().size)
        }
        node(AccountFaceTestTags.NUMBERS).assert(isButton)
    }

    @Test
    fun everyTargetIsAtLeast48Dp() {
        setAccount(withUse)

        node(AccountFaceTestTags.AVATAR).assertHeightIsAtLeast(96.dp).assertWidthIsAtLeast(96.dp)
        node(AccountFaceTestTags.NUMBERS).assertHeightIsAtLeast(MoonglishSize.touchMin).assertWidthIsAtLeast(MoonglishSize.touchMin)
        node(AccountFaceTestTags.RECORD).assertHeightIsAtLeast(MoonglishSize.touchMin)
        composeRule.onAllNodesWithTag(SettingsRowTestTags.LEADING_ICON, useUnmergedTree = true).fetchSemanticsNodes().also {
            // 9 com o "Widget na tela inicial" (spec adicionar-widget); 10 com o "Tema" (spec tema-do-app).
            assertEquals("um disco por linha de ajuste", 10, it.size)
        }
    }

    @Test
    fun at200PercentTheTopWrapsAndTheNumbersStackWithoutClipping() {
        setAccount(withUse, fontScale = 2f)

        val top = node(AccountFaceTestTags.TOP).getUnclippedBoundsInRoot()
        val name = node(AccountFaceTestTags.NAME).getUnclippedBoundsInRoot()
        assertTrue(name.bottom <= top.bottom)
        node(AccountFaceTestTags.AVATAR).assertHeightIsAtLeast(96.dp)
        val card = node(AccountFaceTestTags.NUMBERS).performScrollTo().getUnclippedBoundsInRoot()
        // Em 3 linhas, o cartão fica mais alto que a largura de uma coluna e nada sai dele.
        assertTrue(card.height > card.width / 2)
        node(AccountTestTags.ABOUT).performScrollTo().assertHeightIsAtLeast(MoonglishSize.touchMin)
    }

    @Test
    fun theAvatarOpensTheSheet() {
        setAccount(withUse)

        node(AccountFaceTestTags.AVATAR).performClick()

        node(AccountFaceTestTags.AVATAR_SHEET).assertExists()
    }

    // O app inteiro

    @Test
    fun inTheAppTheNumbersCardMovesToTheProgressTabAndTheRecordOpensTheStreakSheet() {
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
        val before = progress.refreshes
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.waitForIdle()
        assertEquals("abrir a Conta busca os números de novo, uma vez", before + 1, progress.refreshes)
        node(
            AccountFaceTestTags.RECORD,
        ).assert(hasContentDescription("Maior sequência: 12 dias. Fica guardada mesmo quando a sequência recomeça."))

        node(AccountFaceTestTags.RECORD).performClick()
        node(StreakTestTags.SHEET).assertExists()
        composeRule.onNodeWithTag(StreakTestTags.SHEET_CLOSE).performClick()
        composeRule.waitForIdle()

        node(AccountFaceTestTags.NUMBERS).performClick()
        node(ProgressTestTags.SCREEN).assertIsDisplayed()
        composeRule
            .onNodeWithTag(TopLevelDestination.PROGRESS.testTag)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
    }

    private companion object {
        /** `ListItemDefaults.SegmentedGap`: 2 dp entre as peças. */
        val SEGMENT_GAP = 2.dp

        /** O ícone do fim da linha: 24 dp. */
        val TRAILING_ICON = 24.dp

        /** A faixa do fim da linha onde a seta fica (o ícone mais o respiro da borda). */
        val TRAILING_SLOT = 56.dp

        /** Perto da borda direita, só o fundo da peça. */
        val EDGE_SAMPLE = 4.dp
    }
}

/** O rótulo da ação de toque, que o TalkBack lê como "Toque duas vezes para [label]". */
private fun hasClickLabel(label: String): SemanticsMatcher =
    SemanticsMatcher("rótulo do clique \"$label\"") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

/** Todos os textos e descrições da árvore, para conferir palavras que não podem aparecer. */
private fun SemanticsNodeInteraction.captureSemanticsTexts(): List<String> {
    val texts = mutableListOf<String>()

    fun visit(node: SemanticsNode) {
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { texts += it.text }
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.let { texts += it }
        node.children.forEach(::visit)
    }
    visit(fetchSemanticsNode())
    return texts
}

private fun Color.closeTo(other: Color): Boolean {
    val a = toArgb()
    val b = other.toArgb()
    return (0..3).all { shift -> abs((a shr (shift * 8) and 0xFF) - (b shr (shift * 8) and 0xFF)) <= 2 }
}
