package com.moonglish.app.feature.today

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.AnswerOutcome
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.GradedBy
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Estrela cadente das seguidas (identidade nova, 05d; ficha `seguidas-estrela-cadente.motion.json`): toca
 * o trecho seguidas-3 no 3º acerto de primeira seguido, seguidas-5 no 5º e seguidas-10 no 10º; nos outros
 * números, só a pílula. Cai no centro da estrela da pílula "N seguidas" (opção 1), espelhada quando o alvo
 * está na metade esquerda; decorativa, por cima da página, sem bloquear o botão. Com "Remover animações",
 * nenhuma estrela.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class InARowStarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)

    @Test
    fun eachMilestonePlaysItsOwnSegment() {
        assertEquals("seguidas-3", InARowStarRules.markerFor(3))
        assertEquals("seguidas-5", InARowStarRules.markerFor(5))
        assertEquals("seguidas-10", InARowStarRules.markerFor(10))
        listOf(null, 0, 1, 2, 4, 6, 9, 11, 15, 20).forEach { count ->
            assertNull("$count: só a pílula", InARowStarRules.markerFor(count))
        }
    }

    @Test
    fun theStarComesFromTheFarSideAndHitsTheTarget() {
        // Composição de 360 por 240 em px; impacto em (300, 80).
        val right = InARowStarRules.placement(Offset(320f, 400f), pageWidth = 400f, width = 360f, height = 240f)
        assertFalse("alvo à direita: posição normal", right.mirrored)
        assertEquals(20f, right.left, 0.01f)
        assertEquals(320f, right.top, 0.01f)

        val left = InARowStarRules.placement(Offset(35f, 382f), pageWidth = 360f, width = 360f, height = 240f)
        assertTrue("alvo à esquerda (a pílula): espelhada", left.mirrored)
        assertEquals("impacto em 60 de 360 depois de espelhar", -25f, left.left, 0.01f)
        assertEquals(302f, left.top, 0.01f)
    }

    private fun answered(
        correctInARow: Int,
        phase: ExercisePhase = ExercisePhase.FEEDBACK,
    ) = ExerciseProgress(
        index = 0,
        total = 2,
        phase = phase,
        outcome = AnswerOutcome(correct = true, expectedAnswer = "Ele vai pegar um café.", gradedBy = GradedBy.SERVER),
        openCount = 1,
        correctInARow = correctInARow,
    )

    private fun inExercise(progress: ExerciseProgress) =
        LessonStageState(
            lessonId = detail.id,
            durationMs = 6_000,
            clipStatus = ClipStatus.Ready,
            inExercise = true,
            started = true,
            stage3Available = true,
            visitId = "visita-1",
            exercise = progress,
        )

    private var continued = 0

    private fun showPage(progress: () -> ExerciseProgress) {
        val actions =
            object : LessonActions {
                override fun onContinueAfterAnswer() {
                    continued++
                }
            }
        composeRule.setContent {
            MoonglishTheme {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = inExercise(progress()),
                    actions = actions,
                )
            }
        }
    }

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun anyStar(): Boolean = listOf("seguidas-3", "seguidas-5", "seguidas-10").any { exists(LessonReactionTestTags.star(it)) }

    @Test
    fun theFifthInARowPlaysTheFiveSegmentOnThePillWithoutBlockingTheButton() {
        var progress by mutableStateOf(answered(correctInARow = 5))
        showPage { progress }
        val star = LessonReactionTestTags.star("seguidas-5")
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(star) }
        assertFalse(exists(LessonReactionTestTags.star("seguidas-3")))
        composeRule
            .onNodeWithTag(star, useUnmergedTree = true)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))

        // A pílula fica na metade esquerda: a estrela vem espelhada, da direita, e cobre o alvo.
        val pill = composeRule.onNodeWithTag(LessonReactionTestTags.IN_A_ROW).getUnclippedBoundsInRoot()
        val starBounds = composeRule.onNodeWithTag(star, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val page = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertTrue("a pílula está à esquerda", pill.right < page.right / 2)
        assertTrue("a estrela começa antes do alvo: $starBounds, $pill", starBounds.left < pill.right)
        assertTrue("e vem do lado direito da página: $starBounds, $page", starBounds.right > page.right / 2)

        // O botão do painel responde com a estrela na tela.
        progress = answered(correctInARow = 5, phase = ExercisePhase.ANSWERED)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LessonTestTags.EXERCISE_CONTINUE).performClick()
        assertEquals(1, continued)
    }

    @Test
    fun theThirdAndTheTenthPlayTheirSegments() {
        var progress by mutableStateOf(answered(correctInARow = 3))
        showPage { progress }
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(LessonReactionTestTags.star("seguidas-3")) }

        // O exercício seguinte, no 10º acerto seguido (cada resposta com uma chave nova de reação).
        progress = answered(correctInARow = 10).copy(openCount = 2, index = 1)
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(LessonReactionTestTags.star("seguidas-10")) }
        assertFalse(exists(LessonReactionTestTags.star("seguidas-3")))
    }

    @Test
    fun otherCountsShowOnlyThePill() {
        showPage { answered(correctInARow = 4) }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        assertTrue(exists(LessonReactionTestTags.IN_A_ROW))
        assertFalse(anyStar())
    }

    @Test
    fun withRemoveAnimationsNoStarAppears() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        showPage { answered(correctInARow = 3) }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        assertTrue("a pílula aparece", exists(LessonReactionTestTags.IN_A_ROW))
        assertFalse(anyStar())
    }
}
