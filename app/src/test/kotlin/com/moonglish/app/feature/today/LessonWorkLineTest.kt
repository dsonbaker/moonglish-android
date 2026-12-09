package com.moonglish.app.feature.today

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.lessons.LessonDetail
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Linha da obra (P41a, estados.md 2.11 seção 10): obra · nível · origem numa linha, em
 * `typography.label` e `on-media`, sem o crédito da licença (P41c); com pouco espaço só a obra encurta,
 * nunca a origem; com fonte grande, quebra sem reticências; no leitor de tela, um elemento só com o
 * texto inteiro e as ações "Próxima lição" e "Lição anterior". Fundo `media-scrim` cheio do topo da
 * linha até a barra de abas e, no exercício, faixa fixa de 28 dp com a divisão 45/55.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class LessonWorkLineTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var detail by mutableStateOf(lessonDetail())
    private var lesson by mutableStateOf(TodayLesson(id = DETAIL_ID, workTitle = WORK, cefrLevel = LEVEL, completed = false))
    private var session by mutableStateOf<LessonStageState?>(null)
    private var loaded by mutableStateOf(true)
    private var fontScale by mutableFloatStateOf(1f)
    private var nexts = 0
    private var previouses = 0
    private val arrival = FocusRequester()
    private var onMedia = Color.Unspecified
    private var mediaScrim = Color.Unspecified
    private var label = TextStyle.Default

    @Test
    fun oneLineWithWorkLevelAndOriginInLabelWithoutTheLicenseCredit() {
        show(ready())

        val line =
            node(TodayTestTags.LESSON_INFO)
                .assertIsDisplayed()
                .assert(hasText(WORK))
                .assert(hasText(" · $LEVEL · $ORIGIN"))
                .assert(hasContentDescription(text(R.string.lesson_work_line_a11y, WORK, LEVEL, ORIGIN)))
        // O crédito da licença saiu da tela (P41c): nem visível nem no nome para o leitor de tela.
        composeRule.onNodeWithText(ATTRIBUTION, substring = true, useUnmergedTree = true).assertDoesNotExist()
        assertFalse(line.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].any { ATTRIBUTION in it })

        // typography.label (labelLarge, 14 sp) em on-media, sem selo no nível; uma linha de 20 dp.
        listOf(WORK, " · $LEVEL · $ORIGIN").forEach { part ->
            val layout = layoutOf(part)
            assertEquals(label.fontSize, layout.layoutInput.style.fontSize)
            assertEquals(label.lineHeight, layout.layoutInput.style.lineHeight)
            assertEquals(onMedia, layout.layoutInput.style.color)
            assertEquals(1, layout.lineCount)
            assertWhole(layout, part)
        }
        val bounds = bounds(TodayTestTags.LESSON_INFO)
        assertEquals(px(LINE_HEIGHT), bounds.height, 1f)
        // Largura toda, com 16 dp de cada lado: a linha corre embaixo da coluna de controles.
        val page = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(px(MoonglishSpacing.md), bounds.left - page.left, 1f)
        assertEquals(px(MoonglishSpacing.md), page.right - bounds.right, 1f)
        assertTrue("abaixo da coluna de controles", bounds.top >= bounds(LessonTestTags.CAPTION_TOGGLE).bottom)
        // A coluna sobe: o pé dela fica 104 dp acima da barra de abas (8 dp acima da linha).
        assertEquals(px(PAGE_FOOT + MoonglishSpacing.sm), page.bottom - railBottom(), 1f)
    }

    @Test
    fun theScreenReaderReadsOneElementWithTheWholeTextAndTheLessonActions() {
        lesson = lesson.copy(workTitle = LONG_WORK)
        show(ready())

        val line = node(TodayTestTags.LESSON_INFO)
        // Um elemento só: nada dentro dele aparece como outro elemento para o leitor de tela.
        composeRule.onAllNodes(hasAnyAncestor(hasTestTag(TodayTestTags.LESSON_INFO))).assertCountEquals(0)
        // O texto inteiro, mesmo com a obra encurtada na tela.
        line.assert(hasContentDescription(text(R.string.lesson_work_line_a11y, LONG_WORK, LEVEL, ORIGIN)))
        val actions = line.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf(text(R.string.lesson_menu_next), text(R.string.lesson_menu_previous)), actions.map { it.label })
        actions.forEach { it.action() }
        assertEquals(1, nexts)
        assertEquals(1, previouses)

        // O foco da chegada da página vai para a linha.
        composeRule.runOnIdle { arrival.requestFocus() }
        line.assertIsFocused()
    }

    @Test
    fun withLittleSpaceOnlyTheWorkShortensAndTheOriginStaysWhole() {
        lesson = lesson.copy(workTitle = LONG_WORK)
        show(ready())

        val work = layoutOf(LONG_WORK)
        assertTrue("a obra encurta com reticências", work.isLineEllipsized(0))
        val tail = layoutOf(" · $LEVEL · $ORIGIN")
        assertEquals(1, tail.lineCount)
        assertWhole(tail, " · $LEVEL · $ORIGIN")
        assertEquals(px(LINE_HEIGHT), bounds(TodayTestTags.LESSON_INFO).height, 1f)

        // Origem fora do comum: a obra fica com 48 dp e a origem quebra linha, inteira.
        detail = detail.withOrigin(LONG_ORIGIN)
        composeRule.waitForIdle()
        val shortWork = composeRule.onNode(hasText(LONG_WORK), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("obra com ${shortWork.width} px, quer 48 dp", shortWork.width >= px(MoonglishSize.touchMin) - 1f)
        val wrapped = layoutOf(" · $LEVEL · $LONG_ORIGIN")
        assertTrue(wrapped.lineCount > 1)
        assertWhole(wrapped, " · $LEVEL · $LONG_ORIGIN")
    }

    @Test
    fun withLargeFontTheLineWrapsWithoutEllipsis() {
        lesson = lesson.copy(workTitle = LONG_WORK)
        fontScale = LARGE_FONT
        show(ready())

        val whole = layoutOf("$LONG_WORK · $LEVEL · $ORIGIN")
        assertTrue(whole.lineCount > 1)
        assertWhole(whole, "$LONG_WORK · $LEVEL · $ORIGIN")
        node(TodayTestTags.LESSON_INFO).assert(hasContentDescription(text(R.string.lesson_work_line_a11y, LONG_WORK, LEVEL, ORIGIN)))
    }

    @Test
    fun beforeTheDetailArrivesTheLineHasWorkAndLevel() {
        loaded = false
        show(null, active = false)

        node(TodayTestTags.LESSON_INFO)
            .assertIsDisplayed()
            .assert(hasText(WORK))
            .assert(hasText(" · $LEVEL"))
            .assert(hasContentDescription(text(R.string.lesson_work_line_no_origin_a11y, WORK, LEVEL)))
    }

    @Test
    fun theScrimIsSolidFromTheTopOfTheLineToTheTabBar() {
        show(ready(playing = false))

        val line = bounds(TodayTestTags.LESSON_INFO)
        val selector = bounds(LessonTestTags.STAGE_SELECTOR)
        val page = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        // Pé da página: 96 dp do topo da linha até a barra de abas.
        assertEquals(px(PAGE_FOOT), page.bottom - line.top, 1f)
        // Na margem, fora da linha, do seletor e do trilho: mesmo fundo do topo da linha até embaixo,
        // media-scrim cheio sobre o quadro do trecho.
        val image = composeRule.onRoot().captureToImage().toPixelMap()
        val x = px(MoonglishSpacing.xs).toInt()
        val frame = image[x, (page.top + page.height / 2).toInt()]
        val want = blend(under = frame, overlay = mediaScrim)
        listOf(line.top + 1f, line.center.y, selector.center.y, page.bottom - px(MoonglishSpacing.xs)).forEach { y ->
            val got = image[x, y.toInt()]
            assertTrue("pixel $got em y=$y, quer media-scrim cheio $want", distance(want, got) <= COLOR_TOLERANCE)
        }
    }

    @Test
    fun inTheExerciseTheLineSitsInAFixed28dpBandAndTheSplitStays() {
        show(ready(stage = SubtitleStage.ENGLISH, playing = false, inExercise = true))

        val page = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val topBottom = page.top + page.height * TOP_FRACTION
        val line = bounds(TodayTestTags.LESSON_INFO)
        val panel = bounds(LessonTestTags.EXERCISE)
        assertEquals("4 dp acima da linha", px(MoonglishSpacing.xs), line.top - topBottom, 1f)
        assertEquals(px(LINE_HEIGHT), line.height, 1f)
        assertEquals("faixa de 28 dp entre a parte de cima e o painel", px(EXERCISE_BAND), panel.top - topBottom, 1f)
        assertEquals("o painel vai até o fim da página", page.bottom, panel.bottom, 1f)
        node(TodayTestTags.LESSON_INFO).assert(hasContentDescription(text(R.string.lesson_work_line_a11y, WORK, LEVEL, ORIGIN)))
    }

    // --- Apoio ---------------------------------------------------------------------------------

    private fun ready(
        stage: SubtitleStage = SubtitleStage.NONE,
        playing: Boolean = true,
        inExercise: Boolean = false,
    ) = LessonStageState(
        lessonId = DETAIL_ID,
        durationMs = 6_000,
        clipStatus = ClipStatus.Ready,
        stage = stage,
        playing = playing,
        captionOn = stage != SubtitleStage.NONE,
        inExercise = inExercise,
        started = true,
    )

    private fun show(
        first: LessonStageState?,
        active: Boolean = true,
    ) {
        session = first
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme(darkTheme = true) {
                    onMedia = MoonglishTheme.extendedColors.onMedia
                    mediaScrim = MoonglishTheme.extendedColors.mediaScrim
                    label = MoonglishTypography.label
                    LessonPage(
                        lesson = lesson,
                        onNext = { nexts++ },
                        onPrevious = { previouses++ },
                        detail = if (loaded) LessonDetailState.Loaded(detail) else null,
                        isActive = active,
                        session = session,
                        actions = LessonActions,
                        infoFocusRequester = arrival,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** O pé da coluna de controles: a palavra embaixo do círculo Seguir, o último item dela (P39). */
    private fun railBottom(): Float = bounds(LessonTestTags.FOLLOW_WORD).bottom

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private fun bounds(tag: String): Rect = node(tag).fetchSemanticsNode().boundsInRoot

    /** Como o texto [value] foi desenhado. */
    private fun layoutOf(value: String): TextLayoutResult {
        val node = composeRule.onNode(hasText(value), useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first()
    }

    /** O texto [value] aparece inteiro: nenhuma linha com reticências e a última vai até o fim. */
    private fun assertWhole(
        layout: TextLayoutResult,
        value: String,
    ) {
        assertFalse("reticências em \"$value\"", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
        assertEquals("\"$value\" inteiro", value.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
    }

    private fun px(dp: Dp): Float = with(composeRule.density) { dp.toPx() }

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun blend(
        under: Color,
        overlay: Color,
    ): Color {
        val a = overlay.alpha
        return Color(
            red = overlay.red * a + under.red * (1 - a),
            green = overlay.green * a + under.green * (1 - a),
            blue = overlay.blue * a + under.blue * (1 - a),
        )
    }

    private fun distance(
        a: Color,
        b: Color,
    ): Float = maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue)) * 255

    private fun LessonDetail.withOrigin(origin: String): LessonDetail = copy(clip = clip.copy(credit = clip.credit.copy(origin = origin)))

    private companion object {
        val DETAIL_ID = lessonDetail().id
        const val WORK = "Curta de exemplo 3"
        const val LEVEL = "A2"
        const val ORIGIN = "cena 1, 0:42"
        const val ATTRIBUTION = "Curta fictício para testes"
        const val LONG_WORK = "Uma obra de exemplo com um título comprido demais para caber na linha"
        const val LONG_ORIGIN = "cena 12 do segundo episódio da terceira temporada, de 0:42 a 0:49"
        const val LARGE_FONT = 2f
        const val COLOR_TOLERANCE = 4
        const val TOP_FRACTION = 0.45f

        /** Uma linha de typography.label: 20 dp com a fonte padrão. */
        val LINE_HEIGHT = MoonglishSpacing.lg - MoonglishSpacing.xs

        /** Linha 20 + seletor 48 + trilho 4 + recuo 24 = 96 dp (P41a, P41b). */
        val PAGE_FOOT = LINE_HEIGHT + MoonglishSize.touchMin + MoonglishSpacing.xs + MoonglishSpacing.lg

        /** Faixa da linha no exercício: 4 + 20 + 4 = 28 dp. */
        val EXERCISE_BAND = MoonglishSpacing.xs + LINE_HEIGHT + MoonglishSpacing.xs
    }
}
