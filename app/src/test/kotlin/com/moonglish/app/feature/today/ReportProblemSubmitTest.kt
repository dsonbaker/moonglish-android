package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.learner.LearnerRepository
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.data.network.NetworkModule
import com.moonglish.app.data.reports.ContentReport
import com.moonglish.app.data.reports.ContentReportCategory
import com.moonglish.app.data.reports.NetworkContentReportSender
import com.moonglish.app.feature.lesson.ReportStatus
import com.moonglish.app.testing.CHOICE_EXERCISE
import com.moonglish.app.testing.InMemoryLearnerSessionStore
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/**
 * S-12 Reportar problema (H9, estados.md seção 13), critério C2: "Enviar reporte" manda
 * `POST /v1/content-reports` com a lição, o trecho da lição, o exercício da tela (nenhum sem exercício
 * aberto ou recolhido), a categoria e o texto (fora do corpo quando vazio), com um `Idempotency-Key` que
 * se repete no "Tentar de novo"; o sucesso fecha o sheet e mostra "Reporte enviado. Obrigado por
 * avisar." num Snackbar, com a lição no mesmo ponto.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ReportProblemSubmitTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()
    private val server = MockWebServer()

    @After
    fun tearDown() {
        scope.cancel()
        server.close()
    }

    @Test
    fun sendingFromTheExerciseCarriesLessonClipExerciseCategoryAndTextAndConfirms() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        screen.base.controller.follow()
        val option = CHOICE_EXERCISE.options[2].id
        screen.base.controller.selectOption(option)
        screen.base.advance(0)
        val before = screen.base.state

        openFromMenu()
        node(ReportTestTags.category(ContentReportCategory.TRANSCRIPT)).performClick()
        composeRule.onNodeWithTag(ReportTestTags.DETAILS).performTextInput("  $DETAILS  ")
        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)

        val sent = screen.sender.sent.single()
        assertEquals(
            ContentReport(
                lessonId = screen.base.detail.id,
                clipId = screen.base.detail.clip.id,
                exerciseId = CHOICE_EXERCISE.id,
                category = ContentReportCategory.TRANSCRIPT,
                text = DETAILS,
            ),
            sent.report,
        )
        assertEquals("key-1", sent.idempotencyKey)

        // O sheet fecha; a confirmação aparece no Snackbar, como mensagem de status.
        node(ReportTestTags.SHEET).assertDoesNotExist()
        assertNull(screen.form)
        composeRule
            .onNode(
                hasText(text(R.string.report_sent)) and hasAnyAncestor(hasTestTag(ReportTestTags.SENT_SNACKBAR)),
                useUnmergedTree = true,
            ).assertIsDisplayed()
        composeRule
            .onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite) and
                    hasAnyAncestor(hasTestTag(ReportTestTags.SENT_SNACKBAR)),
                useUnmergedTree = true,
            ).assertExists()
        assertFalse("consumida ao aparecer", screen.reportState.confirmationPending)

        // A lição continua no mesmo ponto: o mesmo exercício, a mesma opção marcada, o trecho pausado.
        assertTrue(screen.base.state.inExercise)
        assertEquals(
            option,
            screen.base.state.exercise
                ?.selectedOptionId,
        )
        assertEquals(before.exercise, screen.base.state.exercise)
        assertEquals(before.positionMs, screen.base.state.positionMs)
        assertFalse(screen.base.state.playing)
        assertTrue(screen.base.attempts.isEmpty())
    }

    @Test
    fun withoutAnExerciseOnScreenTheReportHasNoExerciseAndAnEmptyTextIsLeftOut() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)

        openFromMenu()
        node(ReportTestTags.category(ContentReportCategory.MEDIA)).performClick()
        composeRule.onNodeWithTag(ReportTestTags.DETAILS).performTextInput("   ")
        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)

        val report =
            screen.sender.sent
                .single()
                .report
        assertNull("sem exercício na tela", report.exerciseId)
        assertNull("texto vazio fica de fora", report.text)
        assertEquals(ContentReportCategory.MEDIA, report.category)
        assertEquals(screen.base.detail.clip.id, report.clipId)
    }

    @Test
    fun aCollapsedExerciseIsStillTheExerciseOnScreen() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        screen.base.controller.follow()
        screen.base.controller.collapseExercise()
        screen.base.advance(0)
        assertTrue(screen.base.state.exerciseCollapsed)

        openFromMenu()
        node(ReportTestTags.category(ContentReportCategory.OTHER)).performClick()
        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)

        assertEquals(
            CHOICE_EXERCISE.id,
            screen.sender.sent
                .single()
                .report.exerciseId,
        )
    }

    @Test
    fun tryAgainRepeatsTheIdempotencyKeyAndAChangedReportGetsANewOne() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        openFromMenu()
        node(ReportTestTags.category(ContentReportCategory.EXPLANATION)).performClick()
        composeRule.onNodeWithTag(ReportTestTags.DETAILS).performTextInput(DETAILS)

        // A resposta se perdeu: erro com "Tentar de novo".
        screen.sender.result = ApiResult.Failure(ApiError.Http(status = 500, code = "internal_error"))
        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)
        node(ReportTestTags.SEND).assert(hasText(text(R.string.common_retry)))

        // "Tentar de novo" com o mesmo Reporte: a mesma chave (o servidor responde 200, sem duplicar).
        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)
        assertEquals(listOf("key-1", "key-1"), screen.sender.sent.map { it.idempotencyKey })
        assertEquals(screen.sender.sent[0].report, screen.sender.sent[1].report)

        // Texto mudado depois do erro: é outro Reporte, com outra chave (a mesma daria 422).
        composeRule.onNodeWithTag(ReportTestTags.DETAILS).performTextClearance()
        composeRule.onNodeWithTag(ReportTestTags.DETAILS).performTextInput("Outra coisa.")
        screen.sender.result = ApiResult.Success(Unit)
        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)
        val last = screen.sender.sent.last()
        assertNotEquals("key-1", last.idempotencyKey)
        assertEquals("Outra coisa.", last.report.text)
        assertNull(screen.form)

        // Um Reporte novo na mesma lição nasce com outra chave.
        openFromMenu()
        node(ReportTestTags.category(ContentReportCategory.OTHER)).performClick()
        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)
        assertEquals(listOf("key-1", "key-1", "key-2", "key-3"), screen.sender.sent.map { it.idempotencyKey })
    }

    @Test
    fun theRequestFollowsTheContract() {
        server.start()
        val api = NetworkModule.api(server.url("/").toString(), NetworkModule.okHttpClient())
        val learner = LearnerRepository(api, InMemoryLearnerSessionStore(), newInstallationId = { INSTALLATION_ID })
        val sender = NetworkContentReportSender(api, learner, NetworkModule.json)
        server.enqueue(json(201, SESSION_201))
        server.enqueue(json(201, REPORT))
        server.enqueue(json(200, REPORT))

        val full =
            ContentReport(
                lessonId = LESSON_ID,
                clipId = CLIP_ID,
                exerciseId = CHOICE_EXERCISE.id,
                category = ContentReportCategory.ANSWER_EVALUATION,
                text = DETAILS,
            )
        val bare = full.copy(exerciseId = null, category = ContentReportCategory.MEDIA, text = null)
        runBlocking {
            assertEquals(ApiResult.Success(Unit), sender.send(full, KEY))
            // Reenvio com a chave já usada: 200 com o mesmo Reporte também é sucesso.
            assertEquals(ApiResult.Success(Unit), sender.send(bare, KEY_2))
        }

        server.takeRequest(1, TimeUnit.SECONDS) // aluno anônimo
        val first = checkNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals("POST", first.method)
        assertEquals("/v1/content-reports", first.url.encodedPath)
        assertEquals(KEY, first.headers["Idempotency-Key"])
        assertTrue(checkNotNull(first.headers["Authorization"]).startsWith("Bearer "))
        val firstBody = body(first.body?.utf8())
        assertEquals(setOf("lesson_id", "clip_id", "exercise_id", "category", "text"), firstBody.keys)
        assertEquals(LESSON_ID, firstBody.getValue("lesson_id").jsonPrimitive.content)
        assertEquals(CLIP_ID, firstBody.getValue("clip_id").jsonPrimitive.content)
        assertEquals(CHOICE_EXERCISE.id, firstBody.getValue("exercise_id").jsonPrimitive.content)
        assertEquals("answer_evaluation", firstBody.getValue("category").jsonPrimitive.content)
        assertEquals(DETAILS, firstBody.getValue("text").jsonPrimitive.content)

        // Sem exercício e sem texto: os campos saem do corpo (não vão como null).
        val second = checkNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals(KEY_2, second.headers["Idempotency-Key"])
        val secondBody = body(second.body?.utf8())
        assertEquals(setOf("lesson_id", "clip_id", "category"), secondBody.keys)
        assertEquals("media", secondBody.getValue("category").jsonPrimitive.content)

        // As categorias do contrato (`ContentReportCategory`).
        assertEquals(
            listOf("transcript", "media", "explanation", "answer_evaluation", "other"),
            ContentReportCategory.entries.map { it.apiValue },
        )
    }

    @Test
    fun aSentReportStaysClosedAndTheStatusIsSentBeforeTheSheetLeaves() {
        val screen = harness()
        screen.base.startPlaying()
        show(screen)
        openFromMenu()
        node(ReportTestTags.category(ContentReportCategory.TRANSCRIPT)).performClick()
        composeRule.mainClock.autoAdvance = false
        node(ReportTestTags.SEND).performClick()
        screen.base.advance(0)
        assertEquals(ReportStatus.Sent, screen.form?.status)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertNull(screen.form)
        node(ReportTestTags.SHEET).assertDoesNotExist()
    }

    // --- Apoio ---------------------------------------------------------------------------------

    private fun harness() = ReportHarness(scope, afterAdvance = { composeRule.waitForIdle() })

    private fun show(screen: ReportHarness) {
        composeRule.setContent { screen.Page() }
        composeRule.waitForIdle()
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private fun text(id: Int) = context.getString(id)

    private fun openFromMenu() {
        node(LessonTestTags.MORE_OPTIONS).performClick()
        composeRule.waitForIdle()
        node(LessonTestTags.MENU_REPORT).performClick()
        composeRule.waitForIdle()
        node(ReportTestTags.SHEET).assertIsDisplayed()
    }

    private fun json(
        code: Int,
        body: String,
    ) = MockResponse
        .Builder()
        .code(code)
        .setHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun body(raw: String?): JsonObject = Json.parseToJsonElement(checkNotNull(raw)).jsonObject

    private companion object {
        const val DETAILS = "A legenda em inglês mostra grab, mas eu ouvi get."
        const val INSTALLATION_ID = "6f1c2b7e-3a4d-4e5f-9a8b-1c2d3e4f5a6b"
        const val LESSON_ID = "0197c9e0-1a00-7000-8000-000000000003"
        const val CLIP_ID = "0197c9e0-2a00-7000-8000-000000000003"
        const val KEY = "c4f2a1b3-8d5e-4fab-9c32-6e7d8c9b0f12"
        const val KEY_2 = "c4f2a1b3-8d5e-4fab-9c32-6e7d8c9b0f13"
        const val SESSION_201 =
            """{"learner_id":"0197c9e0-7a00-7000-8000-000000000001","access_token":"token-de-exemplo-do-mock",
            "token_type":"Bearer","expires_at":"2026-12-28T12:00:00Z"}"""
        const val REPORT = """{"id":"0197c9e0-9a00-7000-8000-000000000001","created_at":"2026-11-28T12:05:00Z"}"""
    }
}
