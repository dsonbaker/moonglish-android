package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.completions.CompletionDelivery
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.AnswerOutcome
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.GradedBy
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.testing.GAP_EXERCISE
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
 * C3 da 05h: o leitor de tela lê a frase da lacuna com a voz do inglês nos trechos em inglês e
 * "lacuna" no lugar do espaço; o resultado ("Você acertou." ou "Não era essa resposta.") entra numa
 * região viva que já estava na tela antes da resposta (um nó novo com região viva não é anunciado); e
 * a nota de envio da S-11 também.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ExerciseAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)

    private fun inExercise(progress: ExerciseProgress) =
        LessonStageState(
            lessonId = detail.id,
            durationMs = 6_000,
            visitId = "visita-1",
            clipStatus = ClipStatus.Ready,
            inExercise = true,
            started = true,
            stage3Available = true,
            exercise = progress,
        )

    private fun answering(index: Int) = ExerciseProgress(index = index, total = 2, openCount = index + 1)

    private fun answered(
        index: Int,
        correct: Boolean,
    ) = answering(index).copy(
        phase = ExercisePhase.FEEDBACK,
        selectedOptionId = if (index == 0) "0197c9e0-5a00-7000-8000-000000000312" else null,
        outcome = AnswerOutcome(correct = correct, expectedAnswer = "gonna", gradedBy = GradedBy.SERVER),
    )

    private fun showPage(session: () -> LessonStageState) {
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = session(),
                    haptics = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun node(tag: String): SemanticsNode =
        composeRule
            .onAllNodes(hasTestTag(tag))
            .fetchSemanticsNodes()
            .single()

    private fun exists(tag: String): Boolean = composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theGapSentenceKeepsTheEnglishVoiceAndReadsTheBlankAsLacuna() {
        showPage { inExercise(answering(index = 1)) }

        val sentence = node(LessonTestTags.EXERCISE_GAP_SENTENCE)
        val spoken = sentence.config[SemanticsProperties.Text].single()
        val blank = text(R.string.exercise_gap_blank_a11y)
        assertEquals(GAP_EXERCISE.textBefore + blank + GAP_EXERCISE.textAfter, spoken.text)
        assertNull("sem descrição em texto simples por cima", sentence.config.getOrNull(SemanticsProperties.ContentDescription))

        val english = spoken.englishRanges()
        val afterStart = GAP_EXERCISE.textBefore.length + blank.length
        assertTrue("o começo da frase em inglês", english.covers(0 until GAP_EXERCISE.textBefore.length))
        assertTrue("o fim da frase em inglês", english.covers(afterStart until spoken.text.length))
        assertFalse(
            "\"lacuna\" com a voz do português",
            english.any { range -> GAP_EXERCISE.textBefore.length in range },
        )
    }

    @Test
    fun theResultIsAnnouncedByALiveRegionThatWasAlreadyThereBeforeTheAnswer() {
        var session by mutableStateOf(inExercise(answering(index = 0)))
        showPage { session }

        val region = node(LessonTestTags.EXERCISE_FEEDBACK_REGION)
        assertEquals(LiveRegionMode.Polite, region.config.getOrNull(SemanticsProperties.LiveRegion))
        assertNull("vazia, nada para ler", region.config.getOrNull(SemanticsProperties.Text))

        session = inExercise(answered(index = 0, correct = true))
        composeRule.waitForIdle()

        val result = node(LessonTestTags.EXERCISE_FEEDBACK)
        assertEquals("o mesmo nó de antes da resposta", region.id, result.id)
        assertEquals(LiveRegionMode.Polite, result.config.getOrNull(SemanticsProperties.LiveRegion))
        assertEquals(listOf(AnnotatedString(text(R.string.exercise_correct))), result.config[SemanticsProperties.Text])
        assertFalse(exists(LessonTestTags.EXERCISE_FEEDBACK_REGION))
    }

    @Test
    fun aWrongAnswerIsAnnouncedTheSameWay() {
        var session by mutableStateOf(inExercise(answering(index = 1)))
        showPage { session }
        val region = node(LessonTestTags.EXERCISE_FEEDBACK_REGION)

        session = inExercise(answered(index = 1, correct = false))
        composeRule.waitForIdle()

        val result = node(LessonTestTags.EXERCISE_FEEDBACK)
        assertEquals(region.id, result.id)
        assertEquals(LiveRegionMode.Polite, result.config.getOrNull(SemanticsProperties.LiveRegion))
        assertEquals(listOf(AnnotatedString(text(R.string.exercise_wrong))), result.config[SemanticsProperties.Text])
    }

    @Test
    fun theS11SendingNoteIsAnnouncedByALiveRegionThatWasAlreadyOnTheCard() {
        var delivery by mutableStateOf<CompletionDelivery?>(null)
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonCompletedLayout(
                    result = LessonResult(correctCount = 1, total = 2),
                    delivery = delivery,
                    reduction = detail.focusReduction,
                    onNextLesson = {},
                    completedBadge = false,
                    reducedMotion = true,
                )
            }
        }
        composeRule.waitForIdle()
        val region = node(LessonCompletedTestTags.SYNC_NOTE_REGION)
        assertEquals(LiveRegionMode.Polite, region.config.getOrNull(SemanticsProperties.LiveRegion))
        assertFalse(exists(LessonCompletedTestTags.SYNC_NOTE))

        delivery = CompletionDelivery.WAITING_FOR_NETWORK
        composeRule.waitForIdle()

        val note = node(LessonCompletedTestTags.SYNC_NOTE)
        assertEquals("o mesmo nó do cartão", region.id, note.id)
        assertEquals(LiveRegionMode.Polite, note.config.getOrNull(SemanticsProperties.LiveRegion))
        assertEquals(listOf(AnnotatedString(text(R.string.done_sync_offline))), note.config[SemanticsProperties.Text])

        delivery = CompletionDelivery.RETRYING
        composeRule.waitForIdle()
        val retrying = node(LessonCompletedTestTags.SYNC_NOTE)
        assertEquals(region.id, retrying.id)
        assertEquals(listOf(AnnotatedString(text(R.string.done_sync_error))), retrying.config[SemanticsProperties.Text])
    }

    /** Os trechos marcados como inglês (en-US) para o leitor de tela. */
    private fun AnnotatedString.englishRanges(): List<IntRange> =
        spanStyles
            .filter { it.item.localeList == LocaleList("en-US") }
            .map { it.start until it.end }

    private fun List<IntRange>.covers(wanted: IntRange): Boolean = any { it.first <= wanted.first && it.last >= wanted.last }

    private fun text(id: Int): String = context.getString(id)
}
