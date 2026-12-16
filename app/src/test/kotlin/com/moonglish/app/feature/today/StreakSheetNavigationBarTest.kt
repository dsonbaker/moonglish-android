package com.moonglish.app.feature.today

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.ProgressSyncState
import com.moonglish.app.data.progress.StreakSummary
import com.moonglish.app.designsystem.component.SheetVisibleBottom
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Ajustes do Galaxy, A3 (O8): com a S-16 meio aberta e a navegação por 3 botões, o fim do conteúdo ("Congelamentos")
 * ficava atrás dos botões do sistema. Aqui o conteúdo da folha fica numa janela de 640 dp, descido como a folha meio
 * aberta, com parte dele abaixo da borda de baixo: o rodapé com "Fechar" sobe até a borda e cobre a faixa da barra de
 * navegação com o fundo da folha; "Fechar" fica inteiro acima dela. Com a folha inteira à vista, o rodapé fica no lugar.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h640dp")
class StreakSheetNavigationBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var composeView: View
    private val sheetBottom = SheetVisibleBottom()

    /**
     * O conteúdo da S-16 na altura dele (até a da janela, como na folha), com o topo [top] abaixo do topo da janela e,
     * se passar da borda de baixo, cortado por ela, como a folha meio aberta.
     */
    private fun show(top: Dp) {
        composeRule.setContent {
            composeView = LocalView.current
            MoonglishTheme {
                Box(Modifier.fillMaxSize().testTag(ROOT)) {
                    StreakSheetContent(
                        summary = StreakSummary(current = 3, longest = 5, freezes = 0),
                        goal = DailyGoalProgress(completed = 1, goal = 3, dayMet = false),
                        status = ProgressSyncState.FRESH,
                        onRetry = {},
                        onClose = {},
                        reducedMotion = true,
                        sheetBottom = sheetBottom,
                        modifier =
                            Modifier
                                .wrapContentHeight(align = Alignment.Top, unbounded = true)
                                .offset(y = top)
                                .heightIn(max = WINDOW_HEIGHT)
                                .testTag(CONTENT),
                    )
                }
            }
        }
        val navigationPx = with(composeRule.density) { NAVIGATION_BAR.roundToPx() }
        composeRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                composeView,
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navigationPx))
                    .build(),
            )
        }
        composeRule.waitForIdle()
    }

    @Test
    fun halfOpenTheFooterCoversTheNavigationBarAndCloseSitsAboveIt() {
        // A folha desce até a metade da janela, e o fim do conteúdo fica abaixo da borda de baixo.
        show(top = WINDOW_HEIGHT / 2)

        val root = composeRule.onNodeWithTag(ROOT).getUnclippedBoundsInRoot()
        val content = composeRule.onNodeWithTag(CONTENT).getUnclippedBoundsInRoot()
        val footer = composeRule.onNodeWithTag(StreakTestTags.SHEET_FOOTER).getUnclippedBoundsInRoot()
        val close = composeRule.onNodeWithTag(StreakTestTags.SHEET_CLOSE).getUnclippedBoundsInRoot()
        assertTrue("parte do conteúdo abaixo da janela (${content.bottom} > ${root.bottom})", content.bottom > root.bottom)

        assertEquals("o rodapé sobe até a borda de baixo da janela", root.bottom.value, footer.bottom.value, DP_TOLERANCE)
        assertTrue(
            "\"Fechar\" acima da barra de navegação (${close.bottom} <= ${root.bottom - NAVIGATION_BAR})",
            close.bottom <= root.bottom - NAVIGATION_BAR,
        )
        // O fundo do rodapé cobre a faixa da barra de navegação: nada do conteúdo à vista atrás dos botões.
        assertTrue("o rodapé cobre a faixa da barra de navegação", footer.top <= root.bottom - NAVIGATION_BAR)
        assertTrue("o rodapé dentro do conteúdo", footer.top >= content.top)
    }

    @Test
    fun fullyOpenTheFooterStaysAtTheEndOfTheContentAboveTheNavigationBar() {
        show(top = 0.dp)

        val root = composeRule.onNodeWithTag(ROOT).getUnclippedBoundsInRoot()
        val content = composeRule.onNodeWithTag(CONTENT).getUnclippedBoundsInRoot()
        val footer = composeRule.onNodeWithTag(StreakTestTags.SHEET_FOOTER).getUnclippedBoundsInRoot()
        val close = composeRule.onNodeWithTag(StreakTestTags.SHEET_CLOSE).getUnclippedBoundsInRoot()
        assertTrue("o conteúdo inteiro na janela", content.bottom <= root.bottom)

        assertEquals("o rodapé no fim do conteúdo, sem subir", content.bottom.value, footer.bottom.value, DP_TOLERANCE)
        assertTrue("\"Fechar\" acima do recuo da barra de navegação", close.bottom <= footer.bottom - NAVIGATION_BAR)
    }

    private companion object {
        const val ROOT = "streak_sheet_test_root"
        const val CONTENT = "streak_sheet_test_content"
        val WINDOW_HEIGHT = 640.dp
        val NAVIGATION_BAR = 48.dp
        const val DP_TOLERANCE = 0.5f
    }
}
