package com.moonglish.app.feature.reminder

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.support.HelpScreen
import com.moonglish.app.feature.support.HelpTestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalTime

/**
 * Ajustes do Galaxy, A4 (O9): Notificações (S-20) segue o padrão de Ajuda (S-23) e Sobre (S-25). A barra tem só a seta;
 * o título "Notificações" vem grande embaixo dela, no começo do conteúdo, no mesmo lugar e estilo do título de Ajuda
 * (`screen-title`), lido como cabeçalho e título do painel, e rola junto com o conteúdo. Com fonte a 200%, nada corta.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h640dp")
// Texto medido de verdade: sem o modo nativo, o Robolectric mede as letras com largura quase zero.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotificationsTitleTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val title = context.getString(R.string.notifications_title)

    private var showHelp by mutableStateOf(false)
    private lateinit var screenTitleStyle: TextStyle

    private fun show(fontScale: Float = 1f) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    screenTitleStyle = MoonglishTypography.screenTitle
                    if (showHelp) {
                        HelpScreen(onBack = {}, onOpenFaq = {}, onOpenSupport = {}, supportEmail = null, onOpenEmail = {})
                    } else {
                        NotificationsScreen(
                            state = ReminderUiState(enabled = true, time = LocalTime.of(19, 30)),
                            onBack = {},
                            onToggle = {},
                            onTimeChange = {},
                            onOpenSettings = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun bounds(node: SemanticsNodeInteraction): DpRect = node.getUnclippedBoundsInRoot()

    private fun titleNode(text: String) = composeRule.onNode(hasText(text) and isHeading())

    private fun layoutOf(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        node
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        return layouts.single()
    }

    @Test
    fun theBarHasOnlyTheBackArrowAndTheTitleIsALargeHeadingBelowIt() {
        show()

        // Um só "Notificações" na tela: nenhum ficou na barra, ao lado da seta.
        assertEquals(1, composeRule.onAllNodes(hasText(title), useUnmergedTree = true).fetchSemanticsNodes().size)
        val heading = titleNode(title).assertIsDisplayed()
        assertEquals(title, heading.fetchSemanticsNode().config.getOrNull(SemanticsProperties.PaneTitle))
        val back = bounds(composeRule.onNodeWithTag(ReminderTestTags.NOTIFICATIONS_BACK))
        val titleBounds = bounds(heading)
        assertTrue("o título embaixo da seta (${titleBounds.top} >= ${back.bottom})", titleBounds.top >= back.bottom)
        // Grande: o estilo de título de tela, o mesmo de Ajuda e Sobre.
        val style = layoutOf(heading).layoutInput.style
        assertEquals(screenTitleStyle.fontSize, style.fontSize)
        assertEquals(screenTitleStyle.fontWeight, style.fontWeight)
    }

    @Test
    fun theTitleSitsWhereTheHelpTitleSitsWithTheSameStyle() {
        show()
        val notificationsTitle = bounds(titleNode(title))
        val notificationsBack = bounds(composeRule.onNodeWithTag(ReminderTestTags.NOTIFICATIONS_BACK))
        val notificationsStyle = layoutOf(titleNode(title)).layoutInput.style
        val firstContent = bounds(composeRule.onNodeWithTag(ReminderTestTags.TOGGLE))

        showHelp = true
        composeRule.waitForIdle()
        val helpTitleText = context.getString(R.string.help_title)
        val helpTitle = bounds(titleNode(helpTitleText))
        val helpBack = bounds(composeRule.onNodeWithTag(HelpTestTags.BACK))
        val helpStyle = layoutOf(titleNode(helpTitleText)).layoutInput.style

        assertEquals(helpBack.top.value, notificationsBack.top.value, DP_TOLERANCE)
        assertEquals(helpBack.left.value, notificationsBack.left.value, DP_TOLERANCE)
        assertEquals(helpTitle.top.value, notificationsTitle.top.value, DP_TOLERANCE)
        assertEquals(helpTitle.left.value, notificationsTitle.left.value, DP_TOLERANCE)
        assertEquals(helpStyle, notificationsStyle)
        assertTrue("o conteúdo começa depois do título", firstContent.top >= notificationsTitle.bottom)
    }

    @Test
    fun theTitleScrollsAwayWithTheContent() {
        show(fontScale = 2f)
        val titleBefore = bounds(titleNode(title))
        val noteBefore = bounds(composeRule.onNodeWithTag(ReminderTestTags.DELAY_NOTE))

        composeRule.onNodeWithTag(ReminderTestTags.DELAY_NOTE).performScrollTo()
        composeRule.waitForIdle()

        val titleAfter = bounds(titleNode(title))
        val noteAfter = bounds(composeRule.onNodeWithTag(ReminderTestTags.DELAY_NOTE))
        val moved = titleBefore.top - titleAfter.top
        assertTrue("a tela rolou ($moved)", moved > 0.dp)
        assertEquals("o título sobe junto com o conteúdo", (noteBefore.top - noteAfter.top).value, moved.value, DP_TOLERANCE)
        // A seta fica: só o conteúdo rola.
        composeRule.onNodeWithTag(ReminderTestTags.NOTIFICATIONS_BACK).assertIsDisplayed()
    }

    @Test
    fun atDoubleFontTheTitleWrapsInsteadOfCutting() {
        show(fontScale = 2f)

        val heading = titleNode(title)
        val layout = layoutOf(heading)
        val lastLine = layout.lineCount - 1
        // Todas as letras na tela, sem reticências e sem passar da largura do conteúdo.
        assertEquals(title.length, layout.getLineEnd(lastLine))
        assertFalse("o título não corta com reticências", layout.isLineEllipsized(lastLine))
        assertFalse("o título não corta embaixo", layout.didOverflowHeight)
        assertTrue("o título cabe na largura", layout.size.width <= layout.layoutInput.constraints.maxWidth)
        val screen = bounds(composeRule.onNodeWithTag(ReminderTestTags.NOTIFICATIONS))
        val titleBounds = bounds(heading)
        assertTrue("o título dentro da tela", titleBounds.right <= screen.right && titleBounds.left >= screen.left)
    }

    private companion object {
        const val DP_TOLERANCE = 0.5f
    }
}
