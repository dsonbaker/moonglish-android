package com.moonglish.app.feature.account

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.AppRestarter
import com.moonglish.app.R
import com.moonglish.app.data.account.AccountDeletion
import com.moonglish.app.data.account.AccountDeletionResult
import com.moonglish.app.data.account.LocalDataWiper
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * S-27 Excluir conta e dados na tela (estados.md seção 9, textos.md, spec H1 e P1): a explicação com os textos da
 * spec, a confirmação explícita antes de qualquer pedido, o botão travado enquanto exclui, o erro e a falta de rede sem
 * nada apagado, a ordem do TalkBack, os alvos de 48 dp e a fonte a 200% sem corte.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
// Texto medido de verdade: sem o modo nativo, o Robolectric mede as letras com largura quase zero.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DeleteAccountScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int) = context.getString(id)

    private var requests = 0
    private val results = ArrayDeque<AccountDeletionResult>()
    private var gate: CompletableDeferred<Unit>? = null
    private val wiped = mutableListOf<String>()

    private val deletion =
        AccountDeletion {
            requests++
            gate?.await()
            results.removeFirstOrNull() ?: AccountDeletionResult.Deleted
        }

    private fun show(fontScale: Float = 1f): DeleteAccountViewModel {
        val vm =
            DeleteAccountViewModel(
                deletion = deletion,
                wipe = LocalDataWiper { wiped += "wipe" },
                restarter = AppRestarter { wiped += "restart" },
            )
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    val state by vm.uiState.collectAsStateWithLifecycle()
                    DeleteAccountScreen(
                        state = state,
                        onBack = { vm.onLeave() },
                        onDeleteClick = vm::onDeleteClick,
                        onConfirm = vm::onConfirm,
                        onCancel = vm::onCancel,
                    )
                }
            }
        }
        return vm
    }

    private val explanation
        get() =
            listOf(
                R.string.delete_intro,
                R.string.delete_item_progress,
                R.string.delete_item_answers,
                R.string.delete_item_support,
                R.string.delete_item_device,
                R.string.delete_item_analytics,
                R.string.delete_immediate,
                R.string.delete_restart,
                R.string.delete_reports,
            ).map(::text)

    @Test
    fun explainsWhatIsDeletedThatItIsImmediateAndReportsStayUnlinked() {
        show()

        composeRule.onNode(hasText(text(R.string.delete_title)) and isHeading()).assertIsDisplayed()
        explanation.forEach { line -> composeRule.onNodeWithText(line).performScrollTo().assertIsDisplayed() }
        composeRule
            .onNodeWithTag(DeleteAccountTestTags.BUTTON)
            .performScrollTo()
            .assert(hasText(text(R.string.delete_button)))
            .assertIsEnabled()
        // Sem Lumi e sem nada que convença a ficar: só texto e o botão.
        composeRule.onNodeWithTag(DeleteAccountTestTags.ERROR).assertDoesNotExist()
    }

    @Test
    fun talkBackReadsTitleExplanationListAndButtonInOrder() {
        show()

        val order = readingOrder(composeRule.onNodeWithTag(DeleteAccountTestTags.SCREEN).fetchSemanticsNode())

        assertEquals(
            listOf(text(R.string.delete_back_a11y), text(R.string.delete_title)) + explanation + text(R.string.delete_button),
            order.map { it.label() },
        )
        // A ordem do leitor segue a posição na tela, de cima para baixo.
        assertEquals(order.map { it.boundsInRoot.top }.sorted(), order.map { it.boundsInRoot.top })
        // O título é cabeçalho e título do painel.
        composeRule
            .onNode(hasText(text(R.string.delete_title)) and isHeading())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, text(R.string.delete_title)))
        // A lista é lida como lista de 5 itens.
        composeRule
            .onNodeWithTag(DeleteAccountTestTags.ITEMS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.CollectionInfo, CollectionInfo(rowCount = 5, columnCount = 1)))
    }

    @Test
    fun theButtonOnlyOpensTheConfirmationAndCancelDeletesNothing() {
        show()

        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).performScrollTo().performClick()

        composeRule.onNodeWithText(text(R.string.delete_confirm_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.delete_confirm_body)).assertIsDisplayed()
        assertEquals(0, requests)

        composeRule.onNodeWithTag(DeleteAccountTestTags.CANCEL).performClick()

        composeRule.onNodeWithTag(DeleteAccountTestTags.DIALOG).assertDoesNotExist()
        assertEquals(0, requests)
        assertEquals(emptyList<String>(), wiped)
    }

    @Test
    fun theDialogReadsTitleBodyCancelAndDeleteAndItsButtonsAre48dp() {
        show()
        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).performScrollTo().performClick()

        composeRule
            .onNodeWithText(text(R.string.delete_confirm_title))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        val dialog = composeRule.onNodeWithTag(DeleteAccountTestTags.DIALOG).fetchSemanticsNode()
        assertEquals(
            listOf(
                text(R.string.delete_confirm_title),
                text(R.string.delete_confirm_body),
                text(R.string.delete_confirm_cancel),
                text(R.string.delete_confirm_action),
            ),
            readingOrder(dialog).map { it.label() },
        )
        listOf(DeleteAccountTestTags.CANCEL, DeleteAccountTestTags.CONFIRM).forEach { tag ->
            composeRule
                .onNodeWithTag(tag)
                .assertHeightIsAtLeast(MoonglishSize.touchMin)
                .assertWidthIsAtLeast(MoonglishSize.touchMin)
        }
    }

    @Test
    fun confirmingLocksTheButtonAndTheBackWhileDeleting() {
        gate = CompletableDeferred()
        show()
        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).performScrollTo().performClick()

        composeRule.onNodeWithTag(DeleteAccountTestTags.CONFIRM).performClick()

        assertEquals(1, requests)
        composeRule.onNodeWithTag(DeleteAccountTestTags.DIALOG).assertDoesNotExist()
        composeRule
            .onNodeWithTag(DeleteAccountTestTags.BUTTON)
            .assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.delete_deleting_a11y))))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assert(hasText(text(R.string.delete_deleting)))
        composeRule.onNodeWithTag(DeleteAccountTestTags.BACK).assertIsNotEnabled()
        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).performClick()
        assertEquals(1, requests)

        gate?.complete(Unit)
        composeRule.waitForIdle()

        assertEquals(listOf("wipe", "restart"), wiped)
    }

    @Test
    fun serverErrorSaysNothingWasDeletedAsAnAlertAndRetryDeletesWithoutAnotherDialog() {
        results += AccountDeletionResult.Failed(offline = false)
        show()
        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).performScrollTo().performClick()
        composeRule.onNodeWithTag(DeleteAccountTestTags.CONFIRM).performClick()

        composeRule.onNodeWithTag(DeleteAccountTestTags.ERROR).performScrollTo().assertIsDisplayed()
        alert(text(R.string.delete_error))
        assertEquals(emptyList<String>(), wiped)
        composeRule
            .onNodeWithTag(DeleteAccountTestTags.BUTTON)
            .assert(hasText(text(R.string.common_retry)))
            .performClick()

        composeRule.onNodeWithTag(DeleteAccountTestTags.DIALOG).assertDoesNotExist()
        assertEquals(2, requests)
        assertEquals(listOf("wipe", "restart"), wiped)
    }

    @Test
    fun withoutInternetTheScreenSaysSoAndNothingIsDeleted() {
        results += AccountDeletionResult.Failed(offline = true)
        show()
        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).performScrollTo().performClick()
        composeRule.onNodeWithTag(DeleteAccountTestTags.CONFIRM).performClick()

        alert(text(R.string.delete_offline))
        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).assert(hasText(text(R.string.common_retry))).assertIsEnabled()
        composeRule.onNodeWithTag(DeleteAccountTestTags.BACK).assertIsEnabled()
        assertEquals(emptyList<String>(), wiped)
    }

    @Test
    fun backAndButtonAreAtLeast48dp() {
        show()

        composeRule
            .onNodeWithTag(DeleteAccountTestTags.BACK)
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
            .assertWidthIsAtLeast(MoonglishSize.touchMin)
        composeRule
            .onNodeWithTag(DeleteAccountTestTags.BUTTON)
            .performScrollTo()
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
    }

    @Test
    fun at200PercentFontNothingIsCutAndTheButtonComesAfterTheText() {
        show(fontScale = 2f)

        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).performScrollTo()
        // Cada texto no nó dele (a árvore sem fusão), como o botão e as linhas da lista o desenham.
        val screen = composeRule.onNodeWithTag(DeleteAccountTestTags.SCREEN, useUnmergedTree = true).fetchSemanticsNode()
        val texts = screen.descendants().filter { SemanticsActions.GetTextLayoutResult in it.config }
        assertTrue("textos medidos", texts.size >= explanation.size)
        val screenWidth = screen.boundsInRoot.right
        texts.forEach { node ->
            val layout = node.textLayout()
            val label = node.config.getOrNull(SemanticsProperties.Text)
            // Sem corte: não passa da altura dada, nenhuma linha termina em reticências e o texto cabe na largura da tela.
            assertFalse("$label cortado embaixo", layout.didOverflowHeight)
            (0 until layout.lineCount).forEach { line -> assertFalse("$label com reticências", layout.isLineEllipsized(line)) }
            assertTrue("$label passa da largura", node.boundsInRoot.right <= screenWidth)
        }
        // A 200% os textos quebram em várias linhas em vez de encolher.
        val immediate = texts.single { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() == text(R.string.delete_immediate) }
        assertTrue(immediate.textLayout().lineCount > 2)
        composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).performScrollTo().assertIsDisplayed()
        val reports = composeRule.onNodeWithText(text(R.string.delete_reports)).fetchSemanticsNode()
        val button = composeRule.onNodeWithTag(DeleteAccountTestTags.BUTTON).fetchSemanticsNode()
        assertTrue("o botão vem depois do texto", button.boundsInRoot.top >= reports.boundsInRoot.bottom)
    }

    /** A faixa com [message] é região viva assertiva: o TalkBack a lê como alerta. */
    private fun alert(message: String) {
        val matcher =
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive) and
                (hasText(message) or hasAnyDescendant(hasText(message)))
        assertEquals(1, composeRule.onAllNodes(matcher).fetchSemanticsNodes().size)
    }

    private fun SemanticsNode.descendants(): List<SemanticsNode> = children.flatMap { listOf(it) + it.descendants() }

    private fun SemanticsNode.textLayout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    private fun SemanticsNode.label(): String? =
        config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: config.getOrNull(SemanticsProperties.Text)?.joinToString()

    /**
     * Os focos do leitor de tela (nós com texto ou nome próprio), na ordem em que o Compose os entrega a ele sem grupos
     * de travessia nem `traversalIndex`: de cima para baixo e, na mesma altura, da esquerda para a direita.
     */
    private fun readingOrder(root: SemanticsNode): List<SemanticsNode> =
        root
            .descendants()
            .filter { SemanticsProperties.Text in it.config || SemanticsProperties.ContentDescription in it.config }
            .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))
}
