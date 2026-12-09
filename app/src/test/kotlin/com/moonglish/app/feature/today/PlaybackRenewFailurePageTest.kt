package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Falha do trecho na página (estados.md seção 10, H9): "Tentar de novo" e "Ir para a próxima
 * lição", sem nenhum controle de resposta. A renovação que falha cai neste mesmo estado.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class PlaybackRenewFailurePageTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
    private var retries = 0
    private var nexts = 0

    private val actions =
        object : LessonActions {
            override fun onRetryLesson() {
                retries++
            }
        }

    private fun text(id: Int) = context.getString(id)

    private fun showPage(
        detailState: LessonDetailState,
        session: LessonStageState?,
    ) {
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = lesson,
                    onNext = {},
                    onPrevious = null,
                    detail = detailState,
                    isActive = true,
                    session = session,
                    actions = actions,
                    onErrorNext = { nexts++ },
                )
            }
        }
    }

    @Test
    fun failedClipShowsRetryAndNextWithoutAnyWayToAnswer() {
        showPage(
            LessonDetailState.Loaded(detail),
            LessonStageState(lessonId = detail.id, durationMs = 6_000, clipStatus = ClipStatus.Failed(offline = false), started = true),
        )

        composeRule
            .onNodeWithText(text(R.string.lesson_error_title))
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
        composeRule.onNodeWithText(text(R.string.lesson_error_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(LessonTestTags.RETRY).assert(hasText("Tentar de novo")).performClick()
        composeRule.onNodeWithTag(LessonTestTags.ERROR_NEXT).assert(hasText(text(R.string.lesson_error_next))).performClick()
        assertEquals(1, retries)
        assertEquals(1, nexts)

        // Sem o trecho não dá para responder: nada de exercício, círculo Seguir, seletor nem controles.
        listOf(
            LessonTestTags.FOLLOW,
            LessonTestTags.EXERCISE,
            LessonTestTags.STAGE_SELECTOR,
            LessonTestTags.PLAY,
            LessonTestTags.FOLLOW_RING,
            LessonTestTags.VIDEO,
        ).forEach { composeRule.onNodeWithTag(it).assertDoesNotExist() }
        // A linha da obra (obra, nível e origem, P41a) continua visível.
        composeRule
            .onNodeWithTag(TodayTestTags.LESSON_INFO)
            .assertIsDisplayed()
            .assert(hasText("Curta de exemplo 3"))
            .assert(hasText(" · A2 · cena 1, 0:42"))
    }

    @Test
    fun failedClipInTheExerciseHidesTheExercise() {
        showPage(
            LessonDetailState.Loaded(detail),
            LessonStageState(
                lessonId = detail.id,
                durationMs = 6_000,
                clipStatus = ClipStatus.Failed(offline = false),
                inExercise = true,
            ),
        )

        composeRule.onNodeWithTag(LessonTestTags.ERROR).assertIsDisplayed()
        composeRule.onNodeWithTag(LessonTestTags.EXERCISE).assertDoesNotExist()
    }

    @Test
    fun offlineDetailShowsNoInternetWithRetry() {
        showPage(LessonDetailState.Failed(offline = true), session = null)

        composeRule.onNodeWithText(text(R.string.common_offline_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.lesson_offline_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(LessonTestTags.RETRY).performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithTag(LessonTestTags.FOLLOW).assertDoesNotExist()
    }

    @Test
    fun renewingShowsLoadingInsteadOfAnError() {
        showPage(
            LessonDetailState.Loaded(detail),
            LessonStageState(lessonId = detail.id, durationMs = 6_000, clipStatus = ClipStatus.Loading, started = true),
        )

        composeRule.onNodeWithText(text(R.string.lesson_loading)).assertIsDisplayed()
        composeRule.onNodeWithTag(LessonTestTags.ERROR).assertDoesNotExist()
    }
}
