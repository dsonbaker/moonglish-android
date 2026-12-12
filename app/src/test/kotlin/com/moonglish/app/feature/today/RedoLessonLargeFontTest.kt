package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.SubtitleStage
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ticket 05 do Progresso diário, subtarefa e, C2 (bug baixo da 05d): no topo da lição refeita, o selo
 * "Concluída" e o rótulo da etapa aparecem inteiros com a fonte em 200%. Quando os dois não cabem na mesma
 * linha, o rótulo desce para a linha de baixo, com a largura toda, e quebra linha sem cortar; não fica
 * espremido numa coluna estreita ao lado do selo (estados.md do Progresso diário, seção 5; Lição, P39: "o
 * rótulo da etapa quebra linha se faltar espaço, nunca corta com reticências").
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h800dp")
// Texto medido de verdade: sem o modo nativo, o Robolectric mede as letras com largura quase zero.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RedoLessonLargeFontTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val detail = lessonDetail()

    private fun showRedoneLesson(
        stage: SubtitleStage,
        fontScale: Float,
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) {
                MoonglishTheme(darkTheme = true) {
                    LessonPage(
                        // Lição refeita: concluída, com o selo ao lado do rótulo.
                        lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = true),
                        onNext = {},
                        onPrevious = null,
                        detail = LessonDetailState.Loaded(detail),
                        isActive = true,
                        session =
                            LessonStageState(
                                lessonId = detail.id,
                                durationMs = 6_000,
                                clipStatus = ClipStatus.Ready,
                                stage = stage,
                                playing = true,
                                captionOn = stage != SubtitleStage.NONE,
                                started = true,
                            ),
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun badge(): Rect =
        composeRule
            .onNode(hasText(context.getString(R.string.lesson_done_badge)))
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot

    private fun label(hint: Int): Rect =
        composeRule
            .onNodeWithTag(LessonTestTags.STAGE_LABEL)
            .assertIsDisplayed()
            .assert(hasText(context.getString(hint)))
            .fetchSemanticsNode()
            .boundsInRoot

    private fun labelLayout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        composeRule
            .onNodeWithTag(LessonTestTags.STAGE_LABEL)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(results)
        return results.single()
    }

    private fun rootWidth(): Float =
        composeRule
            .onRoot()
            .fetchSemanticsNode()
            .boundsInRoot.width

    private fun assertWholeOnScreen(
        name: String,
        bounds: Rect,
    ) {
        assertTrue("$name começa dentro da tela: $bounds", bounds.left >= 0f && bounds.top >= 0f)
        assertTrue("$name termina dentro da tela: $bounds", bounds.right <= rootWidth())
    }

    /** Com a fonte em 200%, o selo e o rótulo da etapa [stage] ([hint]) aparecem inteiros. */
    private fun assertWholeAt200Percent(
        stage: SubtitleStage,
        hint: Int,
    ) {
        showRedoneLesson(stage, fontScale = 2f)

        val badge = badge()
        val label = label(hint)
        assertWholeOnScreen("o selo", badge)
        assertWholeOnScreen("o rótulo", label)
        // Não cabem lado a lado: o rótulo desce para a linha de baixo, a partir da mesma margem do selo.
        assertTrue("o rótulo ($label) fica abaixo do selo ($badge)", label.top >= badge.bottom)
        assertTrue("o rótulo começa na mesma margem do selo", label.left <= badge.left)
        // Largura útil: mais da metade da tela, e não a coluna estreita que sobrava ao lado do selo.
        assertTrue("o rótulo tem ${label.width} de largura numa tela de ${rootWidth()}", label.width > rootWidth() / 2)
        // Quebra linha, sem reticências nem texto fora da caixa.
        val layout = labelLayout()
        assertFalse("o rótulo não transborda", layout.hasVisualOverflow)
        assertEquals(context.getString(hint), layout.layoutInput.text.text)
        assertFalse("sem reticências", layout.isLineEllipsized(layout.lineCount - 1))
        assertTrue("no máximo 3 linhas: ${layout.lineCount}", layout.lineCount <= 3)
    }

    @Test
    fun withFontAt200PercentTheStage1LabelGoesBelowTheBadgeWithTheFullWidth() {
        assertWholeAt200Percent(SubtitleStage.NONE, R.string.lesson_stage_hint_1)
    }

    @Test
    fun withFontAt200PercentTheLongestStageLabelAlsoGoesBelowTheBadgeWhole() {
        assertWholeAt200Percent(SubtitleStage.PORTUGUESE, R.string.lesson_stage_hint_3)
    }

    @Test
    fun withTheDefaultFontTheBadgeAndTheLabelStayWholeWithoutOverlapping() {
        showRedoneLesson(SubtitleStage.NONE, fontScale = 1f)

        val badge = badge()
        val label = label(R.string.lesson_stage_hint_1)
        assertWholeOnScreen("o selo", badge)
        assertWholeOnScreen("o rótulo", label)
        assertFalse("o selo e o rótulo não se cobrem", badge.overlaps(label))
        // Numa linha só, inteiro, ao lado do selo ou abaixo dele, conforme a largura da tela.
        val layout = labelLayout()
        assertEquals(1, layout.lineCount)
        assertFalse("sem reticências", layout.isLineEllipsized(0))
    }
}
