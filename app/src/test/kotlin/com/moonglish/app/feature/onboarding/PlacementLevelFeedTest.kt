package com.moonglish.app.feature.onboarding

import com.moonglish.app.analytics.AnalyticsSdk
import com.moonglish.app.analytics.ConsentGatedAnalyticsController
import com.moonglish.app.analytics.PlacementEvents
import com.moonglish.app.analytics.bindAnalyticsToConsent
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.lessons.NetworkLessonsRepository
import com.moonglish.app.data.network.LessonListDto
import com.moonglish.app.data.network.LessonSummaryDto
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.network.ReductionSummaryDto
import com.moonglish.app.feature.today.FeedPages
import com.moonglish.app.feature.today.TodayUiState
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeMoonglishApi
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.OLD_LEARNER
import com.moonglish.app.testing.OnboardingRig
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.httpError
import com.moonglish.app.testing.problemError
import com.moonglish.app.testing.progressDto
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.ZoneOffset

/**
 * Ticket 02 do Teste de nível, subtarefa d, critério C3 (spec H5 e seção 8; contrato da 02c, `GET /v1/lessons`
 * pelo nível; plano de teste TN-02-18 e TN-TL-01/02):
 *
 * - Hoje usa a lista que o servidor já manda filtrada pelo nível, sem reordenar nem completar, e conta as lições
 *   pela posição no array, nunca por `position` (a primeira da lista pode ter `position` 6).
 * - `placement_beginner_chosen` sai uma vez, quando a API confirma o A1, e só com o consentimento dado na S-40.
 */
class PlacementLevelFeedTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun lesson(
        position: Int,
        level: String,
        status: String,
    ) = LessonSummaryDto(
        id = "0197c9e0-1a00-7000-8000-00000000000$position",
        position = position,
        title = "Lição do catálogo $position",
        workTitle = "Curta de exemplo $position",
        cefrLevel = level,
        focusReduction = ReductionSummaryDto(id = "r$position", form = "gonna", fullForm = "going to"),
        status = status,
    )

    /** Hoje montado como no app, com a lista vinda da API falsa no lugar da rede. */
    private fun TestScope.todayWith(lessons: List<LessonSummaryDto>): TodayUiState.Feed {
        val api = FakeMoonglishApi()
        api.lessonResponses[0] = { LessonListDto(lessons) }
        val learner =
            LearnerRepository(
                api = api,
                store = InMemoryLearnerSessionStore(OLD_LEARNER),
                clock = Clock.fixed(TEST_NOW, ZoneOffset.UTC),
            )
        val vm =
            TodayViewModel(
                lessonsRepository = NetworkLessonsRepository(api = api, learner = learner, json = NetworkModule.json),
                connectivity = FakeConnectivityMonitor(),
            )
        advanceUntilIdle()
        return vm.uiState.value as TodayUiState.Feed
    }

    @Test
    fun filteredListStartsOnTheFirstLessonOfTheArrayEvenWhenItsPositionIsSix() =
        runTest {
            // Aluno B1 com o catálogo do beta: o servidor tira as 5 lições A2 e a lista começa na position 6.
            val api = listOf(lesson(6, "B1", "next"), lesson(7, "B1", "available"), lesson(8, "B1", "available"))

            val feed = todayWith(api)

            assertEquals(0, feed.initialPage)
            assertEquals(api.map { it.id }, feed.lessons.map { it.id })
            assertEquals(api.map { it.cefrLevel }, feed.lessons.map { it.cefrLevel })
            // O anúncio da página é "Lição 1 de 3": índice no array, não a position 6 do catálogo.
            assertEquals(1 to 3, FeedPages.of(feed, goalStop = null).lessonNumber(feed.initialPage))
        }

    @Test
    fun nextLessonIsCountedByItsIndexInTheFilteredList() =
        runTest {
            // Aluno B1 que já fez as duas primeiras B1: a próxima é a terceira da lista (position 8).
            val api = listOf(lesson(6, "B1", "completed"), lesson(7, "B1", "completed"), lesson(8, "B1", "next"))

            val feed = todayWith(api)

            assertEquals(2, feed.initialPage)
            assertEquals(3 to 3, FeedPages.of(feed, goalStop = null).lessonNumber(feed.initialPage))
        }

    @Test
    fun theAppNeverReordersOrRefillsTheListTheServerFiltered() =
        runTest {
            // B2 com o catálogo até B1: o servidor manda só as do maior nível que existe. O app mostra só elas, na
            // ordem do array, e não traz de volta as lições abaixo do nível.
            val api = listOf(lesson(6, "B1", "next"), lesson(9, "B1", "available"), lesson(10, "B1", "available"))

            val feed = todayWith(api)

            assertEquals(3, feed.lessons.size)
            assertEquals(listOf(6, 9, 10).map { "0197c9e0-1a00-7000-8000-00000000000$it" }, feed.lessons.map { it.id })
            assertTrue(feed.lessons.none { it.cefrLevel == "A2" })
            assertEquals(0, feed.initialPage)
        }

    /** O SDK de análise: guarda o que chega com ele ligado e conta quantas vezes foi iniciado. */
    private class RecordingSdk : AnalyticsSdk {
        var starts = 0
        var on = false
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()

        override fun start(): Boolean {
            starts++
            return true
        }

        override fun optIn() {
            on = true
        }

        override fun optOut() {
            on = false
        }

        override fun discardQueue() = Unit

        override fun capture(
            event: String,
            properties: Map<String, Any>,
        ) {
            if (on) captured += event to properties
        }
    }

    /**
     * Do "Começar" ao "Sou iniciante" confirmado, com a resposta [answer] na S-40 e a análise de verdade
     * ([ConsentGatedAnalyticsController] ligado à escolha guardada, como no app).
     */
    private fun TestScope.beginnerWith(
        answer: (OnboardingViewModel) -> Unit,
        setUp: OnboardingRig.() -> Unit = {},
    ): RecordingSdk {
        val sdk = RecordingSdk()
        val analytics = ConsentGatedAnalyticsController(sdk)
        val consent = FakeConsentRepository(ConsentPreferences())
        backgroundScope.bindAnalyticsToConsent(consent, analytics)
        val rig = OnboardingRig(consent = consent, events = analytics).apply(setUp)
        val vm = rig.viewModel()
        advanceUntilIdle()
        vm.onStart()
        advanceUntilIdle()
        assertEquals(OnboardingUiState.Welcome(consentSheet = true), vm.uiState.value)
        answer(vm)
        advanceUntilIdle()
        vm.onBeginner()
        vm.onBeginnerConfirm()
        advanceUntilIdle()
        return sdk
    }

    @Test
    fun beginnerEventIsSentOnceWhenTheApiConfirmsA1AfterAccept() =
        runTest {
            val sdk = beginnerWith(answer = { it.onConsentAccept() })

            assertEquals(listOf(PlacementEvents.PLACEMENT_BEGINNER_CHOSEN to emptyMap<String, Any>()), sdk.captured)
        }

    @Test
    fun beginnerEventIsSentWhenTheRetryFindsTheA1AlreadySaved() =
        runTest {
            // O primeiro "Sou iniciante" gravou e a resposta se perdeu: o reenvio recebe 409 com A1.
            val sdk =
                beginnerWith(answer = { it.onConsentAccept() }) {
                    api.beginnerResponse = { throw problemError(409, "learner_has_level", "A1") }
                    api.progressResponse = { progressDto(cefrLevel = "A1", completed = false) }
                }

            assertEquals(listOf(PlacementEvents.PLACEMENT_BEGINNER_CHOSEN), sdk.captured.map { it.first })
        }

    @Test
    fun noEventWithNotNowOrWithTheSheetClosedWithoutChoosing() =
        runTest {
            val declined = beginnerWith(answer = { it.onConsentDecline() })
            val dismissed = beginnerWith(answer = { it.onConsentDismiss() })

            // Nem o SDK é iniciado: nenhum contato com o PostHog do "Começar" até a S-04.
            assertEquals(0, declined.starts)
            assertTrue(declined.captured.isEmpty())
            assertEquals(0, dismissed.starts)
            assertTrue(dismissed.captured.isEmpty())
        }

    @Test
    fun noEventWhenTheA1WasNotSaved() =
        runTest {
            val sdk = beginnerWith(answer = { it.onConsentAccept() }) { api.beginnerResponse = { throw httpError(500) } }

            assertTrue(sdk.captured.isEmpty())
        }

    @Test
    fun consentAlreadyAnsweredIsNotAskedAgainAndOldLearnersNeverSeeTheOnboarding() =
        runTest {
            // L5: quem já respondeu não vê a S-40 de novo por causa do item novo.
            val answered = OnboardingRig(consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED)))
            val vm = answered.viewModel()
            advanceUntilIdle()
            vm.onStart()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Placement(), vm.uiState.value)

            // Aluno antigo (A2, concluído): Hoje direto, sem S-02, S-40 da primeira abertura, S-03 nem S-04.
            val old =
                OnboardingRig().apply {
                    sessions.stored = OLD_LEARNER
                    api.progressResponse = { progressDto(cefrLevel = "A2", completed = true) }
                }
            val oldVm = old.viewModel()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.Today, oldVm.uiState.value)
            assertEquals(0, old.api.beginnerCalls)
        }
}
