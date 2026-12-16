package com.moonglish.app.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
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
import com.moonglish.app.data.progress.StoredStreak
import com.moonglish.app.widget.WidgetHarness.lumi
import com.moonglish.app.widget.WidgetHarness.shown
import com.moonglish.app.widget.WidgetHarness.text
import com.moonglish.app.widget.WidgetHarness.visibleTexts
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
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
 *
 * Ticket 03, critério C2: o médio acompanha a sequência e a meta (as mesmas de Hoje) ao concluir lição, ao abrir
 * o app e à meia-noite, sem rede; e troca entre pequeno e médio pelo tamanho que o launcher dá ao widget.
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
        responsiveLayouts: Boolean,
        io: CoroutineDispatcher,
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
                ioDispatcher = io,
                clock = clock,
                zone = { zone },
                responsiveLayouts = responsiveLayouts,
            )
        val opening = AppOpening(progress, widget = { widget.refresh() }) {}

        init {
            app.widget = widget
            // Como no MoonglishApplication: a meta de hoje e a sequência.
            widget.watchProgress(progress)
        }
    }

    /** O IO do teste roda na hora, no mesmo agendador ([io] troca, para ver o trabalho fora de quem chamou). */
    private fun TestScope.rig(
        stored: DailyProgressSnapshot = DailyProgressSnapshot(),
        placementDone: Boolean = true,
        responsiveLayouts: Boolean = true,
        io: CoroutineDispatcher = UnconfinedTestDispatcher(testScheduler),
    ) = Rig(this, stored, placementDone, responsiveLayouts, io)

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
            val id = WidgetHarness.addWidget(context)
            assertTrue(midnightAlarms().isEmpty())

            // O último widget sai da tela: o alarme some.
            rig.placementDone = true
            rig.widget.refresh()
            assertEquals(1, midnightAlarms().size)
            WidgetHarness.removeWidget(context, id)
            assertTrue(midnightAlarms().isEmpty())
        }

    // ---- Médio (ticket 03) ----

    /** A sequência do servidor guardada no aparelho: [days] dias até ontem, ontem cumprido. */
    private fun streakUntilYesterday(days: Int) =
        StoredStreak(date = today.minusDays(1).toString(), current = days, longest = days, freezes = 1, todayMet = true)

    /** Estica o widget [id] para [widthDp] de largura, como o launcher faz (o sistema avisa o provedor). */
    private fun resize(
        id: Int,
        widthDp: Int,
    ) {
        val options =
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 160)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 160)
            }
        AppWidgetManager.getInstance(context).updateAppWidgetOptions(id, options)
    }

    /**
     * O último `RemoteViews` que o app mandou ao widget [id] (com os dois desenhos, no Android 12 ou mais novo),
     * na escolha do launcher para 336 x 160 dp, o médio da prévia. O Robolectric guarda o último sem expor.
     */
    private fun mediumAsTheLauncherShows(id: Int): View {
        val shadow = WidgetHarness.widgets(context)
        val infos =
            shadow.javaClass
                .getDeclaredField("widgetInfos")
                .apply { isAccessible = true }
                .get(shadow) as Map<*, *>
        val info = checkNotNull(infos[id])
        val last =
            info.javaClass
                .getDeclaredField("lastRemoteViews")
                .apply { isAccessible = true }
                .get(info) as RemoteViews
        return WidgetHarness.chosenFor(context, last, 336f, 160f).apply(context, FrameLayout(context))
    }

    @Test
    fun theMediumFollowsTheStreakAndTheGoalOfTodayWhenALessonIsCompleted() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = rig(DailyProgressSnapshot(dailyGoal = 2, streak = streakUntilYesterday(5)))
            rig.opening.onActivityCreated()
            val id = WidgetHarness.addWidget(context)

            val before = mediumAsTheLauncherShows(id)
            assertEquals(listOf("Meta de hoje", "0 de 2 lições", "5 dias", "Fazer lição"), before.visibleTexts())
            // A mesma sequência de Hoje e da Sequência (S-16).
            assertEquals(5, rig.progress.streak.value.current)

            rig.progress.recordCompletion(DayCompletion("k1", "l1", today))
            assertEquals(listOf("Meta de hoje", "1 de 2 lições", "5 dias", "Fazer lição"), mediumAsTheLauncherShows(id).visibleTexts())

            // A meta de hoje cumprida conta hoje na sequência (R4.4).
            rig.progress.recordCompletion(DayCompletion("k2", "l2", today))
            val met = mediumAsTheLauncherShows(id)
            assertEquals(listOf("Meta cumprida", "2 de 2 lições", "6 dias", "Fazer lição"), met.visibleTexts())
            assertEquals(6, rig.progress.streak.value.current)
            assertEquals("Moonglish. Meta de hoje cumprida, 2 de 2 lições. Sequência de 6 dias.", met.contentDescription)
        }

    @Test
    fun openingTheAppRedrawsTheMediumWithTheStoredStreak() =
        runTest(UnconfinedTestDispatcher()) {
            // O widget ficou no estado inicial; o aluno fez o teste de nível e tem sequência guardada de outra abertura.
            val rig = rig(placementDone = false)
            val id = WidgetHarness.addWidget(context)
            assertEquals(listOf("Abra o Moonglish para começar"), mediumAsTheLauncherShows(id).visibleTexts())
            rig.placementDone = true
            rig.store.stored =
                DailyProgressSnapshot(dailyGoal = 3, completions = listOf(completion("l1")), streak = streakUntilYesterday(12))

            rig.opening.onActivityCreated()

            assertEquals(listOf("Meta de hoje", "1 de 3 lições", "12 dias", "Fazer lição"), mediumAsTheLauncherShows(id).visibleTexts())
        }

    @Test
    fun atMidnightTheMediumStartsTheNewDayAndHidesABrokenStreak() =
        runTest(UnconfinedTestDispatcher()) {
            // Sem resposta do servidor: só os dias cumpridos no aparelho contam. Hoje cumprido: 1 dia.
            rig(DailyProgressSnapshot(dailyGoal = 1, completions = listOf(completion("l1")), metDates = setOf(today.toString())))
            val id = WidgetHarness.addWidget(context)
            assertEquals(listOf("Meta cumprida", "1 de 1 lição", "1 dia", "Fazer lição"), mediumAsTheLauncherShows(id).visibleTexts())

            // Meia-noite: a meta volta a 0 e a sequência fica a de ontem até a meta do dia novo.
            clock.instant = at(today.plusDays(1), "00:02")
            alarms.fireAlarm(midnightAlarms().single())
            idle()
            assertEquals(listOf("Meta de hoje", "0 de 1 lição", "1 dia", "Fazer lição"), mediumAsTheLauncherShows(id).visibleTexts())

            // Mais uma meia-noite sem a meta: a sequência volta a 0 e a linha some, sem culpa (R1.5).
            clock.instant = at(today.plusDays(2), "00:02")
            alarms.fireAlarm(midnightAlarms().single())
            idle()
            val broken = mediumAsTheLauncherShows(id)
            assertEquals(listOf("Meta de hoje", "0 de 1 lição", "Fazer lição"), broken.visibleTexts())
            assertFalse(broken.shown(R.id.widget_streak_row))
        }

    @Test
    fun beforeAndroid12ResizingSwitchesBetweenSmallAndMediumByTheLauncherMeasures() =
        runTest(UnconfinedTestDispatcher()) {
            rig(
                DailyProgressSnapshot(dailyGoal = 3, completions = listOf(completion("l1")), streak = streakUntilYesterday(5)),
                responsiveLayouts = false,
            )
            val id = WidgetHarness.addWidget(context)
            // Entra no pequeno (P4).
            assertEquals(listOf("Meta de hoje", "1 de 3 lições"), WidgetHarness.viewOf(context, id).visibleTexts())

            // Esticado para 4 x 2: o médio, com a sequência e o botão.
            resize(id, widthDp = 336)
            val medium = WidgetHarness.viewOf(context, id)
            assertEquals(listOf("Meta de hoje", "1 de 3 lições", "5 dias", "Fazer lição"), medium.visibleTexts())
            assertTrue(medium.shown(R.id.widget_button))

            // De volta a 2 x 2: o pequeno de novo, sem sequência nem botão.
            resize(id, widthDp = 160)
            assertEquals(listOf("Meta de hoje", "1 de 3 lições"), WidgetHarness.viewOf(context, id).visibleTexts())
        }

    @Test
    fun fromAndroid12TheWidgetGetsBothLayoutsAndTheLauncherPicksBySize() =
        runTest(UnconfinedTestDispatcher()) {
            rig(DailyProgressSnapshot(dailyGoal = 3, completions = listOf(completion("l1")), streak = streakUntilYesterday(5)))
            val id = WidgetHarness.addWidget(context)

            // O Robolectric mostra o menor desenho: o pequeno, igual ao da 02a.
            assertEquals(listOf("Meta de hoje", "1 de 3 lições"), WidgetHarness.viewOf(context, id).visibleTexts())
            // No tamanho do médio, o launcher mostra o médio do mesmo RemoteViews, sem o app redesenhar.
            assertEquals(listOf("Meta de hoje", "1 de 3 lições", "5 dias", "Fazer lição"), mediumAsTheLauncherShows(id).visibleTexts())
        }

    @Test
    fun fromAndroid12ResizingDoesNotWakeTheAppToRedraw() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = rig(DailyProgressSnapshot(dailyGoal = 3, completions = listOf(completion("l1")), streak = streakUntilYesterday(5)))
            val id = WidgetHarness.addWidget(context)
            val reads = rig.inputReads

            // O launcher escolhe entre os dois desenhos que já estão no widget: o app não lê nem redesenha.
            resize(id, widthDp = 336)
            resize(id, widthDp = 160)

            assertEquals(reads, rig.inputReads)
            assertEquals(listOf("Meta de hoje", "1 de 3 lições", "5 dias", "Fazer lição"), mediumAsTheLauncherShows(id).visibleTexts())
        }

    @Test
    fun theRedrawTalksToTheSystemOnTheIoDispatcherNotOnTheCallersThread() =
        runTest(UnconfinedTestDispatcher()) {
            val io = StandardTestDispatcher(testScheduler)
            val rig = rig(DailyProgressSnapshot(dailyGoal = 3, completions = listOf(completion("l1"))), io = io)

            // O sistema pede o primeiro desenho; quem chamou (a thread principal) volta sem ler, desenhar nem agendar.
            val id = WidgetHarness.addWidget(context)
            assertEquals(0, rig.inputReads)
            assertTrue(midnightAlarms().isEmpty())

            // O trabalho roda no IO.
            runCurrent()
            assertEquals(1, rig.inputReads)
            assertEquals("1 de 3 lições", WidgetHarness.viewOf(context, id).text(R.id.widget_goal))
            assertEquals(at(today.plusDays(1), "00:00").toEpochMilli(), midnightAlarms().single().triggerAtMs)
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
        // O médio ("Meta e sequência", spec adicionar-widget P5) também, conferido em WidgetTwoProvidersTest.
        assertTrue(receivers.any { it.name == MoonglishMediumWidgetProvider::class.java.name })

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
