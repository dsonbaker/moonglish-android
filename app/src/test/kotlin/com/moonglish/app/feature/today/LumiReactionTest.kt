package com.moonglish.app.feature.today

import android.content.Context
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.AnswerOutcome
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.GradedBy
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * C3 da 05g, com o Lumi novo da identidade nova (05b): o Lumi reage à resposta. Acerto: "comemorando"
 * (`lumi-comemorando`, no lugar do antigo "feliz") com uma vibração leve; erro: "encorajando" com
 * outra vibração leve; na S-11, a comemoração toca uma vez sem bloquear toque nem deslize (na identidade nova, 05d, a órbita e
 * o Lumi comemorando, ou a Superlua na lição sem erro). Sem vibração
 * quando o sistema a desliga. Com "Remover animações" ou falha da animação, o quadro parado da
 * expressão, e a lição segue. Enquanto a animação carrega, o espaço fica vazio (05h: o quadro parado
 * é o último quadro e faria o Lumi piscar). O Lumi é decorativo: o leitor de tela lê o texto.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class LumiReactionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)

    private fun answered(
        correct: Boolean,
        phase: ExercisePhase = ExercisePhase.FEEDBACK,
        openCount: Int = 1,
        index: Int = 0,
    ) = ExerciseProgress(
        index = index,
        total = 2,
        phase = phase,
        outcome = AnswerOutcome(correct = correct, expectedAnswer = "Ele vai pegar um café.", gradedBy = GradedBy.SERVER),
        openCount = openCount,
    )

    private fun inExercise(progress: ExerciseProgress) =
        LessonStageState(
            lessonId = detail.id,
            durationMs = 6_000,
            clipStatus = ClipStatus.Ready,
            inExercise = true,
            started = true,
            stage3Available = true,
            exercise = progress,
        )

    private fun showPage(
        session: LessonStageState,
        actions: LessonActions = LessonActions,
    ) {
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = session,
                    actions = actions,
                )
            }
        }
    }

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(tag: String) = composeRule.waitUntil(timeoutMillis = 5_000) { exists(tag) }

    /** Nada para o leitor de tela: sem texto, sem descrição e sem ação de toque. */
    private val decorative =
        SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription) and
            SemanticsMatcher.keyNotDefined(SemanticsProperties.Text) and
            SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick)

    @Test
    fun theAcertoUsesTheApprovedComemorandoAndTheErroTheEncorajandoWithTheirStillFrames() {
        val correct = requireNotNull(answered(correct = true).mascotReaction()).expression
        val wrong = requireNotNull(answered(correct = false).mascotReaction()).expression
        assertEquals("acerto: a animação aprovada na 05a", R.raw.lumi_comemorando, correct.animation)
        assertEquals("acerto: o quadro parado do comemorando", R.drawable.ill_lumi_comemorando, correct.still)
        assertEquals("erro: a animação aprovada na 05a", R.raw.lumi_encorajando, wrong.animation)
        assertEquals("erro: o quadro parado do encorajando", R.drawable.ill_lumi_encorajando, wrong.still)
        assertEquals(R.raw.celebration_licao_concluida, MascotExpression.LESSON_CELEBRATION.animation)
        assertEquals(R.drawable.ill_lumi_comemorando, MascotExpression.LESSON_CELEBRATION.still)
        // 07b: o lumi-feliz voltou, refeito no Lumi novo, só para o resultado do nível (S-04); o acerto é o comemorando.
        assertEquals(R.raw.lumi_feliz, MascotExpression.HAPPY.animation)

        // As reações tocam em menos de 1 s, como nas fichas (comemorando 700 ms, encorajando 750 ms).
        listOf(R.raw.lumi_comemorando to 700f, R.raw.lumi_encorajando to 750f).forEach { (raw, ms) ->
            val duration = requireNotNull(LottieCompositionFactory.fromRawResSync(context, raw).value).duration
            assertEquals(ms, duration, 20f)
        }
    }

    @Test
    fun aCorrectAnswerBringsCelebratingWithConfirmAndAWrongOneEncouragingWithReject() {
        assertEquals(MascotReaction(MascotExpression.CELEBRATING, ReactionHaptic.CONFIRM), answered(correct = true).mascotReaction())
        assertEquals(MascotReaction(MascotExpression.ENCOURAGING, ReactionHaptic.REJECT), answered(correct = false).mascotReaction())
        assertEquals(
            "depois da pausa do D1, o mesmo Lumi",
            MascotExpression.CELEBRATING,
            answered(correct = true, phase = ExercisePhase.ANSWERED).mascotReaction()?.expression,
        )
        assertNull("antes da resposta, nada", ExerciseProgress(index = 0, total = 2).mascotReaction())
        assertNull("a correção ainda não voltou", answered(true, phase = ExercisePhase.CHECKING).copy(outcome = null).mascotReaction())
    }

    @Test
    fun theReactionPlaysTheAnimationOfTheExpressionAndTheScreenReaderOnlyReadsTheText() {
        showPage(inExercise(answered(correct = true)))

        waitFor(MascotTestTags.animation(MascotExpression.CELEBRATING))
        composeRule
            .onNodeWithTag(MascotTestTags.animation(MascotExpression.CELEBRATING), useUnmergedTree = true)
            .assert(decorative)
        // A faixa é lida só pelo texto ("Você acertou."), sem o Lumi.
        composeRule
            .onNodeWithTag(LessonTestTags.EXERCISE_FEEDBACK)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf(AnnotatedString(text(R.string.exercise_correct)))))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }

    private fun badgeBounds() =
        composeRule
            .onNodeWithTag(LessonReactionTestTags.OUTCOME_BADGE, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

    /** Abre a página com o resultado e devolve onde o selo da faixa está a cada instante pedido (ms). */
    private fun badgePositions(
        correct: Boolean,
        vararg atMillis: Long,
    ): List<DpRect> {
        composeRule.mainClock.autoAdvance = false
        showPage(inExercise(answered(correct = correct)))
        composeRule.mainClock.advanceTimeByFrame()
        var elapsed = 0L
        return atMillis.map { at ->
            composeRule.mainClock.advanceTimeBy(at - elapsed)
            elapsed = at
            badgeBounds()
        }
    }

    @Test
    fun theCorrectBandRisesWithABounceIntoPlace() {
        val (start, peak, rest) = badgePositions(correct = true, 16, 272, 1_200)
        assertTrue("começa abaixo do lugar", start.top > rest.top + 1.dp)
        assertTrue("no quique, passa um pouco acima do lugar", peak.top < rest.top - 1.dp)
        assertEquals("sem tremor no acerto", rest.left, peak.left)
    }

    @Test
    fun theWrongBandRisesThenShakesLightlyAndRestsInPlace() {
        val (start, shake, rest) = badgePositions(correct = false, 16, 340, 1_200)
        assertTrue("começa abaixo do lugar", start.top > rest.top + 1.dp)
        assertEquals("já subiu quando treme", rest.top, shake.top)
        assertTrue("treme de leve para o lado", abs((shake.left - rest.left).value) in 1f..6f)
    }

    @Test
    fun withRemoveAnimationsTheBandsDoNotMove() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val (start, middle, rest) = badgePositions(correct = false, 16, 340, 1_200)
        assertEquals(rest, start)
        assertEquals(rest, middle)
    }

    @Test
    fun aWrongAnswerPlaysEncouraging() {
        showPage(inExercise(answered(correct = false)))

        waitFor(MascotTestTags.animation(MascotExpression.ENCOURAGING))
        assertTrue(!exists(MascotTestTags.animation(MascotExpression.CELEBRATING)))
    }

    @Test
    fun eachAnswerVibratesOnceConfirmForCorrectAndRejectForWrong() {
        val performed = mutableListOf<ReactionHaptic>()
        var progress by mutableStateOf<ExerciseProgress?>(ExerciseProgress(index = 0, total = 2, openCount = 1))
        composeRule.setContent { MascotHapticEffect(progress, haptics = { performed += it }) }
        composeRule.waitForIdle()
        assertTrue("respondendo, nada vibra", performed.isEmpty())

        progress = answered(correct = true)
        composeRule.waitForIdle()
        assertEquals(listOf(ReactionHaptic.CONFIRM), performed)

        // A pausa do D1 acaba e o resultado continua na tela: não vibra de novo.
        progress = answered(correct = true, phase = ExercisePhase.ANSWERED)
        composeRule.waitForIdle()
        assertEquals(listOf(ReactionHaptic.CONFIRM), performed)

        // Próximo exercício, resposta errada: a outra vibração leve.
        progress = ExerciseProgress(index = 1, total = 2, openCount = 2)
        composeRule.waitForIdle()
        progress = answered(correct = false, openCount = 2, index = 1)
        composeRule.waitForIdle()
        assertEquals(listOf(ReactionHaptic.CONFIRM, ReactionHaptic.REJECT), performed)
    }

    @Test
    fun theDeviceVibratesWithTheSystemConstants() {
        assertEquals(HapticFeedbackConstants.CONFIRM, reactionHapticFeedback(ReactionHaptic.CONFIRM, systemHapticsOn = true))
        assertEquals(HapticFeedbackConstants.REJECT, reactionHapticFeedback(ReactionHaptic.REJECT, systemHapticsOn = true))
        assertNotEquals(
            "as duas vibrações são diferentes",
            reactionHapticFeedback(ReactionHaptic.CONFIRM, true),
            reactionHapticFeedback(ReactionHaptic.REJECT, true),
        )

        val view = vibrateOnScreen(answered(correct = true))
        assertEquals(HapticFeedbackConstants.CONFIRM, shadowOf(view).lastHapticFeedbackPerformed())
    }

    @Test
    fun noVibrationWhenTheSystemTurnsItOff() {
        Settings.System.putInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 0)
        assertNull(reactionHapticFeedback(ReactionHaptic.CONFIRM, systemHapticsOn = systemHapticsEnabled(context)))
        assertNull(reactionHapticFeedback(ReactionHaptic.REJECT, systemHapticsOn = false))

        val view = vibrateOnScreen(answered(correct = true))
        assertNotEquals(HapticFeedbackConstants.CONFIRM, shadowOf(view).lastHapticFeedbackPerformed())
        assertNotEquals(HapticFeedbackConstants.REJECT, shadowOf(view).lastHapticFeedbackPerformed())
    }

    /** A vibração real, pela `View` da tela, com a configuração do sistema. */
    private fun vibrateOnScreen(progress: ExerciseProgress): View {
        lateinit var view: View
        composeRule.setContent {
            view = LocalView.current
            MascotHapticEffect(progress, haptics = rememberReactionHaptics())
        }
        composeRule.waitForIdle()
        return view
    }

    @Test
    fun withRemoveAnimationsTheStillFrameOfTheExpressionAppearsAndTheLessonGoesOn() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        var continued = 0
        val actions =
            object : LessonActions {
                override fun onContinueAfterAnswer() {
                    continued++
                }
            }
        var session by mutableStateOf(inExercise(answered(correct = false)))
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = session,
                    actions = actions,
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()

        assertTrue(exists(MascotTestTags.still(MascotExpression.ENCOURAGING)))
        assertTrue("sem animação", !exists(MascotTestTags.animation(MascotExpression.ENCOURAGING)))
        composeRule.onNodeWithTag(MascotTestTags.still(MascotExpression.ENCOURAGING), useUnmergedTree = true).assert(decorative)

        session = inExercise(answered(correct = false, phase = ExercisePhase.ANSWERED))
        composeRule.onNodeWithTag(LessonTestTags.EXERCISE_CONTINUE).performClick()
        assertEquals("a lição segue", 1, continued)
    }

    @Test
    fun whenTheAnimationFailsToLoadTheStillFrameStaysAndNothingBreaks() {
        var spec by mutableStateOf<LottieCompositionSpec>(LottieCompositionSpec.JsonString("{ isto não é uma animação"))
        composeRule.setContent {
            MoonglishTheme {
                Mascot(expression = MascotExpression.CELEBRATING, play = true, reducedMotion = false, spec = spec)
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(MascotTestTags.still(MascotExpression.CELEBRATING)) }
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
        assertTrue(exists(MascotTestTags.still(MascotExpression.CELEBRATING)))
        assertTrue("a animação inválida não aparece", !exists(MascotTestTags.animation(MascotExpression.CELEBRATING)))

        // O mesmo Mascot com o arquivo do app carrega a animação: a falha acima é do arquivo.
        spec = LottieCompositionSpec.RawRes(R.raw.lumi_comemorando)
        waitFor(MascotTestTags.animation(MascotExpression.CELEBRATING))
    }

    @Test
    fun theCelebrationPlaysOnceOnTheS11WithinThreeSecondsWithoutBlockingTheButtons() {
        var next = 0
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonCompletedLayout(
                    result = LessonResult(correctCount = 1, total = 2),
                    delivery = null,
                    reduction = detail.focusReduction,
                    onNextLesson = { next++ },
                    completedBadge = false,
                    reducedMotion = false,
                )
            }
        }
        // Identidade nova (05d): depois da órbita, o Lumi do resultado comemora (lumi-comemorando).
        waitFor(MascotTestTags.animation(MascotExpression.CELEBRATING))
        composeRule
            .onNodeWithTag(MascotTestTags.animation(MascotExpression.CELEBRATING), useUnmergedTree = true)
            .assert(decorative)

        // Com a comemoração tocando, o botão responde.
        composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT).performClick()
        assertEquals(1, next)

        // Uma vez, sem laço, e no máximo 3 s (a órbita tem 1,4 s); as reações duram menos de 1 s.
        val orbit = requireNotNull(LottieCompositionFactory.fromRawResSync(context, R.raw.celebration_licao_concluida_orbita).value)
        assertTrue(orbit.duration <= 3_000f)
        listOf(R.raw.lumi_comemorando, R.raw.lumi_encorajando).forEach { raw ->
            assertTrue(requireNotNull(LottieCompositionFactory.fromRawResSync(context, raw).value).duration < 1_000f)
        }
        composeRule.mainClock.advanceTimeBy(3_000)
        composeRule.waitForIdle()
        // O toque no botão também pulou a montagem (05d): o Lumi fica no quadro parado, o último quadro.
        assertTrue("parado no último quadro, na tela", exists(MascotTestTags.still(MascotExpression.CELEBRATING)))
    }

    @Test
    fun withRemoveAnimationsTheS11ShowsTheStillFrame() {
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonCompletedLayout(
                    result = LessonResult(correctCount = 2, total = 2),
                    delivery = null,
                    reduction = null,
                    onNextLesson = {},
                    completedBadge = false,
                    reducedMotion = true,
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        // Lição sem erro: o quadro parado da Superlua, sem a órbita e sem a animação.
        assertTrue(exists(MascotTestTags.still(MascotExpression.SUPERMOON)))
        assertTrue(!exists(LessonCelebrationTestTags.SUPERMOON_ANIMATION))
        assertTrue(!exists(LessonCelebrationTestTags.ORBIT))
    }

    @Test
    fun whileTheAnimationLoadsTheLumiTakesItsPlaceWithoutTheStillFrame() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MoonglishTheme {
                Mascot(
                    expression = MascotExpression.CELEBRATING,
                    play = true,
                    reducedMotion = false,
                    spec = LottieCompositionSpec.RawRes(R.raw.lumi_comemorando),
                )
            }
        }

        assertTrue("o espaço reservado", exists(MascotTestTags.loading(MascotExpression.CELEBRATING)))
        assertFalse("sem o quadro parado (o último quadro)", exists(MascotTestTags.still(MascotExpression.CELEBRATING)))

        composeRule.mainClock.autoAdvance = true
        waitFor(MascotTestTags.animation(MascotExpression.CELEBRATING))
        assertFalse(exists(MascotTestTags.still(MascotExpression.CELEBRATING)))
        assertFalse(exists(MascotTestTags.loading(MascotExpression.CELEBRATING)))
    }

    private fun text(id: Int): String = context.getString(id)
}
