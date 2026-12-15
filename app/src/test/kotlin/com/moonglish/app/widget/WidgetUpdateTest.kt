package com.moonglish.app.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.AppOpening
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.ProgressDto
import com.moonglish.app.data.network.ProgressSettingsRequestDto
import com.moonglish.app.data.progress.DailyProgressRepository
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.DailyProgressStore
import com.moonglish.app.data.progress.DayCompletion
import com.moonglish.app.data.progress.DeviceCompletion
import com.moonglish.app.widget.WidgetHarness.lumi
import com.moonglish.app.widget.WidgetHarness.text
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.xmlpull.v1.XmlPullParser
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Ticket 02 do widget, critério C2 (plano de teste, `WidgetUpdateTest`): o widget na tela inicial falsa do
 * Robolectric é redesenhado com os dados do aparelho ao concluir uma lição, ao abrir o app, ao mudar a meta e à
 * meia-noite do fuso do aluno, com a rede desligada e sem nenhuma chamada ao servidor. Relógio falso.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "pt-rBR")
class WidgetUpdateTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app = context as MoonglishApplication
    private val alarms: ShadowAlarmManager by lazy { shadowOf(context.getSystemService(AlarmManager::class.java)) }

    private val saoPaulo: ZoneId = ZoneId.of("America/Sao_Paulo")
    private val today: LocalDate = LocalDate.parse("2026-12-10")
    private var zone: ZoneId = saoPaulo
    private val clock = MovableClock(at(today, "18:00"))

    /** O servidor do progresso: nenhum teste do widget pode chegar aqui. */
    private val remote = CountingRemote()

    private fun at(
        date: LocalDate,
        time: String,
        zone: ZoneId = saoPaulo,
    ): Instant = LocalDateTime.of(date, LocalTime.parse(time)).atZone(zone).toInstant()

    @After
    fun noNetwork() {
        assertEquals("o widget não chama a rede", 0, remote.calls)
    }

    private class CountingRemote : com.moonglish.app.data.progress.ProgressRemote {
        var calls = 0

        override suspend fun progress(): ApiResult<ProgressDto> {
            calls++
            return ApiResult.Failure(ApiError.Network)
        }

        override suspend fun updateSettings(request: ProgressSettingsRequestDto): ApiResult<ProgressDto> {
            calls++
            return ApiResult.Failure(ApiError.Network)
        }
    }

    private class MemoryStore(
        var stored: DailyProgressSnapshot = DailyProgressSnapshot(),
    ) : DailyProgressStore {
        override suspend fun read(): DailyProgressSnapshot = stored

        override suspend fun write(snapshot: DailyProgressSnapshot) {
            stored = snapshot
        }
    }

    /** O app montado como no [MoonglishApplication], sem rede, com o relógio falso e os arquivos em memória. */
    private inner class Rig(
        scope: TestScope,
        stored: DailyProgressSnapshot,
        var placementDone: Boolean,
    ) {
        val store = MemoryStore(stored)
        var inputReads = 0
        val progress =
            DailyProgressRepository(
                store = store,
                remote = remote,
                events = { _, _ -> },
                scope = scope.backgroundScope,
                isOnline = { false },
                // Sem rede, as conclusões guardadas ainda estão na fila de envio (não são órfãs).
                queuedCompletionKeys = { store.stored.completions.mapTo(HashSet()) { it.idempotencyKey } },
                online = MutableStateFlow(false),
                clock = clock,
                zone = { zone },
                watchMidnight = false,
            )
        val widget =
            WidgetUpdater(
                context = context,
                inputs =
                    DeviceWidgetInputs(
                        placementDone = {
                            inputReads++
                            placementDone
                        },
                        progressInMemory = { progress.loadedSnapshot },
                        progressOnDisk = { store.stored },
                    ),
                scope = scope.backgroundScope,
                clock = clock,
                zone = { zone },
            )
        val opening = AppOpening(progress, widget = { widget.refresh() }) {}

        init {
            app.widget = widget
            widget.watch(progress.today)
        }
    }

    private fun TestScope.rig(
        stored: DailyProgressSnapshot = DailyProgressSnapshot(),
        placementDone: Boolean = true,
    ) = Rig(this, stored, placementDone)

    private fun completion(
        lesson: String,
        date: LocalDate = today,
    ) = DeviceCompletion(idempotencyKey = "k-$lesson", lessonId = lesson, date = date.toString())

    private fun midnightAlarms(): List<ShadowAlarmManager.ScheduledAlarm> =
        alarms.scheduledAlarms.filter { shadowOf(it.operation).savedIntent.action == WidgetMidnightReceiver.ACTION_MIDNIGHT }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun addingTheWidgetDrawsWhatIsOnTheDevice() =
        runTest(UnconfinedTestDispatcher()) {
            rig(DailyProgressSnapshot(dailyGoal = 3, completions = listOf(completion("l1"))))

            val id = WidgetHarness.addWidget(context)

            val view = WidgetHarness.viewOf(context, id)
            assertEquals("Meta de hoje", view.text(R.id.widget_label))
            assertEquals("1 de 3 lições", view.text(R.id.widget_goal))
            assertEquals(R.drawable.ill_lumi_neutro, view.lumi())
        }

    @Test
    fun completingALessonRedrawsTheWidget() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = rig()
            rig.opening.onActivityCreated()
            val id = WidgetHarness.addWidget(context)
            assertEquals("0 de 3 lições", WidgetHarness.viewOf(context, id).text(R.id.widget_goal))

            rig.progress.recordCompletion(DayCompletion("k1", "l1", today))
            assertEquals("1 de 3 lições", WidgetHarness.viewOf(context, id).text(R.id.widget_goal))

            rig.progress.recordCompletion(DayCompletion("k2", "l2", today))
            rig.progress.recordCompletion(DayCompletion("k3", "l3", today))
            val met = WidgetHarness.viewOf(context, id)
            assertEquals("Meta cumprida", met.text(R.id.widget_label))
            assertEquals("3 de 3 lições", met.text(R.id.widget_goal))
            assertEquals(R.drawable.ill_lumi_feliz, met.lumi())
        }

    @Test
    fun openingTheAppRedrawsTheWidgetWithTheDeviceData() =
        runTest(UnconfinedTestDispatcher()) {
            // O widget ficou com o estado inicial; o aluno concluiu o teste de nível e uma lição noutra abertura.
            val rig = rig(placementDone = false)
            val id = WidgetHarness.addWidget(context)
            assertEquals("Abra o Moonglish para começar", WidgetHarness.viewOf(context, id).text(R.id.widget_start))
            rig.placementDone = true
            rig.store.stored = DailyProgressSnapshot(dailyGoal = 2, completions = listOf(completion("l1")))

            rig.opening.onActivityCreated()

            assertEquals("1 de 2 lições", WidgetHarness.viewOf(context, id).text(R.id.widget_goal))
        }

    @Test
    fun leavingTheAppAfterThePlacementTestRedrawsTheWidget() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = rig(placementDone = false)
            rig.opening.onActivityCreated()
            val id = WidgetHarness.addWidget(context)
            assertEquals("Abra o Moonglish para começar", WidgetHarness.viewOf(context, id).text(R.id.widget_start))

            // A S-04 conclui a primeira abertura com o app aberto; o aluno volta à tela inicial.
            rig.placementDone = true
            rig.opening.onActivityStopped()

            assertEquals("0 de 3 lições", WidgetHarness.viewOf(context, id).text(R.id.widget_goal))
        }

    @Test
    fun changingTheGoalRedrawsTheWidget() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = rig(DailyProgressSnapshot(dailyGoal = 3, completions = listOf(completion("l1"))))
            rig.opening.onActivityCreated()
            val id = WidgetHarness.addWidget(context)
            assertEquals("1 de 3 lições", WidgetHarness.viewOf(context, id).text(R.id.widget_goal))

            rig.progress.setDailyGoal(1)

            val view = WidgetHarness.viewOf(context, id)
            assertEquals("Meta cumprida", view.text(R.id.widget_label))
            assertEquals("1 de 1 lição", view.text(R.id.widget_goal))
            assertEquals(R.drawable.ill_lumi_feliz, view.lumi())
        }

    @Test
    fun atMidnightInTheLearnersZoneTheWidgetGoesBackToZero() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = rig(DailyProgressSnapshot(dailyGoal = 1, completions = listOf(completion("l1")), metDates = setOf(today.toString())))
            val id = WidgetHarness.addWidget(context)
            assertEquals(R.drawable.ill_lumi_feliz, WidgetHarness.viewOf(context, id).lumi())

            // Um alarme só, na meia-noite de São Paulo: inexato (até 10 min) e sem acordar o celular.
            val alarm = midnightAlarms().single()
            assertEquals(at(today.plusDays(1), "00:00").toEpochMilli(), alarm.triggerAtMs)
            assertEquals(AlarmManager.RTC, alarm.type)
            assertFalse("não libera em Doze", alarm.isAllowWhileIdle)
            assertTrue("inexato", alarm.windowLengthMs in 1..AlarmWidgetMidnight.WINDOW.toMillis())
            assertEquals(0L, alarm.intervalMs)

            clock.instant = at(today.plusDays(1), "00:03")
            alarms.fireAlarm(alarm)
            idle()

            val view = WidgetHarness.viewOf(context, id)
            assertEquals("Meta de hoje", view.text(R.id.widget_label))
            assertEquals("0 de 1 lição", view.text(R.id.widget_goal))
            assertEquals(R.drawable.ill_lumi_neutro, view.lumi())
            // A próxima meia-noite fica agendada, uma vez.
            assertEquals(at(today.plusDays(2), "00:00").toEpochMilli(), midnightAlarms().single().triggerAtMs)
            assertTrue(
                rig.store.stored.completions
                    .isNotEmpty(),
            )
        }

    @Test
    fun aNewTimeZoneMovesTheMidnightToTheLearnersNewZone() =
        runTest(UnconfinedTestDispatcher()) {
            rig()
            WidgetHarness.addWidget(context)
            assertEquals(at(today.plusDays(1), "00:00").toEpochMilli(), midnightAlarms().single().triggerAtMs)

            val lisbon = ZoneId.of("Europe/Lisbon")
            zone = lisbon
            context.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED).setClass(context, MoonglishWidgetProvider::class.java))
            idle()

            // 18:00 em São Paulo é 21:00 em Lisboa: a meia-noite seguinte é a de lá.
            assertEquals(at(today.plusDays(1), "00:00", lisbon).toEpochMilli(), midnightAlarms().single().triggerAtMs)
        }

    @Test
    fun withoutAWidgetOrBeforeThePlacementTestThereIsNoWorkAndNoAlarm() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = rig(placementDone = false)
            rig.opening.onActivityCreated()
            rig.progress.recordCompletion(DayCompletion("k1", "l1", today))
            // Sem widget na tela: nada é lido e nenhum alarme fica.
            assertEquals(0, rig.inputReads)
            assertTrue(midnightAlarms().isEmpty())

            // Com o widget no estado inicial, que não depende do dia: também sem alarme.
            WidgetHarness.addWidget(context)
            assertTrue(midnightAlarms().isEmpty())

            // O último widget sai da tela: o alarme some.
            rig.placementDone = true
            rig.widget.refresh()
            assertEquals(1, midnightAlarms().size)
            context.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_DISABLED).setClass(context, MoonglishWidgetProvider::class.java))
            idle()
            assertTrue(midnightAlarms().isEmpty())
        }

    @Test
    fun theManifestDeclaresTheWidgetWithoutPeriodicUpdates() {
        val receivers =
            context.packageManager
                .getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_RECEIVERS)
                .receivers
                .orEmpty()
        val midnight = receivers.single { it.name == WidgetMidnightReceiver::class.java.name }
        assertFalse("só o alarme do app chega à meia-noite", midnight.exported)
        assertTrue(receivers.any { it.name == MoonglishWidgetProvider::class.java.name })

        // widget_info: sem atualização periódica do sistema, 2 x 2 ao adicionar (P4).
        val parser = context.resources.getXml(R.xml.widget_info)
        while (parser.eventType != XmlPullParser.START_TAG) parser.next()
        assertEquals("appwidget-provider", parser.name)
        assertEquals(0, parser.getAttributeIntValue(ANDROID_NS, "updatePeriodMillis", -1))
        assertEquals(2, parser.getAttributeIntValue(ANDROID_NS, "targetCellWidth", -1))
        assertEquals(2, parser.getAttributeIntValue(ANDROID_NS, "targetCellHeight", -1))
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
