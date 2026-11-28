package com.moonglish.app.feature.consent

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * D1 (estados.md 18.8): na S-40 aberta no sheet de verdade, o leitor de tela começa no título e
 * termina na alça. A alça é irmã do conteúdo no sheet e, por estar no topo, viria primeiro; o
 * `traversalIndex` do grupo do conteúdo a manda para o fim.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ConsentSheetTraversalTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun showSheet(): SemanticsNode {
        composeRule.setContent {
            MoonglishTheme { ConsentSheet(onAccept = {}, onDecline = {}, onOpenPrivacyPolicy = {}, onDismiss = {}) }
        }
        return composeRule.onNodeWithTag(ConsentTestTags.SHEET, useUnmergedTree = true).fetchSemanticsNode()
    }

    @Test
    fun contentGroupHasTheSmallestTraversalIndexAndTheHandleComesAfterIt() {
        val sheet = showSheet()
        val title = composeRule.onNodeWithTag(ConsentTestTags.TITLE, useUnmergedTree = true).fetchSemanticsNode()
        val handle = sheet.descendants().single { SemanticsActions.Dismiss in it.config }
        val contentGroup = generateSequence(title.parent) { it.parent }.last { it.isTraversalGroup && sheet.isAncestorOf(it) }

        composeRule
            .onNodeWithTag(ConsentTestTags.TITLE, useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, CONSENT_CONTENT_TRAVERSAL_INDEX))
        // A alça e o grupo do conteúdo são irmãos: é entre eles que o índice decide a ordem.
        assertEquals(handle.parent?.id, contentGroup.parent?.id)
        assertEquals(CONSENT_CONTENT_TRAVERSAL_INDEX, contentGroup.traversalIndex)
        assertTrue("alça depois do conteúdo", handle.traversalIndex > contentGroup.traversalIndex)
        assertTrue("alça acima do conteúdo na tela", handle.boundsInRoot.top < contentGroup.boundsInRoot.top)
    }

    @Test
    fun screenReaderOrderStartsAtTheTitleAndEndsAtTheHandle() {
        val sheet = showSheet()

        val order = screenReaderOrder(sheet)

        val title = context.getString(R.string.analytics_consent_title)
        assertEquals(title, order.first().label())
        assertTrue("a alça é o último foco", SemanticsActions.Dismiss in order.last().config)
        // Depois do título: texto, lista, link, "Agora não", "Aceitar" e a alça.
        val tagged = order.mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
        assertEquals(
            listOf(ConsentTestTags.TITLE, ConsentTestTags.POLICY, ConsentTestTags.DECLINE, ConsentTestTags.ACCEPT),
            tagged,
        )
    }

    private val SemanticsNode.isTraversalGroup: Boolean
        get() = config.getOrNull(SemanticsProperties.IsTraversalGroup) == true

    private val SemanticsNode.traversalIndex: Float
        get() = config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f

    private fun SemanticsNode.descendants(): List<SemanticsNode> = children.flatMap { listOf(it) + it.descendants() }

    private fun SemanticsNode.isAncestorOf(node: SemanticsNode): Boolean = generateSequence(node.parent) { it.parent }.any { it.id == id }

    private fun SemanticsNode.label(): String? =
        config.getOrNull(SemanticsProperties.Text)?.joinToString()
            ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    /** O leitor de tela para em nós que fundem os filhos ou que têm texto próprio. */
    private fun SemanticsNode.isScreenReaderFocusable(): Boolean =
        config.isMergingSemanticsOfDescendants ||
            SemanticsProperties.Text in config ||
            SemanticsProperties.ContentDescription in config

    /**
     * Ordem do leitor de tela como o Compose a monta: dentro de cada grupo de travessia, os nós por
     * posição (de cima para baixo, depois da esquerda para a direita), reordenados de forma estável
     * pelo `traversalIndex`; cada grupo entra inteiro no lugar dele. Nós que fundem os filhos são
     * um foco só.
     */
    private fun screenReaderOrder(root: SemanticsNode): List<SemanticsNode> =
        orderedWithin(root.children).filter { it.isScreenReaderFocusable() }

    private fun orderedWithin(nodes: List<SemanticsNode>): List<SemanticsNode> {
        val candidates = mutableListOf<SemanticsNode>()
        val groups = mutableMapOf<Int, List<SemanticsNode>>()

        fun visit(node: SemanticsNode) {
            if (node.isTraversalGroup || node.isScreenReaderFocusable()) candidates += node
            when {
                node.isTraversalGroup -> groups[node.id] = orderedWithin(node.children)
                !node.config.isMergingSemanticsOfDescendants -> node.children.forEach(::visit)
            }
        }
        nodes.forEach(::visit)

        return candidates
            .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
            .sortedBy { it.traversalIndex }
            .flatMap { listOf(it) + groups[it.id].orEmpty() }
    }
}
