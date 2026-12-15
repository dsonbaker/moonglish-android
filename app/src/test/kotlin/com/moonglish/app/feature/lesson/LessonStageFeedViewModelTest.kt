package com.moonglish.app.feature.lesson

import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.FakeClipPlayer
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * A lição no feed (S-05/S-09): busca da janela de pré-carga (a anterior e as 2 seguintes), sair deslizando ou trocando de aba sem
 * confirmação e descartando o progresso, segundo plano sem `lesson_exited` (Q5) e S-40 antes (Q1).
 */
class LessonStageFeedViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeLessonsRepository()
    private val player = FakeClipPlayer()
    private val events = RecordingAnalyticsEvents()
    private val connectivity = FakeConnectivityMonitor()
    private val ids = (1..5).map { "licao-$it" }

    /**
     * Roda o teste e, no fim, sai da lição: o trecho tocando lê a posição em laço no relógio virtual,
     * e o `runTest` só termina quando nada mais está agendado.
     */
    private fun runLessonTest(body: suspend TestScope.(LessonFeedViewModel) -> Unit) =
        runTest {
            val vm = viewModel()
            try {
                body(vm)
            } finally {
                vm.onTodayVisibilityChanged(false)
            }
        }

    private fun viewModel() =
        LessonFeedViewModel(
            repository = repository,
            player = player,
            events = events,
            connectivity = connectivity,
            now = { TEST_NOW },
        )

    private fun clipOf(index: Int) = lessonDetail(ids[index]).clip.id

    /** A página [index] encaixa, o trecho fica pronto e, com a S-40 resolvida, toca. */
    private fun TestScope.settleAndPlay(
        vm: LessonFeedViewModel,
        index: Int,
        arrival: LessonArrival = LessonArrival.OPEN,
    ) {
        vm.onPageSettled(index, ids, arrival)
        runCurrent()
        player.emit(ClipPlayerEvent.Ready(clipOf(index)))
        advanceTimeBy(301)
        runCurrent()
    }

    @Test
    fun settledPageLoadsItsDetailAndItsPreloadWindowOnlyAndPreloadsTheirClips() =
        runLessonTest { vm ->

            vm.onPageSettled(1, ids, LessonArrival.OPEN)
            runCurrent()

            // A da tela primeiro; depois a janela de pré-carga, da mais perto para a mais longe (P30a).
            assertEquals(listOf("licao-2", "licao-3", "licao-1", "licao-4"), repository.detailRequests)
            assertEquals(listOf(2, 0, 3), player.preloads.map { it.feedIndex })
            assertEquals(listOf(clipOf(2), clipOf(0), clipOf(3)), player.preloads.map { it.clipId })
            assertEquals("licao-2", vm.state.value.activeLessonId)
            assertEquals(listOf(clipOf(1)), player.loads.map { it.first })
        }

    @Test
    fun theClipWaitsForTheConsentSheetAndThenStartsWithTheArrival() =
        runLessonTest { vm ->
            settleAndPlay(vm, 0, LessonArrival.SWIPE_DOWN)
            assertFalse(requireNotNull(vm.state.value.active).playing)

            vm.setPlaybackAllowed(true)
            runCurrent()

            assertTrue(requireNotNull(vm.state.value.active).playing)
            assertEquals("swipe_down", events.last(LessonEvents.LESSON_STARTED)[LessonEvents.PROP_ARRIVAL])
        }

    @Test
    fun swipingAwayLeavesWithoutConfirmationAndTheLessonRestartsFromStage1() =
        runLessonTest { vm ->
            vm.setPlaybackAllowed(true)
            settleAndPlay(vm, 0)
            vm.onFollow()
            runCurrent()
            assertTrue(requireNotNull(vm.state.value.active).inExercise)

            settleAndPlay(vm, 1, LessonArrival.SWIPE_UP)

            assertTrue("o trecho que sai para na hora", player.commands.contains("stop"))
            val exited = events.last(LessonEvents.LESSON_EXITED)
            assertEquals("licao-1", exited[LessonEvents.PROP_LESSON_ID])
            assertEquals("exercise", exited[LessonEvents.PROP_STEP])
            assertEquals("swipe", exited[LessonEvents.PROP_REASON])
            assertEquals("licao-2", vm.state.value.activeLessonId)
            assertEquals("swipe_up", events.last(LessonEvents.LESSON_STARTED)[LessonEvents.PROP_ARRIVAL])

            // Voltar à lição: tudo do início, sem o exercício nem a etapa guardados.
            settleAndPlay(vm, 0, LessonArrival.SWIPE_DOWN)
            val back = requireNotNull(vm.state.value.active)
            assertEquals("licao-1", back.lessonId)
            assertEquals(SubtitleStage.NONE, back.stage)
            assertFalse(back.inExercise)
            assertNull(back.attempt.answeredAfterStage)
            assertTrue(back.playing)
        }

    @Test
    fun changingTabLeavesAndReturningRestartsTheLesson() =
        runLessonTest { vm ->
            vm.setPlaybackAllowed(true)
            settleAndPlay(vm, 2)
            vm.onSelectStage(SubtitleStage.ENGLISH)
            runCurrent()

            vm.onTodayVisibilityChanged(false)
            runCurrent()

            assertNull(vm.state.value.activeLessonId)
            assertEquals("stop", player.commands.last())
            val exited = events.last(LessonEvents.LESSON_EXITED)
            assertEquals("tab", exited[LessonEvents.PROP_REASON])
            assertEquals("stage_2", exited[LessonEvents.PROP_STEP])

            vm.onTodayVisibilityChanged(true)
            runCurrent()
            player.emit(ClipPlayerEvent.Ready(clipOf(2)))
            advanceTimeBy(301)
            runCurrent()
            val again = requireNotNull(vm.state.value.active)
            assertEquals(SubtitleStage.NONE, again.stage)
            assertTrue(again.playing)
            assertEquals(2, events.names.count { it == LessonEvents.LESSON_STARTED })
        }

    @Test
    fun goingToBackgroundPausesWithoutRecordingAnExit() =
        runLessonTest { vm ->
            vm.setPlaybackAllowed(true)
            settleAndPlay(vm, 0)

            vm.onAppBackground()
            runCurrent()
            assertFalse(requireNotNull(vm.state.value.active).playing)
            vm.onAppForeground()
            runCurrent()

            assertFalse("na volta, fica pausado", requireNotNull(vm.state.value.active).playing)
            assertFalse(events.names.contains(LessonEvents.LESSON_EXITED))
        }

    @Test
    fun detailFailureShowsTheErrorAndRetryLoadsAgain() =
        runLessonTest { vm ->
            repository.details["licao-1"] = ApiResult.Failure(ApiError.Network)
            connectivity.setOnline(false)

            vm.onPageSettled(0, ids, LessonArrival.OPEN)
            runCurrent()
            assertEquals(LessonDetailState.Failed(offline = true), vm.state.value.details["licao-1"])
            assertNull(vm.state.value.active)

            repository.details.remove("licao-1")
            connectivity.setOnline(true)
            vm.onRetryLesson()
            runCurrent()

            assertTrue(vm.state.value.details["licao-1"] is LessonDetailState.Loaded)
            assertEquals("licao-1", requireNotNull(vm.state.value.active).lessonId)
        }

    @Test
    fun theEndItemHasNoLessonToPlay() =
        runLessonTest { vm ->
            vm.setPlaybackAllowed(true)
            settleAndPlay(vm, 4)

            vm.onPageSettled(ids.size, ids, LessonArrival.SWIPE_UP)
            runCurrent()

            assertNull(vm.state.value.activeLessonId)
            assertEquals("swipe", events.last(LessonEvents.LESSON_EXITED)[LessonEvents.PROP_REASON])
        }

    @Test
    fun lessonEventsCarryOnlyContentIdsAndFixedValues() =
        runLessonTest { vm ->
            vm.setPlaybackAllowed(true)
            settleAndPlay(vm, 0)
            vm.onSelectStage(SubtitleStage.ENGLISH)
            vm.onFollow()
            vm.onPageSettled(1, ids, LessonArrival.BUTTON)
            runCurrent()

            val allowed =
                setOf(
                    LessonEvents.PROP_LESSON_ID,
                    LessonEvents.PROP_ARRIVAL,
                    LessonEvents.PROP_FROM_STAGE,
                    LessonEvents.PROP_TO_STAGE,
                    LessonEvents.PROP_TRIGGER,
                    LessonEvents.PROP_STEP,
                    LessonEvents.PROP_STAGE,
                    LessonEvents.PROP_REASON,
                )
            assertEquals(
                listOf(
                    LessonEvents.LESSON_STARTED,
                    LessonEvents.SUBTITLE_STAGE_CHANGED,
                    LessonEvents.SUBTITLE_STAGE_CHANGED,
                    LessonEvents.LESSON_EXITED,
                ),
                events.names,
            )
            events.events.forEach { (_, properties) ->
                assertTrue(properties.keys.toString(), allowed.containsAll(properties.keys))
                // Nada da URL assinada nem de texto livre.
                assertFalse(properties.values.any { it.toString().contains("http") })
            }
        }

    @Test
    fun theLessonOfThePageIsTheFeedLessonEvenIfTheDetailAnswersWithAnotherId() =
        runLessonTest { vm ->
            // O mock do contrato responde o mesmo exemplo para qualquer id.
            repository.details["licao-2"] = ApiResult.Success(lessonDetail("outro-id"))
            vm.setPlaybackAllowed(true)

            vm.onPageSettled(1, ids, LessonArrival.OPEN)
            runCurrent()

            assertEquals("licao-2", requireNotNull(vm.state.value.active).lessonId)
        }

    /** Os 2 exercícios da lição na tela, certos, até a S-11 ("Ver resultado"), pelas ações da página. */
    private fun TestScope.completeTheLesson(vm: LessonFeedViewModel) {
        vm.onFollow()
        runCurrent()
        vm.onSelectOption(CHOICE_EXERCISE.correctOptionId)
        vm.onCheckAnswer("")
        runCurrent()
        advanceTimeBy(1_201)
        runCurrent()
        vm.onContinueAfterAnswer()
        runCurrent()
        vm.onCheckAnswer("gonna")
        runCurrent()
        advanceTimeBy(1_201)
        runCurrent()
        vm.onContinueAfterAnswer()
        runCurrent()
        assertTrue("a S-11 na tela", requireNotNull(vm.state.value.active).result != null)
    }

    @Test
    fun theNextLessonToldByThePageBeforeTheLessonStartsReachesTheSwipeHint() =
        runLessonTest { vm ->
            vm.setPlaybackAllowed(true)
            // A página encaixada conta antes de a lição começar (08e).
            vm.onNextLessonChanged(ids[0], true)
            settleAndPlay(vm, 0)
            completeTheLesson(vm)
            assertTrue(requireNotNull(requireNotNull(vm.state.value.active).exercise).showsSwipeHint)
        }

    @Test
    fun withoutANextLessonOnThePageTheS11HasNoSwipeHint() =
        runLessonTest { vm ->
            vm.setPlaybackAllowed(true)
            vm.onNextLessonChanged(ids[0], true)
            settleAndPlay(vm, 0)
            // Depois de a lição começar, a página diz que não há próxima; o aviso de outra lição não muda esta.
            vm.onNextLessonChanged(ids[0], false)
            vm.onNextLessonChanged(ids[1], true)
            completeTheLesson(vm)
            assertFalse(requireNotNull(requireNotNull(vm.state.value.active).exercise).showsSwipeHint)
        }
}
