package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.lessons.LessonDetail
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.feature.lesson.OccurrenceStatus
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.explanationDetail
import com.moonglish.app.testing.gonnaOccurrences
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * As ocorrências da S-10 (H7, estados.md seção 11): cada uma carrega por conta própria, com esqueleto
 * e "Carregando ocorrência N de M"; a que falha (ao carregar ou ao tocar) troca só o card dela pelo
 * alerta com "Tentar de novo", e o resto continua; sem rede, o card diz "Sem internet" e tenta sozinho
 * quando a conexão volta. Renovar a reprodução usa o `clip.id`, nunca o id da ocorrência.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class OccurrenceCardsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()

    @After
    fun tearDown() {
        scope.cancel()
    }

    /** Ocorrências com a reprodução assinada já vencida: a S-10 renova cada uma antes de mostrar. */
    private val expired = explanationDetail(occurrences = gonnaOccurrences(expiresAt = TEST_NOW.minusSeconds(1)))

    private fun harness(detail: LessonDetail = explanationDetail()) =
        ExplanationHarness(scope, detail = detail, afterAdvance = { composeRule.waitForIdle() })

    private fun open(screen: ExplanationHarness) {
        screen.startPlaying()
        composeRule.setContent { screen.Page() }
        composeRule.waitForIdle()
        screen.answerChoiceWrong()
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag, useUnmergedTree = true)

    private fun exists(tag: String): Boolean = composeRule.onAllNodesWithTagCount(tag) > 0

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun renewed(clipId: String) =
        ApiResult.Success(Playback(clipId, "https://stream.example/$clipId/token-2/video.m3u8", TEST_NOW.plusSeconds(3_600)))

    private fun statuses(screen: ExplanationHarness) = screen.mediaState.cards.map { it.status }

    @Test
    fun eachOccurrenceLoadsOnItsOwnWithASkeletonAndRenewsByClipId() {
        val screen = harness(expired)
        val clips = expired.occurrences.map { it.clip.id }
        screen.repository.renewals += clips.map(::renewed)
        screen.repository.renewDelayMillis = 1_000
        open(screen)

        // Abertura: frase, sentido e explicação na hora; as 3 ocorrências carregando, uma a uma.
        node(ExplanationTestTags.PHRASE).assertExists()
        assertEquals(List(3) { OccurrenceStatus.Loading }, statuses(screen))
        (0..2).forEach { index ->
            node(ExplanationTestTags.occurrenceLoading(index))
                .assert(hasContentDescription(text(R.string.explain_occurrence_loading_a11y, index + 1, 3)))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        }

        screen.advance(1_000)
        assertEquals(listOf(OccurrenceStatus.Ready, OccurrenceStatus.Loading, OccurrenceStatus.Loading), statuses(screen))
        assertFalse(exists(ExplanationTestTags.occurrenceLoading(0)))
        node(ExplanationTestTags.occurrenceLoading(1)).assertExists()

        screen.advance(2_000)
        assertEquals(List(3) { OccurrenceStatus.Ready }, statuses(screen))
        // A renovação vai pelo id do trecho, nunca pelo id da ocorrência (que responde 404).
        assertEquals(clips, screen.repository.renewRequests)
        assertTrue(expired.occurrences.none { it.id in screen.repository.renewRequests })

        // Pronta: botão com obra e origem, a frase com a redução e o crédito na tela.
        val first = expired.occurrences[0].clip
        node(ExplanationTestTags.occurrence(0))
            .assert(
                hasContentDescription(
                    text(R.string.explain_occurrence_play_a11y, 1, 3, first.credit.workTitle, first.credit.origin),
                ),
            ).assert(hasClickAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeRule.onNode(hasText(first.englishCues.single().text), useUnmergedTree = true).assertExists()
        val credit = first.credit
        composeRule
            .onNode(hasText("${credit.workTitle} · ${credit.origin} · ${credit.attribution}"), useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun aFailingOccurrenceShowsTheAlertOnlyOnItsCardAndRetryBringsItBack() {
        val screen = harness(expired)
        val clips = expired.occurrences.map { it.clip.id }
        screen.repository.renewals +=
            listOf(renewed(clips[0]), ApiResult.Failure(ApiError.Http(500, null)), renewed(clips[2]), renewed(clips[1]))
        open(screen)
        screen.advance(0)

        assertEquals(
            listOf(OccurrenceStatus.Ready, OccurrenceStatus.Failed(offline = false), OccurrenceStatus.Ready),
            statuses(screen),
        )
        node(ExplanationTestTags.occurrenceError(1)).assertExists()
        composeRule.onNode(hasText(text(R.string.explain_occurrence_error)), useUnmergedTree = true).assertExists()
        node(ExplanationTestTags.occurrence(0)).assertExists()
        node(ExplanationTestTags.occurrence(2)).assertExists()
        assertFalse(exists(ExplanationTestTags.occurrenceError(0)))
        assertFalse(exists(ExplanationTestTags.occurrenceError(2)))
        // O resto da explicação continua disponível.
        node(ExplanationTestTags.CONTINUE).assertExists()
        node(ExplanationTestTags.SLOW).assertExists()

        composeRule
            .onNodeWithTag(ExplanationTestTags.occurrenceRetry(1))
            .assert(hasText(text(R.string.common_retry)))
            .performClick()
        composeRule.waitForIdle()
        screen.advance(0)

        assertEquals(List(3) { OccurrenceStatus.Ready }, statuses(screen))
        node(ExplanationTestTags.occurrence(1)).assertExists()
    }

    @Test
    fun withoutInternetEachCardSaysSoAndRetriesByItselfWhenTheConnectionReturns() {
        val screen = harness()
        screen.startPlaying()
        composeRule.setContent { screen.Page() }
        composeRule.waitForIdle()
        screen.connectivity.setOnline(false)
        screen.advance(0)
        screen.answerChoiceWrong()

        assertEquals(List(3) { OccurrenceStatus.Failed(offline = true) }, statuses(screen))
        assertEquals(
            3,
            composeRule.onAllNodes(hasText(text(R.string.explain_occurrence_offline)), useUnmergedTree = true).fetchSemanticsNodes().size,
        )
        // A S-10 abriu do mesmo jeito: a frase e a explicação vêm do detalhe já carregado.
        node(ExplanationTestTags.WHY).assertExists()

        screen.connectivity.setOnline(true)
        screen.advance(0)

        assertEquals(List(3) { OccurrenceStatus.Ready }, statuses(screen))
        assertFalse(exists(ExplanationTestTags.occurrenceError(0)))
    }

    @Test
    fun anOccurrenceThatFailsWhenTappedTurnsOnlyItsCardIntoTheAlert() {
        val screen = harness()
        open(screen)
        screen.advance(0)
        node(ExplanationTestTags.occurrence(1)).performClick()
        composeRule.waitForIdle()
        screen.advance(0)
        val clip = screen.detail.occurrences[1].clip
        assertEquals(clip.id, screen.mediaPlayer.loadedClipId)

        // O vídeo não toca (erro do Stream que não é a URL recusada).
        screen.mediaPlayer.emit(ClipPlayerEvent.Failed(clip.id, httpStatus = 500))
        screen.advance(0)

        assertEquals(
            listOf(OccurrenceStatus.Ready, OccurrenceStatus.Failed(offline = false), OccurrenceStatus.Ready),
            statuses(screen),
        )
        // No player, a página dela mostra o alerta; fechar volta à S-10 com o mesmo alerta só no card dela.
        node(OccurrencePlayerTestTags.error(1)).assertExists()
        node(OccurrencePlayerTestTags.CLOSE).performClick()
        composeRule.waitForIdle()
        screen.advance(0)
        node(ExplanationTestTags.occurrenceError(1)).assertExists()
        node(ExplanationTestTags.occurrence(0)).assertExists()
        node(ExplanationTestTags.occurrence(2)).assertExists()
    }
}
