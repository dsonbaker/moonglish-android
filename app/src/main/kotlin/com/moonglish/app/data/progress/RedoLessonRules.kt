package com.moonglish.app.data.progress

import com.moonglish.app.data.lessons.LessonStatus
import com.moonglish.app.data.lessons.LessonSummary

/**
 * Regras da lição refeita que o app aplica sozinho (spec do Progresso diário, H2 e H5; decisões L10 e
 * L26; contrato `lesson_redo` e `already_correct`).
 *
 * - Fila de refazer: as lições com `lesson_redo`, na ordem do `position` dele, como a API manda (primeiro
 *   as que tiveram erro). O app não reordena. Sem `lesson_redo` na lista (ela foi pedida antes de a
 *   última lição nova chegar ao servidor, ou um servidor antigo), as concluídas na ordem do catálogo.
 * - XP: exercício já acertado rende 0, em qualquer lição (L26); o nunca acertado, 10 de primeira e 5 na
 *   volta (H2). "Já acertado" é o `already_correct` do detalhe (sem o campo, `false`) ou um acerto feito
 *   neste aparelho que o servidor ainda não respondeu.
 * - O `xp_earned` do servidor prevalece sobre o do aparelho; o número troca sem animação de perda
 *   ([DailyGoalRules.countChange]). A S-11 já na tela não muda: o cartão fica com o XP de quando apareceu.
 * - A lição refeita e concluída conta para a meta como qualquer lição: uma vez por dia
 *   ([DailyGoalRules.recordCompletion]).
 */
object RedoLessonRules {
    /** A fila de refazer, na ordem da API; vazia quando não há lição concluída. */
    fun redoQueue(lessons: List<LessonSummary>): List<LessonSummary> {
        val ordered = lessons.filter { it.redo != null }
        return if (ordered.isNotEmpty()) {
            ordered.sortedBy { it.redo?.position }
        } else {
            lessons.filter { it.status == LessonStatus.COMPLETED }
        }
    }

    /** A lista já traz a ordem de refazer da API (`lesson_redo`). */
    fun hasApiOrder(lessons: List<LessonSummary>): Boolean = lessons.any { it.redo != null }

    /** O exercício já foi acertado: pelo detalhe da lição ([fromLesson]) ou por um acerto neste aparelho. */
    fun alreadyCorrect(
        fromLesson: Boolean,
        correctOnDevice: Boolean,
    ): Boolean = fromLesson || correctOnDevice

    /** O XP que o aparelho mostra na hora: 0 no exercício já acertado; senão a regra de H2. */
    fun xpFor(
        attemptNumber: Int,
        correct: Boolean,
        alreadyCorrect: Boolean,
    ): Int = if (alreadyCorrect) 0 else DailyGoalRules.xpFor(attemptNumber, correct)

    /** O XP que vale para uma resposta: o do servidor ([serverXp]) quando ele respondeu; senão o do aparelho. */
    fun xpShown(
        deviceXp: Int,
        serverXp: Int?,
    ): Int = serverXp ?: deviceXp
}
