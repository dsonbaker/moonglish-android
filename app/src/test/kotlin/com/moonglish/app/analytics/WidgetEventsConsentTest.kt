package com.moonglish.app.analytics

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.StoredStreak
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.widget.MemoryWidgetIds
import com.moonglish.app.widget.MoonglishWidgetProvider
import com.moonglish.app.widget.MovableClock
import com.moonglish.app.widget.WidgetHarness
import com.moonglish.app.widget.WidgetInputs
import com.moonglish.app.widget.WidgetPresence
import com.moonglish.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

/**
 * Ticket 03 do widget, critério C3 (plano de teste, `WidgetEventsConsentTest`): `widget_added`, `widget_removed`
 * e `widget_opened` saem só com o consentimento de análise de uso (S-40), como os do lembrete
 * ([ReminderEventsConsentTest]), e sem nenhuma propriedade: nada de dado pessoal, da meta, da sequência, do id do
 * widget nem do texto da lição. Sem consentimento (recusado ou ainda sem escolha), nenhum evento sai e a análise
 * nem é iniciada. O widget na tela inicial falsa do Robolectric, com relógio falso.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "pt-rBR")
class WidgetEventsConsentTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app = context as MoonglishApplication

    /** O SDK de análise: guarda o que chega com ele ligado, com as propriedades. */
    private class RecordingSdk : AnalyticsSdk {
        var starts = 0
        var on = false
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()

        val names: List<String> get() = captured.map { it.first }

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

    /** O app com o widget de verdade, a escolha [consent] e o SDK [sdk]; o vínculo com a escolha só se [bound]. */
    private inner class Rig(
        scope: TestScope,
        consent: AnalyticsConsent,
        bound: Boolean = true,
    ) {
        val sdk = RecordingSdk()
        val consent = FakeConsentRepository(ConsentPreferences(consent = consent))
        val controller = ConsentGatedAnalyticsController(sdk)
        val ids = MemoryWidgetIds()

        /** Dados do aparelho com o que a lição e a sequência teriam de texto: nada disso pode ir no evento. */
        private val inputs =
            WidgetInputs(
                placementDone = true,
                progress = DailyProgressSnapshot(dailyGoal = 3, streak = StoredStreak("2026-12-09", 7, 7, 1, true)),
            )

        val widget =
            WidgetUpdater(
                context = context,
                inputs = { inputs },
                scope = scope.backgroundScope,
                clock = MovableClock(Instant.parse("2026-12-10T15:00:00Z")),
                zone = { ZoneId.of("America/Sao_Paulo") },
                presence = WidgetPresence(ids, ConsentAwareWidgetEvents(this.consent, controller)),
            )

        init {
            app.widget = widget
            if (bound) bind()
        }

        fun bind() {
            CoroutineScope(Dispatchers.Unconfined).bindAnalyticsToConsent(consent, controller)
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** O sistema avisa o provedor que o widget [id] saiu da tela inicial. */
    private fun remove(id: Int) {
        context.sendBroadcast(
            Intent(AppWidgetManager.ACTION_APPWIDGET_DELETED)
                .setClass(context, MoonglishWidgetProvider::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
        )
        idle()
    }

    /** Todos os gestos do aluno com o widget: adicionar, tocar e remover. */
    private fun addTapAndRemove(rig: Rig) {
        val id = WidgetHarness.addWidget(context)
        rig.widget.onOpened()
        remove(id)
    }

    @Test
    fun withConsentTheThreeEventsGoOutWithoutAnyProperty() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = Rig(this, AnalyticsConsent.GRANTED)

            addTapAndRemove(rig)

            assertEquals(listOf(WidgetEvents.WIDGET_ADDED, WidgetEvents.WIDGET_OPENED, WidgetEvents.WIDGET_REMOVED), rig.sdk.names)
            // Sem dado pessoal nem texto: nenhuma propriedade, nem o id do widget, a meta ou a sequência.
            rig.sdk.captured.forEach { (event, properties) -> assertEquals(event, emptyMap<String, Any>(), properties) }
            assertEquals(setOf("widget_added", "widget_opened", "widget_removed"), rig.sdk.names.toSet())
        }

    @Test
    fun withoutConsentNoWidgetEventGoesOutAndAnalyticsIsNeverStarted() =
        runTest(UnconfinedTestDispatcher()) {
            listOf(AnalyticsConsent.DENIED, AnalyticsConsent.UNSET).forEach { choice ->
                val rig = Rig(this, choice)

                addTapAndRemove(rig)
                rig.widget.refresh()

                assertTrue("$choice", rig.sdk.captured.isEmpty())
                assertEquals("$choice: a análise nem começou", 0, rig.sdk.starts)
            }
        }

    @Test
    fun refusingStopsTheNextWidgetEventsAndAcceptingAgainBringsThemBack() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = Rig(this, AnalyticsConsent.GRANTED)
            val first = WidgetHarness.addWidget(context)
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED), rig.sdk.names)

            // Recusada em Privacidade e dados (S-22): nada mais sai.
            runBlocking { rig.consent.setConsent(AnalyticsConsent.DENIED) }
            rig.widget.onOpened()
            val second = WidgetHarness.addWidget(context)
            remove(first)
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED), rig.sdk.names)
            assertFalse(rig.sdk.on)

            // Aceita de novo: volta a sair.
            runBlocking { rig.consent.setConsent(AnalyticsConsent.GRANTED) }
            rig.widget.onOpened()
            remove(second)
            assertEquals(
                listOf(WidgetEvents.WIDGET_ADDED, WidgetEvents.WIDGET_OPENED, WidgetEvents.WIDGET_REMOVED),
                rig.sdk.names,
            )
        }

    @Test
    fun aWidgetAddedBeforeTheStoredChoiceIsAppliedWaitsForItAndGoesOutOnce() =
        runTest(UnconfinedTestDispatcher()) {
            // O sistema acordou o processo para o widget novo antes de o vínculo aplicar a escolha.
            val rig = Rig(this, AnalyticsConsent.GRANTED, bound = false)
            WidgetHarness.addWidget(context)
            assertTrue(rig.sdk.captured.isEmpty())
            assertEquals("o evento não iniciou a análise", 0, rig.sdk.starts)

            rig.bind()

            assertEquals(listOf(WidgetEvents.WIDGET_ADDED), rig.sdk.names)
        }

    @Test
    fun theSameWidgetRedrawnAfterARebootOrUpdateIsNotAddedAgain() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = Rig(this, AnalyticsConsent.GRANTED)
            val id = WidgetHarness.addWidget(context)

            // Celular reiniciado, app atualizado, abertura do app, meia-noite: o mesmo widget, redesenhado.
            context.sendBroadcast(
                Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .setClass(context, MoonglishWidgetProvider::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(id)),
            )
            idle()
            rig.widget.refresh()
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED), rig.sdk.names)
            assertEquals(setOf(id), rig.ids.stored)

            // Um segundo widget conta.
            val second = WidgetHarness.addWidget(context)
            assertEquals(2, rig.sdk.names.count { it == WidgetEvents.WIDGET_ADDED })
            assertEquals(setOf(id, second), rig.ids.stored)

            // Restaurado de um backup com ids novos: os mesmos widgets, sem evento. (Direto no widget: a tela
            // inicial falsa do Robolectric não troca os ids, como o sistema faz antes do redesenho.)
            rig.widget.onRestored(intArrayOf(second), intArrayOf(second + 100))
            assertEquals(setOf(id, second + 100), rig.ids.stored)
            assertEquals(2, rig.sdk.names.size)

            // Removido: sai o evento e o id deixa de ser guardado.
            remove(id)
            assertEquals(WidgetEvents.WIDGET_REMOVED, rig.sdk.names.last())
            assertFalse(id in rig.ids.stored)
        }
}
