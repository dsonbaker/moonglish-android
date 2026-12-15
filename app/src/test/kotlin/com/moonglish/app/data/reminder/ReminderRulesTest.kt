package com.moonglish.app.data.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.DailyGoalRecorder
import com.moonglish.app.data.progress.DayCompletion
import com.moonglish.app.data.reminder.ReminderHarness.at
import com.moonglish.app.data.reminder.ReminderHarness.rig
import com.moonglish.app.data.reminder.ReminderHarness.today
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime

/**
 * Ticket 04 do Progresso diário, critério C1: as regras do lembrete. Hora sugerida arredondada para a meia
 * hora mais próxima (Q6); card na 2ª conclusão depois da atualização, lição refeita inclusive (Q5, L8);
 * oferta única em outro dia para quem recusou, e permissão negada encerra as ofertas (Q7); o histórico de
 * modelos anda só quando uma notificação sai (L7), com o genérico sem o dado da lição (lembrete novo, H2, no
 * lugar das variações 1 a 4). Robolectric só para os textos de `strings.xml`.
 */
@RunWith(AndroidJUnit4::class)
class ReminderRulesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun time(text: String): LocalTime = LocalTime.parse(text)

    /** A meta do dia falsa: cada conclusão devolve a meta de hoje, como o repositório da meta faria. */
    private val goal = DailyGoalRecorder { DailyGoalOutcome(completedToday = 1, goal = 3, metNow = false) }

    private fun completion(lessonId: String) =
        DayCompletion(idempotencyKey = "chave-$lessonId-${System.nanoTime()}", lessonId = lessonId, localDate = today)

    // Hora sugerida (Q6)

    @Test
    fun theSuggestedTimeIsTheCompletionTimeRoundedToTheNearestHalfHour() {
        assertEquals(time("19:00"), ReminderRules.suggestedTime(time("19:12")))
        assertEquals(time("19:30"), ReminderRules.suggestedTime(time("19:15")))
        assertEquals(time("20:00"), ReminderRules.suggestedTime(time("19:46")))
        assertEquals(time("19:30"), ReminderRules.suggestedTime(time("19:44:59")))
        assertEquals(time("07:00"), ReminderRules.suggestedTime(time("07:00")))
        // Perto da meia-noite, passa para 00:00.
        assertEquals(time("00:00"), ReminderRules.suggestedTime(time("23:50")))
    }

    // Card na 2ª conclusão (Q5, L8)

    @Test
    fun theCardOpensOnTheSecondCompletionAfterTheUpdateWithThatCompletionsTime() {
        val app = rig()
        val recorder = ReminderAwareGoalRecorder(goal, app.repository)

        app.moveTo(today, "08:05")
        assertNull(recorder.recordCompletion(completion("licao-1"))?.reminderOffer)
        assertFalse(ReminderRules.cardVisible(app.repository.state.value))

        app.moveTo(today, "19:46")
        val second = recorder.recordCompletion(completion("licao-2"))
        // A hora sugerida é a desta conclusão, arredondada: 19:46 vira 20:00.
        assertEquals(time("20:00"), second?.reminderOffer)
        assertTrue(ReminderRules.cardVisible(app.repository.state.value))
        assertEquals("20:00", app.store.stored.suggested)

        // O card é uma vez só: a 3ª conclusão não o abre de novo.
        app.moveTo(today, "20:10")
        assertNull(recorder.recordCompletion(completion("licao-3"))?.reminderOffer)
    }

    @Test
    fun aRedoneLessonCountsAsACompletionForTheCard() {
        val app = rig()
        val recorder = ReminderAwareGoalRecorder(goal, app.repository)

        app.moveTo(today, "19:12")
        recorder.recordCompletion(completion("licao-1"))
        // A mesma lição refeita é a 2ª conclusão (L8), mesmo sem contar de novo para a meta.
        val redo = recorder.recordCompletion(completion("licao-1"))

        assertEquals(time("19:00"), redo?.reminderOffer)
    }

    @Test
    fun theCountStartsWithTheUpdateEvenForALearnerWithManyLessonsBefore() {
        // Aluno do beta com várias lições antes da atualização: o arquivo do lembrete nasce agora, zerado (Q5).
        val veteran = DailyGoalRecorder { DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, streak = 12) }
        val app = rig()
        val recorder = ReminderAwareGoalRecorder(veteran, app.repository)

        app.moveTo(today, "21:20")
        assertNull(recorder.recordCompletion(completion("licao-30"))?.reminderOffer)
        val second = recorder.recordCompletion(completion("licao-31"))

        assertEquals(time("21:30"), second?.reminderOffer)
        // A S-11 da lição que cumpre a meta leva os dois: a meta cumprida e o card (L9).
        assertTrue(second!!.metNow)
    }

    @Test
    fun theCardDoesNotOpenWithTheReminderAlreadyOn() {
        val app = rig()
        app.repository.recordCompletion()
        app.repository.enable(time("07:30"), ReminderSource.SETTINGS)

        assertNull(app.repository.recordCompletion())
        assertFalse(ReminderRules.cardVisible(app.repository.state.value))
        assertFalse(ReminderRules.reofferVisible(app.repository.state.value, today.plusDays(1)))
    }

    // Recusa e oferta única (Q7)

    @Test
    fun leavingTheS11WithTheCardUnansweredCountsAsLater() {
        val app = rig()
        app.repository.recordCompletion()
        app.repository.recordCompletion()
        assertTrue(ReminderRules.cardVisible(app.repository.state.value))

        // Deslizou, "Próxima lição", "Mais uma lição" ou outra aba sem tocar no card (L28).
        app.repository.onCardLeft()

        val left = app.repository.state.value
        assertEquals(OfferStage.DECLINED, left.offer)
        assertEquals(today.toString(), left.declinedOn)
        assertFalse(ReminderRules.cardVisible(left))
        // A mesma oferta única de quem tocou "Agora não": em outro dia, na página da meta, uma vez.
        assertFalse(ReminderRules.reofferVisible(left, today))
        assertTrue(ReminderRules.reofferVisible(left, today.plusDays(1)))
        val tapped = rig()
        tapped.repository.recordCompletion()
        tapped.repository.recordCompletion()
        tapped.repository.decline(ReminderSource.LESSON_CARD)
        assertEquals(tapped.repository.state.value, left)
    }

    @Test
    fun leavingAfterAnsweringTheCardChangesNothing() {
        // "Agora não" e depois sair da página: continua uma recusa só, com a oferta única de pé.
        val declined = ReminderRules.decline(ReminderRules.onCompletion(ReminderState(completions = 1), LocalTime.of(19, 0)), today)
        assertEquals(declined, ReminderRules.leftCard(declined, today))
        assertTrue(ReminderRules.reofferVisible(ReminderRules.leftCard(declined, today), today.plusDays(1)))
        // Ativou pelo card: sair não mexe em nada.
        val enabled = ReminderRules.enable(declined.copy(offer = OfferStage.CARD), LocalTime.of(19, 0), today)
        assertEquals(enabled, ReminderRules.leftCard(enabled, today))
        // Antes do card (1ª conclusão) e com as ofertas encerradas, também nada.
        assertEquals(ReminderState(completions = 1), ReminderRules.leftCard(ReminderState(completions = 1), today))
        val closed = ReminderState(offer = OfferStage.CLOSED)
        assertEquals(closed, ReminderRules.leftCard(closed, today))

        val app = rig()
        app.repository.recordCompletion()
        app.repository.recordCompletion()
        app.repository.decline(ReminderSource.LESSON_CARD)
        app.repository.onCardLeft()
        app.repository.onCardLeft()
        assertEquals(OfferStage.DECLINED, app.repository.state.value.offer)
    }

    @Test
    fun afterLaterTheOfferComesBackOnceOnAnotherDaysGoalPage() {
        val app = rig()
        app.repository.recordCompletion()
        app.repository.recordCompletion()

        app.repository.decline(ReminderSource.LESSON_CARD)
        val declined = app.repository.state.value
        assertFalse(ReminderRules.cardVisible(declined))
        // No mesmo dia da recusa, nada.
        assertFalse(ReminderRules.reofferVisible(declined, today))

        // Em outro dia, a oferta única na página "Meta do dia cumprida".
        val nextDay = today.plusDays(1)
        assertTrue(ReminderRules.reofferVisible(declined, nextDay))
        app.moveTo(nextDay, "20:00")
        app.repository.onReofferShown()
        // Continua na página até o fim desse dia...
        assertTrue(ReminderRules.reofferVisible(app.repository.state.value, nextDay))
        // ...e não volta mais (no máximo mais 1 vez).
        assertFalse(ReminderRules.reofferVisible(app.repository.state.value, nextDay.plusDays(1)))
        assertFalse(ReminderRules.reofferVisible(app.repository.state.value, nextDay.plusDays(7)))
    }

    @Test
    fun closingTheSheetCountsAsDeclineButNotFromNotifications() {
        val app = rig()
        app.repository.recordCompletion()
        app.repository.recordCompletion()

        // A S-21 aberta pela S-20 e fechada não é recusa de oferta.
        app.repository.decline(ReminderSource.SETTINGS)
        assertTrue(ReminderRules.cardVisible(app.repository.state.value))

        // Fechada vinda do card, é.
        app.repository.decline(ReminderSource.LESSON_CARD)
        assertEquals(OfferStage.DECLINED, app.repository.state.value.offer)
    }

    @Test
    fun decliningTheSingleOfferEndsTheOffers() {
        val app = rig()
        app.repository.recordCompletion()
        app.repository.recordCompletion()
        app.repository.decline(ReminderSource.LESSON_CARD)
        val nextDay = today.plusDays(1)
        app.moveTo(nextDay, "20:00")
        app.repository.onReofferShown()

        app.repository.decline(ReminderSource.GOAL_PAGE)

        assertEquals(OfferStage.CLOSED, app.repository.state.value.offer)
        assertFalse(ReminderRules.reofferVisible(app.repository.state.value, nextDay))
        assertFalse(ReminderRules.reofferVisible(app.repository.state.value, nextDay.plusDays(1)))
    }

    @Test
    fun aDeniedSystemPermissionEndsTheOffers() {
        val app = rig()
        app.repository.recordCompletion()
        app.repository.recordCompletion()

        app.repository.onPermissionDenied(ReminderSource.LESSON_CARD)

        val state = app.repository.state.value
        assertFalse(ReminderRules.cardVisible(state))
        assertFalse(ReminderRules.reofferVisible(state, today.plusDays(1)))
        // Quem recusou antes também perde a oferta única com a permissão negada.
        val declined = ReminderRules.decline(ReminderRules.onCompletion(ReminderState(completions = 1), time("19:00")), today)
        assertFalse(ReminderRules.reofferVisible(ReminderRules.permissionDenied(declined), today.plusDays(1)))
    }

    @Test
    fun blockedMeansTheSystemSaysNoNotOnlyThatTheAndroid13RequestIsPending() {
        val fresh = ReminderState()
        // Android 13+ sem o pedido feito: "Desligadas", não bloqueado.
        assertFalse(ReminderRules.blocked(fresh, allowed = false, needsRequest = true))
        // Pedido e negado: bloqueado.
        assertTrue(ReminderRules.blocked(fresh.copy(permissionAsked = true), allowed = false, needsRequest = true))
        // Android 12 ou menos com as notificações desligadas nos ajustes (ou o canal desligado): bloqueado.
        assertTrue(ReminderRules.blocked(fresh, allowed = false, needsRequest = false))
        // Lembrete ligado e a permissão revogada nos ajustes: bloqueado, sem desligar o lembrete (L11).
        assertTrue(ReminderRules.blocked(fresh.copy(enabled = true), allowed = false, needsRequest = true))
        assertFalse(ReminderRules.blocked(fresh.copy(enabled = true), allowed = true, needsRequest = false))
    }

    // Modelo do dia e histórico (L7; lembrete novo, H2: as variações 1 a 4 deram lugar aos 18 modelos)

    @Test
    fun eachDayThatGoesOutEntersTheHistoryWithTheTemplateAndTheTextHashOnly() {
        var state = ReminderState()
        val seen = mutableListOf<String>()
        // Os textos do strings.xml: título e texto diferentes do id do modelo, para a conferência do arquivo valer.
        val texts = ResourceReminderTexts(context)
        repeat(9) { day ->
            val date = today.plusDays(day.toLong())
            val message =
                ReminderChoice.choose(
                    ReminderInputs(lesson = null, progress = null),
                    state.history,
                    date,
                    texts,
                    ReminderHarness.FirstCandidate,
                )
            seen += message.template.id
            state = ReminderRules.sent(state, date, message)
            assertEquals(date.toString(), state.lastSentOn)
            // Só o modelo e o hash: o texto montado não fica guardado no estado que vai para o arquivo.
            assertEquals(ReminderChoice.textHash(message.title, message.body), state.history.last().textHash)
            val saved = DataStoreReminderStore.FORMAT.encodeToString(ReminderState.serializer(), state)
            assertFalse(saved, saved.contains(message.title))
            assertFalse(saved, saved.contains(message.body))
        }
        // Sem a próxima lição: os genéricos, um por dia, sem repetir na janela de 7 dias (o 11 do 1º dia
        // volta no 8º, quando sai da janela; o 12, no 9º).
        assertEquals(
            listOf(11, 12, 13, 14, 15, 16, 17, 11, 12).map { ReminderTemplate.entries.first { t -> t.number == it }.id },
            seen,
        )
        // Fica só o que cabe nos últimos 7 dias.
        assertEquals(7, state.history.size)
        assertEquals(today.plusDays(2).toString(), state.history.first().date)
    }

    @Test
    fun theHistoryAdvancesOnlyWhenANotificationGoesOut() =
        runBlocking {
            val notifier = ReminderHarness.RecordingNotifier()
            val metDays = mutableSetOf<LocalDate>()
            val app = rig(notifier = notifier, goalMet = { it in metDays })
            app.repository.enable(time("19:30"), ReminderSource.SETTINGS)

            // Dia 1: sai o primeiro genérico (11).
            app.moveTo(today, "19:36")
            app.repository.onAlarm(at(today, "19:30"))
            // Dia 2: meta cumprida, nada sai e o histórico não anda.
            val day2 = today.plusDays(1)
            metDays += day2
            app.moveTo(day2, "19:40")
            app.repository.onAlarm(at(day2, "19:30"))
            // Dia 3: bloqueado no celular, nada sai.
            val day3 = today.plusDays(2)
            app.access.allowed = false
            app.moveTo(day3, "19:31")
            app.repository.onAlarm(at(day3, "19:30"))
            // Dia 4: sai o 12 (o 11 saiu 3 dias antes, dentro dos 7).
            val day4 = today.plusDays(3)
            app.access.allowed = true
            app.moveTo(day4, "19:44")
            app.repository.onAlarm(at(day4, "19:30"))

            assertEquals(
                listOf(ReminderTemplate.GENERIC_NO_SUBTITLE, ReminderTemplate.GENERIC_SCREEN),
                notifier.posted.map { it.template },
            )
            assertEquals(
                listOf(today.toString(), day4.toString()),
                app.store.stored.history
                    .map { it.date },
            )
        }

    @Test
    fun theTemplatesWithDataUseTheNextLessonsReductionAndWithoutItOnlyGenericOnesGoOut() {
        val texts = ResourceReminderTexts(context)
        val withData = ReminderInputs(lesson = NextLessonReduction(form = "gonna", fullForm = "going to"), progress = null)
        assertEquals(
            ReminderText("Hoje tem gonna", "Ouça como going to vira gonna."),
            texts.render(ReminderTemplate.REDUCTION, withData),
        )
        assertEquals(
            ReminderTemplate.REDUCTION,
            ReminderChoice.choose(withData, emptyList(), today, texts, ReminderHarness.FirstCandidate).template,
        )

        // Sem o dado da próxima lição (feed ainda não carregou), o genérico, que não cita redução nem lição.
        val withoutData = ReminderInputs(lesson = null, progress = null)
        val generic = ReminderChoice.choose(withoutData, emptyList(), today, texts, ReminderHarness.FirstCandidate)
        assertFalse(generic.template.withData)
        assertEquals(
            context.getString(R.string.reminder_generic_no_subtitle_title) to
                context.getString(R.string.reminder_generic_no_subtitle_body),
            generic.title to generic.body,
        )
        assertEquals("Quanto você pega de ouvido?", generic.title)

        // Os genéricos não levam dado da lição, mesmo quando ele existe.
        ReminderTemplate.entries.filterNot { it.withData }.forEach { template ->
            val text = texts.render(template, withData)
            assertFalse(template.id, text.title.contains("gonna") || text.body.contains("gonna"))
            assertEquals(template.id, text, texts.render(template, withoutData))
        }
    }

    @Test
    fun theNextLessonFromTodayFeedsTheSecondVariation() {
        val app = rig()
        app.repository.rememberNextLesson(NextLessonReduction(form = "wanna", fullForm = "want to"))
        assertEquals(
            "wanna",
            app.store.stored.nextReduction
                ?.form,
        )

        app.repository.rememberNextLesson(null)
        assertNull(app.store.stored.nextReduction)
    }
}
