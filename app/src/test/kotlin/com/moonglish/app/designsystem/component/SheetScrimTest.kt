package com.moonglish.app.designsystem.component

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.StreakSheet
import com.moonglish.app.feature.today.StreakTestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ajustes do Galaxy, A1 (O1): o fundo escurecido atrás de uma folha (`ModalBottomSheet`) é lido pelo TalkBack como
 * "Fechar", e não "Fechar planilha", a tradução do `close_sheet` do androidx.compose.ui que o Material 3 usa. O texto
 * vem do strings.xml do app, que vence a tradução da biblioteca no celular em português.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h640dp")
class SheetScrimTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A S-16, a folha da observação do Galaxy. */
    private fun showStreakSheet() {
        composeRule.setContent {
            MoonglishTheme {
                StreakSheet(
                    summary = StreakSummary(current = 3, longest = 5, freezes = 0),
                    goal = DailyGoalProgress(completed = 1, goal = 3, dayMet = false),
                    status = ProgressSyncState.FRESH,
                    onRetry = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(StreakTestTags.SHEET).assertExists()
    }

    private fun assertScrimReadsClose() {
        // O fundo escurecido: o nó clicável com a descrição, fora da folha.
        val scrims =
            composeRule
                .onAllNodes(hasContentDescription(CLOSE) and hasClickAction(), useUnmergedTree = true)
                .fetchSemanticsNodes()
        assertEquals("um fundo escurecido lido como \"$CLOSE\"", 1, scrims.size)
        val description = scrims.single().config[SemanticsProperties.ContentDescription]
        assertEquals(listOf(CLOSE), description)
        composeRule.onAllNodesWithContentDescription(LIBRARY_TEXT, substring = true, useUnmergedTree = true).assertCountEquals(0)
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .forEach { node ->
                val texts = node.config[SemanticsProperties.ContentDescription]
                texts.forEach { assertFalse("\"$it\" ainda fala em planilha", it.contains(SHEET_WORD)) }
            }
    }

    @Test
    @Config(qualifiers = "+pt-rBR")
    fun inBrazilianPortugueseTheScrimReadsFechar() {
        assertEquals(CLOSE, context.getString(androidx.compose.ui.R.string.close_sheet))
        showStreakSheet()

        assertScrimReadsClose()
    }

    @Test
    @Config(qualifiers = "+pt")
    fun inPortugueseWithoutRegionTheScrimReadsFechar() {
        assertEquals(CLOSE, context.getString(androidx.compose.ui.R.string.close_sheet))
        showStreakSheet()

        assertScrimReadsClose()
    }

    @Test
    fun inTheDefaultLanguageOfTheAppTheScrimReadsFechar() {
        // O texto do app é pt-BR também no values/ (o padrão): o fundo não volta para o "Close sheet" da biblioteca.
        assertEquals(CLOSE, context.getString(androidx.compose.ui.R.string.close_sheet))
        showStreakSheet()

        assertScrimReadsClose()
    }

    private companion object {
        const val CLOSE = "Fechar"
        const val LIBRARY_TEXT = "Fechar planilha"
        const val SHEET_WORD = "planilha"
    }
}
