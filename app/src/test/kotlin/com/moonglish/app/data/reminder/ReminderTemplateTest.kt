package com.moonglish.app.data.reminder

import com.moonglish.app.data.reminder.ReminderHarness.KeyTexts
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.random.Random

/**
 * Lembrete novo, ticket 03, subtarefa a (spec H2; hub `textos.md`, "Como o app escolhe o modelo"; P4): a
 * escolha do modelo do dia. Nunca o de ontem; nenhum texto montado repetido em 7 dias; com a próxima lição
 * guardada, só os modelos com dado (08 só sem lição feita hoje, 09 só com 1 ou mais); sem ela, só os
 * genéricos; sem nenhum com dado sobrando, o genérico; entre os válidos, sorteio com chance igual. O
 * histórico de 7 dias fica no aparelho, no dia do aluno (fuso do celular). Relógio falso e sorteio com
 * semente; textos falsos ([KeyTexts]), que mudam com o modelo e com os dados como os do `strings.xml`.
 */
class ReminderTemplateTest {
    private val gonna = NextLessonReduction(form = "gonna", fullForm = "were going to")
    private val wanna = NextLessonReduction(form = "wanna", fullForm = "want to")

    private fun inputs(
        lesson: NextLessonReduction? = gonna,
        done: Int? = 0,
        goal: Int = 3,
    ) = ReminderInputs(lesson = lesson, progress = done?.let { ReminderDayProgress(done = it, goal = goal) })

    private fun choose(
        inputs: ReminderInputs,
        history: List<SentReminder> = emptyList(),
        date: LocalDate = today,
        random: Random = Random(SEED),
    ): ReminderMessage = ReminderChoice.choose(inputs, history, date, KeyTexts, random)

    /** Os modelos que saem em [draws] sorteios com semente, para o mesmo dia e histórico. */
    private fun reachable(
        inputs: ReminderInputs,
        history: List<SentReminder> = emptyList(),
        draws: Int = 2_000,
    ): Set<Int> {
        val random = Random(SEED)
        return (1..draws).map { choose(inputs, history, random = random).template.number }.toSet()
    }

    private fun sent(
        date: LocalDate,
        template: ReminderTemplate,
        inputs: ReminderInputs,
    ): SentReminder {
        val text = KeyTexts.render(template, inputs.usable)
        return SentReminder(date.toString(), template.id, ReminderChoice.textHash(text.title, text.body))
    }

    private fun numbers(range: IntRange) = range.toSet()

    // Nenhum texto repetido em 7 dias

    @Test
    fun sevenDaysInARowWithTheSameLessonNeverRepeatAText() {
        // A mesma lição parada por 60 dias, sem lição feita: o pior caso do textos.md.
        listOf(inputs(done = 0), inputs(done = 1), inputs(lesson = null, done = null)).forEach { day ->
            val random = Random(SEED)
            var history = emptyList<SentReminder>()
            val hashes = mutableListOf<String>()
            repeat(60) { offset ->
                val date = today.plusDays(offset.toLong())
                val message = choose(day, history, date, random)
                hashes += ReminderChoice.textHash(message.title, message.body)
                history = ReminderChoice.record(history, date, message)
            }
            hashes.windowed(7).forEach { week -> assertEquals("texto repetido em 7 dias ($day)", 7, week.toSet().size) }
        }
    }

    @Test
    fun theRuleIsAboutTheFilledTextSoTheSameTemplateWithAnotherLessonCanComeBack() {
        val all = ReminderTemplate.entries.filter { it.withData && it.appliesTo(inputs()) }
        // Todos os modelos com dado saíram com "gonna" entre 2 e 6 dias atrás, menos o 01.
        val history =
            all.filter { it != ReminderTemplate.REDUCTION }.mapIndexed { index, template ->
                sent(today.minusDays(2L + index % 5), template, inputs())
            }
        // Com a mesma lição, só sobra o 01; com outra lição, o texto muda e todos voltam.
        assertEquals(setOf(1), reachable(inputs(), history))
        assertEquals(numbers(1..8) + 10, reachable(inputs(lesson = wanna), history))
    }

    @Test
    fun aTextFromSevenDaysAgoCanComeBackAndTheHistoryKeepsOnlySevenDays() {
        val day = inputs(lesson = null, done = null)
        // O 11 saiu há 7 dias (fora da janela) e do 12 ao 17, de 6 dias atrás a ontem; o 18 não saiu.
        val history =
            listOf(sent(today.minusDays(7), ReminderTemplate.GENERIC_NO_SUBTITLE, day)) +
                (12..17).mapIndexed { index, number ->
                    sent(today.minusDays(6L - index), ReminderTemplate.entries.first { it.number == number }, day)
                }
        assertEquals(setOf(11, 18), reachable(day, history))

        val recorded = ReminderChoice.record(history, today, choose(day, history))
        assertEquals(7, recorded.size)
        assertTrue(recorded.none { it.date == today.minusDays(7).toString() })
        assertEquals(today.toString(), recorded.last().date)
    }

    // Nunca o de ontem

    @Test
    fun yesterdaysTemplateNeverComesBackEvenWithAnotherText() {
        ReminderTemplate.entries.forEach { template ->
            val day =
                if (template.withData) {
                    inputs(
                        done =
                            if (template ==
                                ReminderTemplate.GOAL_PROGRESS
                            ) {
                                1
                            } else {
                                0
                            },
                    )
                } else {
                    inputs(lesson = null)
                }
            // Ontem com outra lição: o texto de hoje seria outro, mas o modelo é o mesmo.
            val yesterday = sent(today.minusDays(1), template, day.copy(lesson = day.lesson?.let { wanna }))
            val random = Random(SEED)
            repeat(500) {
                assertNotEquals(template.id, choose(day, listOf(yesterday), random = random).template.id)
            }
        }
    }

    @Test
    fun theDayBeforeYesterdaysTemplateCanComeBackWithAnotherText() {
        val twoDaysAgo = sent(today.minusDays(2), ReminderTemplate.SCENE, inputs(lesson = wanna))
        assertTrue(7 in reachable(inputs(), listOf(twoDaysAgo)))
    }

    // Com dado e sem dado

    @Test
    fun withTheNextLessonOnlyTemplatesWithDataGoOut() {
        assertEquals(numbers(1..8) + 10, reachable(inputs(done = 0)))
        assertEquals(numbers(1..7) + 9 + 10, reachable(inputs(done = 2)))
        // Sem o andamento do dia (leitura falhou), os que precisam dele ficam de fora.
        assertEquals(numbers(1..7), reachable(inputs(done = null)))
    }

    @Test
    fun withoutTheNextLessonOnlyGenericOnesGoOut() {
        assertEquals(numbers(11..18), reachable(inputs(lesson = null, done = 0)))
        assertEquals(numbers(11..18), reachable(inputs(lesson = null, done = null)))
        // Redução ou forma completa em branco contam como sem a próxima lição.
        assertEquals(numbers(11..18), reachable(inputs(lesson = NextLessonReduction(form = " ", fullForm = "going to"))))
        assertEquals(numbers(11..18), reachable(inputs(lesson = NextLessonReduction(form = "gonna", fullForm = ""))))
    }

    @Test
    fun withNoTemplateWithDataLeftItFallsBackToTheGenericOne() {
        val day = inputs(done = 0)
        // Os 9 com dado já saíram com este texto nos últimos 7 dias (dias repetidos, como com a data mudada).
        val history = ReminderTemplate.entries.filter { it.appliesTo(day) && it.withData }.map { sent(today.minusDays(2), it, day) }
        assertEquals(numbers(11..18), reachable(day, history))
    }

    @Test
    fun evenWithEveryTextUsedSomethingGoesOutAndNeverYesterdaysTemplate() {
        val day = inputs(lesson = null, done = null)
        val history =
            ReminderTemplate.entries.filterNot { it.withData }.map { sent(today.minusDays(3), it, day) } +
                sent(today.minusDays(1), ReminderTemplate.GENERIC_STAGES, day)
        assertEquals(numbers(11..18) - 17, reachable(day, history))
    }

    // Condições do 08 e do 09

    @Test
    fun template08OnlyWithNoLessonDoneTodayAnd09OnlyWithOneOrMore() {
        listOf(0 to true, 1 to false, 2 to false).forEach { (done, noneDone) ->
            val day = inputs(done = done, goal = 3)
            assertEquals("08 com $done feitas", noneDone, ReminderTemplate.GOAL_START.appliesTo(day))
            assertEquals("09 com $done feitas", !noneDone, ReminderTemplate.GOAL_PROGRESS.appliesTo(day))
            val reached = reachable(day)
            assertEquals(noneDone, 8 in reached)
            assertEquals(!noneDone, 9 in reached)
        }
        // Sem a próxima lição, nem o 08 nem o 09.
        assertFalse(ReminderTemplate.GOAL_START.appliesTo(inputs(lesson = null, done = 0)))
        assertFalse(ReminderTemplate.GOAL_PROGRESS.appliesTo(inputs(lesson = null, done = 1)))
    }

    // Sorteio com chance igual (P4)

    @Test
    fun theDrawGivesEveryValidTemplateTheSameChance() {
        listOf(inputs(done = 0) to 9, inputs(done = 1) to 9, inputs(lesson = null) to 8).forEach { (day, valid) ->
            val random = Random(SEED)
            val draws = valid * 20_000
            val counts = (1..draws).groupingBy { choose(day, random = random).template.number }.eachCount()
            assertEquals(valid, counts.size)
            val expected = draws / valid
            counts.forEach { (number, count) ->
                // Até 3% longe da parte igual (o desvio padrão aqui é perto de 0,7%).
                assertTrue("modelo $number saiu $count de $draws", abs(count - expected) < expected * 0.03)
            }
        }
    }

    @Test
    fun theSameSeedGivesTheSameChoice() {
        val first = (1..50).map { choose(inputs(), random = Random(it)).template }
        val again = (1..50).map { choose(inputs(), random = Random(it)).template }
        assertEquals(first, again)
        assertTrue(first.toSet().size > 1)
    }

    // No aparelho, no dia do aluno, sem internet

    @Test
    fun theReminderUsesTheStoredLessonAndDayAndKeepsSevenDaysOnTheDevice() =
        runBlocking {
            val notifier = ReminderHarness.RecordingNotifier()
            val rig =
                rig(
                    notifier = notifier,
                    dayProgress = { ReminderDayProgress(done = 1, goal = 3) },
                    random = Random(SEED),
                )
            rig.repository.rememberNextLesson(gonna)
            rig.repository.enable(LocalTime.of(20, 0), ReminderSource.SETTINGS)

            val templates = mutableListOf<ReminderTemplate>()
            repeat(10) { offset ->
                val date = today.plusDays(offset.toLong())
                rig.moveTo(date, "20:05")
                rig.repository.onAlarm(at(date, "20:00"))
                templates += notifier.posted.last().template
            }

            // Com a próxima lição e 1 feita: só com dado, nunca o 08, nunca o mesmo dois dias seguidos.
            assertTrue(templates.all { it.withData && it != ReminderTemplate.GOAL_START })
            templates.zipWithNext().forEach { (yesterday, today) -> assertNotEquals(yesterday, today) }
            // O texto vem da lição guardada e do andamento do dia.
            notifier.posted.forEach { message -> assertEquals(KeyTexts.render(message.template, inputs(done = 1)).body, message.body) }
            // No aparelho: só os 7 últimos dias, com o id do modelo e o hash, sem o texto.
            val history = rig.store.stored.history
            assertEquals((3..9).map { today.plusDays(it.toLong()).toString() }, history.map { it.date })
            assertEquals(templates.takeLast(7).map { it.id }, history.map { it.template })
            history.zip(notifier.posted.takeLast(7)).forEach { (entry, message) ->
                assertEquals(ReminderChoice.textHash(message.title, message.body), entry.textHash)
            }
            // O estado como vai para o arquivo: nenhum texto montado nem a redução. A redução da próxima lição fica só
            // no campo dela (conteúdo da lição, tirado aqui); o título dos textos falsos é o id do modelo, que o
            // histórico guarda de propósito (o título de verdade está no ReminderRulesTest).
            val saved =
                DataStoreReminderStore.FORMAT.encodeToString(ReminderState.serializer(), rig.store.stored.copy(nextReduction = null))
            notifier.posted.forEach { message -> assertFalse(saved, saved.contains(message.body)) }
            listOf(gonna.form, gonna.fullForm).forEach { reduction -> assertFalse(saved, saved.contains(reduction)) }
        }

    @Test
    fun theDayIsTheLearnersDayInThePhonesTimeZone() =
        runBlocking {
            val tokyo = ZoneId.of("Asia/Tokyo")
            val notifier = ReminderHarness.RecordingNotifier()
            // 08:30 em Tóquio no dia 10 é 23:30 UTC (20:30 em São Paulo) do dia 9: vale o dia 10 do celular.
            val yesterday = sent(today.minusDays(1), ReminderTemplate.GENERIC_NO_SUBTITLE, inputs(lesson = null))
            val rig =
                rig(
                    stored = ReminderState(enabled = true, time = "08:00", enabledOn = "2026-12-01", history = listOf(yesterday)),
                    instant = at(today, "08:30", tokyo),
                    notifier = notifier,
                    zone = { tokyo },
                )

            rig.repository.onAlarm(at(today, "08:00", tokyo))

            // O 11 foi o de ontem: sai o 12, e o dia guardado é o dia 10 de Tóquio, não o de São Paulo.
            assertEquals(ReminderTemplate.GENERIC_SCREEN, notifier.posted.single().template)
            assertEquals(
                listOf(today.minusDays(1).toString(), today.toString()),
                rig.store.stored.history
                    .map { it.date },
            )
        }

    @Test
    fun aProcessThatRestartsReadsTheHistoryAndAvoidsYesterday() =
        runBlocking {
            val first = rig(stored = ReminderState(enabled = true, time = "20:00", enabledOn = "2026-12-01"), instant = at(today, "20:05"))
            first.repository.onAlarm(at(today, "20:00"))
            val stored = first.store.stored
            assertEquals(ReminderTemplate.GENERIC_NO_SUBTITLE.id, stored.history.single().template)

            // Outro processo no dia seguinte, com o mesmo sorteio: o 11 de ontem não volta.
            val notifier = ReminderHarness.RecordingNotifier()
            val second = rig(stored = stored, instant = at(today.plusDays(1), "20:05"), notifier = notifier)
            second.repository.onAlarm(at(today.plusDays(1), "20:00"))
            assertEquals(ReminderTemplate.GENERIC_SCREEN, notifier.posted.single().template)
        }

    private companion object {
        const val SEED = 20_261_214
    }
}
