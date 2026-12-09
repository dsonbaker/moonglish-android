package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.SubtitleStage
import com.moonglish.app.testing.lessonDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Seletor de etapa compacto (P41b, estados.md 2.11 seção 10): 32 dp de desenho dentro de 48 dp de
 * toque por segmento, rótulos em `typography.label`, selecionado em `on-media` com rótulo
 * `media-background`, bloqueado em `on-surface-variant` e `outline`; sem o espaço de 8 dp antes da
 * barra de tempo, que fica só com o menu "Etapa" (fonte grande). Comportamento igual: etapa 3
 * bloqueada até responder e menu "Etapa" com fonte grande e no exercício.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class StageSelectorCompactTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val detail = lessonDetail()
    private val lesson = TodayLesson(id = detail.id, workTitle = "Curta de exemplo 3", cefrLevel = "A2", completed = false)
    private val calls = mutableListOf<String>()

    private val actions =
        object : LessonActions {
            override fun onSelectStage(stage: SubtitleStage) {
                calls += "stage:${stage.number}"
            }
        }

    private var session by mutableStateOf(ready())
    private var fontScale by mutableFloatStateOf(1f)
    private var onMedia = Color.Unspecified
    private var mediaBackground = Color.Unspecified
    private var onSurfaceVariant = Color.Unspecified
    private var label = TextStyle.Default

    @Test
    fun eachSegmentDraws32dpInsideA48dpTouchBandWithLabelTypography() {
        show(ready())

        // O id e o rótulo da etapa que os fluxos Maestro usam continuam os mesmos.
        node(LessonTestTags.STAGE_LABEL).assert(hasText(text(R.string.lesson_stage_hint_1)))
        val selector = bounds(LessonTestTags.STAGE_SELECTOR)
        val page = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals("altura de toque do seletor", px(MoonglishSize.touchMin), selector.height, 1f)
        assertEquals("16 dp do lado esquerdo", px(MoonglishSpacing.md), selector.left - page.left, 1f)
        assertEquals("16 dp do lado direito", px(MoonglishSpacing.md), page.right - selector.right, 1f)
        SubtitleStage.entries.forEach { stage ->
            val segment = bounds(LessonTestTags.stageSegment(stage))
            val shape = shapeBounds(stage)
            assertEquals("toque de 48 dp na etapa ${stage.number}", px(MoonglishSize.touchMin), segment.height, 1f)
            assertEquals("desenho de 32 dp na etapa ${stage.number}", px(MoonglishSpacing.xl), shape.height, 1f)
            assertEquals("8 dp transparentes em cima", px(MoonglishSpacing.sm), shape.top - segment.top, 1f)
            assertEquals("8 dp transparentes embaixo", px(MoonglishSpacing.sm), segment.bottom - shape.bottom, 1f)
            // Três segmentos de largura igual (a divisa de 1 dp fica por cima do vizinho).
            assertEquals(selector.width / SubtitleStage.entries.size, segment.width, 1f)
        }
        // Rótulos em typography.label, sem ícone: o segmento só tem o próprio rótulo.
        listOf(R.string.lesson_stage_1, R.string.lesson_stage_2_short, R.string.lesson_stage_3_short).forEach { id ->
            val style = labelStyle(text(id))
            assertEquals(label.fontSize, style.fontSize)
            assertEquals(label.lineHeight, style.lineHeight)
            assertEquals(label.fontWeight, style.fontWeight)
        }
        node(LessonTestTags.stageSegment(SubtitleStage.NONE)).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf(AnnotatedString(text(R.string.lesson_stage_1)))),
        )
    }

    @Test
    fun selectedIsOnMediaWithMediaBackgroundLabelAndTheLockedStageUsesTheDisabledRoles() {
        show(ready(stage = SubtitleStage.ENGLISH))

        node(LessonTestTags.stageSegment(SubtitleStage.ENGLISH)).assertIsSelected()
        node(LessonTestTags.stageSegment(SubtitleStage.NONE)).assertIsNotSelected()
        node(LessonTestTags.stageSegment(SubtitleStage.PORTUGUESE))
            .assertIsNotEnabled()
            .assert(hasContentDescription(text(R.string.lesson_stage_3)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.lesson_stage_3_locked)))

        // Rótulos: selecionado em media-background; os outros em on-media; o bloqueado em
        // on-surface-variant (papel do tema escuro do feed).
        assertEquals(mediaBackground, labelStyle(text(R.string.lesson_stage_2_short)).color)
        assertEquals(onMedia, labelStyle(text(R.string.lesson_stage_1)).color)
        assertEquals(onSurfaceVariant, labelStyle(text(R.string.lesson_stage_3_short)).color)

        // Fundo: o selecionado pinta on-media (o primary-container de antes quase sumia, 1,10:1); os
        // outros ficam no media-scrim, bem diferentes dele. Ponto perto da borda, longe do rótulo.
        val selected = shapeBounds(SubtitleStage.ENGLISH)
        val other = shapeBounds(SubtitleStage.NONE)
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        val inset = px(MoonglishSpacing.sm)
        assertClose(onMedia, image[(selected.left + inset).toInt(), selected.center.y.toInt()])
        assertTrue(
            "o segmento não selecionado não é on-media",
            distance(onMedia, image[(other.right - inset).toInt(), other.center.y.toInt()]) > COLOR_TOLERANCE,
        )
    }

    @Test
    fun theTransparentBandsTouchTheSegmentOfTheSameColumnAndStage3WaitsForTheAnswer() {
        show(ready())

        // Toque nos 8 dp de cima, fora do desenho: vale o segmento da mesma coluna.
        val english = bounds(LessonTestTags.stageSegment(SubtitleStage.ENGLISH))
        assertTrue(english.top + px(MoonglishSpacing.xs) < shapeBounds(SubtitleStage.ENGLISH).top)
        tap(Offset(english.center.x, english.top + px(MoonglishSpacing.xs)))
        // Nos 8 dp de baixo também (longe das bolinhas, que ficam nas pontas da barra).
        val none = bounds(LessonTestTags.stageSegment(SubtitleStage.NONE))
        tap(Offset(none.center.x, none.bottom - px(MoonglishSpacing.xs)))
        // Etapa 3 bloqueada até a resposta: o toque não faz nada.
        val portuguese = bounds(LessonTestTags.stageSegment(SubtitleStage.PORTUGUESE))
        tap(Offset(portuguese.center.x, portuguese.top + px(MoonglishSpacing.xs)))
        assertEquals(listOf("stage:2", "stage:1"), calls)

        session = ready(stage3Available = true)
        composeRule.waitForIdle()
        node(LessonTestTags.stageSegment(SubtitleStage.PORTUGUESE)).assertIsEnabled()
        tap(Offset(portuguese.center.x, portuguese.center.y))
        assertEquals(listOf("stage:2", "stage:1", "stage:3"), calls)
    }

    @Test
    fun theSegmentedSelectorKeepsTheBallsAreaAndOnlyTheStageMenuKeepsThe8dpGap() {
        show(ready())

        val line = bounds(TodayTestTags.LESSON_INFO)
        val selector = bounds(LessonTestTags.STAGE_SELECTOR)
        val track = bounds(LessonTestTags.TIMELINE)
        val page = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        // Pé da página: linha 20 + seletor 48 + trilho 4 + recuo 24 = 96 dp (P41a, P41b).
        assertEquals("seletor logo abaixo da linha", line.bottom, selector.top, 1f)
        assertEquals("trilho logo abaixo da faixa de toque do seletor", selector.bottom, track.top, 1f)
        assertEquals("pé da página", px(PAGE_FOOT), page.bottom - line.top, 1f)
        // Na tela, o desenho continua a 8 dp do trilho.
        assertEquals(px(MoonglishSpacing.sm), track.top - shapeBounds(SubtitleStage.NONE).bottom, 1f)
        // Área das bolinhas (P36a): 20 dp acima do trilho, todos sobre o seletor: os 8 dp
        // transparentes e 12 dp da borda de baixo do desenho.
        val start = bounds(LessonTestTags.LOOP_START)
        assertEquals(px(MoonglishSize.touchMin), start.height, 1f)
        assertEquals(px(BALL_AREA_ABOVE_TRACK), track.top - start.top, 1f)
        assertEquals(px(BALL_AREA_ON_DRAWING), shapeBounds(SubtitleStage.NONE).bottom - start.top, 1f)

        // Fonte grande: o menu "Etapa" no lugar do seletor, com os 8 dp de espaço antes da barra.
        fontScale = LARGE_FONT
        composeRule.waitForIdle()
        node(LessonTestTags.STAGE_SELECTOR).assertDoesNotExist()
        val menu = bounds(LessonTestTags.STAGE_MENU)
        assertEquals(px(MoonglishSpacing.sm), bounds(LessonTestTags.TIMELINE).top - menu.bottom, 1f)
    }

    @Test
    fun theExerciseKeepsTheStageMenuInTheColumn() {
        show(ready(playing = false, inExercise = true))

        node(LessonTestTags.STAGE_SELECTOR).assertDoesNotExist()
        node(LessonTestTags.STAGE_MENU)
            .assertIsDisplayed()
            .assert(hasContentDescription(text(R.string.lesson_stage_menu, text(R.string.lesson_stage_1))))
    }

    // --- Apoio ---------------------------------------------------------------------------------

    private fun ready(
        stage: SubtitleStage = SubtitleStage.NONE,
        playing: Boolean = true,
        inExercise: Boolean = false,
        stage3Available: Boolean = false,
    ) = LessonStageState(
        lessonId = detail.id,
        durationMs = 6_000,
        clipStatus = ClipStatus.Ready,
        stage = stage,
        playing = playing,
        captionOn = stage != SubtitleStage.NONE,
        inExercise = inExercise,
        started = true,
        stage3Available = stage3Available,
    )

    private fun show(first: LessonStageState) {
        session = first
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme(darkTheme = true) {
                    onMedia = MoonglishTheme.extendedColors.onMedia
                    mediaBackground = MoonglishTheme.extendedColors.mediaBackground
                    onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
                    label = MoonglishTypography.label
                    LessonPage(
                        lesson = lesson,
                        onNext = {},
                        onPrevious = null,
                        detail = LessonDetailState.Loaded(detail),
                        isActive = true,
                        session = session,
                        actions = actions,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun tap(at: Offset) {
        composeRule.onRoot().performTouchInput { click(at) }
        composeRule.waitForIdle()
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private fun bounds(tag: String): Rect = node(tag).fetchSemanticsNode().boundsInRoot

    private fun shapeBounds(stage: SubtitleStage): Rect =
        composeRule
            .onNodeWithTag(LessonTestTags.stageSegmentShape(stage), useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot

    /** O estilo com que o rótulo [label] foi desenhado. */
    private fun labelStyle(label: String): TextStyle {
        val node = composeRule.onNode(hasText(label), useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first().layoutInput.style
    }

    private fun px(dp: Dp): Float = with(composeRule.density) { dp.toPx() }

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun distance(
        a: Color,
        b: Color,
    ): Float = maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue)) * 255

    private fun assertClose(
        want: Color,
        got: Color,
    ) {
        assertTrue("pixel $got, quer $want", distance(want, got) <= COLOR_TOLERANCE)
    }

    private companion object {
        const val LARGE_FONT = 2f
        const val COLOR_TOLERANCE = 4

        /** Linha da obra 20 + seletor 48 + trilho 4 + recuo 24 (P41b). */
        val PAGE_FOOT = MoonglishSpacing.lg - MoonglishSpacing.xs + MoonglishSize.touchMin + MoonglishSpacing.xs + MoonglishSpacing.lg

        /** 20 dp da área de toque da bolinha acima do trilho (P36a). */
        val BALL_AREA_ABOVE_TRACK = MoonglishSize.touchMin - MoonglishSpacing.xs - MoonglishSpacing.lg

        /** Desses 20 dp, os que caem sobre o desenho do seletor: 12 dp. */
        val BALL_AREA_ON_DRAWING = BALL_AREA_ABOVE_TRACK - MoonglishSpacing.sm
    }
}
