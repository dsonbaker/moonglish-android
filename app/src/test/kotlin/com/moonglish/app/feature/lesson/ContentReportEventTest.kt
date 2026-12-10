package com.moonglish.app.feature.lesson

import com.moonglish.app.analytics.AnalyticsSdk
import com.moonglish.app.analytics.ConsentGatedAnalyticsController
import com.moonglish.app.analytics.LessonEvents
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.ContentReportRequestDto
import com.moonglish.app.data.reports.ContentReport
import com.moonglish.app.data.reports.ContentReportCategory
import com.moonglish.app.feature.today.ReportHarness
import com.moonglish.app.testing.CHOICE_EXERCISE
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `content_report_sent` (estados.md seção 15), critério C4: só depois do 201 ou 200, com a categoria, a
 * lição, o trecho e o exercício da tela (sem a propriedade quando não há exercício), nunca o texto
 * livre, e só com o consentimento de análise (H11). O texto também não aparece no `toString` do
 * Reporte nem do corpo da requisição, o que um log ou relatório de falha mostraria.
 */
class ContentReportEventTest {
    private val scope = TestScope()

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun theEventLeavesOnlyAfterTheServerConfirmsWithCategoryLessonClipAndExercise() {
        val screen = ReportHarness(scope)
        screen.base.startPlaying()
        screen.base.controller.follow()
        screen.base.advance(0)

        screen.report.open(ReportSource.MENU)
        screen.report.selectCategory(ContentReportCategory.TRANSCRIPT)
        // Falha: nada sai.
        screen.sender.result = ApiResult.Failure(ApiError.Http(status = 500, code = "internal_error"))
        screen.report.send(TEXT)
        screen.base.advance(0)
        assertFalse(LessonEvents.CONTENT_REPORT_SENT in screen.base.events.names)
        // Sem rede: nada sai.
        screen.sender.result = ApiResult.Failure(ApiError.Network)
        screen.report.send(TEXT)
        screen.base.advance(0)
        assertFalse(LessonEvents.CONTENT_REPORT_SENT in screen.base.events.names)

        // 201 ou 200 (o sender devolve sucesso nos dois): um evento só.
        screen.sender.result = ApiResult.Success(Unit)
        screen.report.send(TEXT)
        screen.base.advance(0)
        assertEquals(
            1,
            screen.base.events.names
                .count { it == LessonEvents.CONTENT_REPORT_SENT },
        )
        val properties = screen.base.events.last(LessonEvents.CONTENT_REPORT_SENT)
        assertEquals(
            mapOf(
                LessonEvents.PROP_CATEGORY to "transcript",
                LessonEvents.PROP_LESSON_ID to screen.base.detail.id,
                LessonEvents.PROP_CLIP_ID to screen.base.detail.clip.id,
                LessonEvents.PROP_EXERCISE_ID to CHOICE_EXERCISE.id,
            ),
            properties,
        )
        assertNoText(properties)
    }

    @Test
    fun withoutAnExerciseOnScreenTheEventHasNoExercise() {
        val screen = ReportHarness(scope)
        screen.base.startPlaying()

        screen.report.open(ReportSource.MENU)
        screen.report.selectCategory(ContentReportCategory.OTHER)
        screen.report.send(TEXT)
        screen.base.advance(0)

        val properties = screen.base.events.last(LessonEvents.CONTENT_REPORT_SENT)
        assertEquals(setOf(LessonEvents.PROP_CATEGORY, LessonEvents.PROP_LESSON_ID, LessonEvents.PROP_CLIP_ID), properties.keys)
        assertEquals("other", properties[LessonEvents.PROP_CATEGORY])
        assertNoText(properties)
    }

    @Test
    fun theEventReachesTheSdkOnlyWithAnalyticsConsent() {
        val sdk = RecordingSdk()
        val analytics = ConsentGatedAnalyticsController(sdk)
        val screen = ReportHarness(scope, events = analytics)
        screen.base.startPlaying()

        // Sem consentimento: o Reporte chega ao servidor, o evento não chega ao SDK.
        analytics.setEnabled(false)
        sendReport(screen, ContentReportCategory.MEDIA)
        assertEquals(1, screen.sender.sent.size)
        assertTrue(sdk.captured.isEmpty())

        // Com consentimento: o evento vai, sem o texto.
        analytics.setEnabled(true)
        sendReport(screen, ContentReportCategory.ANSWER_EVALUATION)
        val (name, properties) = sdk.captured.single()
        assertEquals(LessonEvents.CONTENT_REPORT_SENT, name)
        assertEquals("answer_evaluation", properties[LessonEvents.PROP_CATEGORY])
        assertNoText(properties)

        // Consentimento retirado: para de novo.
        analytics.setEnabled(false)
        sendReport(screen, ContentReportCategory.OTHER)
        assertEquals(1, sdk.captured.size)
    }

    @Test
    fun theTextNeverShowsInTheReportOrRequestDescription() {
        val report =
            ContentReport(
                lessonId = "l1",
                clipId = "c1",
                exerciseId = "e1",
                category = ContentReportCategory.TRANSCRIPT,
                text = TEXT,
            )
        assertFalse(report.toString().contains(TEXT))
        assertFalse(report.toRequest().toString().contains(TEXT))
        assertFalse(
            ContentReportRequestDto("l1", "c1", null, "media", TEXT).toString().contains(TEXT),
        )
        // O estado da S-12 não guarda o texto.
        val screen = ReportHarness(scope)
        screen.base.startPlaying()
        screen.report.open(ReportSource.MENU)
        screen.report.selectCategory(ContentReportCategory.TRANSCRIPT)
        screen.sender.result = ApiResult.Failure(ApiError.Network)
        screen.report.send(TEXT)
        screen.base.advance(0)
        assertFalse(screen.reportState.toString().contains(TEXT))
    }

    private fun sendReport(
        screen: ReportHarness,
        category: ContentReportCategory,
    ) {
        screen.report.open(ReportSource.MENU)
        screen.report.selectCategory(category)
        screen.report.send(TEXT)
        screen.base.advance(0)
        // O sheet sai da tela depois do envio.
        screen.report.close()
    }

    private fun assertNoText(properties: Map<String, Any>) {
        assertFalse(properties.containsKey("text"))
        assertFalse(properties.values.any { it.toString().contains(TEXT) })
    }

    /** O SDK de análise falso: registra só os eventos que chegam a ele. */
    private class RecordingSdk : AnalyticsSdk {
        val captured = mutableListOf<Pair<String, Map<String, Any>>>()

        override fun start(): Boolean = true

        override fun optIn() = Unit

        override fun optOut() = Unit

        override fun discardQueue() = Unit

        override fun capture(
            event: String,
            properties: Map<String, Any>,
        ) {
            captured += event to properties
        }
    }

    private companion object {
        const val TEXT = "Meu nome é Ana e a legenda está errada."
    }
}
