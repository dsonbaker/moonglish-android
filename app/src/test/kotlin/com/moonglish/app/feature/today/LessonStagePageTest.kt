package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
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
import com.moonglish.app.feature.lesson.Countdown
import com.moonglish.app.feature.lesson.CountdownTarget
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.SubtitleStage
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A página da lição tocando (S-09, estados.md seção 10): rótulo da etapa, controles com rótulo
 * para o leitor de tela, legenda desenhada pelo app, linha da obra (P41a), contagem e o marcador
 * do exercício. E o foco ao fechar a S-40 (18.8).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class LessonStagePageTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
    private val calls = mutableListOf<String>()

    private val actions =
        object : LessonActions {
            override fun onTogglePlay() {
                calls += "play"
            }

            override fun onRepeat() {
                calls += "repeat"
            }

            override fun onToggleSlow() {
                calls += "slow"
            }

            override fun onToggleCaption() {
                calls += "caption"
            }

            override fun onSelectStage(stage: SubtitleStage) {
                calls += "stage:${stage.number}"
            }

            override fun onFollow() {
                calls += "follow"
            }
        }

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun ready(
        stage: SubtitleStage = SubtitleStage.NONE,
        playing: Boolean = true,
        captionOn: Boolean = stage != SubtitleStage.NONE,
        positionMs: Long = 0,
        countdown: Countdown? = null,
        inExercise: Boolean = false,
    ) = LessonStageState(
        lessonId = detail.id,
        durationMs = 6_000,
        clipStatus = ClipStatus.Ready,
        stage = stage,
        playing = playing,
        captionOn = captionOn,
        positionMs = positionMs,
        countdown = countdown,
        inExercise = inExercise,
        started = true,
    )

    private fun showPage(session: LessonStageState) {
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

    @Test
    fun stage1PlaysWithoutCaptionWithWorkLevelAndOriginVisible() {
        showPage(ready(positionMs = 1_500))

        composeRule
            .onNodeWithTag(LessonTestTags.STAGE_LABEL)
            .assert(hasText(text(R.string.lesson_stage_hint_1)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithTag(LessonTestTags.CAPTION).assertDoesNotExist()
        // Linha da obra (P41a): obra · nível · origem, sem o crédito da licença (P41c).
        composeRule
            .onNodeWithTag(TodayTestTags.LESSON_INFO)
            .assertIsDisplayed()
            .assert(hasText("Curta de exemplo 3"))
            .assert(hasText(" · A2 · cena 1, 0:42"))
            .assert(hasContentDescription("Obra: Curta de exemplo 3. Nível A2. Origem: cena 1, 0:42."))
        composeRule.onNodeWithText("Curta fictício para testes, licença CC BY 4.0", substring = true).assertDoesNotExist()
        composeRule
            .onNodeWithTag(
                LessonTestTags.FOLLOW,
            ).assert(hasContentDescription(text(R.string.lesson_follow_exercise_a11y)))
            .performClick()
        assertEquals(listOf("follow"), calls)
    }

    @Test
    fun everyControlHasALabelForTheScreenReader() {
        showPage(ready())

        composeRule.onNodeWithTag(LessonTestTags.PLAY).assert(hasContentDescription(text(R.string.lesson_pause_a11y))).performClick()
        composeRule.onNodeWithTag(LessonTestTags.REPEAT).assert(hasContentDescription(text(R.string.lesson_repeat_a11y))).performClick()
        composeRule
            .onNodeWithTag(LessonTestTags.SLOW)
            .assert(hasContentDescription(text(R.string.lesson_slow_a11y)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.lesson_toggle_off)))
            .performClick()
        composeRule
            .onNodeWithTag(LessonTestTags.CAPTION_TOGGLE)
            .assert(hasContentDescription(text(R.string.lesson_caption)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.lesson_toggle_off)))
            .performClick()
        composeRule
            .onNodeWithTag(LessonTestTags.VIDEO)
            .assert(hasContentDescription(text(R.string.lesson_video_label)))
            .performClick()
        composeRule
            .onNodeWithTag(
                LessonTestTags.TIMELINE,
            ).assert(hasContentDescription(context.resources.getQuantityString(R.plurals.lesson_timeline_a11y, 6, 0, 6)))

        composeRule.onNodeWithTag(LessonTestTags.stageSegment(SubtitleStage.NONE)).assertIsSelected()
        composeRule.onNodeWithTag(LessonTestTags.stageSegment(SubtitleStage.ENGLISH)).performClick()
        composeRule
            .onNodeWithTag(LessonTestTags.stageSegment(SubtitleStage.PORTUGUESE))
            .assertIsNotEnabled()
            .assert(hasContentDescription(text(R.string.lesson_stage_3)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.lesson_stage_3_locked)))

        assertEquals(listOf("play", "repeat", "slow", "caption", "play", "stage:2"), calls)
    }

    @Test
    fun pausedClipOffersPlay() {
        showPage(ready(playing = false))

        composeRule.onNodeWithTag(LessonTestTags.PLAY).assert(hasContentDescription(text(R.string.lesson_play_a11y)))
    }

    @Test
    fun stage2DrawsTheEnglishCaptionAtTheTimeOfTheSpeech() {
        showPage(ready(stage = SubtitleStage.ENGLISH, positionMs = 1_200))

        composeRule.onNodeWithTag(LessonTestTags.STAGE_LABEL).assert(hasText(text(R.string.lesson_stage_hint_2)))
        composeRule.onNodeWithTag(LessonTestTags.CAPTION).assertIsDisplayed().assert(hasText("I'm gonna grab some coffee."))
        composeRule
            .onNodeWithTag(LessonTestTags.CAPTION_TOGGLE)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.lesson_toggle_on)))
    }

    @Test
    fun countdownShowsWhatComesNextInTheStageLabelAndOnTheFollowCircle() {
        showPage(
            ready(
                playing = false,
                countdown = Countdown(CountdownTarget.ENGLISH_STAGE, totalMillis = 5_000, remainingMillis = 1_900),
            ),
        )

        // O rótulo da etapa mostra o destino; a troca não é lida por ele (o anúncio da contagem já diz).
        composeRule
            .onNodeWithTag(LessonTestTags.STAGE_LABEL)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.lesson_next_stage_2)))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
        composeRule
            .onNodeWithTag(LessonTestTags.FOLLOW)
            .assert(hasContentDescription(text(R.string.lesson_follow_stage_2_a11y)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.lesson_follow_running_a11y)))
            .performClick()
        composeRule
            .onNodeWithTag(LessonTestTags.PLAY)
            .assert(hasContentDescription(text(R.string.lesson_pause_countdown_a11y)))
            .performClick()
        assertEquals(listOf("follow", "play"), calls)
    }

    @Test
    fun exerciseOpensInTheBottomHalfWithThePromptFromTheApiAndTheWorkStillVisible() {
        showPage(ready(stage = SubtitleStage.ENGLISH, playing = false, inExercise = true))

        composeRule.onNodeWithTag(LessonTestTags.EXERCISE).assertIsDisplayed()
        // O marcador do ticket 04 deu lugar ao exercício de verdade (ticket 05): o enunciado vem da API.
        composeRule.onNodeWithText(detail.exercises.first().prompt).assertIsDisplayed()
        composeRule.onNodeWithTag(LessonTestTags.FOLLOW).assertDoesNotExist()
        composeRule
            .onNodeWithTag(TodayTestTags.LESSON_INFO)
            .assertIsDisplayed()
            .assert(hasContentDescription("Obra: Curta de exemplo 3. Nível A2. Origem: cena 1, 0:42."))
        composeRule
            .onNodeWithTag(LessonTestTags.STAGE_MENU)
            .assert(hasContentDescription(text(R.string.lesson_stage_menu, text(R.string.lesson_stage_2))))
        composeRule.onNodeWithTag(LessonTestTags.PLAY).assert(hasContentDescription(text(R.string.lesson_play_a11y)))
    }

    @Test
    fun closingTheConsentSheetMovesFocusToTheWorkOfThePage() {
        val lessons = contractLessons()
        val feed = feedStateOf(lessons) as TodayUiState.Feed
        var focusRequests by mutableIntStateOf(0)
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(
                    state = feed,
                    onRetry = {},
                    lessonState = LessonFeedState(),
                    focusRequests = focusRequests,
                )
            }
        }

        focusRequests = 1
        composeRule.waitForIdle()

        composeRule
            .onNode(hasTestTag(TodayTestTags.LESSON_INFO) and hasAnyAncestor(hasTestTag(TodayTestTags.lessonPage(feed.initialPage))))
            .assertIsFocused()
    }

    @Test
    fun closingTheConsentSheetOverAStateMovesFocusToItsTitle() {
        var focusRequests by mutableIntStateOf(0)
        composeRule.setContent {
            MoonglishTheme { TodayScreen(state = TodayUiState.Offline, onRetry = {}, focusRequests = focusRequests) }
        }

        focusRequests = 1
        composeRule.waitForIdle()

        composeRule.onNodeWithText(text(R.string.common_offline_title)).assertIsFocused()
    }
}
