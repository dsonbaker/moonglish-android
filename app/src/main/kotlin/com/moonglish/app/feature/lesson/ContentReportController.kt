package com.moonglish.app.feature.lesson

import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.reports.CONTENT_REPORT_TEXT_MAX_LENGTH
import com.moonglish.app.data.reports.ContentReport
import com.moonglish.app.data.reports.ContentReportCategory
import com.moonglish.app.data.reports.ContentReportSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/** De onde a S-12 abriu: o menu "Mais opções" da página ou o link "Reportar problema" da S-10. */
enum class ReportSource {
    MENU,
    EXPLANATION,
}

/** Em que pé está o envio do Reporte (estados.md seção 13). */
sealed interface ReportStatus {
    /** Formulário: as categorias e o texto; o botão fica ativo depois de escolher a categoria. */
    data object Editing : ReportStatus

    /** Enviando: botão com indicador, campos desativados, o sheet não fecha. */
    data object Sending : ReportStatus

    /**
     * A API falhou ([offline] = sem rede): a mensagem acima do botão, com "Tentar de novo"; categoria e
     * texto continuam.
     */
    data class Failed(
        val offline: Boolean,
    ) : ReportStatus

    /** Registrado (201 ou 200): o sheet fecha e a confirmação aparece. */
    data object Sent : ReportStatus
}

/**
 * A S-12 aberta. O texto livre não fica aqui: ele mora no campo da tela (que o mantém no erro) e só
 * passa pelo controlador no envio, para nunca aparecer num estado registrado em log.
 */
data class ContentReportForm(
    val source: ReportSource,
    /** O exercício que vai no Reporte; nulo sem exercício na tela. */
    val exerciseId: String?,
    val category: ContentReportCategory? = null,
    val status: ReportStatus = ReportStatus.Editing,
    /** Muda a cada S-12 aberta: o campo de texto recomeça vazio. */
    val openCount: Int = 0,
) {
    val sending: Boolean get() = status == ReportStatus.Sending

    /** "Enviar reporte" (ou "Tentar de novo") ativo: categoria escolhida e nada em andamento. */
    val canSend: Boolean get() = category != null && status != ReportStatus.Sending && status != ReportStatus.Sent
}

/**
 * O Reporte da lição em andamento: a S-12 aberta ([form]) e a confirmação "Reporte enviado. Obrigado
 * por avisar." esperando o Snackbar ([confirmationPending], consumida pela tela). [confirmationSource] é
 * de onde veio o Reporte confirmado: pela S-10, a confirmação aparece dentro dela, que continua aberta.
 */
data class ContentReportState(
    val form: ContentReportForm? = null,
    val confirmationSource: ReportSource? = null,
) {
    val confirmationPending: Boolean get() = confirmationSource != null
}

/**
 * "Reportar problema" (S-12, H9, estados.md seção 13) da lição em andamento, uma instância por visita à
 * página, como o [LessonStageController] a que ela se liga.
 *
 * - Abrir (pelo menu ou pela S-10) põe o hold [LessonHold.REPORT]: o trecho pausa e a contagem para; o
 *   feed fica travado pela tela enquanto [ContentReportState.form] existe. Fechar sem enviar (Cancelar,
 *   arrastar, voltar) tira o hold e a lição fica como estava.
 * - O Reporte leva a lição, o trecho da lição, o exercício da tela
 *   ([LessonStageController.reportExerciseId]) e a categoria; o texto vai sem espaços nas pontas e sai
 *   do corpo quando vazio.
 * - `Idempotency-Key`: um por Reporte. "Tentar de novo" com o mesmo corpo repete a chave (o servidor
 *   responde 200 com o Reporte que chegou, sem duplicar); corpo mudado depois do erro é outro Reporte,
 *   com outra chave (a mesma chave com outro corpo daria 422).
 * - `content_report_sent` sai só depois do 201 ou 200, com categoria, lição, trecho e exercício, nunca
 *   o texto; [events] só repassa com o consentimento de análise (H11).
 */
class ContentReportController(
    private val lesson: LessonStageController,
    private val clipId: String,
    private val sender: ContentReportSender,
    private val events: AnalyticsEvents,
    private val scope: CoroutineScope,
    private val isOnline: () -> Boolean,
    private val newKey: () -> String = { UUID.randomUUID().toString() },
) {
    private val _state = MutableStateFlow(ContentReportState())
    val state: StateFlow<ContentReportState> = _state.asStateFlow()

    private var openCount = 0

    /** O último Reporte enviado sem confirmação e a chave dele, para o "Tentar de novo". Só na memória. */
    private var pending: Pair<ContentReport, String>? = null

    /** Abre a S-12 sobre a página (ou sobre a S-10), com o trecho pausado. */
    fun open(source: ReportSource) {
        if (_state.value.form != null) return
        openCount++
        pending = null
        val exerciseId = lesson.reportExerciseId(fromExplanation = source == ReportSource.EXPLANATION)
        lesson.setHold(LessonHold.REPORT, true)
        _state.update { it.copy(form = ContentReportForm(source = source, exerciseId = exerciseId, openCount = openCount)) }
    }

    fun selectCategory(category: ContentReportCategory) {
        _state.update { current ->
            val form = current.form ?: return@update current
            if (form.sending || form.status == ReportStatus.Sent) current else current.copy(form = form.copy(category = category))
        }
    }

    /** "Enviar reporte" ou "Tentar de novo", com o texto do campo ([text] nunca vai para log). */
    fun send(text: String) {
        val form = _state.value.form ?: return
        val category = form.category ?: return
        if (!form.canSend) return
        val report =
            ContentReport(
                lessonId = lesson.state.value.lessonId,
                clipId = clipId,
                exerciseId = form.exerciseId,
                category = category,
                text = text.trim().take(CONTENT_REPORT_TEXT_MAX_LENGTH).ifEmpty { null },
            )
        val key = pending?.takeIf { it.first == report }?.second ?: newKey()
        pending = report to key
        _state.update { it.copy(form = form.copy(status = ReportStatus.Sending)) }
        scope.launch {
            when (val result = sender.send(report, key)) {
                is ApiResult.Success -> {
                    pending = null
                    captureSent(report)
                    updateStatus(ReportStatus.Sent)
                }
                is ApiResult.Failure -> {
                    val offline = result.error == ApiError.Network || !isOnline()
                    updateStatus(ReportStatus.Failed(offline = offline))
                }
            }
        }
    }

    /**
     * O sheet saiu da tela: Cancelar, arrastar, tocar fora ou voltar (sem enviar), ou o fim da animação
     * depois do envio. Durante o envio, nada fecha. Depois do envio, a confirmação fica esperando o
     * Snackbar.
     */
    fun close() {
        val form = _state.value.form ?: return
        if (form.sending) return
        pending = null
        val sent = form.status == ReportStatus.Sent
        _state.update { it.copy(form = null, confirmationSource = if (sent) form.source else it.confirmationSource) }
        lesson.setHold(LessonHold.REPORT, false)
    }

    /** A tela já mostrou "Reporte enviado. Obrigado por avisar." no Snackbar. */
    fun confirmationShown() {
        _state.update { it.copy(confirmationSource = null) }
    }

    private fun updateStatus(status: ReportStatus) {
        _state.update { current ->
            val form = current.form ?: return@update current
            current.copy(form = form.copy(status = status))
        }
    }

    private fun captureSent(report: ContentReport) {
        val properties =
            buildMap<String, Any> {
                put(LessonEvents.PROP_CATEGORY, report.category.apiValue)
                put(LessonEvents.PROP_LESSON_ID, report.lessonId)
                put(LessonEvents.PROP_CLIP_ID, report.clipId)
                report.exerciseId?.let { put(LessonEvents.PROP_EXERCISE_ID, it) }
            }
        events.capture(LessonEvents.CONTENT_REPORT_SENT, properties)
    }
}
