package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.feature.lesson.SlowListenStatus
import com.moonglish.app.media.ClipPlayerEvent
import com.moonglish.app.testing.TEST_NOW
import com.moonglish.app.testing.explanationDetail
import com.moonglish.app.testing.gonnaOccurrences
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ocorrência em tela cheia sobre a S-10 (H7, estados.md seção 11.1): abre na ocorrência tocada, toca
 * uma vez com a legenda em inglês (`en-US`, redução destacada), obra, origem e crédito na tela; deslizar
 * passa para a próxima ou a anterior, com resistência nas pontas; fechar (X, voltar ou Esc) volta à
 * S-10 com o foco no card; só uma mídia toca por vez; a reprodução vencida ou recusada é renovada pelo
 * `clip.id`.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class OccurrencePlayerTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = TestScope()

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun harness() = ExplanationHarness(scope, afterAdvance = { composeRule.waitForIdle() })

    private fun openExplanation(screen: ExplanationHarness = harness()): ExplanationHarness {
        screen.startPlaying()
        composeRule.setContent { screen.Page() }
        composeRule.waitForIdle()
        screen.answerChoiceWrong()
        screen.advance(0)
        return screen
    }

    private fun tap(
        screen: ExplanationHarness,
        index: Int,
    ) {
        node(ExplanationTestTags.occurrence(index)).performClick()
        composeRule.waitForIdle()
        screen.advance(0)
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag, useUnmergedTree = true)

    private fun exists(tag: String): Boolean = composeRule.onAllNodesWithTagCount(tag) > 0

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun clipId(
        screen: ExplanationHarness,
        index: Int,
    ) = screen.detail.occurrences[index]
        .clip.id

    @Test
    fun tappingAnOccurrenceOpensItFullScreenAndItPlaysOnceWithEnglishCaptionAndCredit() {
        val screen = openExplanation()
        tap(screen, 1)

        // Diálogo anunciado "Ocorrência 2 de 3", foco no X de 48 dp.
        val title = text(R.string.occ_player_title_a11y, 2, 3)
        node(OccurrencePlayerTestTags.DIALOG)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title))
        node(OccurrencePlayerTestTags.TITLE).assert(hasText(title))
        val close = composeRule.onNodeWithTag(OccurrencePlayerTestTags.CLOSE).assert(hasContentDescription(text(R.string.occ_close_a11y)))
        close.assertIsFocused()
        val bounds = close.fetchSemanticsNode().boundsInRoot
        val touchMin = 48 * composeRule.density.density
        assertTrue(bounds.width >= touchMin - 1 && bounds.height >= touchMin - 1)

        // Carregando até o player ficar pronto; obra, origem e crédito já na tela.
        val clip = screen.detail.occurrences[1].clip
        assertEquals(Triple(clip.id, clip.playback.hlsUrl, 1f), screen.mediaPlayer.loads.last())
        node(OccurrencePlayerTestTags.loading(1)).assertExists()
        node(OccurrencePlayerTestTags.source(1))
            .assert(
                hasContentDescription(
                    text(R.string.lesson_source_a11y, clip.credit.workTitle, clip.credit.origin, checkNotNull(clip.credit.attribution)),
                ),
            )
        composeRule.onNode(hasText(clip.credit.workTitle), useUnmergedTree = true).assertIsDisplayed()

        screen.mediaReady()
        assertFalse(exists(OccurrencePlayerTestTags.loading(1)))
        assertFalse("espera o encaixe antes de tocar", screen.mediaPlayer.playing)
        screen.advance(ExplanationHarness.SETTLE_MILLIS)
        assertTrue("toca sozinha", screen.mediaPlayer.playing)
        assertTrue(screen.mediaState.occurrencePlaying)

        // Legenda em inglês sempre ligada, no tempo da fala, marcada como en-US e com a redução destacada.
        screen.mediaPlayer.positionMs = 1_000
        screen.advance(100)
        val caption =
            checkNotNull(node(OccurrencePlayerTestTags.caption(1)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text))
                .single()
        assertEquals(clip.englishCues.single().text, caption.text)
        assertTrue(
            caption.spanStyles.any {
                it.item.localeList
                    ?.first()
                    ?.toLanguageTag() == "en-US"
            },
        )
        assertTrue(
            caption.spanStyles.any { it.item.textDecoration != null && caption.text.substring(it.start, it.end).equals("gonna", true) },
        )
        // A dica de deslizar fica só na primeira ocorrência.
        composeRule
            .onNode(
                hasTestTag(OccurrencePlayerTestTags.SWIPE_HINT) and hasAnyAncestor(hasTestTag(OccurrencePlayerTestTags.page(1))),
                useUnmergedTree = true,
            ).assertDoesNotExist()

        // Toca uma vez e para; nada avança sozinho para a próxima.
        screen.mediaPlayer.emit(ClipPlayerEvent.Ended(clip.id))
        screen.advance(10_000)
        assertFalse(screen.mediaState.occurrencePlaying)
        assertEquals(1, screen.mediaState.playerIndex)
        assertEquals(1, screen.mediaPlayer.loads.size)
        // Tocar de novo começa do início.
        node(OccurrencePlayerTestTags.PLAY).assert(hasContentDescription(text(R.string.lesson_play_a11y))).performClick()
        composeRule.waitForIdle()
        assertTrue(screen.mediaPlayer.commands.containsAll(listOf("seek:0", "play")))
        assertTrue(screen.mediaState.occurrencePlaying)
    }

    @Test
    fun swipingGoesToTheNextAndThePreviousAndTheEndsResist() {
        val screen = openExplanation()
        tap(screen, 0)
        node(OccurrencePlayerTestTags.SWIPE_HINT).assert(hasText(text(R.string.occ_swipe_hint)))

        // Na primeira, deslizar para baixo não sai das ocorrências.
        node(OccurrencePlayerTestTags.PAGER).performTouchInput { swipeDown() }
        composeRule.waitForIdle()
        screen.advance(0)
        assertEquals(0, screen.mediaState.playerIndex)

        node(OccurrencePlayerTestTags.PAGER).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        screen.advance(0)
        assertEquals(1, screen.mediaState.playerIndex)
        assertEquals(clipId(screen, 1), screen.mediaPlayer.loadedClipId)
        node(OccurrencePlayerTestTags.TITLE).assert(hasText(text(R.string.occ_player_title_a11y, 2, 3)))

        node(OccurrencePlayerTestTags.PAGER).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        screen.advance(0)
        assertEquals(2, screen.mediaState.playerIndex)
        // Na última, deslizar para cima resiste e volta.
        node(OccurrencePlayerTestTags.PAGER).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        screen.advance(0)
        assertEquals(2, screen.mediaState.playerIndex)

        node(OccurrencePlayerTestTags.PAGER).performTouchInput { swipeDown() }
        composeRule.waitForIdle()
        screen.advance(0)
        assertEquals(1, screen.mediaState.playerIndex)
        assertEquals(clipId(screen, 1), screen.mediaPlayer.loadedClipId)
    }

    @Test
    fun screenReaderActionsMoveBetweenOccurrences() {
        val screen = openExplanation()
        tap(screen, 0)
        val next = text(R.string.occ_next_action)
        val previous = text(R.string.occ_previous_action)

        fun actions() =
            checkNotNull(node(OccurrencePlayerTestTags.DIALOG).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions))
                .map { it.label }

        assertEquals(listOf(next), actions())
        val action =
            checkNotNull(node(OccurrencePlayerTestTags.DIALOG).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions))
                .single { it.label == next }
        composeRule.runOnIdle { action.action() }
        composeRule.waitForIdle()
        screen.advance(0)

        assertEquals(1, screen.mediaState.playerIndex)
        assertEquals(listOf(next, previous), actions())
        node(OccurrencePlayerTestTags.DIALOG)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, text(R.string.occ_player_title_a11y, 2, 3)))
    }

    @Test
    fun closingReturnsToTheExplanationAtTheSamePointWithFocusOnTheCard() {
        val screen = openExplanation()
        tap(screen, 2)
        screen.mediaReady()
        screen.advance(ExplanationHarness.SETTLE_MILLIS)
        assertTrue(screen.mediaPlayer.playing)

        node(OccurrencePlayerTestTags.CLOSE).performClick()
        composeRule.waitForIdle()
        screen.advance(0)

        assertFalse(exists(OccurrencePlayerTestTags.DIALOG))
        assertNull(screen.mediaState.playerIndex)
        assertFalse(screen.mediaPlayer.playing)
        assertNull(screen.mediaPlayer.loadedClipId)
        node(ExplanationTestTags.SHEET).assertIsDisplayed()
        node(ExplanationTestTags.occurrence(2)).assertIsFocused()
        assertTrue("a S-10 continua aberta", screen.explanation != null)
    }

    @Test
    fun escapeAlsoClosesWithFocusBackOnTheCard() {
        val screen = openExplanation()
        tap(screen, 1)
        node(OccurrencePlayerTestTags.CLOSE).performKeyInput { pressKey(Key.Escape) }
        composeRule.waitForIdle()
        screen.advance(0)

        assertFalse(exists(OccurrencePlayerTestTags.DIALOG))
        assertNull(screen.mediaState.playerIndex)
        node(ExplanationTestTags.occurrence(1)).assertIsFocused()
    }

    @Test
    fun onlyOneMediaPlaysAtATime() {
        val screen = openExplanation()
        val lesson = screen.detail.clip
        assertFalse("o trecho da página fica pausado", screen.player.playing)

        // "Ouvir a 0,75x": o trecho da lição mais devagar, no player da S-10.
        node(ExplanationTestTags.SLOW).assert(hasContentDescription(text(R.string.explain_slow_play))).performClick()
        composeRule.waitForIdle()
        screen.advance(0)
        assertEquals(Triple(lesson.id, lesson.playback.hlsUrl, 0.75f), screen.mediaPlayer.loads.last())
        screen.mediaReady()
        assertEquals(SlowListenStatus.Playing, screen.mediaState.slow)
        screen.mediaPlayer.positionMs = 2_000
        screen.advance(100)
        node(ExplanationTestTags.SLOW_CAPTION).assert(hasText(lesson.englishCues[1].text))

        // A ocorrência abre: o trecho a 0,75x para e só ela toca.
        tap(screen, 0)
        assertEquals(SlowListenStatus.Idle, screen.mediaState.slow)
        assertEquals(clipId(screen, 0), screen.mediaPlayer.loadedClipId)
        assertFalse(screen.player.playing)
    }

    @Test
    fun anExpiredOrRefusedPlaybackIsRenewedByClipId() {
        val detail = explanationDetail(occurrences = gonnaOccurrences(expiresAt = TEST_NOW.plusSeconds(1)))
        val screen = ExplanationHarness(scope, detail = detail, afterAdvance = { composeRule.waitForIdle() })
        val clip = detail.occurrences[1].clip
        val renewed = Playback(clip.id, "https://stream.example/${clip.id}/token-2/video.m3u8", TEST_NOW.plusSeconds(3_600))
        screen.repository.renewals += ApiResult.Success(renewed)
        openExplanation(screen)
        tap(screen, 1)
        screen.mediaReady()
        screen.advance(ExplanationHarness.SETTLE_MILLIS)

        // O Stream recusou a URL (403): renova pelo id do trecho e toca de novo, sem erro visível.
        screen.mediaPlayer.emit(ClipPlayerEvent.Failed(clip.id, httpStatus = 403))
        screen.advance(0)
        assertEquals(listOf(clip.id), screen.repository.renewRequests)
        assertEquals(Triple(clip.id, renewed.hlsUrl, 1f), screen.mediaPlayer.loads.last())
        assertFalse(exists(OccurrencePlayerTestTags.error(1)))
        screen.mediaReady()
        screen.advance(ExplanationHarness.SETTLE_MILLIS)
        assertTrue(screen.mediaPlayer.playing)
        assertTrue(detail.occurrences.none { it.id in screen.repository.renewRequests })
    }
}
