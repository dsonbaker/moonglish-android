package com.moonglish.app.data.reminder

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MainActivity
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.analytics.ReminderEvents
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.random.Random

/**
 * Lembrete novo, ticket 03, subtarefa a (spec H1, H2 e Medição): o aviso postado de verdade (Robolectric).
 * Ícone pequeno do Lumi (`ic_stat_lembrete`), cor de destaque `primary` dos recursos gerados dos tokens,
 * nenhum botão e nenhum ícone grande, BigTextStyle; título e texto iguais aos do modelo escolhido, montados
 * do `strings.xml` como na prévia aprovada; `reminder_shown` e `reminder_opened` com o id do modelo e nada do
 * texto.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = ReminderTestApplication::class)
class ReminderLookAndEventsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val application = context as MoonglishApplication
    private val notifications by lazy { shadowOf(context.getSystemService(NotificationManager::class.java)) }
    private val texts by lazy { ResourceReminderTexts(context) }

    /** A lição mais longa do catálogo, a do exemplo da prévia (textos.md). */
    private val gonna = NextLessonReduction(form = "gonna", fullForm = "were going to")

    @Before
    fun setUp() {
        // Sem o lembrete do próprio app ligado (ReminderTestApplication): só o de cada teste.
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** O lembrete ligado às 20:00 com o aviso de verdade; [lesson] guardada e [done] de 3 lições hoje. */
    private fun systemRig(
        lesson: NextLessonReduction? = gonna,
        done: Int = 1,
        seed: Int = 7,
    ): ReminderHarness.Rig {
        val rig =
            rig(
                stored = ReminderState(enabled = true, time = "20:00", enabledOn = "2026-12-01", nextReduction = lesson),
                instant = at(today, "20:04"),
                notifier = SystemReminderNotifier(context),
                texts = texts,
                dayProgress = { ReminderDayProgress(done = done, goal = 3) },
                random = Random(seed),
            )
        application.reminder = rig.repository
        return rig
    }

    private fun ReminderHarness.Rig.alarm() {
        repository.handleAlarm(at(today, "20:00", zone())) {}
    }

    private fun posted(): Notification =
        checkNotNull(notifications.getNotification(SystemReminderNotifier.NOTIFICATION_ID)) {
            "o aviso não saiu"
        }

    private fun Notification.title(): String = extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString()

    private fun Notification.body(): String = extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()

    // Ícone, cor e botões (H1)

    @Test
    fun theNoticeHasTheLumiSmallIconThePrimaryColorAndNoActionOrLargeIcon() {
        systemRig().alarm()

        val posted = posted()
        assertEquals(R.drawable.ic_stat_lembrete, posted.smallIcon.resId)
        assertEquals(ContextCompat.getColor(context, R.color.moonglish_primary), posted.color)
        // O primary dos tokens (#E00038), vindo do recurso gerado, não fixo no código.
        assertEquals(0xFFE00038.toInt(), posted.color)
        assertTrue("sem botão de ação", posted.actions.isNullOrEmpty())
        assertNull("sem ícone grande", posted.getLargeIcon())
        // O texto inteiro no aviso aberto.
        assertEquals(Notification.BigTextStyle::class.java.name, posted.extras.getString(Notification.EXTRA_TEMPLATE))
        assertEquals(posted.body(), posted.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString())
    }

    @Test
    fun theColorIsThePrimaryInTheDarkThemeToo() {
        RuntimeEnvironment.setQualifiers("+night")
        systemRig().alarm()

        // O tema escuro está valendo: a cor vem de values-night.
        assertEquals(
            Configuration.UI_MODE_NIGHT_YES,
            context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK,
        )
        assertEquals(ContextCompat.getColor(context, R.color.moonglish_primary), posted().color)
        // O primary do tema escuro dos tokens (semantic.dark, color.palette.red.47: #E00038), escrito aqui, não
        // lido do mesmo recurso que o aviso usa.
        assertEquals(0xFFE00038.toInt(), posted().color)
        assertEquals(R.drawable.ic_stat_lembrete, posted().smallIcon.resId)
    }

    @Test
    fun theSmallIconIsOnlyAlphaInWhite() {
        // O fonte do vetor (o teste roda na pasta do módulo): só branco, um caminho, evenOdd, sem traço.
        val source =
            java.io
                .File("src/main/res/drawable/ic_stat_lembrete.xml")
                .readText()
        val colors = Regex("android:fillColor=\"([^\"]+)\"").findAll(source).map { it.groupValues[1] }.toList()
        assertEquals(listOf("@android:color/white"), colors)
        assertTrue(source.contains("android:fillType=\"evenOdd\""))
        assertFalse(source.contains("strokeColor"))
    }

    // Texto do modelo escolhido (H2)

    @Test
    fun thePostedTextIsTheChosenTemplatesStringFilledWithTheStoredLesson() {
        repeat(12) { seed ->
            context.getSystemService(NotificationManager::class.java).cancelAll()
            val rig = systemRig(seed = seed)
            rig.alarm()

            val shown = rig.events.events.single { it.first == ReminderEvents.REMINDER_SHOWN }
            val template = checkNotNull(ReminderTemplate.ofId(shown.second[ReminderEvents.PROP_TEMPLATE] as String))
            val expected = texts.render(template, ReminderInputs(gonna, ReminderDayProgress(done = 1, goal = 3)))
            assertTrue(template.withData)
            assertEquals(expected.title, posted().title())
            assertEquals(expected.body, posted().body())
        }
    }

    @Test
    fun withoutTheStoredLessonTheGenericTextGoesOut() {
        val rig = systemRig(lesson = null)
        rig.alarm()

        val template =
            rig.store.stored.history
                .single()
                .template
        val generic = ReminderTemplate.entries.filterNot { it.withData }
        val expected = generic.single { it.id == template }.let { texts.render(it, ReminderInputs(null, null)) }
        assertEquals(expected.title, posted().title())
        assertEquals(expected.body, posted().body())
    }

    @Test
    fun theTemplatesMatchTheApprovedPreview() {
        // Exemplos do textos.md e dos YAML lembrete-novo-01 a 18 (gonna, were going to; feitas 1, meta 3; 08 com 0).
        val preview =
            listOf(
                "Hoje tem gonna" to "Ouça como were going to vira gonna.",
                "Ouça gonna sem legenda" to "Depois vem a legenda em inglês.",
                "Quem diz gonna hoje?" to "Veja quem fala e de que obra é.",
                "Próxima lição: gonna" to "A forma curta de were going to.",
                "O que quer dizer gonna?" to "Escolha o sentido depois de ouvir.",
                "Três vezes gonna" to "Ouça, leia em inglês e veja a tradução.",
                "Uma cena com gonna" to "Ouça e responda o que entendeu.",
                "Meta de hoje: 3 lições" to "A primeira ensina gonna.",
                "1 de 3 lições hoje" to "A próxima ensina gonna.",
                "Lição 2 de 3 hoje" to "Ela ensina gonna (were going to).",
                "Quanto você pega de ouvido?" to "Um trecho curto, primeiro só o som.",
                "Inglês como se fala na tela" to "Trecho curto de série, filme ou desenho.",
                "As palavras que escaparam" to "A legenda em inglês mostra cada palavra.",
                "Inglês falado encurta palavras" to "Ouça como isso soa numa cena real.",
                "Antes da série, uma cena" to "Uma cena curta e uma pergunta sobre ela.",
                "Ouça antes de responder" to "Uma pergunta sobre o que foi dito.",
                "Três legendas, uma cena" to "Sem legenda, em inglês e em português.",
                "Confira se entendeu certo" to "A legenda traduzida vem por último.",
            )
        ReminderTemplate.entries.forEach { template ->
            val done = if (template == ReminderTemplate.GOAL_START) 0 else 1
            val text = texts.render(template, ReminderInputs(gonna, ReminderDayProgress(done = done, goal = 3)))
            assertEquals(template.id, preview[template.number - 1], text.title to text.body)
            // Nunca a sequência nem dias seguidos.
            listOf(text.title, text.body).forEach { line ->
                assertFalse(line, line.contains("sequência", ignoreCase = true) || line.contains("seguid", ignoreCase = true))
            }
        }
        // Plural pela meta: com meta 1, "lição".
        assertEquals(
            "Meta de hoje: 1 lição",
            texts.render(ReminderTemplate.GOAL_START, ReminderInputs(gonna, ReminderDayProgress(done = 0, goal = 1))).title,
        )
    }

    // Eventos (Medição)

    @Test
    fun shownAndOpenedCarryOnlyTheTemplateIdAndNoText() {
        val rig = systemRig()
        rig.alarm()
        val posted = posted()

        // O toque: o PendingIntent abre Hoje com o id do modelo, e o app manda reminder_opened com ele.
        val tap = shadowOf(posted.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, tap.component?.className)
        val template = checkNotNull(ReminderLaunch.templateFrom(tap))
        rig.repository.onNotificationOpened(template)

        assertEquals(listOf(ReminderEvents.REMINDER_SHOWN, ReminderEvents.REMINDER_OPENED), rig.events.names)
        rig.events.events.forEach { (_, properties) ->
            assertEquals(mapOf(ReminderEvents.PROP_TEMPLATE to template), properties)
        }
        assertEquals(
            rig.store.stored.history
                .single()
                .template,
            template,
        )
        assertTrue(template.matches(Regex("lembrete-novo-(0[1-9]|1[0-8])")))
        // Nada do texto montado nem da lição.
        val values =
            rig.events.events
                .flatMap { it.second.values }
                .map { it.toString() }
        values.forEach { value ->
            assertFalse(
                value,
                value.contains("gonna") || value.contains("going") || value.contains(posted.title()) || value.contains(posted.body()),
            )
        }
    }

    @Test
    fun noShownEventWhenTheNoticeDoesNotGoOut() {
        val rig =
            rig(
                stored = ReminderState(enabled = true, time = "20:00", enabledOn = "2026-12-01", nextReduction = gonna),
                instant = at(today, "20:04"),
                notifier = SystemReminderNotifier(context),
                texts = texts,
                goalMet = { true },
            )
        rig.alarm()

        assertNull(notifications.getNotification(SystemReminderNotifier.NOTIFICATION_ID))
        assertTrue(rig.events.names.isEmpty())
        assertTrue(
            rig.store.stored.history
                .isEmpty(),
        )
    }

    @Test
    fun aNoticeFromThePreviousVersionStillOpensWithItsOldTextId() {
        val legacy =
            Intent(context, MainActivity::class.java)
                .setAction(ReminderLaunch.ACTION_OPEN)
                .putExtra("com.moonglish.app.reminder.VARIATION", 2)
        assertEquals("lembrete-diario-02", ReminderLaunch.templateFrom(legacy))
        assertNull(ReminderLaunch.templateFrom(Intent(context, MainActivity::class.java)))
        assertNull(
            ReminderLaunch.templateFrom(
                Intent(
                    context,
                    MainActivity::class.java,
                ).setAction(ReminderLaunch.ACTION_OPEN).putExtra(ReminderLaunch.EXTRA_TEMPLATE, "outro"),
            ),
        )
    }
}
