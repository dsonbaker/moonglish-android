package com.moonglish.app.data.reminder

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime

/**
 * Ticket 05 do Progresso diário, subtarefa f, C2 (L28, Q7): o processo morreu com o card "Ativar lembrete"
 * na S-11, sem resposta. A recusa de quem sai do card só era gravada quando o card saía da tela, e o arquivo
 * ficava com o card aberto para sempre: sem card e sem a oferta única. Na abertura seguinte, o card que ficou
 * no arquivo conta como recusa, no dia em que apareceu, e a oferta única sai em outro dia, uma vez.
 */
@RunWith(AndroidJUnit4::class)
class ReminderOfferProcessDeathTest {
    /** A 2ª conclusão abre o card às 19:46 de [today]; o processo morre com ele na tela. */
    private fun cardLeftInTheFile(): ReminderState {
        val before = rig()
        before.moveTo(today, "19:46")
        before.repository.recordCompletion()
        before.repository.recordCompletion()
        val stored = before.store.stored
        assertTrue("o card está na tela", ReminderRules.cardVisible(before.repository.state.value))
        assertEquals(OfferStage.CARD, stored.offer)
        assertEquals("o arquivo guarda o dia do card", today.toString(), stored.cardOn)
        return stored
    }

    @Test
    fun theNextOpeningOnAnotherDayCountsTheOrphanCardAsDeclinedAndShowsTheSingleReofferOnce() {
        val stored = cardLeftInTheFile()

        // Abertura no dia seguinte, num processo novo.
        val next = rig(stored = stored, instant = ReminderHarness.at(today.plusDays(1), "08:00"))
        val state = next.repository.state.value

        assertEquals(OfferStage.DECLINED, state.offer)
        assertEquals("a recusa é do dia do card", today.toString(), state.declinedOn)
        assertFalse("nenhum card fica pendurado", ReminderRules.cardVisible(state))
        assertEquals("o arquivo também", OfferStage.DECLINED, next.store.stored.offer)
        assertEquals("20:00", state.suggested)
        // A oferta única sai neste outro dia, na página "Meta do dia cumprida".
        assertTrue(ReminderRules.reofferVisible(state, today.plusDays(1)))
        next.repository.onReofferShown()
        assertEquals(OfferStage.REOFFER, next.repository.state.value.offer)
        // Uma vez só: depois desse dia, não volta.
        assertFalse(ReminderRules.reofferVisible(next.repository.state.value, today.plusDays(2)))
    }

    @Test
    fun reopeningTheSameDayDeclinesTooAndTheReofferWaitsForAnotherDay() {
        val stored = cardLeftInTheFile()

        val sameDay = rig(stored = stored, instant = ReminderHarness.at(today, "21:00"))
        val state = sameDay.repository.state.value

        assertEquals(OfferStage.DECLINED, state.offer)
        assertFalse(ReminderRules.cardVisible(state))
        assertFalse("não no dia da recusa", ReminderRules.reofferVisible(state, today))
        assertTrue(ReminderRules.reofferVisible(state, today.plusDays(1)))
        // Mais conclusões não abrem o card de novo: ele é uma vez só.
        assertNull(sameDay.repository.recordCompletion())
    }

    @Test
    fun aCardFromAnOlderVersionWithoutItsDayCountsFromTheOpening() {
        // Gravado antes do dia do card existir no arquivo.
        val stored = ReminderState(completions = 2, offer = OfferStage.CARD, suggested = "19:00")

        val next = rig(stored = stored, instant = ReminderHarness.at(today, "09:00"))

        assertEquals(OfferStage.DECLINED, next.repository.state.value.offer)
        assertEquals(today.toString(), next.repository.state.value.declinedOn)
        assertTrue(ReminderRules.reofferVisible(next.repository.state.value, today.plusDays(1)))
    }

    @Test
    fun onlyAnUnansweredCardInTheFileChanges() {
        val time = LocalTime.of(19, 30)
        val cases =
            listOf(
                ReminderState(),
                ReminderState(completions = 1),
                ReminderState(completions = 2, offer = OfferStage.DECLINED, declinedOn = today.toString()),
                ReminderState(completions = 2, offer = OfferStage.REOFFER, reofferOn = today.toString()),
                ReminderRules.enable(ReminderState(completions = 2), time, today),
            )
        for (stored in cases) {
            val next = rig(stored = stored, instant = ReminderHarness.at(today.plusDays(1), "08:00"))
            assertEquals(stored, next.repository.state.value)
        }
    }

    @Test
    fun theCardOpenedInThisProcessStaysOnScreen() {
        // O card desta abertura não é órfão: ele só sai com a resposta ou quando o aluno deixa a S-11.
        val app = rig(instant = ReminderHarness.at(today, "19:00"))
        app.repository.recordCompletion()
        app.repository.recordCompletion()

        assertTrue(ReminderRules.cardVisible(app.repository.state.value))
        app.repository.onCardLeft()
        assertEquals(OfferStage.DECLINED, app.repository.state.value.offer)
    }
}
