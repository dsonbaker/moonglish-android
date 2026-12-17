package com.moonglish.app.feature.onboarding

import android.content.Context
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertiesAndroid
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.network.LearnerLevelDto
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.data.onboarding.StoredOnboarding
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.consent.ConsentTestTags
import com.moonglish.app.feature.today.MascotExpression
import com.moonglish.app.feature.today.MascotTestTags
import com.moonglish.app.feature.today.pressBack
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.OLD_LEARNER
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementServer
import com.moonglish.app.testing.httpError
import com.moonglish.app.testing.problemError
import com.moonglish.app.testing.progressDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ticket 02 do Teste de nível, subtarefa d, critério C2: as telas da primeira abertura (estados.md, seções 7 a
 * 10; textos.md; spec H1, H3, H4, L2, L3, L4 e L7; plano de teste TN-02-02 a TN-02-12). A abertura é montada
 * como no app ([OnboardingRig]), com a API falsa no lugar da rede.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class OnboardingScreensTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private lateinit var vm: OnboardingViewModel

    private fun open(rig: OnboardingRig) {
        vm = rig.viewModel()
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            val placementTest by vm.placementTest.collectAsStateWithLifecycle()
            MoonglishTheme {
                OnboardingFlow(
                    state = state,
                    placementTest = placementTest,
                    actions = vm,
                    privacyPolicyUrl = PRIVACY_URL,
                    linkOpener = { LinkOpenResult.CUSTOM_TAB },
                )
            }
        }
        composeRule.waitForIdle()
    }

    /** O app não segura o voltar do sistema: ele fecha o app (não há tela antes). */
    private fun backLeavesTheApp(): Boolean = !composeRule.activity.onBackPressedDispatcher.hasEnabledCallbacks()

    /** A tecla voltar do sistema na janela da Activity (a S-03 segura o voltar pelo `BackHandler`). */
    private fun systemBack() {
        composeRule.runOnUiThread {
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        composeRule.waitForIdle()
    }

    /** Todos os textos visíveis da tela, também os de dentro dos nós fundidos para o leitor. */
    private fun screenTexts(): Set<String> =
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }
            .toSet()

    /** Os textos da S-04 com a meta, para o nível [level]: nada além deles. */
    private fun resultTexts(level: String): Set<String> {
        val step = PlacementLevel.valueOf(level)
        val goals = (1..3).map { context.resources.getQuantityString(R.plurals.placement_goal_option, it, it) }
        return setOf(
            text(R.string.placement_result_label),
            level,
            text(step.nameRes()),
            text(step.phraseRes()),
            text(R.string.placement_goal_title),
            text(R.string.placement_goal_body),
            text(R.string.placement_result_bubble),
            text(R.string.placement_result_continue),
        ) + PlacementLevel.entries.map { it.name } + goals
    }

    /** Aluno novo; o servidor do teste de nível dá o item 1 ao começar (ticket 03). */
    private fun newLearner(consent: ConsentPreferences = ConsentPreferences()) =
        OnboardingRig(consent = FakeConsentRepository(consent)).also { PlacementServer(it.api).install() }

    /**
     * Aluno desta versão (sessão e estado de primeira abertura já guardados por um processo anterior) com, no
     * servidor, o nível [level] e a primeira abertura por concluir.
     */
    private fun learnerOnResult(level: String) =
        OnboardingRig().apply {
            sessions.stored = OLD_LEARNER
            store.stored = StoredOnboarding()
            api.progressResponse = { progressDto(cefrLevel = level, completed = false) }
        }

    private fun goToPlacement(rig: OnboardingRig) {
        open(rig)
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT).assertIsDisplayed()
        // O trecho do item 1 fica pronto: o item aparece, com "Sou iniciante" (que não aparece no carregando).
        rig.player.emit(ClipPlayerEvent.Ready(PlacementServer.clipId(1)))
        composeRule.waitForIdle()
    }

    @Test
    fun welcomeShowsTheListeningLumiTheProblemAndStartWithoutAccountAndBackLeavesTheApp() {
        open(newLearner())

        composeRule
            .onNodeWithTag(OnboardingTestTags.WELCOME_PROBLEM)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.welcome_problem)))
            .assert(isHeading())
        composeRule.onNodeWithText(text(R.string.welcome_body)).assertIsDisplayed()
        // A frase do teste foi para a página 3 do carrossel (03a), a primeira do apoio dela.
        val testHint = text(R.string.welcome_page3_body).substringBefore(". ") + "."
        composeRule.onNode(hasText(testHint, substring = true)).assertDoesNotExist()
        // O Lumi novo das boas-vindas (07b: acena e depois pisca, no lugar do Lumi ouvindo parado), fora do leitor de tela.
        val lumi =
            listOf(OnboardingLumiTestTags.WELCOME_WAVE, OnboardingLumiTestTags.WELCOME_BLINK, OnboardingLumiTestTags.WELCOME_STILL)
                .first { tag -> composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        composeRule
            .onNodeWithTag(lumi, useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        val start =
            composeRule
                .onNodeWithTag(OnboardingTestTags.WELCOME_START)
                .assertIsDisplayed()
                .assert(hasText(text(R.string.welcome_start)))
        assertTrue(start.getUnclippedBoundsInRoot().height >= 48.dp)
        // Sem "Já tenho conta" até existir login (mapa v4): os toques são "Começar", "Pular" e os pontos das outras
        // duas páginas do carrossel (03a).
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(4)
        assertTrue(backLeavesTheApp())
    }

    @Test
    fun startWithoutNetworkShowsNoInternetWithRetryAndNothingAdvances() {
        val rig = newLearner()
        open(rig)
        rig.connectivity.setOnline(false)

        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_NOTICE).assertIsDisplayed()
        // Anunciada ao aparecer, como região viva educada, com o texto próprio do leitor.
        composeRule
            .onNode(
                hasContentDescription(
                    text(R.string.welcome_offline_a11y),
                ) and hasAnyAncestor(hasTestTag(OnboardingTestTags.WELCOME_NOTICE)),
            ).assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).assert(hasText(text(R.string.common_retry)))
        composeRule.onNodeWithTag(ConsentTestTags.SHEET).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT).assertDoesNotExist()
        assertTrue(backLeavesTheApp())

        // A conexão volta: a faixa some e o botão volta a "Começar", sem avançar.
        rig.connectivity.setOnline(true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_NOTICE).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).assert(hasText(text(R.string.welcome_start)))
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME).assertIsDisplayed()
    }

    @Test
    fun startOpensTheConsentSheetFirstAndClosingItCountsAsNotNowAndOpensThePlacement() {
        val rig = newLearner()
        open(rig)

        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).performClick()
        composeRule.waitForIdle()

        // A S-40 antes de qualquer outra coisa, com o item novo do teste de nível (L5).
        composeRule.onNodeWithTag(ConsentTestTags.TITLE).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.analytics_consent_item_placement)).assertExists()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT).assertDoesNotExist()

        // Fechar sem escolher (voltar no sheet): conta como "Agora não", gasta uma aparição e abre a S-03 (L3).
        pressBack(composeRule)

        composeRule.onNodeWithTag(ConsentTestTags.SHEET).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT).assertIsDisplayed()
        assertEquals(1, rig.consent.current.dismissals)
        assertEquals(AnalyticsConsent.UNSET, rig.consent.current.consent)
        assertFalse(rig.consent.current.analyticsEnabled)
    }

    @Test
    fun notNowOnTheSheetStoresDeniedAndOpensThePlacement() {
        val rig = newLearner()
        open(rig)

        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ConsentTestTags.DECLINE).performClick()
        composeRule.waitForIdle()

        assertEquals(AnalyticsConsent.DENIED, rig.consent.current.consent)
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT).assertIsDisplayed()
    }

    @Test
    fun answeredConsentGoesStraightToThePlacementWhoseBackReturnsToWelcome() {
        goToPlacement(newLearner(ConsentPreferences(consent = AnalyticsConsent.GRANTED)))

        composeRule.onNodeWithTag(ConsentTestTags.SHEET).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_BACK).assert(hasContentDescription(text(R.string.placement_back_a11y)))
        assertFalse(backLeavesTheApp())

        systemBack()

        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).assert(hasText(text(R.string.welcome_start)))
    }

    @Test
    fun beginnerAsksForConfirmationCancelStaysAndConfirmSavesA1AndOpensTheResult() {
        val rig = newLearner(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        goToPlacement(rig)

        composeRule
            .onNodeWithTag(OnboardingTestTags.PLACEMENT_BEGINNER)
            .assert(hasText(text(R.string.placement_beginner)))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.placement_beginner_confirm_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_beginner_confirm_body)).assertIsDisplayed()

        // "Continuar o teste": fecha, fica na S-03 e nada é gravado.
        composeRule
            .onNodeWithTag(
                OnboardingTestTags.CONFIRM_CANCEL,
            ).assert(hasText(text(R.string.placement_beginner_confirm_cancel)))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.placement_beginner_confirm_title)).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT).assertIsDisplayed()
        assertEquals(0, rig.api.beginnerCalls)

        // Voltar com a confirmação aberta também cancela.
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_BEGINNER).performClick()
        composeRule.waitForIdle()
        pressBack(composeRule)
        composeRule.onNodeWithText(text(R.string.placement_beginner_confirm_title)).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT).assertIsDisplayed()
        assertEquals(0, rig.api.beginnerCalls)

        // "Começar do A1": uma chamada, e a S-04 com A1.
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_BEGINNER).performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag(
                OnboardingTestTags.CONFIRM_ACCEPT,
            ).assert(hasText(text(R.string.placement_beginner_confirm_accept)))
            .performClick()
        composeRule.waitForIdle()

        assertEquals(1, rig.api.beginnerCalls)
        composeRule
            .onNodeWithTag(OnboardingTestTags.RESULT_LEVEL)
            .assertIsDisplayed()
            .assert(hasContentDescription(text(R.string.placement_result_a11y, "A1", text(R.string.placement_level_name_a1))))
            .assert(isHeading())
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_BEGINNER).assert(hasText(text(R.string.placement_result_beginner)))
    }

    @Test
    fun beginnerConfirmationButtonsExposeTheirTagsAsResourceIds() {
        val rig = newLearner(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        goToPlacement(rig)

        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_BEGINNER).performClick()
        composeRule.waitForIdle()

        // O alerta abre numa janela própria: a propriedade tem de estar dentro dela, não só na raiz da abertura.
        val inResourceIdWindow = hasAnyAncestor(SemanticsMatcher.expectValue(SemanticsPropertiesAndroid.TestTagsAsResourceId, true))
        listOf(OnboardingTestTags.CONFIRM_ACCEPT, OnboardingTestTags.CONFIRM_CANCEL).forEach { tag ->
            composeRule.onNode(hasTestTag(tag) and inResourceIdWindow, useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    fun beginnerFailureShowsWhatHappenedAndRetrySavesWithoutAskingAgain() {
        val rig = newLearner(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        rig.api.beginnerResponse = { throw httpError(500) }
        goToPlacement(rig)

        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_BEGINNER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.CONFIRM_ACCEPT).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(text(R.string.placement_error_beginner_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_error_beginner_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_BEGINNER).assertIsDisplayed()

        rig.api.beginnerResponse = { LearnerLevelDto("A1") }
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_RETRY).assert(hasText(text(R.string.common_retry))).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(text(R.string.placement_beginner_confirm_title)).assertDoesNotExist()
        assertEquals(2, rig.api.beginnerCalls)
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT).assertIsDisplayed()
    }

    @Test
    fun resultShowsLevelPhraseAndGoalThreeAndStartLessonSendsTheGoalWithOnboardingCompleted() {
        val rig = learnerOnResult("B1")
        rig.api.settingsResponse = { progressDto(cefrLevel = "B1", completed = true, dailyGoal = 2) }
        open(rig)

        composeRule
            .onNodeWithTag(OnboardingTestTags.RESULT_LEVEL)
            .assert(hasContentDescription(text(R.string.placement_result_a11y, "B1", text(R.string.placement_level_name_b1))))
        composeRule.onNodeWithText(text(R.string.placement_level_phrase_b1)).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_BEGINNER).assertDoesNotExist()
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_SCALE).assert(hasContentDescription(text(R.string.placement_scale_a11y, "B1")))
        composeRule.onNodeWithText(text(R.string.placement_goal_title)).assert(isHeading())
        composeRule.onNodeWithTag(OnboardingTestTags.goalOption(3)).assertIsSelected()
        // Nada de XP, meta do dia ou sequência: os textos da tela são só os da S-04 (H4).
        assertEquals(resultTexts("B1"), screenTexts())
        assertTrue(backLeavesTheApp())

        // Trocar a meta não chama a API.
        composeRule.onNodeWithTag(OnboardingTestTags.goalOption(2)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.goalOption(2)).assertIsSelected()
        assertTrue(rig.api.settingsCalls.isEmpty())

        composeRule
            .onNodeWithTag(OnboardingTestTags.RESULT_START)
            .assert(hasText(text(R.string.placement_result_continue)))
            .performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("""{"daily_goal":2,"timezone":"America/Sao_Paulo","onboarding_completed":true}"""), rig.settingsJson)
        // Onboarding 03b: a meta gravada abre a S-43 com a meta escolhida, nada marcado (antes, Hoje direto).
        assertEquals(OnboardingUiState.Habit(goal = 2), vm.uiState.value)
        assertEquals(1, rig.savedProgress.size)
        assertEquals(true, rig.store.stored?.completed)
    }

    @Test
    fun goalSaveFailureKeepsTheLevelShowsWhatHappenedAndRetrySendsTheSameRequest() {
        val rig = learnerOnResult("A2")
        rig.api.settingsResponse = { throw httpError(500) }
        open(rig)

        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_START).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(text(R.string.placement_goal_error_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_goal_error_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_START).assert(hasText(text(R.string.common_retry)))
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_LEVEL).assertIsDisplayed()

        rig.api.settingsResponse = { progressDto(cefrLevel = "A2", completed = true) }
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_START).performClick()
        composeRule.waitForIdle()

        assertEquals(2, rig.api.settingsCalls.size)
        assertEquals(rig.api.settingsCalls[0], rig.api.settingsCalls[1])
        assertEquals(rig.settingsJson[0], rig.settingsJson[1])
        assertTrue(rig.settingsJson.none { it.contains("false") })
        // Onboarding 03b: gravada no "Tentar de novo", a S-43 com a meta (3, a que vem marcada).
        assertEquals(OnboardingUiState.Habit(goal = 3), vm.uiState.value)
    }

    @Test
    fun goalWithoutNetworkShowsNoInternetAndSendsNothing() {
        val rig = learnerOnResult("A1")
        open(rig)
        rig.connectivity.setOnline(false)

        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_START).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(text(R.string.placement_goal_offline_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.placement_goal_offline_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_START).assert(hasText(text(R.string.common_retry)))
        assertTrue(rig.api.settingsCalls.isEmpty())
    }

    @Test
    fun goalForALearnerWithoutLevelGoesBackToWelcome() {
        val rig = learnerOnResult("A1")
        rig.api.settingsResponse = { throw problemError(409, "learner_has_no_level") }
        open(rig)

        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_START).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME).assertIsDisplayed()
        assertEquals(null, rig.store.stored?.level)
    }

    @Test
    fun beginnerConflictUsesTheLevelThatCameAndChoosesResultOrTodayByTheOpening() {
        // 409 com A1 (o "Sou iniciante" anterior chegou) e a primeira abertura por concluir: S-04 com A1.
        val rig = newLearner(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        rig.api.beginnerResponse = { throw problemError(409, "learner_has_level", "A1") }
        rig.api.progressResponse = { progressDto(cefrLevel = "A1", completed = false) }
        goToPlacement(rig)

        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_BEGINNER).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.CONFIRM_ACCEPT).performClick()
        composeRule.waitForIdle()

        assertEquals(OnboardingUiState.LevelResult(PlacementLevel.A1, beginnerChosen = true), vm.uiState.value)

        // 409 de quem já concluiu a primeira abertura (aluno antigo, A2): Hoje.
        val done = newLearner(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        done.api.beginnerResponse = { throw problemError(409, "learner_has_level", "A2") }
        done.api.progressResponse = { progressDto(cefrLevel = "A2", completed = true) }
        val other = done.viewModel()
        composeRule.runOnUiThread { other.onStart() }
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            other.onBeginner()
            other.onBeginnerConfirm()
        }
        composeRule.waitForIdle()
        assertEquals(OnboardingUiState.Today, other.uiState.value)
    }

    @Test
    fun sameLumiAndLayoutForA1AndB2AndTheLumiStaysStillWithReducedMotion() {
        var state by mutableStateOf(OnboardingUiState.LevelResult(PlacementLevel.A1))
        composeRule.setContent {
            MoonglishTheme { LevelResultScreen(state = state, onGoalSelected = {}, onStartLesson = {}, reducedMotion = true) }
        }
        val still = MascotTestTags.still(MascotExpression.HAPPY)
        val a1Mascot = composeRule.onNodeWithTag(still, useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val a1Level = composeRule.onNodeWithTag(OnboardingTestTags.RESULT_LEVEL).getUnclippedBoundsInRoot()
        composeRule
            .onNodeWithTag(
                still,
                useUnmergedTree = true,
            ).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))

        state = OnboardingUiState.LevelResult(PlacementLevel.B2)
        composeRule.waitForIdle()

        assertEquals(a1Mascot, composeRule.onNodeWithTag(still, useUnmergedTree = true).getUnclippedBoundsInRoot())
        assertEquals(a1Level.top, composeRule.onNodeWithTag(OnboardingTestTags.RESULT_LEVEL).getUnclippedBoundsInRoot().top)
        composeRule.onNodeWithText(text(R.string.placement_level_phrase_b2)).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_BEGINNER).assertDoesNotExist()
    }

    @Test
    fun withFontAt200PercentTheGoalBecomesAListAndTheButtonsStayOnScreen() {
        var state by mutableStateOf<OnboardingUiState>(OnboardingUiState.LevelResult(PlacementLevel.B2))
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MoonglishTheme {
                    when (val screen = state) {
                        is OnboardingUiState.LevelResult ->
                            LevelResultScreen(
                                screen,
                                onGoalSelected = {},
                                onStartLesson = {},
                                reducedMotion = true,
                            )
                        is OnboardingUiState.Welcome -> WelcomeScreen(screen, onStart = {})
                        else -> Unit
                    }
                }
            }
        }

        composeRule.onNodeWithTag(OnboardingTestTags.RESULT_START).assertIsDisplayed()
        composeRule
            .onNodeWithTag(OnboardingTestTags.goalOption(3))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertIsSelected()

        state = OnboardingUiState.Welcome()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_PROBLEM).assert(hasText(text(R.string.welcome_problem)))
    }

    private companion object {
        const val PRIVACY_URL = "https://example.com/teste/privacidade"
    }
}
