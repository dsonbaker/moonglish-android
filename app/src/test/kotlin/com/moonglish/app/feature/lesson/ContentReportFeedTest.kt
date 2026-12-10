package com.moonglish.app.feature.lesson

import com.moonglish.app.data.reports.ContentReportCategory
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.FakeClipPlayer
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeContentReportSender
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.MainDispatcherRule
import com.moonglish.app.testing.RecordingAnalyticsEvents
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.lessonDetail
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * A S-12 pelo `LessonFeedViewModel`: o Reporte é da lição da página encaixada, segura o trecho enquanto
 * está aberto e some ao sair da lição (deslizar descarta o progresso parcial, H9).
 */
class ContentReportFeedTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeLessonsRepository()
    private val player = FakeClipPlayer()
    private val sender = FakeContentReportSender()
    private val ids = (1..3).map { "licao-$it" }

    @Test
    fun theReportBelongsToTheSettledLessonHoldsTheClipAndIsDiscardedOnExit() =
        runTest {
            val vm =
                LessonFeedViewModel(
                    repository = repository,
                    player = player,
                    events = RecordingAnalyticsEvents(),
                    connectivity = FakeConnectivityMonitor(),
                    now = { TEST_NOW },
                    reports = sender,
                )
            try {
                vm.setPlaybackAllowed(true)
                vm.onPageSettled(1, ids, LessonArrival.OPEN)
                runCurrent()
                player.emit(ClipPlayerEvent.Ready(lessonDetail(ids[1]).clip.id))
                advanceTimeBy(301)
                runCurrent()
                assertTrue(requireNotNull(vm.state.value.active).playing)

                vm.onOpenReport(ReportSource.MENU)
                runCurrent()
                assertNotNull(vm.state.value.report.form)
                assertFalse("a S-12 pausa o trecho", requireNotNull(vm.state.value.active).playing)
                vm.onTogglePlay()
                runCurrent()
                assertFalse("nem o Tocar toca com a S-12 aberta", requireNotNull(vm.state.value.active).playing)

                vm.onSelectReportCategory(ContentReportCategory.MEDIA)
                vm.onSendReport("")
                runCurrent()
                val report = sender.sent.single().report
                assertEquals("licao-2", report.lessonId)
                assertEquals(lessonDetail(ids[1]).clip.id, report.clipId)
                vm.onCloseReport()
                runCurrent()
                assertNull(vm.state.value.report.form)
                assertTrue(vm.state.value.report.confirmationPending)
                vm.onReportConfirmationShown()
                runCurrent()
                assertFalse(vm.state.value.report.confirmationPending)

                // Aberta e deixada assim, sair deslizando descarta a S-12 com o resto.
                vm.onOpenReport(ReportSource.MENU)
                runCurrent()
                assertNotNull(vm.state.value.report.form)
                vm.onPageSettled(2, ids, LessonArrival.SWIPE_UP)
                runCurrent()
                assertNull(vm.state.value.report.form)
            } finally {
                vm.onTodayVisibilityChanged(false)
            }
        }
}
