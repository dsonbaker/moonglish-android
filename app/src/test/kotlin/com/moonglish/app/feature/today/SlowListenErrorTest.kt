package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.feature.lesson.SlowListenStatus
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.explanationDetail
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * "Ouvir a 0,75x" na S-10 (estados.md seção 11) quando não dá para carregar: com a API falhando, o
 * alerta "Não deu para carregar este trecho."; sem rede, "Sem internet. Este trecho toca quando a
 * conexão voltar."; nos dois, "Tentar de novo" carrega e toca. O resto da S-10 continua.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class SlowListenErrorTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun anApiFailureShowsTheErrorAndTryAgainPlays() {
        // A reprodução do trecho venceu: o "Ouvir a 0,75x" renova antes de tocar, e a renovação falha.
        val base = explanationDetail()
        val detail = base.copy(clip = base.clip.copy(playback = base.clip.playback.copy(expiresAt = TEST_NOW.minusSeconds(1))))
        val screen = ExplanationHarness(scope, detail = detail, afterAdvance = { composeRule.waitForIdle() })
        val renewed =
            ApiResult.Success(
                Playback(detail.clip.id, "https://stream.example/${detail.clip.id}/token-2.m3u8", TEST_NOW.plusSeconds(3_600)),
            )
        // Na ordem: a página ao começar, o "Ouvir a 0,75x" (falha) e o "Tentar de novo".
        screen.repository.renewals += listOf(renewed, ApiResult.Failure(ApiError.Http(status = 500, code = "internal_error")), renewed)
        open(screen)

        node(ExplanationTestTags.SLOW).performScrollTo().performClick()
        screen.advance(0)

        assertEquals(SlowListenStatus.Failed(offline = false), screen.mediaState.slow)
        assertAlert(R.string.explain_occurrence_error)

        tryAgainPlays(screen)
        assertEquals(3, screen.repository.renewRequests.size)
    }

    @Test
    fun withoutConnectionShowsTheOfflineMessageAndTryAgainPlaysWhenItIsBack() {
        val screen = ExplanationHarness(scope, afterAdvance = { composeRule.waitForIdle() })
        open(screen)

        screen.connectivity.setOnline(false)
        screen.advance(0)
        node(ExplanationTestTags.SLOW).performScrollTo().performClick()
        screen.advance(0)

        assertEquals(SlowListenStatus.Failed(offline = true), screen.mediaState.slow)
        assertAlert(R.string.explain_occurrence_offline)
        assertTrue("nada carregou sem rede", screen.mediaPlayer.loads.isEmpty())

        screen.connectivity.setOnline(true)
        screen.advance(0)
        tryAgainPlays(screen)
    }

    // --- Apoio ---------------------------------------------------------------------------------

    private fun open(screen: ExplanationHarness) {
        screen.startPlaying()
        composeRule.setContent { screen.Page() }
        composeRule.waitForIdle()
        screen.answerChoiceWrong()
        node(ExplanationTestTags.SHEET).assertIsDisplayed()
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag, useUnmergedTree = true)

    private fun text(id: Int) = context.getString(id)

    /** O alerta dentro da S-10, lido na hora, com "Tentar de novo"; o resto da S-10 continua. */
    private fun assertAlert(messageId: Int) {
        val inExplanation = hasAnyAncestor(hasTestTag(ExplanationTestTags.SHEET))
        composeRule
            .onNode(hasText(text(messageId)) and inExplanation, useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
        // O botão junta o texto dele (árvore mesclada).
        composeRule
            .onNodeWithTag(ExplanationTestTags.SLOW_ERROR)
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasText(text(R.string.common_retry)))
        node(ExplanationTestTags.PHRASE).assertExists()
        node(ExplanationTestTags.CONTINUE).assertExists()
    }

    private fun tryAgainPlays(screen: ExplanationHarness) {
        // Com a S-10 parcialmente expandida, o "Continuar" fixo cobre o fim da rolagem: a ação de toque.
        composeRule
            .onNodeWithTag(ExplanationTestTags.SLOW_ERROR)
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        screen.advance(0)
        assertEquals(SlowListenStatus.Loading, screen.mediaState.slow)
        screen.mediaReady()
        assertEquals(SlowListenStatus.Playing, screen.mediaState.slow)
        assertTrue(screen.mediaPlayer.playing)
        assertEquals(
            0.75f,
            screen.mediaPlayer.loads
                .last()
                .third,
        )
        node(ExplanationTestTags.SLOW_ERROR).assertDoesNotExist()
    }
}
