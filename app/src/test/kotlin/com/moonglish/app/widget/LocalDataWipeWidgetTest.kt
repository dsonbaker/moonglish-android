package com.moonglish.app.widget

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyProgressSnapshot
import com.moonglish.app.data.progress.DeviceCompletion
import com.moonglish.app.widget.WidgetHarness.text
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/**
 * O widget depois da conta excluída (S-27): mostra o estado de uma instalação nova, mesmo com a meta do aluno excluído
 * ainda na memória do processo, e o alarme da meia-noite sai.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "pt-rBR")
class LocalDataWipeWidgetTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app = context as MoonglishApplication

    @Test
    fun afterTheDeletionTheWidgetShowsTheFreshInstallStateAndLosesTheMidnightAlarm() =
        runTest(UnconfinedTestDispatcher()) {
            val today = LocalDate.now(ZoneId.systemDefault()).toString()
            val goal =
                DailyProgressSnapshot(
                    dailyGoal = 3,
                    completions = listOf(DeviceCompletion(idempotencyKey = "k1", lessonId = "l1", date = today)),
                )
            val widget =
                WidgetUpdater(
                    context = context,
                    // O aluno excluído: teste de nível feito e uma lição hoje, na memória e no arquivo.
                    inputs = DeviceWidgetInputs(placementDone = { true }, progressInMemory = { goal }, progressOnDisk = { goal }),
                    scope = backgroundScope,
                    ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                )
            app.widget = widget
            val id = WidgetHarness.addWidget(context)
            assertEquals("1 de 3 lições", WidgetHarness.viewOf(context, id).text(R.id.widget_goal))
            val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
            assertEquals(1, alarms.scheduledAlarms.size)

            widget.showFreshInstall()

            assertEquals("Abra o Moonglish para começar", WidgetHarness.viewOf(context, id).text(R.id.widget_start))
            assertEquals(0, alarms.scheduledAlarms.size)
        }
}
