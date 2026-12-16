package com.moonglish.app.feature.widget

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.account.AccountDeletionMarker
import com.moonglish.app.data.account.DeviceData
import com.moonglish.app.data.account.LocalDataWipe
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.reminder.OfferStage
import com.moonglish.app.data.reminder.ReminderState
import com.moonglish.app.di.widgetSuggestionDataStore
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.widget.DataStoreWidgetSuggestionStore
import com.moonglish.app.widget.WidgetSize
import com.moonglish.app.widget.WidgetSuggestionRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

/**
 * Ticket 02 da feature adicionar-widget, critério C3 (H3; estados.md seção 6): a sugestão do widget aparece uma vez
 * só, na S-11 que cumpre a meta do dia, quando o aluno não tem widget, não é a primeira lição do app (P4) e o lembrete
 * não convida hoje (P3). Ela conta como mostrada quando aparece (tocar ou sair sem tocar), a marca fica no aparelho e
 * sai na exclusão da conta com os outros arquivos locais.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "pt-rBR")
class WidgetSuggestionTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today = LocalDate.parse("2026-12-16")
    private val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After
    fun tearDown() {
        dataStoreScope.cancel()
    }

    /** O aparelho fica de fora: aqui só os DataStores importam. */
    private object NoDevice : DeviceData {
        override fun erase(keep: File) = Unit
    }

    private val met = DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, streak = 4, streakBefore = 3)

    private fun shows(
        goal: DailyGoalOutcome? = met,
        firstLesson: Boolean = false,
        hasWidget: Boolean = false,
        shownBefore: Boolean? = false,
        reminder: ReminderState = ReminderState(),
    ) = WidgetSuggestionRules.showsOnS11(goal, firstLesson, hasWidget, shownBefore, reminder, today)

    // As regras

    @Test
    fun theS11ThatMeetsTheGoalShowsItWhenEveryConditionHolds() {
        assertTrue(shows())
        // Com o lembrete já ligado, de outro dia ou com a oferta única já vista em outro dia, também.
        assertTrue(shows(reminder = ReminderState(enabled = true, cardOn = "2026-12-10")))
        assertTrue(shows(reminder = ReminderState(offer = OfferStage.REOFFER, reofferOn = "2026-12-14")))
    }

    @Test
    fun anyMissingConditionKeepsItAway() {
        // 1. A conclusão que não cumpre a meta (ou a lição a mais depois dela).
        assertFalse(shows(goal = met.copy(completedToday = 2, metNow = false)))
        assertFalse(shows(goal = met.copy(completedToday = 4, metNow = false)))
        assertFalse(shows(goal = null))
        // 2. Já há widget do Moonglish na tela.
        assertFalse(shows(hasWidget = true))
        // 3. Já apareceu, ou a marca não pôde ser lida.
        assertFalse(shows(shownBefore = true))
        assertFalse(shows(shownBefore = null))
        // 5. A primeira lição do app (P4).
        assertFalse(shows(firstLesson = true))
    }

    @Test
    fun aReminderInviteTodayWinsAndTheSuggestionWaitsForAnotherDay() {
        // O card "Ativar lembrete" nesta S-11.
        assertFalse(shows(goal = met.copy(reminderOffer = LocalTime.of(19, 0))))
        // O card abriu numa S-11 de hoje (aceito, recusado ou sem resposta).
        assertFalse(shows(reminder = ReminderState(cardOn = today.toString(), offer = OfferStage.CARD)))
        assertFalse(shows(reminder = ReminderState(cardOn = today.toString(), offer = OfferStage.DECLINED, declinedOn = today.toString())))
        // A oferta única do lembrete aparece (recusa de outro dia) ou apareceu hoje na página "Meta do dia cumprida".
        assertFalse(shows(reminder = ReminderState(offer = OfferStage.DECLINED, cardOn = "2026-12-14", declinedOn = "2026-12-14")))
        assertFalse(shows(reminder = ReminderState(offer = OfferStage.REOFFER, cardOn = "2026-12-14", reofferOn = today.toString())))
    }

    // Uma vez só

    @Test
    fun itShowsOnceOnlyAndTheMarkIsSavedWhenItAppears() =
        runTest {
            val rig = AddWidgetRig()
            val vm = rig.viewModel

            vm.onCompletionShown("visita-1", met, firstLesson = false)
            assertEquals("visita-1", vm.uiState.value.suggestionVisit)
            assertEquals(1, rig.store.writes)
            assertTrue(rig.store.stored)

            // Sair da S-11 sem tocar: o cartão não volta em nenhuma outra S-11, nem num processo novo.
            vm.onCompletionShown("visita-2", met, firstLesson = false)
            assertEquals("visita-1", vm.uiState.value.suggestionVisit)
            val later = AddWidgetRig(store = rig.store)
            later.viewModel.onCompletionShown("visita-3", met, firstLesson = false)
            assertNull(later.viewModel.uiState.value.suggestionVisit)
            assertEquals(1, rig.store.writes)
        }

    @Test
    fun seeTheSizesOpensTheSheetFromTodayAndNotNowJustClosesTheCard() =
        runTest {
            val rig = AddWidgetRig()
            rig.viewModel.onCompletionShown("visita-1", met, firstLesson = false)

            rig.viewModel.onSuggestionOpen()
            assertNull(rig.viewModel.uiState.value.suggestionVisit)
            assertEquals(
                WidgetOrigin.TODAY,
                rig.viewModel.uiState.value.sheet
                    ?.origin,
            )

            rig.viewModel.onAdd(WidgetSize.SMALL)
            assertEquals(mapOf("origem" to "hoje", "tamanho" to "pequeno"), rig.captured.single().second)

            val other = AddWidgetRig()
            other.viewModel.onCompletionShown("visita-1", met, firstLesson = false)
            other.viewModel.onSuggestionLater()
            assertNull(other.viewModel.uiState.value.suggestionVisit)
            assertNull(other.viewModel.uiState.value.sheet)
            assertTrue(other.store.stored)
        }

    @Test
    fun theViewModelAppliesTheRulesWithWhatItKnowsNow() =
        runTest {
            // Com widget na tela, na primeira lição, com o lembrete convidando hoje ou sem a marca lida: nada.
            listOf(
                AddWidgetRig(widgets = FakeHomeWidgets(onScreen = true)) to false,
                AddWidgetRig() to true,
                AddWidgetRig(reminder = MutableStateFlow(ReminderState(cardOn = "2026-12-16"))) to false,
                AddWidgetRig(store = MemoryWidgetSuggestionStore(unreadable = true)) to false,
            ).forEachIndexed { index, (rig, firstLesson) ->
                rig.viewModel.onCompletionShown("visita", met, firstLesson = firstLesson)
                assertNull("caso $index", rig.viewModel.uiState.value.suggestionVisit)
                assertEquals("caso $index", 0, rig.store.writes)
            }
        }

    // A marca no aparelho

    @Test
    fun theMarkSurvivesANewProcessAndLeavesWithTheAccountDeletion() =
        runTest {
            val file = { context.preferencesDataStoreFile(DataStoreWidgetSuggestionStore.FILE_NAME) }
            val dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope, produceFile = file)
            val store = DataStoreWidgetSuggestionStore(dataStore)
            assertEquals(false, store.shown())

            store.markShown()
            assertEquals(true, store.shown())
            assertTrue(file().exists())

            LocalDataWipe(
                marker = AccountDeletionMarker.of(context),
                stopBackgroundWork = {},
                forgetSupportDraft = {},
                analytics = {},
                dataStores = listOf(dataStore),
                device = NoDevice,
                redrawWidget = {},
                ioDispatcher = Dispatchers.Unconfined,
            ).wipe()

            // Depois da exclusão, o aparelho é de uma instalação nova: a sugestão pode aparecer de novo.
            assertEquals(false, store.shown())
        }

    @Test
    fun theContainerHandsTheMarkToTheAccountDeletion() {
        // O arquivo de verdade do app está na lista que a exclusão da conta esvazia (sem ler nem gravar: o delegate do
        // DataStore é estático e fica preso ao primeiro teste do Robolectric, ver LocalDataWipeTest).
        val container = (context as MoonglishApplication).container
        assertTrue(container.localDataStores.any { it === context.widgetSuggestionDataStore })
    }
}
