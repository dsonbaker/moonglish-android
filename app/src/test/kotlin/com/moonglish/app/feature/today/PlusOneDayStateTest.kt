package com.moonglish.app.feature.today

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.progress.DailyGoalOutcome
import com.moonglish.app.data.progress.StreakDayState
import com.moonglish.app.data.progress.StreakWeekDay
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.LessonResult
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeLessonsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * O +1 dia como estado do TodayViewModel (06e): a S-11 só avisa que ele é devido e o mostra pelo botão; Hoje vê a
 * S-11 sair pelo estado da Lição. Girar o celular, trocar de aba ou mudar o tema com ele devido ou na tela não o
 * perde nem o mostra duas vezes, e ele não aparece com a S-11 ainda na tela nem sem a sequência subir.
 *
 * Girar e mudar o tema recriam a Activity: a tela é recriada ([StateRestorationTester]) e o ViewModel continua o
 * mesmo. Trocar de aba tira Hoje da composição e a Lição sai (a S-11 some do estado da Lição).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class PlusOneDayStateTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val restoration = StateRestorationTester(composeRule)

    private val monday = LocalDate.parse("2026-12-07")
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

    private val rising = DailyGoalOutcome(completedToday = 3, goal = 3, metNow = true, streak = 4, streakBefore = 3)
    private val request = StreakDayUpRequest(days = 4, before = 3, week = week, today = today)

    /** O ViewModel de Hoje: fica de pé enquanto a tela é recriada. */
    private val viewModel = TodayViewModel(FakeLessonsRepository(), FakeConnectivityMonitor(online = true))

    private fun dayUpScreens(): Int =
        composeRule.onAllNodes(hasTestTag(StreakDayUpTestTags.SCREEN), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun exists(tag: String): Boolean =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // --- O estado no ViewModel ---

    @Test
    fun recreatingTheScreenWithTheS11OnScreenKeepsItOwedAndLeavingShowsItOnce() {
        viewModel.onDayUpEarned(VISIT, request)
        viewModel.onS11Changed(VISIT)
        assertEquals(StreakDayUpPhase.OWED, viewModel.dayUp.value?.phase)

        // A tela recriada (girar, mudar o tema) avisa de novo a mesma S-11: nada muda.
        viewModel.onDayUpEarned(VISIT, request)
        viewModel.onS11Changed(VISIT)
        assertEquals("com a S-11 na tela, só devido", StreakDayUpPhase.OWED, viewModel.dayUp.value?.phase)

        // O deslize: a S-11 sai do estado da Lição.
        viewModel.onS11Changed(null)
        val shown = viewModel.dayUp.value
        assertEquals(StreakDayUpPhase.AFTER_S11, shown?.phase)
        assertEquals(request, shown?.request)

        // Recriar com ele na tela não o repete nem o perde.
        viewModel.onDayUpEarned(VISIT, request)
        viewModel.onS11Changed(null)
        assertSame("o mesmo, uma vez", shown, viewModel.dayUp.value)

        viewModel.onDayUpClosed()
        assertNull(viewModel.dayUp.value)
        // Uma vez por visita: a mesma S-11 de novo não o pede mais.
        viewModel.onDayUpEarned(VISIT, request)
        viewModel.onS11Changed(VISIT)
        viewModel.onS11Changed(null)
        assertNull("uma vez por visita", viewModel.dayUp.value)
    }

    @Test
    fun aTabSwitchWithTheS11OnScreenShowsItAndKeepsItUntilContinue() {
        viewModel.onDayUpEarned(VISIT, request)
        viewModel.onS11Changed(VISIT)

        // Outra aba: a Lição sai e a S-11 some do estado dela.
        viewModel.onS11Changed(null)
        assertEquals(StreakDayUpPhase.AFTER_S11, viewModel.dayUp.value?.phase)

        // De volta a Hoje, a lição recomeça (sem S-11): ele continua, uma vez.
        viewModel.onS11Changed(null)
        assertEquals(StreakDayUpPhase.AFTER_S11, viewModel.dayUp.value?.phase)
        viewModel.onDayUpClosed()
        assertNull(viewModel.dayUp.value)
    }

    @Test
    fun theButtonShowsItOverTheS11AndNeitherRecreatingNorATabSwitchLosesIt() {
        viewModel.onDayUpEarned(VISIT, request)
        viewModel.onS11Changed(VISIT)
        assertTrue(viewModel.onDayUpButton(VISIT))
        assertEquals(StreakDayUpPhase.OVER_S11, viewModel.dayUp.value?.phase)
        // Um segundo toque não faz nada.
        assertTrue("o segundo toque não pede outro", !viewModel.onDayUpButton(VISIT))

        // Recriar a tela: continua por cima da S-11.
        viewModel.onDayUpEarned(VISIT, request)
        viewModel.onS11Changed(VISIT)
        assertEquals(StreakDayUpPhase.OVER_S11, viewModel.dayUp.value?.phase)

        // A S-11 saiu com ele na tela: continua, agora por cima do que veio.
        viewModel.onS11Changed(null)
        assertEquals(StreakDayUpPhase.AFTER_S11, viewModel.dayUp.value?.phase)
        viewModel.onDayUpClosed()
        assertNull(viewModel.dayUp.value)
    }

    @Test
    fun withoutARiseNothingIsOwedAndLeavingShowsNothing() {
        viewModel.onS11Changed(VISIT)
        assertTrue("sem +1 dia, o botão segue", !viewModel.onDayUpButton(VISIT))
        viewModel.onS11Changed(null)
        assertNull(viewModel.dayUp.value)
    }

    // --- A tela: Hoje em miniatura, como o MoonglishApp liga o ViewModel ---

    private var onToday by mutableStateOf(true)
    private var onS11 by mutableStateOf(true)
    private var dark by mutableStateOf(true)
    private var goal by mutableStateOf(rising)
    private var next = 0

    /**
     * A aba Hoje com a S-11 da visita ou, depois do deslize, a página seguinte; outra aba no lugar de Hoje. Como no
     * MoonglishApp: a S-11 na tela vem do "estado da Lição" (Hoje visível e a S-11 não deslizada), o +1 dia depois
     * dela fica acima das abas, e "Próxima lição" desliza.
     */
    private fun showApp() {
        restoration.setContent {
            MoonglishTheme(darkTheme = dark) {
                val dayUp by viewModel.dayUp.collectAsStateWithLifecycle()
                val slot =
                    remember(dayUp) {
                        StreakDayUpSlot(dayUp, viewModel::onDayUpEarned, viewModel::onDayUpButton, viewModel::onDayUpClosed)
                    }
                val s11Visit = VISIT.takeIf { onToday && onS11 }
                LaunchedEffect(s11Visit) { viewModel.onS11Changed(s11Visit) }
                when {
                    !onToday -> Box(Modifier.fillMaxSize().testTag(OTHER_TAB))
                    onS11 ->
                        LessonCompletedLayout(
                            result = LessonResult(correctCount = 2, total = 2),
                            delivery = null,
                            reduction = null,
                            onNextLesson = {
                                next++
                                onS11 = false
                            },
                            completedBadge = false,
                            goal = goal,
                            celebrate = false,
                            reducedMotion = true,
                            streakWeek = week,
                            today = { today },
                            visitId = VISIT,
                            dayUp = slot,
                        )
                    else -> Box(Modifier.fillMaxSize().testTag(NEXT_PAGE))
                }
                StreakDayUpOverlay(dayUp, onClose = viewModel::onDayUpClosed, reducedMotion = true)
            }
        }
        composeRule.waitForIdle()
    }

    /** Girar o celular: a Activity é recriada e o ViewModel continua. */
    private fun rotate() {
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
    }

    /** Mudar o tema do sistema: também recria a Activity, agora no outro tema. */
    private fun changeTheme() {
        dark = !dark
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
    }

    @Test
    fun rotatingWithTheS11OnScreenDoesNotShowItEarlyAndSwipingShowsItOnce() {
        showApp()
        assertEquals("ainda na S-11", 0, dayUpScreens())

        rotate()
        assertEquals("girar não é sair da S-11", 0, dayUpScreens())
        assertTrue(exists(LessonCompletedTestTags.MORE))

        onS11 = false
        composeRule.waitForIdle()
        assertEquals("o deslize mostra o +1 dia, uma vez", 1, dayUpScreens())

        rotate()
        assertEquals("girar com ele na tela não o perde nem repete", 1, dayUpScreens())

        composeRule.onNodeWithTag(StreakDayUpTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()
        assertEquals(0, dayUpScreens())
        assertTrue(exists(NEXT_PAGE))
        assertEquals("o deslize já levou à página seguinte", 0, next)

        rotate()
        assertEquals("não volta", 0, dayUpScreens())
    }

    @Test
    fun changingTheThemeWithTheDayUpOverTheS11KeepsItOnceAndContinueGoesOn() {
        showApp()
        composeRule.onNodeWithTag(LessonCompletedTestTags.MORE).performClick()
        composeRule.waitForIdle()
        assertEquals("pelo botão, por cima da S-11", 1, dayUpScreens())
        assertEquals("a S-11 espera o +1 dia", 0, next)

        changeTheme()
        assertEquals("mudar o tema não o perde nem repete", 1, dayUpScreens())
        assertEquals(0, next)

        rotate()
        assertEquals(1, dayUpScreens())

        composeRule.onNodeWithTag(StreakDayUpTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()
        assertEquals("Continuar segue para onde o botão levaria", 1, next)
        assertEquals(0, dayUpScreens())

        changeTheme()
        assertEquals("não volta", 0, dayUpScreens())
        assertEquals(1, next)
    }

    @Test
    fun changingTheThemeWithTheS11OnScreenDoesNotShowItEarly() {
        showApp()
        changeTheme()
        assertEquals("mudar o tema não é sair da S-11", 0, dayUpScreens())
        assertTrue(exists(LessonCompletedTestTags.MORE))

        // Depois, o botão ainda o mostra.
        composeRule.onNodeWithTag(LessonCompletedTestTags.MORE).performClick()
        composeRule.waitForIdle()
        assertEquals(1, dayUpScreens())
        assertEquals(0, next)
    }

    @Test
    fun switchingTabsWithTheS11OnScreenShowsItOnceOverTheOtherTab() {
        showApp()
        onToday = false
        composeRule.waitForIdle()
        assertTrue(exists(OTHER_TAB))
        assertEquals("trocar de aba fecha a S-11: o +1 dia aparece, uma vez", 1, dayUpScreens())

        // De volta a Hoje (a lição recomeça, sem a S-11) e de novo outra aba: o mesmo, uma vez.
        onS11 = false
        onToday = true
        composeRule.waitForIdle()
        assertEquals(1, dayUpScreens())
        onToday = false
        composeRule.waitForIdle()
        assertEquals(1, dayUpScreens())

        composeRule.onNodeWithTag(StreakDayUpTestTags.CONTINUE).performClick()
        composeRule.waitForIdle()
        assertEquals(0, dayUpScreens())
        onToday = true
        composeRule.waitForIdle()
        assertEquals("não volta", 0, dayUpScreens())
        assertEquals(0, next)
    }

    @Test
    fun withoutARiseRotatingSwitchingTabsAndSwipingShowNothing() {
        goal = DailyGoalOutcome(completedToday = 2, goal = 3, metNow = false, streak = 3, streakBefore = 3)
        showApp()
        rotate()
        onToday = false
        composeRule.waitForIdle()
        onToday = true
        onS11 = false
        composeRule.waitForIdle()
        assertEquals(0, dayUpScreens())
        assertNull(viewModel.dayUp.value)
    }

    private companion object {
        const val VISIT = "visita-1"
        const val NEXT_PAGE = "proxima_pagina"
        const val OTHER_TAB = "outra_aba"
    }
}
