package com.moonglish.app.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.analytics.WidgetEventSink
import com.moonglish.app.analytics.WidgetEvents
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.widget.WidgetHarness.text
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Instant
import java.time.ZoneId

/**
 * Correções #2 e #3 do code review de padrões do widget (hub,
 * `docs/specs/widget/revisoes/2026-12-15-padroes-android-a8b2a9d-0e0edfe.md`). O provedor do widget é exportado
 * (o launcher precisa chegar nele), então qualquer app manda a ele um broadcast explícito (`setClass`) com as ações
 * do sistema. Aqui, o aviso forjado não mexe na métrica de proteção nem no widget na tela:
 * - `APPWIDGET_DELETED` com um id que o app não conhece, ou com um widget que segue na tela, não vira
 *   `widget_removed` (só o widget conhecido que sumiu de `getAppWidgetIds` conta);
 * - `APPWIDGET_DISABLED` com o widget na tela não tira o alarme da meia-noite;
 * - a lista guardada de widgets ilegível não repete `widget_added` nem é regravada.
 *
 * Na tela inicial falsa do Robolectric, com relógio falso e eventos guardados aqui.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "pt-rBR")
class WidgetForgedBroadcastTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarms: ShadowAlarmManager by lazy { shadowOf(context.getSystemService(AlarmManager::class.java)) }

    /** O widget do app com a meta do dia (que agenda a meia-noite), os ids em memória e os eventos guardados. */
    private inner class Rig(
        scope: TestScope,
    ) {
        val ids = MemoryWidgetIds()
        val events = mutableListOf<String>()
        val widget =
            WidgetUpdater(
                context = context,
                inputs = { WidgetInputs(placementDone = true, progress = DailyProgressSnapshot(dailyGoal = 3)) },
                scope = scope.backgroundScope,
                ioDispatcher = UnconfinedTestDispatcher(scope.testScheduler),
                clock = MovableClock(Instant.parse("2026-12-10T21:00:00Z")),
                zone = { ZoneId.of("America/Sao_Paulo") },
                presence = WidgetPresence(ids, WidgetEventSink { events += it }),
            )

        init {
            (context as MoonglishApplication).widget = widget
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Outro app manda ao provedor, pelo nome da classe, o aviso do sistema [action]. */
    private fun forge(
        action: String,
        id: Int? = null,
    ) {
        val intent = Intent(action).setClass(context, MoonglishWidgetProvider::class.java)
        if (id != null) intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        context.sendBroadcast(intent)
        idle()
    }

    private fun midnightAlarms(): List<ShadowAlarmManager.ScheduledAlarm> =
        alarms.scheduledAlarms.filter { shadowOf(it.operation).savedIntent.action == WidgetMidnightReceiver.ACTION_MIDNIGHT }

    @Test
    fun aForgedDeletedBroadcastDoesNotCountAsWidgetRemoved() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = Rig(this)
            val id = WidgetHarness.addWidget(context)
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED), rig.events)
            val writes = rig.ids.writes

            // Um id que o app nunca viu e o widget que continua na tela: nenhum `widget_removed`, nada gravado.
            forge(AppWidgetManager.ACTION_APPWIDGET_DELETED, id = id + 1_000)
            forge(AppWidgetManager.ACTION_APPWIDGET_DELETED, id = id)
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED), rig.events)
            assertEquals(setOf(id), rig.ids.stored)
            assertEquals(writes, rig.ids.writes)

            // O aluno tira o widget de verdade: um `widget_removed`, uma vez, e o id deixa de ser guardado.
            WidgetHarness.removeWidget(context, id)
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED, WidgetEvents.WIDGET_REMOVED), rig.events)
            assertEquals(emptySet<Int>(), rig.ids.stored)

            // O mesmo aviso de novo (repetido ou forjado) não conta outra vez.
            forge(AppWidgetManager.ACTION_APPWIDGET_DELETED, id = id)
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED, WidgetEvents.WIDGET_REMOVED), rig.events)
        }

    @Test
    fun aForgedDisabledBroadcastWithTheWidgetOnScreenKeepsTheMidnightAlarm() =
        runTest(UnconfinedTestDispatcher()) {
            Rig(this)
            val id = WidgetHarness.addWidget(context)
            val midnight = midnightAlarms().single().triggerAtMs

            forge(AppWidgetManager.ACTION_APPWIDGET_DISABLED)

            assertEquals("o widget segue na tela: o alarme fica", listOf(midnight), midnightAlarms().map { it.triggerAtMs })
            assertEquals(setOf(id), WidgetHarness.idsOnScreen(context))

            // O último widget sai de verdade: o alarme some.
            WidgetHarness.removeWidget(context, id)
            assertTrue(midnightAlarms().isEmpty())
        }

    @Test
    fun anUnreadableListOfKnownWidgetsDoesNotRepeatWidgetAddedNorIsRewritten() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = Rig(this)
            val id = WidgetHarness.addWidget(context)
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED), rig.events)
            val writes = rig.ids.writes

            // O arquivo dos ids não pode ser lido: o redesenho segue, sem evento e sem gravar por cima.
            rig.ids.unreadable = true
            rig.widget.refresh()
            val second = WidgetHarness.addWidget(context)
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED), rig.events)
            assertEquals(writes, rig.ids.writes)
            assertEquals(setOf(id), rig.ids.stored)
            // O widget é desenhado mesmo assim.
            assertEquals("0 de 3 lições", WidgetHarness.viewOf(context, second).text(R.id.widget_goal))

            // A remoção com o arquivo ilegível também não conta nem grava.
            WidgetHarness.removeWidget(context, id)
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED), rig.events)
            assertEquals(writes, rig.ids.writes)

            // Lido de novo: só o widget que o app não conhecia conta, uma vez.
            rig.ids.unreadable = false
            rig.widget.refresh()
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED, WidgetEvents.WIDGET_ADDED), rig.events)
            assertEquals(setOf(second), rig.ids.stored)
        }
}
