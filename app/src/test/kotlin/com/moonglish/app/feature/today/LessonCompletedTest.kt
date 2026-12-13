package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.completions.CompletionDelivery
import com.moonglish.app.data.lessons.FocusReduction
import com.moonglish.app.data.lessons.LessonDetail
import com.moonglish.app.data.lessons.toLessonDetail
import com.moonglish.app.data.network.LessonDto
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ExerciseFlowHarness
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonArrival
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonFeedState
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.today.TodayTestTags.lessonPage
import com.moonglish.app.testing.contractLessons
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * C1 da 05g: ao fim da lição, a S-11 aparece como confirmação curta sobre a página (estados.md seção
 * 12), com os acertos (só a primeira tentativa conta, D5), a redução entendida e "Próxima lição", que
 * abre a seguinte na ordem fixa e não aparece na última lição. Não é modal: some ao deslizar.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class LessonCompletedTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val lessons = contractLessons()
    private val feed = feedStateOf(lessons) as TodayUiState.Feed

    /** A 3ª lição do contrato (`licao-gonna`), com a redução foco e a próxima na ordem fixa. */
    private fun detailOf(
        page: Int,
        nextLessonId: String? = lessons.getOrNull(page + 1)?.id,
    ): LessonDetail =
        lessonDetail(id = lessons[page].id).copy(
            nextLessonId = nextLessonId,
            focusReduction = FocusReduction(id = "r3", form = "gonna", fullForm = "going to", phrase = "I'm gonna grab some coffee."),
        )

    private fun finished(
        lessonId: String,
        result: LessonResult = LessonResult(correctCount = 1, total = 2),
        delivery: CompletionDelivery? = null,
    ) = LessonStageState(
        lessonId = lessonId,
        durationMs = 6_000,
        clipStatus = ClipStatus.Ready,
        started = true,
        stage3Available = true,
        exercise = ExerciseProgress(index = 1, total = 2, attemptNumber = 2, phase = ExercisePhase.FINISHED, result = result),
        completionDelivery = delivery,
    )

    private fun showS11(
        page: Int = 2,
        detail: LessonDetail = detailOf(page),
        delivery: CompletionDelivery? = null,
        onNextLesson: (() -> Unit)? = {},
    ) {
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = feed.lessons[page],
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = finished(detail.id, delivery = delivery),
                    onNextLesson = onNextLesson,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun text(
        id: Int,
        vararg args: Any,
    ): String = context.getString(id, *args)

    private fun inCard(text: String) = hasText(text) and hasAnyAncestor(hasTestTag(LessonCompletedTestTags.CARD))

    @Test
    fun theLessonEndsWithTheS11CountingOnlyFirstAttempts() =
        runTest {
            // Acerta a escolha, erra a lacuna e acerta na repetição: 1 de 2 (D5).
            val lesson = ExerciseFlowHarness(this)
            lesson.startPlaying()
            lesson.controller.follow()
            lesson.chooseCorrect()
            lesson.waitFeedback()
            lesson.next()
            lesson.type("want")
            lesson.waitFeedback()
            lesson.next()
            lesson.repeatExercise()
            lesson.type("gonna")
            lesson.waitFeedback()
            assertNull("antes de \"Ver resultado\", a S-11 não aparece", lesson.state.result)
            lesson.next()

            assertEquals(LessonResult(correctCount = 1, total = 2), lesson.state.result)
            assertTrue("o painel sai e a S-11 fica sobre a página", !lesson.state.inExercise)
        }

    @Test
    fun theS11ShowsTheScoreTheXpTheReductionAndNextLessonWithoutStreakOrRating() {
        var next = 0
        showS11(onNextLesson = { next++ })

        composeRule.onNodeWithTag(LessonCompletedTestTags.CARD).assertIsDisplayed()
        composeRule.onNode(inCard(text(R.string.done_title)), useUnmergedTree = true).assertIsDisplayed()
        // Os acertos estão no cartão Acertos e são lidos com o título (05d).
        composeRule
            .onNodeWithTag(
                LessonCompletedTestTags.TITLE,
            ).assert(hasContentDescription(text(R.string.done_score, 1, 2), substring = true))
        composeRule.onNode(inCard("gonna = going to"), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(inCard("“I'm gonna grab some coffee.”"), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(inCard(text(R.string.done_swipe_hint)), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT).assert(hasText(text(R.string.done_next))).performClick()
        assertEquals(1, next)

        // O XP da lição entra com o Progresso diário (estados.md da feature, seção 7): "+0 XP" sem lamento.
        composeRule.onNodeWithTag(LessonCompletedTestTags.TITLE).assert(hasContentDescription(text(R.string.done_xp, 0), substring = true))
        // Confirmação curta: sem sequência, lembrete ou pedido de avaliação; sem meta quando não há meta.
        val shown =
            composeRule
                .onAllNodes(hasAnyAncestor(hasTestTag(LessonCompletedTestTags.CARD)), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .flatMap { it.config.getOrElse(SemanticsProperties.Text) { emptyList() } }
                .joinToString(" ") { it.text }
                .lowercase()
        listOf("sequência", "meta", "lembrete", "avalie", "estrela").forEach { word ->
            assertTrue("\"$word\" não aparece na S-11: $shown", word !in shown.split(" ", ".", ":"))
        }
        // Não é modal: o fundo escurecido não recebe toque.
        composeRule
            .onNodeWithTag(LessonCompletedTestTags.SCRIM)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
    }

    @Test
    fun focusGoesToTheTitleReadWithTheScoreAndTheReductionIsReadWithEnglishMarked() {
        showS11()

        composeRule
            .onNodeWithTag(LessonCompletedTestTags.TITLE)
            .assertIsFocused()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            .assert(hasText(text(R.string.done_title)) and hasContentDescription(text(R.string.done_score, 1, 2), substring = true))
        val reduction =
            composeRule
                .onNodeWithTag(LessonCompletedTestTags.REDUCTION)
                .fetchSemanticsNode()
                .config[SemanticsProperties.Text]
                .single()
        assertEquals(text(R.string.done_reduction_a11y, "gonna", "going to"), reduction.text)
        val english =
            reduction.spanStyles.filter {
                it.item.localeList
                    ?.first()
                    ?.toLanguageTag() == "en-US"
            }
        assertEquals(listOf("gonna", "going to"), english.map { reduction.text.substring(it.start, it.end) })
    }

    @Test
    fun theLastLessonHasNoNextLessonButtonAndSaysItWasTheLast() {
        val last = lessons.lastIndex
        showS11(page = last, detail = detailOf(last, nextLessonId = null), onNextLesson = null)

        composeRule.onNode(hasTestTag(LessonCompletedTestTags.NEXT)).assertDoesNotExist()
        composeRule.onNodeWithTag(LessonCompletedTestTags.LAST_LESSON).assert(hasText(text(R.string.done_last_lesson)))
        assertNull(nextLessonPage(feed, last, LessonDetailState.Loaded(detailOf(last, nextLessonId = null))))
    }

    @Test
    fun nextLessonOpensTheFollowingOneInTheFixedOrderEvenWhenRedoing() {
        // Refazendo a 1ª lição (já concluída), a próxima é a 2ª, não a "próxima" de Hoje (D5).
        assertEquals(1, nextLessonPage(feed, 0, LessonDetailState.Loaded(detailOf(0))))
        assertEquals(3, nextLessonPage(feed, 2, LessonDetailState.Loaded(detailOf(2))))
        assertNull("sem o detalhe, sem botão", nextLessonPage(feed, 2, LessonDetailState.Loading))
    }

    @Test
    fun withoutNetworkOrWithAnErrorTheS11ShowsTheNoteAndNeedsNoAction() {
        showS11(delivery = CompletionDelivery.WAITING_FOR_NETWORK)

        composeRule
            .onNodeWithTag(LessonCompletedTestTags.SYNC_NOTE)
            .assert(hasText(text(R.string.done_sync_offline)))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT).assertIsDisplayed()
    }

    @Test
    fun aServerErrorShowsTheRetryNoteAndASentCompletionShowsNone() {
        var delivery by mutableStateOf<CompletionDelivery?>(CompletionDelivery.RETRYING)
        val detail = detailOf(2)
        composeRule.setContent {
            MoonglishTheme(darkTheme = true) {
                LessonPage(
                    lesson = feed.lessons[2],
                    onNext = {},
                    onPrevious = null,
                    detail = LessonDetailState.Loaded(detail),
                    isActive = true,
                    session = finished(detail.id, delivery = delivery),
                    onNextLesson = {},
                )
            }
        }
        composeRule.onNodeWithTag(LessonCompletedTestTags.SYNC_NOTE).assert(hasText(text(R.string.done_sync_error)))

        delivery = CompletionDelivery.SENT
        composeRule.waitForIdle()
        composeRule.onNode(hasTestTag(LessonCompletedTestTags.SYNC_NOTE)).assertDoesNotExist()
    }

    @Test
    fun theS11SitsOnTheFeedAndGoesAwayWhenSwipingUpOrWithNextLesson() {
        val settled = mutableListOf<Int>()
        var lessonState by mutableStateOf(LessonFeedState())
        val actions =
            object : LessonActions {
                override fun onPageSettled(
                    index: Int,
                    lessonIds: List<String>,
                    arrival: LessonArrival,
                ) {
                    settled += index
                    val id = lessonIds.getOrNull(index)
                    if (id == null) {
                        lessonState = LessonFeedState()
                        return
                    }
                    // Só a lição em que o feed abre está concluída; a seguinte começa na etapa 1.
                    val session =
                        if (settled.size == 1) {
                            finished(id)
                        } else {
                            LessonStageState(lessonId = id, durationMs = 6_000, clipStatus = ClipStatus.Ready, started = true)
                        }
                    lessonState =
                        LessonFeedState(
                            details = mapOf(id to LessonDetailState.Loaded(detailOf(index))),
                            activeLessonId = id,
                            active = session,
                        )
                }
            }
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(state = feed, onRetry = {}, lessonState = lessonState, lessonActions = actions)
            }
        }
        composeRule.waitForIdle()
        val start = feed.initialPage
        composeRule
            .onNode(hasTestTag(LessonCompletedTestTags.CARD) and hasAnyAncestor(hasTestTag(lessonPage(start))))
            .assertIsDisplayed()

        // Deslizar para cima começando no cartão: o feed segue para a próxima lição e o cartão sai.
        composeRule.onNodeWithTag(TodayTestTags.FEED).performTouchInput {
            val x = width / 2f
            swipe(start = Offset(x, height * 0.8f), end = Offset(x, height * 0.15f), durationMillis = 300)
        }
        composeRule.waitForIdle()

        assertEquals(listOf(start, start + 1), settled)
        composeRule.onNode(hasTestTag(LessonCompletedTestTags.CARD)).assertDoesNotExist()
    }

    @Test
    fun theNextLessonButtonMovesTheFeedToTheFollowingLesson() {
        val settled = mutableListOf<Int>()
        var lessonState by mutableStateOf(LessonFeedState())
        val actions =
            object : LessonActions {
                override fun onPageSettled(
                    index: Int,
                    lessonIds: List<String>,
                    arrival: LessonArrival,
                ) {
                    settled += index
                    val id = lessonIds.getOrNull(index) ?: return
                    lessonState =
                        LessonFeedState(
                            details = mapOf(id to LessonDetailState.Loaded(detailOf(index))),
                            activeLessonId = id,
                            active = if (settled.size == 1) finished(id) else null,
                        )
                }
            }
        composeRule.setContent {
            MoonglishTheme {
                TodayScreen(state = feed, onRetry = {}, lessonState = lessonState, lessonActions = actions)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(feed.initialPage, feed.initialPage + 1), settled)
    }

    @Test
    fun theReductionComesFromTheContractLesson() {
        val dto =
            NetworkModule.json.decodeFromString(
                LessonDto.serializer(),
                """
                {"id":"l3","position":3,"title":"Vou pegar um café","cefr_level":"A2","next_lesson_id":"l4",
                 "clip":{"id":"c","duration_ms":6000,"credit":{"work_title":"Curta","origin":"cena 1"},
                   "playback":{"clip_id":"c","hls_url":"https://stream.example/c.m3u8","expires_at":"2026-11-29T13:00:00Z"},
                   "transcript_cues":[]},
                 "focus_reduction":{"id":"r","form":"gonna","full_form":"going to","explanation":"Na fala rápida...",
                   "phrase":{"text":"I'm gonna grab some coffee.","meaning":"Vou pegar um café.","highlight":{"start":4,"length":5}}},
                 "exercises":[],"occurrences":[]}
                """.trimIndent(),
            )
        val detail = dto.toLessonDetail()
        // Desde o ticket 06, sentido, explicação e destaque também vêm do contrato (para a S-10).
        assertEquals(
            FocusReduction(
                id = "r",
                form = "gonna",
                fullForm = "going to",
                phrase = "I'm gonna grab some coffee.",
                meaning = "Vou pegar um café.",
                explanation = "Na fala rápida...",
                highlight = 4 until 9,
            ),
            detail.focusReduction,
        )
        assertEquals("l4", detail.nextLessonId)
    }
}
