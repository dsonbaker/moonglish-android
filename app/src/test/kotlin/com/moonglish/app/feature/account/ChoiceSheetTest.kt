package com.moonglish.app.feature.account

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.account.AvatarPhase
import com.moonglish.app.designsystem.theme.MoonglishTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A folha de escolha comum da Conta (componentes 05, achado 7): depois de uma escolha, ela fecha e avisa quem a abriu
 * ([ChoiceSheet] `onDismiss`) só quando sumiu de fato. Se o aluno a puxa de volta no meio do fechamento, ela fica
 * aberta, e o foco não volta ao avatar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
class ChoiceSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var dismissed = 0
    private lateinit var sheetState: SheetState
    private lateinit var scope: CoroutineScope

    private fun setSheet() {
        composeRule.setContent {
            MoonglishTheme {
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                scope = rememberCoroutineScope()
                ChoiceSheet(tag = AccountFaceTestTags.AVATAR_SHEET, onDismiss = { dismissed++ }, sheetState = sheetState) { close ->
                    AvatarSheetContent(selected = AvatarPhase.CHEIA, onSelect = { close() })
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun choosingClosesTheSheetAndThenTellsTheScreenOnce() {
        setSheet()

        composeRule.onNodeWithTag(AccountFaceTestTags.avatarOption(AvatarPhase.NOVA)).performClick()
        composeRule.waitForIdle()

        assertEquals(1, dismissed)
    }

    @Test
    fun pullingTheSheetBackWhileItClosesKeepsItOpenWithoutDismissing() {
        setSheet()
        composeRule.mainClock.autoAdvance = false

        composeRule.onNodeWithTag(AccountFaceTestTags.avatarOption(AvatarPhase.NOVA)).performClick()
        repeat(CLOSING_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        // O aluno puxa a folha de volta: a abertura toma o lugar do fechamento, que é cancelado.
        composeRule.runOnUiThread { scope.launch { sheetState.show() } }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals("a folha não avisa que fechou", 0, dismissed)
        assertTrue(sheetState.isVisible)
        composeRule.onNodeWithTag(AccountFaceTestTags.AVATAR_SHEET).assertExists()
    }

    private companion object {
        /** Alguns quadros do fechamento, antes de ele terminar. */
        const val CLOSING_FRAMES = 3
    }
}
