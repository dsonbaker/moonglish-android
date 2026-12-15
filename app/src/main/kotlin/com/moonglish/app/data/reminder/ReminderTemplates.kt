package com.moonglish.app.data.reminder

import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlin.random.Random

/**
 * Os 18 modelos de texto do lembrete (lembrete novo, H2; hub `docs/design/lembrete-novo/textos.md` e
 * `marketing/lifecycle/push/lembrete-novo-01` a `-18`). De 01 a 10 usam o dado da próxima lição guardado no
 * celular (redução foco, forma completa) e, de 08 a 10, o andamento da meta do dia; de 11 a 18 são
 * genéricos e não citam redução nem lição. Nenhum cita a sequência. Os textos ficam no `strings.xml`.
 */
enum class ReminderTemplate(
    val number: Int,
) {
    REDUCTION(1),
    NO_SUBTITLE(2),
    WHO_SAYS(3),
    FULL_FORM(4),
    MEANING(5),
    THREE_TIMES(6),
    SCENE(7),

    /** Só com nenhuma lição feita hoje. */
    GOAL_START(8),

    /** Só com 1 lição feita hoje ou mais. */
    GOAL_PROGRESS(9),
    GOAL_LESSON(10),
    GENERIC_NO_SUBTITLE(11),
    GENERIC_SCREEN(12),
    GENERIC_MISSED_WORDS(13),
    GENERIC_SHORTENING(14),
    GENERIC_BEFORE_SERIES(15),
    GENERIC_QUESTION(16),
    GENERIC_STAGES(17),
    GENERIC_CHECK_MEANING(18),
    ;

    /** O identificador do modelo nos eventos e no histórico ("lembrete-novo-07"), o mesmo do YAML do hub. */
    val id: String = "lembrete-novo-" + number.toString().padStart(2, '0')

    /** Usa o dado da próxima lição (01 a 10); os genéricos (11 a 18) não. */
    val withData: Boolean get() = number <= LAST_WITH_DATA

    /** O modelo vale com [inputs]: com dado, a próxima lição guardada e, no 08, 09 e 10, o andamento do dia. */
    fun appliesTo(inputs: ReminderInputs): Boolean {
        if (!withData) return true
        if (inputs.lesson == null) return false
        val progress = inputs.progress
        return when (this) {
            GOAL_START -> progress != null && progress.done == 0
            GOAL_PROGRESS -> progress != null && progress.done >= 1
            GOAL_LESSON -> progress != null && progress.done < progress.goal
            else -> true
        }
    }

    companion object {
        private const val LAST_WITH_DATA = 10

        /** O modelo de um [id] ("lembrete-novo-07"), ou nulo. */
        fun ofId(id: String?): ReminderTemplate? = entries.firstOrNull { it.id == id }
    }
}

/**
 * O que o texto pode usar, só do que já está no celular (sem internet): a redução foco da próxima lição
 * ([lesson], nula sem ela) e o andamento da meta de hoje ([progress], nulo quando não deu para ler).
 */
data class ReminderInputs(
    val lesson: NextLessonReduction?,
    val progress: ReminderDayProgress?,
) {
    /** A próxima lição só conta com a redução e a forma completa preenchidas. */
    val usable: ReminderInputs
        get() = copy(lesson = lesson?.takeIf { it.form.isNotBlank() && it.fullForm.isNotBlank() })
}

/** Lições feitas hoje ([done]) e a meta diária ([goal]). */
data class ReminderDayProgress(
    val done: Int,
    val goal: Int,
)

/** Título e texto montados de um modelo. */
data class ReminderText(
    val title: String,
    val body: String,
)

/** Monta título e texto de um modelo com os dados (no app, do `strings.xml`: [ResourceReminderTexts]). */
fun interface ReminderTextRenderer {
    fun render(
        template: ReminderTemplate,
        inputs: ReminderInputs,
    ): ReminderText
}

/**
 * Um aviso que saiu: o dia do aluno ([date], ISO 8601), o modelo ([template], o id) e o hash SHA-256 do texto
 * montado ([textHash]), não o texto. Fica só no celular, junto do lembrete, pelos últimos 7 dias.
 */
@Serializable
data class SentReminder(
    val date: String,
    val template: String,
    val textHash: String,
)

/**
 * A escolha do modelo do dia (hub `textos.md`, "Como o app escolhe o modelo"; decisão P4 do dono):
 *
 * 1. Com a próxima lição guardada, os candidatos são os modelos com dado que valem ([ReminderTemplate.appliesTo]);
 *    sem ela, os genéricos. O genérico só entra com dado se nenhum com dado sobrar.
 * 2. Sai o modelo de ontem.
 * 3. Saem os que montam um texto igual a um dos últimos 7 dias (os 6 anteriores e hoje).
 * 4. Entre os que sobram, sorteio com chance igual ([random]).
 *
 * Pela conta do `textos.md` sempre sobra um; se a data do celular voltar e o histórico tiver dias à
 * frente, a reserva é o genérico que não foi o de ontem e, por último, qualquer genérico.
 */
object ReminderChoice {
    /** Quantos dias o histórico cobre, hoje incluído. */
    const val WINDOW_DAYS = 7L

    fun choose(
        inputs: ReminderInputs,
        history: List<SentReminder>,
        today: LocalDate,
        texts: ReminderTextRenderer,
        random: Random,
    ): ReminderMessage {
        val data = inputs.usable
        val yesterday = today.minusDays(1).toString()
        val yesterdayTemplates = history.filter { it.date == yesterday }.map { it.template }.toSet()
        val recentHashes = recent(history, today).map { it.textHash }.toSet()

        fun rendered(templates: List<ReminderTemplate>): List<ReminderMessage> =
            templates.map { template ->
                val text = texts.render(template, data)
                ReminderMessage(template = template, title = text.title, body = text.body)
            }

        val notYesterday = { message: ReminderMessage -> message.template.id !in yesterdayTemplates }
        val notRecent = { message: ReminderMessage -> recentHashes.isEmpty() || textHash(message.title, message.body) !in recentHashes }
        val withData = rendered(ReminderTemplate.entries.filter { it.withData && it.appliesTo(data) })
        val generic = rendered(ReminderTemplate.entries.filterNot { it.withData })
        val candidates =
            withData
                .filter(notYesterday)
                .filter(notRecent)
                .ifEmpty { generic.filter(notYesterday).filter(notRecent) }
                .ifEmpty { generic.filter(notYesterday) }
                .ifEmpty { generic }
        return candidates[random.nextInt(candidates.size)]
    }

    /** O aviso de hoje entra no histórico, e o que passou de 7 dias sai. */
    fun record(
        history: List<SentReminder>,
        today: LocalDate,
        message: ReminderMessage,
    ): List<SentReminder> =
        recent(history, today) +
            SentReminder(date = today.toString(), template = message.template.id, textHash = textHash(message.title, message.body))

    /** O que saiu nos últimos 7 dias (de hoje menos 6 em diante; dias à frente, com a data voltada, contam). */
    fun recent(
        history: List<SentReminder>,
        today: LocalDate,
    ): List<SentReminder> {
        val first = today.minusDays(WINDOW_DAYS - 1)
        return history.filter { entry -> parse(entry.date)?.let { !it.isBefore(first) } ?: false }
    }

    /** SHA-256 de título e texto montados, em hexadecimal: o histórico não guarda o texto. */
    fun textHash(
        title: String,
        body: String,
    ): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest("$title\n$body".toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> (byte.toInt() and BYTE_MASK).toString(HEX).padStart(2, '0') }

    private fun parse(stored: String): LocalDate? =
        try {
            LocalDate.parse(stored)
        } catch (invalid: DateTimeParseException) {
            null
        }

    private const val BYTE_MASK = 0xFF
    private const val HEX = 16
}
