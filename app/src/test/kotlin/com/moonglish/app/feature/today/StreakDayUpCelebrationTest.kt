package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.StreakDayState
import com.moonglish.app.data.progress.StreakWeekDay
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.LessonResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * +1 dia em tela cheia (06b; entrega.md, seção 6): depois da Lição concluída, na lição que fecha a meta e faz a
 * sequência subir, ao fechar a S-11 por qualquer caminho (o botão, o deslize, a última lição sem botão), uma
 * vez por visita; em até 3 s; um toque pula para o fim; "Continuar" segue para onde a S-11
 * levaria; com "Remover animações" ou falha ao carregar, o Lumi com a chama parado e o número e a semana já no
 * valor novo. O leitor de tela lê "5 dias seguidos" e a semana num elemento só.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class StreakDayUpCelebrationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val monday = LocalDate.parse("2026-12-07")

    /** Quinta-feira, com segunda a quarta cumpridos. */
    private val today = monday.plusDays(3)
    private val week =
        listOf(
            StreakDayState.MET,
            StreakDayState.MET,
            StreakDayState.MET,
            StreakDayState.TODAY,
            StreakDayState.FUTURE,
            StreakDayState.FUTURE,
            StreakDayState.FUTURE,
        ).mapIndexed { index, state -> StreakWeekDay(monday.plusDays(index.toLong()), state) }

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun showS11(
        goal: DailyGoalOutcome,
        onNext: () -> Unit,
    ) {
        composeRule.setContent {
            MoonglishTheme {
                LessonCompletedLayout(
                    result = LessonResult(correctCount = 2, total = 2),
                    delivery = null,
                    reduction = null,
                    onNextLesson = onNext,
                    completedBadge = false,
                    goal = goal,
                    celebrate = false,
                    reducedMotion = false,
                    streakWeek = week,
                    today = { today },
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun showDayUp(
        reducedMotion: Boolean = false,
        spec: LottieCompositionSpec = LottieCompositionSpec.RawRes(R.raw.celebration_sequencia_mais_um_dia),
        onContinue: () -> Unit = {},
    ) {
        LottieCompositionFactory.fromRawResSync(context, R.raw.celebration_sequencia_mais_um_dia)
        composeRule.setContent {
            MoonglishTheme {
                StreakDayUpContent(
                    days = 4,
                    before = 3,
                    week = week,
                    today = today,
                    onContinue = onContinue,
                    reducedMotion = reducedMotion,
                    spec = spec,
                )
            }
        }
    }

    @Test
    fun itShowsOnlyWhenTheGoalClosesAndTheStreakGoesUp() {
        assertTrue(StreakDayUpMotion.shows(metNow = true, before = 4, after = 5))
        assertTrue("a primeira sequência", StreakDayUpMotion.shows(metNow = true, before = 0, after = 1))
        assertFalse("meta ainda aberta", StreakDayUpMotion.shows(metNow = false, before = 4, after = 5))
        assertFalse("sem sequência", StreakDayUpMotion.shows(metNow = true, before = null, after = null))
        assertFalse("não subiu", StreakDayUpMotion.shows(metNow = true, before = 5, after = 5))
        assertTrue("tudo em até 3 s", StreakDayUpMotion.END <= 3_000L)
    }

    @Test
    fun afterTheFirstLessonOfTheDayTheDayUpOpensWhenTheS11ClosesAndContinueGoesOn() {
        var next = 0
        showS11(DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, streak = 4, streakBefore = 3), onNext = { next++ })
        composeRule.onNodeWithTag(LessonCompletedTestTags.MORE).performClick()
        composeRule.waitForIdle()
        assertTrue("o +1 dia em tela cheia", exists(StreakDayUpTestTags.SCREEN))
        assertEquals("a S-11 espera o +1 dia", 0, next)

        composeRule.onNodeWithTag(StreakDayUpTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()
        assertEquals(1, next)
        assertFalse(exists(StreakDayUpTestTags.SCREEN))
    }

    @Test
    fun withoutARiseTheS11GoesStraightOn() {
        var next = 0
        showS11(DailyGoalOutcome(completedToday = 2, goal = 3, metNow = false, streak = 3, streakBefore = 3), onNext = { next++ })
        composeRule.onNodeWithTag(LessonCompletedTestTags.NEXT).performClick()
        composeRule.waitForIdle()
        assertEquals(1, next)
        assertFalse(exists(StreakDayUpTestTags.SCREEN))
    }

    @Test
    fun itPlaysOnceWithinThreeSecondsAndEndsWithTodayMet() {
        composeRule.mainClock.autoAdvance = false
        showDayUp()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(300)
        assertTrue(exists(StreakDayUpTestTags.LUMI_ANIMATION))
        composeRule.mainClock.advanceTimeBy(2_700)
        assertTrue("hoje cumprido no fim", exists(StreakDayUpTestTags.day(3, met = true)))
        composeRule
            .onNodeWithTag(StreakDayUpTestTags.NUMBER)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(spoken(4))))
    }

    @Test
    fun aTapSkipsToTheEndAndTheButtonWorksFromTheStart() {
        var continued = 0
        composeRule.mainClock.autoAdvance = false
        showDayUp(onContinue = { continued++ })
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onNodeWithTag(StreakDayUpTestTags.SCREEN).performTouchInput { click(center) }
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue("pulou para o fim: hoje cumprido", exists(StreakDayUpTestTags.day(3, met = true)))
        composeRule.onNodeWithTag(StreakDayUpTestTags.CONTINUE).performClick()
        assertEquals(1, continued)
    }

    @Test
    fun withRemoveAnimationsTheStillLumiAndTheFinalNumbers() {
        showDayUp(reducedMotion = true)
        composeRule.waitForIdle()
        assertTrue(exists(StreakDayUpTestTags.LUMI_STILL))
        assertFalse(exists(StreakDayUpTestTags.LUMI_ANIMATION))
        assertTrue(exists(StreakDayUpTestTags.day(3, met = true)))
    }

    @Test
    fun whenTheAnimationFailsToLoadTheStillLumiAppears() {
        showDayUp(spec = LottieCompositionSpec.JsonString("{ isto não é uma animação"))
        composeRule.waitUntil(timeoutMillis = 5_000) { exists(StreakDayUpTestTags.LUMI_STILL) }
        assertFalse(exists(StreakDayUpTestTags.LUMI_ANIMATION))
    }

    @Test
    fun theScreenReaderReadsTheDaysAndTheWeekAsOneElementEach() {
        showDayUp(reducedMotion = true)
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag(StreakDayUpTestTags.NUMBER)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(spoken(4))))
        val full = context.resources.getStringArray(R.array.streak_weekday_full)
        val days = context.getString(R.string.streak_celebration_week_range, full[0], full[3])
        composeRule
            .onNodeWithTag(StreakDayUpTestTags.WEEK)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf(context.getString(R.string.streak_celebration_week_a11y, days)),
                ),
            )
    }

    private fun spoken(days: Int): String = context.resources.getQuantityString(R.plurals.streak_celebration_a11y, days, days)

    private val rising = DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, streak = 4, streakBefore = 3)

    /**
     * Hoje em miniatura: a página com a S-11 ([onS11]) ou, depois do deslize, a página seguinte. Como no app (06e),
     * o +1 dia é estado de Hoje ([state], o do TodayViewModel): Hoje vê a S-11 sair pelo estado da Lição e o +1 dia
     * devido aparece por cima, pelo [StreakDayUpOverlay].
     */
    private fun showFeed(
        state: StreakDayUpState,
        onS11: () -> Boolean,
        goal: DailyGoalOutcome = rising,
        onNext: (() -> Unit)?,
    ) {
        composeRule.setContent {
            MoonglishTheme {
                val s11 = onS11()
                LaunchedEffect(s11) { state.onS11(if (s11) VISIT else null) }
                if (s11) {
                    LessonCompletedLayout(
                        result = LessonResult(correctCount = 2, total = 2),
                        delivery = null,
                        reduction = null,
                        onNextLesson = onNext,
                        completedBadge = false,
                        goal = goal,
                        celebrate = false,
                        reducedMotion = true,
                        streakWeek = week,
                        today = { today },
                        visitId = VISIT,
                        dayUp = rememberStreakDayUpSlot(state),
                    )
                } else {
                    Box(Modifier.fillMaxSize().testTag(NEXT_PAGE))
                }
                val dayUp by state.current.collectAsStateWithLifecycle()
                StreakDayUpOverlay(dayUp, onClose = state::close, reducedMotion = true)
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun swipingOutOfTheS11ShowsTheDayUpOverTheNextPage() {
        val state = StreakDayUpState()
        var onS11 by mutableStateOf(true)
        var next = 0
        showFeed(state, onS11 = { onS11 }, onNext = { next++ })

        // O deslize: a S-11 sai com a página e a seguinte encaixa.
        onS11 = false
        composeRule.waitForIdle()
        assertTrue("o +1 dia aparece antes da página seguinte", exists(StreakDayUpTestTags.SCREEN))
        assertTrue(exists(NEXT_PAGE))

        // "Continuar" leva para onde o deslize levou: a página seguinte, sem chamar o botão da S-11.
        composeRule.onNodeWithTag(StreakDayUpTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()
        assertFalse(exists(StreakDayUpTestTags.SCREEN))
        assertTrue(exists(NEXT_PAGE))
        assertEquals(0, next)
    }

    @Test
    fun onTheLastLessonWithoutTheButtonSwipingOutShowsTheDayUp() {
        val state = StreakDayUpState()
        var onS11 by mutableStateOf(true)
        showFeed(state, onS11 = { onS11 }, onNext = null)
        assertFalse("sem botão na última lição", exists(LessonCompletedTestTags.MORE))

        onS11 = false
        composeRule.waitForIdle()
        assertTrue(exists(StreakDayUpTestTags.SCREEN))
        composeRule.onNodeWithTag(StreakDayUpTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()
        assertFalse(exists(StreakDayUpTestTags.SCREEN))
    }

    @Test
    fun afterTheButtonPathLeavingDoesNotShowItAgain() {
        val state = StreakDayUpState()
        var onS11 by mutableStateOf(true)
        showFeed(state, onS11 = { onS11 }, onNext = { onS11 = false })
        composeRule.onNodeWithTag(LessonCompletedTestTags.MORE).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(StreakDayUpTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()
        assertTrue(exists(NEXT_PAGE))
        assertNull("uma vez por visita", state.current.value)
        assertFalse(exists(StreakDayUpTestTags.SCREEN))
    }

    @Test
    fun swipingOutWithoutARiseShowsNothing() {
        val state = StreakDayUpState()
        var onS11 by mutableStateOf(true)
        showFeed(
            state,
            onS11 = { onS11 },
            goal = DailyGoalOutcome(completedToday = 2, goal = 3, metNow = false, streak = 3, streakBefore = 3),
            onNext = {},
        )
        onS11 = false
        composeRule.waitForIdle()
        assertNull(state.current.value)
        assertFalse(exists(StreakDayUpTestTags.SCREEN))
    }

    private companion object {
        const val NEXT_PAGE = "proxima_pagina"
        const val VISIT = "visita-1"
    }
}
