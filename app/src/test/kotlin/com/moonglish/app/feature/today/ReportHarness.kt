package com.moonglish.app.feature.today

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moonglish.app.analytics.AnalyticsEvents
import com.moonglish.app.data.reports.ContentReportCategory
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ContentReportController
import com.moonglish.app.feature.lesson.ContentReportForm
import com.moonglish.app.feature.lesson.ContentReportState
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.ReportSource
import com.moonglish.app.testing.FakeContentReportSender
import kotlinx.coroutines.test.TestScope

/**
 * A lição com a S-10 e a S-12 de verdade: o [ExplanationHarness] (lição, S-10 e players falsos) e um
 * [ContentReportController] ligado ao mesmo controlador da lição, como no `LessonFeedViewModel`. O envio
 * é o [sender] falso; as chaves de idempotência são `key-1`, `key-2`, ... na ordem em que nascem.
 */
internal class ReportHarness(
    private val scope: TestScope,
    afterAdvance: () -> Unit = {},
    events: AnalyticsEvents? = null,
) {
    val base = ExplanationHarness(scope, afterAdvance = afterAdvance)
    val sender = FakeContentReportSender()
    private var keys = 0

    val report =
        ContentReportController(
            lesson = base.controller,
            clipId = base.detail.clip.id,
            sender = sender,
            events = events ?: base.events,
            scope = scope,
            isOnline = base.connectivity::isOnline,
            newKey = { "key-${++keys}" },
        )

    val reportState: ContentReportState get() = report.state.value
    val form: ContentReportForm? get() = reportState.form

    /** As ações da página ligadas à lição, à S-10 e à S-12. */
    val actions =
        object : LessonActions by base.actions {
            override fun onOpenReport(source: ReportSource) = report.open(source)

            override fun onSelectReportCategory(category: ContentReportCategory) = report.selectCategory(category)

            override fun onSendReport(text: String) = report.send(text)

            override fun onCloseReport() = report.close()

            override fun onReportConfirmationShown() = report.confirmationShown()
        }

    /** A página da lição como o feed mostra, com a S-10 e a S-12. */
    @Composable
    fun Page() {
        val session by base.controller.state.collectAsStateWithLifecycle()
        val position by base.controller.position.collectAsStateWithLifecycle()
        val explanationMedia by base.media.state.collectAsStateWithLifecycle()
        val reportState by report.state.collectAsStateWithLifecycle()
        val detail = base.detail
        MoonglishTheme(darkTheme = true) {
            LessonPage(
                lesson = TodayLesson(id = detail.id, workTitle = detail.clip.credit.workTitle, cefrLevel = "A2", completed = false),
                onNext = {},
                onPrevious = null,
                detail = LessonDetailState.Loaded(detail),
                isActive = true,
                session = session,
                actions = actions,
                positionMs = { position },
                explanationMedia = explanationMedia,
                report = reportState,
            )
        }
    }
}
