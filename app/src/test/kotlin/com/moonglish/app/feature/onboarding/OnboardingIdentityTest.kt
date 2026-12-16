package com.moonglish.app.feature.onboarding

import android.content.Context
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.moonglish.app.R
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.MascotExpression
import com.moonglish.app.feature.today.MascotTestTags
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.PlacementServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.random.Random

/**
 * A primeira abertura com o Lumi novo (identidade nova, 07b; prévia 07a aprovada pelo dono):
 * - S-02: o Lumi acena uma vez e depois pisca a cada 3 a 5 s, parando em 20 s; a frase do problema
 *   (`welcome_problem`) num balão ao lado dele, como cabeçalho, lida pelo leitor de tela.
 * - S-03: o Lumi neutro só no carregando entre um trecho e outro ("Carregando o próximo trecho") que passa de
 *   500 ms (R4.3), o mesmo depois de uma resposta certa ou errada (D-05); no primeiro trecho, o indicador de sempre.
 * - S-04: o selo do nível entra com quique e o Lumi feliz toca uma vez.
 * - Com "Remover animações" ou falha ao carregar, os quadros parados.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h832dp")
class OnboardingIdentityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun text(id: Int): String = context.getString(id)

    private fun preload() {
        listOf(R.raw.lumi_acenando, R.raw.lumi_piscando, R.raw.lumi_feliz, R.raw.lumi_neutro_teste).forEach {
            LottieCompositionFactory.fromRawResSync(context, it)
        }
    }

    private fun blinks(): Int =
        composeRule
            .onNodeWithTag(OnboardingLumiTestTags.WELCOME_BLINK, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[WelcomeBlinks]

    // S-02

    @Test
    fun theWelcomeLumiWavesOnceThenBlinksEveryFewSecondsAndStopsAtTwentySeconds() {
        preload()
        var waved = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MoonglishTheme {
                CarouselLumi(
                    size = MoonglishSize.touchMin * 2,
                    settledPage = 0,
                    play = true,
                    reducedMotion = false,
                    onWaved = { waved++ },
                    nextBlinkDelay = { 3_000L },
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(300)
        assertTrue("acena ao entrar", exists(OnboardingLumiTestTags.WELCOME_WAVE))
        assertEquals("o balão ainda não", 0, waved)

        composeRule.mainClock.advanceTimeBy(700)
        assertTrue("depois do aceno, pisca", exists(OnboardingLumiTestTags.WELCOME_BLINK))
        assertEquals("o aceno acabou uma vez: o balão entra", 1, waved)
        assertEquals(0, blinks())

        composeRule.mainClock.advanceTimeBy(3_400)
        assertEquals("um piscar depois de 3 s", 1, blinks())

        composeRule.mainClock.advanceTimeBy(30_000)
        val stopped = blinks()
        assertEquals("piscares de 3 s em 3 s até 20 s, e para", 6, stopped)
        composeRule.mainClock.advanceTimeBy(10_000)
        assertEquals("não volta a piscar", stopped, blinks())
        assertEquals(1, waved)
    }

    @Test
    fun blinkIntervalsAreBetweenThreeAndFiveSeconds() {
        val random = Random(7)
        repeat(200) {
            val next = OnboardingLumiMotion.randomBlinkDelay(random)
            assertTrue("$next", next in 3_000L..5_000L)
        }
        assertEquals(20_000L, OnboardingLumiMotion.BLINK_STOP_MILLIS)
    }

    @Test
    fun theProblemIsInABalloonBesideTheLumiAsTheHeadingAndTheScreenReaderReadsIt() {
        preload()
        composeRule.setContent { MoonglishTheme { WelcomeScreen(state = OnboardingUiState.Welcome(), onStart = {}) } }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag(OnboardingLumiTestTags.WELCOME_BALLOON, useUnmergedTree = true)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        composeRule
            .onNode(hasText(text(R.string.welcome_problem)) and hasAnyAncestor(hasTestTag(OnboardingLumiTestTags.WELCOME_BALLOON)))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        // O balão fica ao lado do Lumi, à direita dele (8 dp de distância e a ponta), e o apoio fica abaixo dos dois.
        val balloon = composeRule.onNodeWithTag(OnboardingLumiTestTags.WELCOME_BALLOON, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val lumiTag =
            listOf(OnboardingLumiTestTags.WELCOME_WAVE, OnboardingLumiTestTags.WELCOME_BLINK, OnboardingLumiTestTags.WELCOME_STILL)
                .first(::exists)
        val lumi = composeRule.onNodeWithTag(lumiTag, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val body = composeRule.onNode(hasText(text(R.string.welcome_body)), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("ao lado do Lumi", balloon.left >= lumi.right)
        assertTrue("o apoio abaixo", body.top >= lumi.bottom)
        composeRule
            .onNodeWithTag(lumiTag, useUnmergedTree = true)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }

    @Test
    fun withRemoveAnimationsTheWelcomeLumiIsStillAndTheBalloonIsThere() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        var waved = 0
        composeRule.setContent {
            MoonglishTheme {
                CarouselLumi(
                    size = MoonglishSize.touchMin * 2,
                    settledPage = 0,
                    play = true,
                    reducedMotion = true,
                    onWaved = { waved++ },
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(exists(OnboardingLumiTestTags.WELCOME_STILL))
        assertFalse(exists(OnboardingLumiTestTags.WELCOME_WAVE))
        assertEquals("o balão já aparece", 1, waved)
    }

    @Test
    fun whenTheWaveFailsToLoadTheWelcomeLumiIsStill() {
        composeRule.setContent {
            MoonglishTheme {
                CarouselLumi(
                    size = MoonglishSize.touchMin * 2,
                    settledPage = 0,
                    play = true,
                    reducedMotion = false,
                    onWaved = {},
                    waveSpec = LottieCompositionSpec.JsonString("{ isto não é uma animação"),
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(OnboardingLumiTestTags.WELCOME_STILL) }
    }

    // S-03

    private lateinit var rig: OnboardingRig
    private lateinit var vm: OnboardingViewModel

    private fun openPlacement() {
        preload()
        rig = OnboardingRig(consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)))
        PlacementServer(rig.api).install()
        vm = rig.viewModel()
        composeRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            val placementTest by vm.placementTest.collectAsStateWithLifecycle()
            MoonglishTheme {
                OnboardingFlow(
                    state = state,
                    placementTest = placementTest,
                    actions = vm,
                    privacyPolicyUrl = "https://moonglish.app/privacidade",
                    linkOpener = { LinkOpenResult.CUSTOM_TAB },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.WELCOME_START).performClick()
        composeRule.waitForIdle()
    }

    private fun pass(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        composeRule.waitForIdle()
    }

    private fun item(): PlacementTestUiState.Item = vm.placementTest.value as PlacementTestUiState.Item

    /**
     * Responde o item [position] (certo ou errado) e espera o próximo trecho carregando: a pausa de "Resposta enviada"
     * (R4.2, no relógio da tela), o teto de 1 s da troca e os 500 ms até o carregando entre trechos aparecer (R4.3).
     */
    private fun answerAndWaitNext(
        position: Int,
        correct: Boolean,
    ) {
        rig.player.firstFramePages.value = emptySet()
        rig.player.emit(ClipPlayerEvent.Ready(PlacementServer.clipId(position)))
        composeRule.waitForIdle()
        rig.player.emit(ClipPlayerEvent.Ended(PlacementServer.clipId(position)))
        composeRule.waitForIdle()
        vm.onPlacementSelect(if (correct) PlacementServer.correctOptionId(position) else PlacementServer.wrongOptionId(position))
        composeRule.onNodeWithTag(OnboardingTestTags.PLACEMENT_ANSWER).performClick()
        pass(PlacementTestController.MIN_LOADING_MILLIS)
        composeRule.mainClock.advanceTimeBy(PlacementMotion.ANSWER_SENT_PAUSE_MILLIS)
        pass(PlacementTestController.SWAP_TIMEOUT_MILLIS)
        composeRule.mainClock.advanceTimeBy(OnboardingLumiMotion.PLACEMENT_DELAY_MILLIS)
        composeRule.waitForIdle()
    }

    /** O Lumi do carregando: o que respira ou o parado; nunca outra expressão. */
    private fun placementLumi(): String? =
        listOf(OnboardingLumiTestTags.PLACEMENT_BREATHING, OnboardingLumiTestTags.PLACEMENT_STILL).firstOrNull(::exists)

    private fun assertNoReaction() {
        listOf(MascotExpression.CELEBRATING, MascotExpression.ENCOURAGING, MascotExpression.HAPPY).forEach { expression ->
            assertFalse(exists(MascotTestTags.animation(expression)))
            assertFalse(exists(MascotTestTags.still(expression)))
        }
    }

    @Test
    fun theNeutralLumiShowsOnlyBetweenClipsAndNeverReactsToTheAnswer() {
        openPlacement()
        // O primeiro trecho carregando: o indicador de sempre, sem o Lumi.
        composeRule
            .onNodeWithTag(OnboardingTestTags.PLACEMENT_LOADING)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.placement_loading_first))))
        assertEquals(null, placementLumi())

        // Depois de uma resposta certa: o Lumi neutro e "Carregando o próximo trecho".
        answerAndWaitNext(position = 1, correct = true)
        assertTrue(item().afterAnswer)
        composeRule
            .onNodeWithTag(OnboardingTestTags.PLACEMENT_LOADING)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.placement_loading_next))))
        val afterCorrect = placementLumi()
        assertTrue("o Lumi neutro no carregando entre trechos", afterCorrect != null)
        assertNoReaction()

        // Depois de uma resposta errada: o mesmo Lumi, sem reação.
        answerAndWaitNext(position = 2, correct = false)
        assertEquals("o mesmo, certo ou errado (D-05)", afterCorrect, placementLumi())
        assertNoReaction()

        // Com o trecho pronto, o Lumi sai.
        rig.player.emit(ClipPlayerEvent.Ready(PlacementServer.clipId(3)))
        composeRule.waitForIdle()
        assertEquals(null, placementLumi())
    }

    @Test
    fun withRemoveAnimationsTheTestLumiIsStill() {
        composeRule.setContent { MoonglishTheme { PlacementLumi(size = MoonglishSize.touchMin * 2, reducedMotion = true) } }
        composeRule.waitForIdle()
        assertTrue(exists(OnboardingLumiTestTags.PLACEMENT_STILL))
        assertFalse(exists(OnboardingLumiTestTags.PLACEMENT_BREATHING))
    }

    @Test
    fun whenTheBreathingFailsToLoadTheTestLumiIsStill() {
        composeRule.setContent {
            MoonglishTheme {
                PlacementLumi(
                    size = MoonglishSize.touchMin * 2,
                    reducedMotion = false,
                    spec = LottieCompositionSpec.JsonString("{ isto não é uma animação"),
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(OnboardingLumiTestTags.PLACEMENT_STILL) }
    }

    // S-04

    private fun showResult(reducedMotion: Boolean) {
        preload()
        composeRule.setContent {
            MoonglishTheme {
                LevelResultScreen(
                    state = OnboardingUiState.LevelResult(PlacementLevel.B1),
                    onGoalSelected = {},
                    onStartLesson = {},
                    reducedMotion = reducedMotion,
                )
            }
        }
    }

    @Test
    fun theLevelBouncesInAndTheHappyLumiPlaysOnce() {
        composeRule.mainClock.autoAdvance = false
        showResult(reducedMotion = false)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(200)
        val start = composeRule.onNodeWithTag(OnboardingTestTags.RESULT_BADGE, useUnmergedTree = true).getUnclippedBoundsInRoot()
        composeRule.mainClock.advanceTimeBy(1_000)
        val end = composeRule.onNodeWithTag(OnboardingTestTags.RESULT_BADGE, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("o selo sobe até o lugar: $start, $end", start.top > end.top)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(MascotTestTags.animation(MascotExpression.HAPPY)) }
        assertEquals("o lumi-feliz do Lumi novo", R.raw.lumi_feliz, MascotExpression.HAPPY.animation)
    }

    @Test
    fun withRemoveAnimationsTheResultIsStillAndTheLevelOnlyFades() {
        composeRule.mainClock.autoAdvance = false
        showResult(reducedMotion = true)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(50)
        val early = composeRule.onNodeWithTag(OnboardingTestTags.RESULT_BADGE, useUnmergedTree = true).getUnclippedBoundsInRoot()
        composeRule.mainClock.advanceTimeBy(1_000)
        val end = composeRule.onNodeWithTag(OnboardingTestTags.RESULT_BADGE, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals("o selo não se move", end, early)
        assertTrue(exists(MascotTestTags.still(MascotExpression.HAPPY)))
        assertFalse(exists(MascotTestTags.animation(MascotExpression.HAPPY)))
    }
}
