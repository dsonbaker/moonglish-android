package com.moonglish.app.feature.update

import android.content.Context
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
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
 * S-28 Atualização obrigatória na tela (telas da loja 05, critério C2; estados.md, seção 10; textos.md, S-28): o Lumi
 * neutro decorativo, o título como cabeçalho, o texto e um só "Atualizar", que tenta a atualização imediata da Play, a
 * página do app pelo app da Play e a mesma página no navegador, nessa ordem; sem nenhuma, `update_error` como alerta e o
 * mesmo botão tenta de novo. O voltar do sistema não volta ao app. Alvo de 48 dp e fonte a 200% sem corte.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
// Texto medido de verdade: sem o modo nativo, o Robolectric mede as letras com largura quase zero.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ForceUpdateScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int) = context.getString(id)

    private val play = FakePlayUpdates()
    private var backs = 0

    private val market get() = ForceUpdateOpener.marketUri(context.packageName)
    private val web get() = ForceUpdateOpener.webUri(context.packageName)

    private fun show(
        fontScale: Float = 1f,
        mustUpdate: () -> Boolean = { true },
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    ForceUpdateGate(mustUpdate = mustUpdate(), updates = play, onBack = { backs++ }) {
                        Box(Modifier.testTag(APP_CONTENT))
                    }
                }
            }
        }
    }

    private fun tapUpdate() {
        composeRule.onNodeWithTag(ForceUpdateTestTags.BUTTON).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun showsLumiTitleBodyAndASingleUpdateButtonWithNoWayBack() {
        show()

        composeRule.onNodeWithTag(ForceUpdateTestTags.LUMI).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.update_title)) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.update_body)).assertIsDisplayed()
        composeRule
            .onNodeWithTag(ForceUpdateTestTags.BUTTON)
            .assertIsDisplayed()
            .assert(hasText(text(R.string.update_button)))
        // Um botão só: nada de "Agora não" nem voltar na tela.
        assertEquals(1, composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size)
        composeRule.onNodeWithTag(ForceUpdateTestTags.ERROR).assertDoesNotExist()
        composeRule.onNodeWithTag(APP_CONTENT).assertDoesNotExist()
    }

    @Test
    fun talkBackReadsTheTitleAsHeadingThenTheBodyAndTheButtonAndSkipsTheDecorativeLumi() {
        show()

        val screen = composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).fetchSemanticsNode()
        assertEquals(text(R.string.update_title), screen.config.getOrNull(SemanticsProperties.PaneTitle))
        assertEquals(
            listOf(text(R.string.update_title), text(R.string.update_body), text(R.string.update_button)),
            readingOrder(screen).map { it.label() },
        )
        composeRule
            .onNodeWithTag(ForceUpdateTestTags.TITLE)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        // O Lumi é decorativo: sem nome nem papel de imagem, fora do caminho do leitor de tela.
        val lumi = composeRule.onNodeWithTag(ForceUpdateTestTags.LUMI).fetchSemanticsNode()
        assertEquals(null, lumi.config.getOrNull(SemanticsProperties.ContentDescription))
        assertEquals(null, lumi.config.getOrNull(SemanticsProperties.Role))
    }

    @Test
    fun withInAppUpdatesTheButtonOpensTheImmediateUpdateOnly() {
        play.inAppUpdates = true
        show()

        tapUpdate()

        assertEquals(1, play.immediateRequests)
        assertEquals(emptyList<String>(), play.openedPages)
        composeRule.onNodeWithTag(ForceUpdateTestTags.ERROR).assertDoesNotExist()
        // A tela da Play abre por cima; fechada sem atualizar, a S-28 continua ali, sem erro.
        composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertIsDisplayed()
    }

    @Test
    fun withoutInAppUpdatesTheButtonOpensTheAppPageInThePlayApp() {
        play.inAppUpdates = false
        play.pagesThatOpen += market
        show()

        tapUpdate()

        assertEquals(1, play.immediateRequests)
        assertEquals(listOf(market), play.openedPages)
        assertEquals("market://details?id=${context.packageName}", market)
        composeRule.onNodeWithTag(ForceUpdateTestTags.ERROR).assertDoesNotExist()
    }

    @Test
    fun withoutThePlayAppTheButtonOpensThePlayPageOnTheWeb() {
        play.inAppUpdates = false
        play.pagesThatOpen += web
        show()

        tapUpdate()

        assertEquals(listOf(market, web), play.openedPages)
        assertEquals("https://play.google.com/store/apps/details?id=${context.packageName}", web)
        composeRule.onNodeWithTag(ForceUpdateTestTags.ERROR).assertDoesNotExist()
    }

    @Test
    fun whenNothingOpensTheErrorIsAnAlertAboveTheButtonAndTheSameButtonTriesAgain() {
        play.inAppUpdates = false
        show()

        tapUpdate()

        composeRule.onNodeWithTag(ForceUpdateTestTags.ERROR).performScrollTo().assertIsDisplayed()
        alert(text(R.string.update_error))
        val banner = composeRule.onNodeWithTag(ForceUpdateTestTags.ERROR).fetchSemanticsNode()
        val button = composeRule.onNodeWithTag(ForceUpdateTestTags.BUTTON).fetchSemanticsNode()
        assertTrue("a faixa fica acima do botão", banner.boundsInRoot.bottom <= button.boundsInRoot.top)
        // O botão continua "Atualizar".
        composeRule.onNodeWithTag(ForceUpdateTestTags.BUTTON).assert(hasText(text(R.string.update_button)))

        // De novo sem nada: a faixa volta (um nó novo, lido de novo pelo TalkBack).
        tapUpdate()
        assertEquals(2, play.immediateRequests)
        alert(text(R.string.update_error))

        // A Play voltou: o mesmo botão abre e a faixa sai.
        play.inAppUpdates = true
        tapUpdate()
        assertEquals(3, play.immediateRequests)
        composeRule.onNodeWithTag(ForceUpdateTestTags.ERROR).assertDoesNotExist()
    }

    @Test
    fun aSecondTapWhileThePlayIsOpeningDoesNotOpenItTwice() {
        play.inAppUpdates = true
        play.gate = CompletableDeferred()
        show()

        tapUpdate()
        tapUpdate()
        assertEquals(1, play.immediateRequests)

        play.gate?.complete(Unit)
        composeRule.waitForIdle()
        tapUpdate()
        assertEquals(2, play.immediateRequests)
    }

    @Test
    fun theSystemBackSendsTheAppToTheBackgroundAndNeverBackIntoTheApp() {
        show()

        // A tecla voltar do sistema na janela da Activity, como o aparelho manda.
        composeRule.runOnUiThread {
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        composeRule.waitForIdle()

        assertEquals(1, backs)
        assertFalse(composeRule.activity.isFinishing)
        composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(APP_CONTENT).assertDoesNotExist()
    }

    @Test
    fun theScreenCoversTheAppOnlyWhileTheVersionMustBeUpdated() {
        var mustUpdate by mutableStateOf(false)
        show(mustUpdate = { mustUpdate })
        composeRule.onNodeWithTag(APP_CONTENT).assertExists()
        composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertDoesNotExist()

        mustUpdate = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(APP_CONTENT).assertDoesNotExist()

        // Uma resposta nova diz que a versão está em dia: o app volta.
        mustUpdate = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(APP_CONTENT).assertExists()
        composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertDoesNotExist()
    }

    @Test
    fun whenTheScreenLeavesTheAppComesBackWithItsSavedState() {
        // A casca guarda a aba e as pilhas em `rememberSaveable`; aqui, um número no lugar delas.
        var mustUpdate by mutableStateOf(false)
        var chooseTab: (Int) -> Unit = {}
        composeRule.setContent {
            MoonglishTheme {
                ForceUpdateGate(mustUpdate = mustUpdate, updates = play, onBack = {}) {
                    var tab by rememberSaveable { mutableIntStateOf(0) }
                    chooseTab = { tab = it }
                    Box(Modifier.testTag(APP_CONTENT).semantics { stateDescription = tab.toString() })
                }
            }
        }
        // O aluno troca de aba.
        composeRule.runOnIdle { chooseTab(SAVED_TAB) }
        composeRule
            .onNodeWithTag(APP_CONTENT)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, SAVED_TAB.toString()))

        mustUpdate = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(APP_CONTENT).assertDoesNotExist()

        mustUpdate = false
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag(APP_CONTENT)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, SAVED_TAB.toString()))
    }

    @Test
    fun theUpdateButtonIsAtLeast48dp() {
        show()

        composeRule
            .onNodeWithTag(ForceUpdateTestTags.BUTTON)
            .performScrollTo()
            .assertHeightIsAtLeast(MoonglishSize.touchMin)
        val button = composeRule.onNodeWithTag(ForceUpdateTestTags.BUTTON).fetchSemanticsNode()
        val minPx = with(composeRule.density) { MoonglishSize.touchMin.toPx() }
        assertTrue(button.boundsInRoot.width >= minPx)
    }

    @Test
    fun at200PercentFontNothingIsCutAndTheButtonComesAfterTheText() {
        play.inAppUpdates = false
        show(fontScale = 2f)
        tapUpdate()

        val screen = composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN, useUnmergedTree = true).fetchSemanticsNode()
        val texts = screen.descendants().filter { SemanticsActions.GetTextLayoutResult in it.config }
        // Título, texto, faixa de erro e o texto do botão.
        assertTrue("textos medidos: ${texts.size}", texts.size >= 4)
        val screenWidth = screen.boundsInRoot.right
        texts.forEach { node ->
            val layout = node.textLayout()
            val label = node.config.getOrNull(SemanticsProperties.Text)
            assertFalse("$label cortado embaixo", layout.didOverflowHeight)
            (0 until layout.lineCount).forEach { line ->
                assertFalse("$label com reticências", layout.isLineEllipsized(line))
                // Nenhuma linha mais larga que o espaço do texto (o didOverflowWidth não serve com texto centralizado).
                assertTrue("$label cortado do lado", layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 0.5f)
            }
            assertTrue("$label passa da largura", node.boundsInRoot.right <= screenWidth)
        }
        // A 200% o texto quebra em várias linhas em vez de encolher.
        val body = texts.single { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() == text(R.string.update_body) }
        assertTrue(body.textLayout().lineCount > 3)
        // Tudo alcançável rolando, com o botão depois do texto e da faixa.
        composeRule.onNodeWithTag(ForceUpdateTestTags.BUTTON).performScrollTo().assertIsDisplayed()
        val bodyNode = composeRule.onNodeWithTag(ForceUpdateTestTags.BODY).fetchSemanticsNode()
        val error = composeRule.onNodeWithTag(ForceUpdateTestTags.ERROR).fetchSemanticsNode()
        val button = composeRule.onNodeWithTag(ForceUpdateTestTags.BUTTON).fetchSemanticsNode()
        assertTrue("a faixa vem depois do texto", error.boundsInRoot.top >= bodyNode.boundsInRoot.bottom)
        assertTrue("o botão vem depois da faixa", button.boundsInRoot.top >= error.boundsInRoot.bottom)
        composeRule.onNodeWithTag(ForceUpdateTestTags.TITLE).performScrollTo().assertIsDisplayed()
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

    /** Os focos do leitor de tela (nós com texto ou nome próprio), de cima para baixo. */
    private fun readingOrder(root: SemanticsNode): List<SemanticsNode> =
        root
            .descendants()
            .filter { SemanticsProperties.Text in it.config || SemanticsProperties.ContentDescription in it.config }
            .sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left }))

    private companion object {
        const val APP_CONTENT = "app_content"
        const val SAVED_TAB = 3
    }
}

/** A Play em memória: se o In-App Updates abre, que páginas abrem e o que foi pedido. */
class FakePlayUpdates : PlayUpdates {
    var inAppUpdates = false
    val pagesThatOpen = mutableSetOf<String>()
    var immediateRequests = 0
    val openedPages = mutableListOf<String>()
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun startImmediateUpdate(): Boolean {
        immediateRequests++
        gate?.await()
        return inAppUpdates
    }

    override fun openStorePage(uri: String): Boolean {
        openedPages += uri
        return uri in pagesThatOpen
    }
}
