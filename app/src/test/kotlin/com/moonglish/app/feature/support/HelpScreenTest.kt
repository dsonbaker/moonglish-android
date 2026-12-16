package com.moonglish.app.feature.support

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.component.SettingsRowTestTags
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * S-23 Ajuda na tela (estados.md seção 6; textos.md, leitura do TalkBack): cada linha é um foco só, com título, apoio
 * e função botão; o título da barra é cabeçalho; o e-mail aparece como texto selecionável; alvos de 48 dp e fonte a
 * 200% sem corte.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
// Texto medido de verdade: sem o modo nativo, o Robolectric mede as letras com largura quase zero.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HelpScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int) = context.getString(id)

    private fun show(
        fontScale: Float = 1f,
        email: String? = EMAIL,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    HelpScreen(onBack = {}, onOpenFaq = {}, onOpenSupport = {}, supportEmail = email, onOpenEmail = {})
                }
            }
        }
    }

    @Test
    fun eachRowIsOneButtonWithTitleAndSupportAndTheTitleIsAHeading() {
        show()

        composeRule.onNode(isHeading() and hasText(text(R.string.help_title))).assertExists()
        listOf(
            HelpTestTags.FAQ to listOf(text(R.string.help_faq)),
            HelpTestTags.CONTACT to listOf(text(R.string.help_contact_title), text(R.string.help_contact_body)),
            HelpTestTags.EMAIL to listOf(text(R.string.help_email_title), EMAIL),
        ).forEach { (tag, texts) ->
            val node = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
            assertTrue(tag, hasClickAction().matches(node))
            val read =
                node.config
                    .getOrNull(SemanticsProperties.Text)
                    .orEmpty()
                    .map { it.text }
            assertEquals(tag, texts, read)
        }
    }

    @Test
    fun theSupportEmailIsSelectableText() {
        show()

        // O apoio da linha fica num SelectionContainer: o toque longo seleciona o endereço, e o toque curto abre o app
        // de e-mail. (O toque longo em si não roda no Robolectric: a lupa do Android 9 ou mais novo não tem superfície.)
        val email = composeRule.onNode(hasText(EMAIL), useUnmergedTree = true).fetchSemanticsNode()
        val selectable = composeRule.onNodeWithTag(SettingsRowTestTags.SELECTABLE, useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(email.isInside(selectable))
        val row = composeRule.onNodeWithTag(HelpTestTags.EMAIL).fetchSemanticsNode()
        assertTrue(selectable.isInside(row))
    }

    @Test
    fun rowsAndBackAreAtLeast48dp() {
        show()

        composeRule
            .onNodeWithTag(HelpTestTags.BACK)
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .assertWidthIsAtLeast(MoonglishSize.touchMin)
        listOf(HelpTestTags.FAQ, HelpTestTags.CONTACT, HelpTestTags.EMAIL).forEach { tag ->
            composeRule.onNodeWithTag(tag).assertHeightIsAtLeast(MoonglishSize.touchMin)
        }
    }

    @Test
    fun at200PercentFontNothingIsCut() {
        show(fontScale = 2f)

        composeRule.onNodeWithTag(HelpTestTags.EMAIL).performScrollTo()
        val screen = composeRule.onNodeWithTag(HelpTestTags.SCREEN, useUnmergedTree = true).fetchSemanticsNode()
        val texts = screen.descendants().filter { SemanticsActions.GetTextLayoutResult in it.config }
        assertTrue("textos medidos", texts.size >= 6)
        val screenWidth = screen.boundsInRoot.right
        texts.forEach { node ->
            val layout = node.textLayout()
            val label = node.config.getOrNull(SemanticsProperties.Text)
            assertFalse("$label cortado embaixo", layout.didOverflowHeight)
            (0 until layout.lineCount).forEach { line -> assertFalse("$label com reticências", layout.isLineEllipsized(line)) }
            assertTrue("$label passa da largura", node.boundsInRoot.right <= screenWidth)
        }
    }

    private fun SemanticsNode.isInside(ancestor: SemanticsNode): Boolean {
        var node: SemanticsNode? = parent
        while (node != null) {
            if (node.id == ancestor.id) return true
            node = node.parent
        }
        return false
    }

    private fun SemanticsNode.descendants(): List<SemanticsNode> = children.flatMap { listOf(it) + it.descendants() }

    private fun SemanticsNode.textLayout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    private companion object {
        const val EMAIL = "suporte@moonglish.example"
    }
}
