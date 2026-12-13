package com.moonglish.app.feature.lesson

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.attempts.AttemptResult
import com.moonglish.app.data.attempts.GradedAttempt
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DailyGoalRecorder
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.LessonCompletedTestTags
import com.moonglish.app.feature.today.LessonPage
import com.moonglish.app.feature.today.TodayLesson
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Ticket 05 do Progresso diário, subtarefa f, C1 (estados.md seção 7, PD-02-13): depois que a S-11 aparece, um
 * `xp_earned` diferente do servidor (a fila sem rede que entregou depois) não muda o "+N XP" nem a linha da
 * lição do cartão enquanto ele está na tela. O total da lição, que segue para o resto do app, fica com o
 * valor do servidor. Antes da S-11, a correção continua trocando a resposta e o total na hora.
 */
@RunWith(AndroidJUnit4::class)
class LessonCompletedServerXpTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val choiceId = ExerciseFlowHarness.CHOICE_ID
    private val gapId = ExerciseFlowHarness.GAP_ID

    /** A correção do servidor da Tentativa [key], com o `xp_earned` dele. */
    private fun graded(
        key: String,
        exerciseId: String,
        xp: Int,
    ) = GradedAttempt(key, exerciseId, AttemptResult(exerciseId, 1, correct = true, expectedAnswer = "x", xpEarned = xp))

    /** Sem rede, os 2 exercícios certos de primeira (+20 XP do aparelho) até a S-11. */
    private fun ExerciseFlowHarness.finishOfflineWithTwoCorrect() {
        online = false
        startPlaying()
        controller.follow()
        chooseCorrect()
        waitFeedback()
        next()
        type("gonna")
        waitFeedback()
        next()
        assertEquals(ExercisePhase.FINISHED, progress.phase)
    }

    @Test
    fun aServerXpThatArrivesAfterTheS11KeepsTheCardAndUpdatesTheLessonTotal() =
        runTest {
            val graded = MutableSharedFlow<GradedAttempt>(extraBufferCapacity = 4)
            val lesson = ExerciseFlowHarness(this, gradedAttempts = graded)
            lesson.finishOfflineWithTwoCorrect()
            assertEquals(20, lesson.progress.xpEarned)
            assertEquals(20, lesson.progress.cardXp)

            // A rede voltou: o servidor já tinha um acerto da escolha (outro aparelho) e dá 0 nela.
            graded.tryEmit(graded("chave-1", choiceId, xp = 0))
            lesson.advance(0)

            assertEquals("o cartão fica como apareceu", 20, lesson.progress.cardXp)
            assertEquals("o total da lição recebe o do servidor", 10, lesson.progress.xpEarned)
            // Subir também não muda o cartão.
            graded.tryEmit(graded("chave-2", gapId, xp = 15))
            lesson.advance(0)
            assertEquals(20, lesson.progress.cardXp)
            assertEquals(15, lesson.progress.xpEarned)
        }

    @Test
    fun beforeTheS11TheServerXpStillChangesTheAnswerAndTheTotal() =
        runTest {
            val graded = MutableSharedFlow<GradedAttempt>(extraBufferCapacity = 4)
            val lesson = ExerciseFlowHarness(this, gradedAttempts = graded)
            lesson.online = false
            lesson.startPlaying()
            lesson.controller.follow()
            lesson.chooseCorrect()

            graded.tryEmit(graded("chave-1", choiceId, xp = 0))
            lesson.advance(0)

            assertEquals(0, lesson.progress.outcomeXp)
            assertEquals(0, lesson.progress.xpEarned)
            assertNull("sem S-11, nada fixado", lesson.progress.completedXp)
            assertEquals(0, lesson.progress.cardXp)
        }

    /** A S-11 de verdade, ligada ao estado do controlador, com o servidor respondendo depois que ela aparece. */
    private fun showS11AndCorrectIt(goal: DailyGoalRecorder) {
        val scope = TestScope()
        val graded = MutableSharedFlow<GradedAttempt>(extraBufferCapacity = 4)
        val lesson = ExerciseFlowHarness(scope, gradedAttempts = graded, dailyGoal = goal)
        lesson.finishOfflineWithTwoCorrect()
        val detail = lesson.detail
        composeRule.setContent {
            val session by lesson.controller.state.collectAsStateWithLifecycle()
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false),
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = session,
                    haptics = {},
                )
            }
        }
        composeRule.waitForIdle()

        graded.tryEmit(graded("chave-1", choiceId, xp = 0))
        lesson.advance(0)
        composeRule.waitForIdle()
        assertEquals("o servidor já respondeu", 10, lesson.progress.xpEarned)
    }

    @Test
    fun theOpenS11KeepsItsPlus20XpWhenTheServerSays10() {
        showS11AndCorrectIt(DailyGoalRecorder { DailyGoalOutcome(completedToday = 1, goal = 3, metNow = false) })

        composeRule
            .onNodeWithTag(LessonCompletedTestTags.TITLE)
            .assert(hasContentDescription(context.getString(R.string.done_xp, 20), substring = true))
    }

    @Test
    fun theOpenGoalMetS11KeepsItsLessonLine() {
        val metNow = DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, streak = 5, streakBefore = 4)
        showS11AndCorrectIt(DailyGoalRecorder { metNow })

        composeRule
            // A antiga linha da lição virou os cartões (05d): acertos e XP lidos com o título.
            .onNodeWithTag(LessonCompletedTestTags.TITLE)
            .assert(
                hasContentDescription(context.getString(R.string.done_score, 2, 2), substring = true) and
                    hasContentDescription(context.getString(R.string.done_xp, 20), substring = true),
            )
    }
}
