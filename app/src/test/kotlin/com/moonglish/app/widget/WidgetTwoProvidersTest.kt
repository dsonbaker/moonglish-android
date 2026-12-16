package com.moonglish.app.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.analytics.WidgetEventSink
import com.moonglish.app.analytics.WidgetEvents
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.DeviceCompletion
import com.moonglish.app.data.progress.StoredStreak
import com.moonglish.app.widget.WidgetHarness.text
import com.moonglish.app.widget.WidgetHarness.visibleTexts
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.robolectric.shadows.ShadowAlarmManager
import org.xmlpull.v1.XmlPullParser
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Spec adicionar-widget, P5 (ticket 02, critério C1): dois widgets na lista do celular, cada um com o seu provedor e o
 * mesmo desenho. "Meta de hoje" é o provedor de sempre (o pequeno, 2 x 2 ao entrar) e "Meta e sequência" é o novo (o
 * médio, 4 x 2 ao entrar). Os dois são redimensionáveis e recebem a mesma atualização: meta, sequência, meia-noite,
 * hora e fuso; `widget_added`, `widget_removed` e o alarme da meia-noite contam os dois juntos. Tela inicial falsa do
 * Robolectric, relógio falso.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "pt-rBR")
class WidgetTwoProvidersTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarms: ShadowAlarmManager by lazy { shadowOf(context.getSystemService(AlarmManager::class.java)) }
    private val zone: ZoneId = ZoneId.of("America/Sao_Paulo")
    private val clock = MovableClock(Instant.parse("2026-12-10T21:00:00Z"))
    private val today: LocalDate = LocalDate.parse("2026-12-10")

    /** O widget do app com uma meta de 3, uma lição hoje e 5 dias de sequência, e os eventos guardados aqui. */
    private inner class Rig(
        scope: TestScope,
        responsiveLayouts: Boolean = true,
    ) {
        val ids = MemoryWidgetIds()
        val events = mutableListOf<String>()
        var progress =
            DailyProgressSnapshot(
                dailyGoal = 3,
                completions = listOf(DeviceCompletion(idempotencyKey = "k1", lessonId = "l1", date = today.toString())),
                streak = StoredStreak(date = today.minusDays(1).toString(), current = 5, longest = 5, freezes = 1, todayMet = true),
            )
        val widget =
            WidgetUpdater(
                context = context,
                inputs = { WidgetInputs(placementDone = true, progress = progress) },
                scope = scope.backgroundScope,
                ioDispatcher = UnconfinedTestDispatcher(scope.testScheduler),
                clock = clock,
                zone = { zone },
                presence = WidgetPresence(ids, WidgetEventSink { events += it }),
                responsiveLayouts = responsiveLayouts,
            )

        init {
            (context as MoonglishApplication).widget = widget
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun midnightAlarms(): List<ShadowAlarmManager.ScheduledAlarm> =
        alarms.scheduledAlarms.filter { shadowOf(it.operation).savedIntent.action == WidgetMidnightReceiver.ACTION_MIDNIGHT }

    /** O último `RemoteViews` do widget [id], na escolha do launcher para [widthDp] x 160 dp. */
    private fun asTheLauncherShows(
        id: Int,
        widthDp: Float,
    ): View {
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
        return WidgetHarness.chosenFor(context, last, widthDp, 160f).apply(context, FrameLayout(context))
    }

    private fun providerInfo(provider: Class<*>): android.content.pm.ActivityInfo =
        context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_RECEIVERS or PackageManager.GET_META_DATA)
            .receivers
            .orEmpty()
            .single { it.name == provider.name }

    /** O `appwidget-provider` de [xml]: as células ao entrar e o redimensionamento. */
    private fun cellsAndResize(xml: Int): Triple<Int, Int, Int> {
        val parser = context.resources.getXml(xml)
        while (parser.eventType != XmlPullParser.START_TAG) parser.next()
        assertEquals("appwidget-provider", parser.name)
        assertEquals(0, parser.getAttributeIntValue(ANDROID_NS, "updatePeriodMillis", -1))
        return Triple(
            parser.getAttributeIntValue(ANDROID_NS, "targetCellWidth", -1),
            parser.getAttributeIntValue(ANDROID_NS, "targetCellHeight", -1),
            parser.getAttributeIntValue(ANDROID_NS, "resizeMode", 0),
        )
    }

    @Test
    fun theManifestHasTwoWidgetsEachWithItsOwnProviderAndLabel() {
        val small = providerInfo(MoonglishWidgetProvider::class.java)
        val medium = providerInfo(MoonglishMediumWidgetProvider::class.java)

        // O pequeno continua o provedor de sempre: mesma classe, mesmo nome, exportado para o launcher.
        assertEquals("com.moonglish.app.widget.MoonglishWidgetProvider", small.name)
        assertTrue(small.exported)
        assertTrue(medium.exported)
        assertEquals("Meta de hoje", context.getString(small.labelRes))
        assertEquals("Meta e sequência", context.getString(medium.labelRes))
        assertEquals(R.xml.widget_info, small.metaData.getInt(AppWidgetManager.META_DATA_APPWIDGET_PROVIDER))
        assertEquals(R.xml.widget_info_medium, medium.metaData.getInt(AppWidgetManager.META_DATA_APPWIDGET_PROVIDER))

        // Pequeno entra em 2 x 2, médio em 4 x 2; os dois redimensionáveis nas duas direções.
        val (smallWidth, smallHeight, smallResize) = cellsAndResize(R.xml.widget_info)
        val (mediumWidth, mediumHeight, mediumResize) = cellsAndResize(R.xml.widget_info_medium)
        assertEquals(2 to 2, smallWidth to smallHeight)
        assertEquals(4 to 2, mediumWidth to mediumHeight)
        val both = AppWidgetProviderInfo.RESIZE_HORIZONTAL or AppWidgetProviderInfo.RESIZE_VERTICAL
        listOf(smallResize, mediumResize).forEach { mode -> assertEquals("horizontal e vertical", both, mode and both) }

        // O aviso do widget que entrou pela S-42 só chega pelo PendingIntent do próprio app.
        assertFalse(providerInfo(WidgetPinnedReceiver::class.java).exported)
    }

    @Test
    fun theMediumWidgetUsesTheSameDrawingWithGoalStreakAndButton() =
        runTest(UnconfinedTestDispatcher()) {
            Rig(this)

            val id = WidgetHarness.addWidget(context, WidgetSize.MEDIUM)

            assertEquals(listOf("Meta de hoje", "1 de 3 lições", "5 dias", "Fazer lição"), asTheLauncherShows(id, 336f).visibleTexts())
            // Encolhido até 2 x 2, o mesmo widget mostra o pequeno.
            assertEquals(listOf("Meta de hoje", "1 de 3 lições"), asTheLauncherShows(id, 160f).visibleTexts())
        }

    @Test
    fun anOldSmallWidgetAndANewMediumOneAreBothRedrawnWhenTheGoalOrTheTimeChanges() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = Rig(this)
            val small = WidgetHarness.addWidget(context)
            val medium = WidgetHarness.addWidget(context, WidgetSize.MEDIUM)
            assertEquals(setOf(small, medium), WidgetHarness.idsOnScreen(context))

            // Mais uma lição: os dois mudam juntos.
            rig.progress =
                rig.progress.copy(
                    completions = rig.progress.completions + DeviceCompletion("k2", "l2", today.toString()),
                )
            rig.widget.refresh()
            assertEquals("2 de 3 lições", WidgetHarness.viewOf(context, small).text(R.id.widget_goal))
            assertEquals("2 de 3 lições", asTheLauncherShows(medium, 336f).text(R.id.widget_goal))

            // Fuso mudado: o aviso chega só ao "Meta de hoje", que redesenha os dois.
            rig.progress = rig.progress.copy(completions = rig.progress.completions + DeviceCompletion("k3", "l3", today.toString()))
            context.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED).setClass(context, MoonglishWidgetProvider::class.java))
            idle()
            assertEquals("3 de 3 lições", WidgetHarness.viewOf(context, small).text(R.id.widget_goal))
            assertEquals(listOf("Meta cumprida", "3 de 3 lições", "6 dias", "Fazer lição"), asTheLauncherShows(medium, 336f).visibleTexts())

            // Meia-noite: um alarme só, para os dois.
            val midnight = midnightAlarms().single()
            clock.instant = Instant.parse("2026-12-11T03:02:00Z")
            alarms.fireAlarm(midnight)
            idle()
            assertEquals("0 de 3 lições", WidgetHarness.viewOf(context, small).text(R.id.widget_goal))
            assertEquals("0 de 3 lições", asTheLauncherShows(medium, 336f).text(R.id.widget_goal))
        }

    @Test
    fun addedAndRemovedEventsAndTheMidnightAlarmCountBothWidgets() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = Rig(this)
            val small = WidgetHarness.addWidget(context)
            val medium = WidgetHarness.addWidget(context, WidgetSize.MEDIUM)
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED, WidgetEvents.WIDGET_ADDED), rig.events)
            assertEquals(setOf(small, medium), rig.ids.stored)

            // O último "Meta de hoje" sai com o "Meta e sequência" na tela: o alarme da meia-noite fica.
            WidgetHarness.removeWidget(context, small)
            assertEquals(listOf(WidgetEvents.WIDGET_ADDED, WidgetEvents.WIDGET_ADDED, WidgetEvents.WIDGET_REMOVED), rig.events)
            assertEquals(1, midnightAlarms().size)

            // O último widget do Moonglish sai: o alarme some.
            WidgetHarness.removeWidget(context, medium)
            assertEquals(2, rig.events.count { it == WidgetEvents.WIDGET_REMOVED })
            assertTrue(midnightAlarms().isEmpty())
            assertEquals(emptySet<Int>(), rig.ids.stored)
        }

    @Test
    fun beforeAndroid12WithoutTheLauncherMeasuresEachWidgetKeepsTheSizeItEnteredWith() =
        runTest(UnconfinedTestDispatcher()) {
            Rig(this, responsiveLayouts = false)

            val small = WidgetHarness.addWidget(context)
            val medium = WidgetHarness.addWidget(context, WidgetSize.MEDIUM)

            assertEquals(listOf("Meta de hoje", "1 de 3 lições"), WidgetHarness.viewOf(context, small).visibleTexts())
            assertEquals(
                listOf("Meta de hoje", "1 de 3 lições", "5 dias", "Fazer lição"),
                WidgetHarness.viewOf(context, medium).visibleTexts(),
            )
        }

    @Test
    fun thePreviewOfTheSheetReadsWhatTheWidgetWouldShowNow() =
        runTest(UnconfinedTestDispatcher()) {
            val rig = Rig(this)

            assertEquals(WidgetState.Goal(done = 1, goal = 3, met = false, streak = 5), rig.widget.currentState())

            // Antes do teste de nível (ou com o dado ilegível), o estado inicial, como o widget.
            val unreadable =
                WidgetUpdater(
                    context = context,
                    inputs = { error("arquivo ilegível") },
                    scope = backgroundScope,
                    ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                    clock = clock,
                    zone = { zone },
                )
            assertEquals(WidgetState.Start, unreadable.currentState())
        }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
