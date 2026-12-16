package com.moonglish.app.feature.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.analytics.WidgetEvents
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.account.AccountScreen
import com.moonglish.app.widget.AndroidHomeWidgets
import com.moonglish.app.widget.MoonglishMediumWidgetProvider
import com.moonglish.app.widget.MoonglishWidgetProvider
import com.moonglish.app.widget.WidgetHarness
import com.moonglish.app.widget.WidgetPinned
import com.moonglish.app.widget.WidgetPinnedReceiver
import com.moonglish.app.widget.WidgetProviders
import com.moonglish.app.widget.WidgetSize
import com.moonglish.app.widget.WidgetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Ticket 02 da feature adicionar-widget, critério C2 (H1 e H2): a folha S-42 abre pela linha "Widget na tela inicial"
 * da Conta, com as prévias dos dois tamanhos (a meta e a sequência de agora) e um botão por tamanho, que abre o pedido
 * do sistema com o provedor daquele tamanho. A confirmação só aparece quando o sistema avisa que o widget entrou;
 * cancelar não muda nada. Sem o pedido na launcher, o passo a passo no lugar dos botões. A linha da Conta diz "Já está
 * na sua tela inicial" quando há widget e continua abrindo a folha.
 *
 * Os casos "de ponta a ponta" usam o `AppWidgetManager` do Robolectric, que põe o widget e envia o aviso como a launcher.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "pt-rBR-w411dp-h891dp")
class AddWidgetSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app = context as MoonglishApplication

    private fun text(id: Int): String = context.getString(id)

    /** A Conta e a folha ligadas ao [rig], como na casca do app. */
    private fun showAccount(rig: AddWidgetRig) {
        composeRule.setContent {
            val ui by rig.viewModel.uiState.collectAsStateWithLifecycle()
            MoonglishTheme {
                AccountScreen(
                    dailyGoal = 3,
                    onDailyGoalChange = {},
                    analyticsEnabled = false,
                    onAnalyticsToggle = {},
                    onOpenPrivacyPolicy = null,
                    widgetOnScreen = ui.hasWidget,
                    onOpenWidget = { rig.viewModel.openSheet(WidgetOrigin.ACCOUNT) },
                )
                ui.sheet?.let { sheet ->
                    AddWidgetSheet(
                        sheet = sheet,
                        hasWidget = ui.hasWidget,
                        onAdd = rig.viewModel::onAdd,
                        onDismiss = rig.viewModel::onSheetDismiss,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun openFromAccount() {
        composeRule.onNodeWithTag(AddWidgetTestTags.ACCOUNT_ROW).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)

    private fun exists(tag: String): Boolean = composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private fun previewSaying(
        size: WidgetSize,
        sentence: String,
    ) = node(WidgetPreviewTestTags.preview(size))
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(sentence)))
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image))

    /** O app de verdade pedindo ao `AppWidgetManager` do Robolectric, que põe o widget e avisa o app como a launcher. */
    private fun systemRig(pinSupported: Boolean = true): AddWidgetRig {
        WidgetHarness.widgets(context).setRequestPinAppWidgetSupported(pinSupported)
        return AddWidgetRig(system = AndroidHomeWidgets(context), pinnedFlow = app.container.widgetPins.pinned)
    }

    private fun assertPreviewsAtRealSize() {
        val resources = context.resources
        val density = resources.displayMetrics.density
        val height = resources.getDimension(R.dimen.add_widget_preview_height) / density
        mapOf(
            WidgetSize.SMALL to R.dimen.add_widget_preview_small_width,
            WidgetSize.MEDIUM to R.dimen.add_widget_preview_medium_width,
        ).forEach { (size, width) ->
            val bounds = node(WidgetPreviewTestTags.preview(size)).performScrollTo().getUnclippedBoundsInRoot()
            assertEquals("largura da prévia $size", resources.getDimension(width) / density, (bounds.right - bounds.left).value, 1f)
            assertEquals("altura da prévia $size", height, (bounds.bottom - bounds.top).value, 1f)
        }
    }

    private fun idsOf(provider: Class<*>): Set<Int> =
        AppWidgetManager
            .getInstance(context)
            .getAppWidgetIds(ComponentName(context, provider))
            .toSet()

    // H1: a folha pela Conta, com as duas prévias

    @Test
    fun theAccountRowOpensTheSheetWithBothPreviewsOfTodaysGoalAndStreakAndOneButtonEach() {
        val rig = AddWidgetRig()
        showAccount(rig)

        node(AddWidgetTestTags.ACCOUNT_ROW).assert(hasText(text(R.string.account_widget_off)))
        openFromAccount()

        node(AddWidgetTestTags.SHEET).assertExists()
        node(AddWidgetTestTags.CHOOSE).assertExists()
        node(AddWidgetTestTags.BODY).assert(hasText(text(R.string.widget_add_body)))
        previewSaying(WidgetSize.SMALL, "Prévia do widget pequeno. Meta de hoje: 1 de 3 lições.")
        previewSaying(WidgetSize.MEDIUM, "Prévia do widget médio. Meta de hoje: 1 de 3 lições. Sequência de 5 dias.")
        // Cada prévia no palco dela, uma embaixo da outra (P1, P2).
        assertPreviewsAtRealSize()
        val small = node(WidgetPreviewTestTags.stage(WidgetSize.SMALL)).getUnclippedBoundsInRoot()
        val medium = node(WidgetPreviewTestTags.stage(WidgetSize.MEDIUM)).getUnclippedBoundsInRoot()
        assertTrue(medium.top > small.bottom)
        WidgetSize.entries.forEach { size ->
            val label = if (size == WidgetSize.SMALL) R.string.widget_add_small_button_a11y else R.string.widget_add_medium_button_a11y
            node(AddWidgetTestTags.addButton(size))
                .performScrollTo()
                .assertHeightIsAtLeast(MoonglishSize.touchMin)
                .assert(hasContentDescription(text(label)))
        }
        // O nome de cada tamanho é cabeçalho do bloco.
        composeRule
            .onNode(
                hasText(text(R.string.widget_add_small_title)) and isHeading() and
                    hasAnyAncestor(hasTestTag(AddWidgetTestTags.block(WidgetSize.SMALL))),
            ).assertExists()
    }

    @Test
    fun aNewLearnerSeesZeroOfThreeAndNoStreakLineLikeTheWidget() {
        val rig = AddWidgetRig(preview = WidgetState.Goal(done = 0, goal = 3, met = false, streak = 0))
        showAccount(rig)
        openFromAccount()

        previewSaying(WidgetSize.SMALL, "Prévia do widget pequeno. Meta de hoje: 0 de 3 lições.")
        // Sem a sequência na leitura, como no widget de 0 dias.
        previewSaying(WidgetSize.MEDIUM, "Prévia do widget médio. Meta de hoje: 0 de 3 lições.")
    }

    // H2: o pedido do sistema

    @Test
    fun eachButtonAsksTheSystemForItsOwnProviderAndTheSecondQuickTapOpensNothingMore() {
        val rig = AddWidgetRig()
        showAccount(rig)
        openFromAccount()

        node(AddWidgetTestTags.addButton(WidgetSize.SMALL)).performScrollTo().performClick()
        node(AddWidgetTestTags.addButton(WidgetSize.SMALL)).performClick()
        composeRule.waitForIdle()
        assertEquals("dois toques, um pedido", listOf(WidgetSize.SMALL), rig.widgets.requests)

        rig.uptime += AddWidgetViewModel.REPEAT_GUARD_MILLIS
        node(AddWidgetTestTags.addButton(WidgetSize.MEDIUM)).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(WidgetSize.SMALL, WidgetSize.MEDIUM), rig.widgets.requests)

        // Cada tamanho é o widget do provedor dele.
        assertEquals(MoonglishWidgetProvider::class.java.name, WidgetProviders.componentFor(context, WidgetSize.SMALL).className)
        assertEquals(MoonglishMediumWidgetProvider::class.java.name, WidgetProviders.componentFor(context, WidgetSize.MEDIUM).className)
        // O evento de cada pedido, só com a origem e o tamanho.
        assertEquals(
            listOf(
                WidgetEvents.WIDGET_PIN_REQUESTED to mapOf("origem" to "conta", "tamanho" to "pequeno"),
                WidgetEvents.WIDGET_PIN_REQUESTED to mapOf("origem" to "conta", "tamanho" to "medio"),
            ),
            rig.captured,
        )
    }

    @Test
    fun cancellingTheSystemRequestChangesNothingAndTheSheetStaysOpen() {
        val rig = AddWidgetRig()
        showAccount(rig)
        openFromAccount()

        // O pedido abre e o aluno cancela: a launcher não avisa nada.
        node(AddWidgetTestTags.addButton(WidgetSize.MEDIUM)).performScrollTo().performClick()
        composeRule.waitForIdle()

        node(AddWidgetTestTags.CHOOSE).assertExists()
        assertFalse(exists(AddWidgetTestTags.DONE))
        node(AddWidgetTestTags.ACCOUNT_ROW).assert(hasText(text(R.string.account_widget_off)))
    }

    @Test
    fun theSmallButtonPutsTheSmallWidgetAndTheConfirmationComesOnlyWhenTheSystemSaysSo() {
        val rig = systemRig()
        showAccount(rig)
        openFromAccount()
        assertFalse(exists(AddWidgetTestTags.DONE))

        node(AddWidgetTestTags.addButton(WidgetSize.SMALL)).performScrollTo().performClick()
        composeRule.waitForIdle()

        // O sistema pôs o "Meta de hoje", não o médio, e avisou o app pelo PendingIntent do próprio app.
        assertEquals(1, idsOf(MoonglishWidgetProvider::class.java).size)
        assertEquals(emptySet<Int>(), idsOf(MoonglishMediumWidgetProvider::class.java))
        node(AddWidgetTestTags.DONE).assertExists()
        node(AddWidgetTestTags.DONE_TITLE).assert(hasText(text(R.string.widget_add_done_title))).assert(isHeading())
        composeRule.onNode(hasText(text(R.string.widget_add_done_small))).assertExists()
        assertEquals(listOf(WidgetEvents.WIDGET_PIN_REQUESTED to mapOf("origem" to "conta", "tamanho" to "pequeno")), rig.captured)

        // "Fechar" volta à Conta, que agora diz que o widget está na tela.
        node(AddWidgetTestTags.DONE_CLOSE).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertFalse(exists(AddWidgetTestTags.SHEET))
        node(AddWidgetTestTags.ACCOUNT_ROW).assert(hasText(text(R.string.account_widget_on)))
    }

    @Test
    fun theMediumButtonPutsTheMediumWidget() {
        val rig = systemRig()
        showAccount(rig)
        openFromAccount()

        node(AddWidgetTestTags.addButton(WidgetSize.MEDIUM)).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(emptySet<Int>(), idsOf(MoonglishWidgetProvider::class.java))
        assertEquals(1, idsOf(MoonglishMediumWidgetProvider::class.java).size)
        composeRule.onNode(hasText(text(R.string.widget_add_done_medium))).assertExists()
    }

    @Test
    fun theSystemCallbackIsAnImmutableIntentToTheAppsOwnReceiverWithTheSize() {
        val callback = shadowOf(WidgetPinned.callback(context, WidgetSize.MEDIUM))
        val intent = callback.savedIntent

        assertTrue(callback.isBroadcast)
        assertTrue("imutável", callback.flags and android.app.PendingIntent.FLAG_IMMUTABLE != 0)
        assertEquals(WidgetPinnedReceiver::class.java.name, intent.component?.className)
        assertEquals(WidgetSize.MEDIUM, WidgetPinned.sizeFrom(intent))
        // Outra coisa que chegue ao recebedor não vira confirmação.
        assertEquals(null, WidgetPinned.sizeFrom(android.content.Intent("outra").putExtra(WidgetPinned.EXTRA_SIZE, "MEDIUM")))
    }

    @Test
    fun withoutTheSystemRequestTheSheetShowsTheStepsAndBothSizesWithoutButtons() {
        val rig = AddWidgetRig(widgets = FakeHomeWidgets(supported = false))
        showAccount(rig)
        openFromAccount()

        node(AddWidgetTestTags.STEPS).assertExists()
        listOf(R.string.widget_add_steps_title, R.string.widget_add_sizes_label).forEach { heading ->
            composeRule.onNode(hasText(text(heading)) and isHeading()).assertExists()
        }
        listOf(R.string.widget_add_steps_body, R.string.widget_add_step_1, R.string.widget_add_step_2, R.string.widget_add_step_3).forEach {
            composeRule.onNode(hasText(text(it)), useUnmergedTree = true).assertExists()
        }
        // Os passos como lista: "2 de 3" pelo leitor de tela.
        composeRule
            .onNode(
                hasText(text(R.string.widget_add_step_2)) and
                    SemanticsMatcher("passo 2 de 3") { it.config.getOrNull(SemanticsProperties.CollectionItemInfo)?.rowIndex == 1 },
            ).assertExists()
        WidgetSize.entries.forEach { size ->
            node(WidgetPreviewTestTags.preview(size)).assertExists()
            assertFalse("sem botão de adicionar", exists(AddWidgetTestTags.addButton(size)))
        }
        assertTrue(rig.widgets.requests.isEmpty())
    }

    @Test
    fun whenTheSystemRefusesTheRequestTheSheetFallsBackToTheSteps() {
        val rig = AddWidgetRig(widgets = FakeHomeWidgets(opens = false))
        showAccount(rig)
        openFromAccount()

        node(AddWidgetTestTags.addButton(WidgetSize.SMALL)).performScrollTo().performClick()
        composeRule.waitForIdle()

        node(AddWidgetTestTags.STEPS).assertExists()
        assertTrue("o pedido não abriu: nenhum evento", rig.captured.isEmpty())
    }

    // A linha da Conta com widget

    @Test
    fun withAWidgetOnScreenTheRowSaysSoAndStillLetsAddAnother() {
        WidgetHarness.addWidget(context, WidgetSize.MEDIUM)
        val rig = systemRig()
        showAccount(rig)

        node(AddWidgetTestTags.ACCOUNT_ROW).assert(hasText(text(R.string.account_widget_on)))
        openFromAccount()

        node(AddWidgetTestTags.BODY).assert(hasText(text(R.string.widget_add_body_has_widget)))
        WidgetSize.entries.forEach { size -> node(AddWidgetTestTags.addButton(size)).assertExists() }
    }

    @Test
    fun theRowGoesBackToTheOffTextWhenTheLastWidgetLeavesAndTheAppComesBack() {
        val id = WidgetHarness.addWidget(context)
        val rig = systemRig()
        showAccount(rig)
        node(AddWidgetTestTags.ACCOUNT_ROW).assert(hasText(text(R.string.account_widget_on)))

        WidgetHarness.removeWidget(context, id)
        composeRule.runOnIdle { rig.viewModel.refresh() }
        composeRule.waitForIdle()

        node(AddWidgetTestTags.ACCOUNT_ROW).assert(hasText(text(R.string.account_widget_off)))
    }

    // Fonte a 200%

    @Test
    fun at200PercentTheButtonsGoBelowFullWidthAndThePreviewsUseTheLargeFontDrawing() {
        // A fonte do sistema (a folha é outra janela: a escala vale para ela como no celular).
        RuntimeEnvironment.setFontScale(2f)
        val rig = AddWidgetRig()
        showAccount(rig)
        openFromAccount()

        WidgetSize.entries.forEach { size ->
            val block = node(AddWidgetTestTags.block(size)).performScrollTo().getUnclippedBoundsInRoot()
            val button =
                node(
                    AddWidgetTestTags.addButton(size),
                ).performScrollTo().assertHeightIsAtLeast(MoonglishSize.touchMin).getUnclippedBoundsInRoot()
            val stage = node(WidgetPreviewTestTags.stage(size)).getUnclippedBoundsInRoot()
            assertEquals("botão na largura toda", (block.right - block.left).value, (button.right - button.left).value, 1f)
            assertTrue("botão embaixo da prévia", button.top > stage.bottom)
        }
        // As prévias seguem no tamanho real do widget (a fonte grande muda o desenho de dentro, não a peça).
        assertPreviewsAtRealSize()
    }
}
