package com.moonglish.app.feature.onboarding

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import com.moonglish.app.R
import com.moonglish.app.data.onboarding.WelcomeSample
import com.moonglish.app.designsystem.component.MoonglishCard
import com.moonglish.app.designsystem.component.MoonglishCardSkeleton
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.today.requestFocusAfterFrame
import kotlinx.coroutines.launch

/** Tags do carrossel da S-02 e do cartão da amostra. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object WelcomeCarouselTestTags {
    const val PAGER = "welcome_pager"
    const val SKIP = "welcome_skip"
    const val PAGE2_TITLE = "welcome_page2_title"
    const val PAGE3_TITLE = "welcome_page3_title"
    const val SAMPLE_CARD = "welcome_sample_card"
    const val SAMPLE_BODY = "welcome_sample_body"
    const val SAMPLE_SKELETON = "welcome_sample_skeleton"
    const val SAMPLE_LISTEN = "welcome_sample_listen"
    const val SAMPLE_NOTICE = "welcome_sample_notice"

    /** O ponto da página [page] (0 a 2). */
    fun dot(page: Int): String = "welcome_dot_$page"
}

/** As 3 páginas do carrossel (spec H4). */
internal const val WELCOME_PAGES = 3

/**
 * S-02 Boas-vindas em carrossel de 3 páginas (hub docs/design/onboarding/estados.md, seção 3; spec H1, H2 e H4):
 *
 * - Página 1: o balão com a frase do problema (cabeçalho e primeiro foco), o apoio e o cartão "como se escreve e como
 *   se fala" ([sample], com "Ouvir"). Página 2: cenas de série, filme e desenho. Página 3: o teste e a meta.
 * - O Lumi fica fora do pager ([CarouselLumi]): não desliza, troca de pose quando a página encaixa e sobe junto com a
 *   rolagem da página encaixada (fonte grande).
 * - Rodapé fixo: os pontos (alvo de 48 dp, "Página X de 3"), "Pular" nas páginas 1 e 2 (vai à 3; na 3 some e o lugar
 *   fica) e "Começar" nas três. Nada troca sozinho; com [reducedMotion], a troca de página é direta.
 * - Ao encaixar outra página, [onPageSettled] (o trecho do cartão para fora da página 1) e o foco vai para o título.
 * - "Começar" e a faixa de "Sem internet" ou de erro seguem como antes ([state]).
 *
 * O voltar do sistema fecha o app, como antes: não volta página.
 */
@Composable
fun WelcomeScreen(
    state: OnboardingUiState.Welcome,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
    sample: WelcomeSampleUiState = WelcomeSampleUiState.Missing,
    onSampleListen: () -> Unit = {},
    onPageSettled: (Int) -> Unit = {},
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val lumiSize = onboardingLumiSize(largeFont)
    val pager = rememberPagerState(pageCount = { WELCOME_PAGES })
    val scrolls = List(WELCOME_PAGES) { rememberScrollState() }
    val titleFocus = remember { List(WELCOME_PAGES) { FocusRequester() } }
    // O aceno toca uma vez por abertura da tela; recriada, o Lumi já está parado e o balão na tela.
    var waved by rememberSaveable { mutableStateOf(false) }
    val playLumi = remember { !waved }
    var balloonIn by remember { mutableStateOf(!playLumi || reducedMotion) }
    val settled = pager.settledPage
    val latestSettled by rememberUpdatedState(onPageSettled)
    var lastSettled by rememberSaveable { mutableIntStateOf(settled) }
    LaunchedEffect(settled) {
        latestSettled(settled)
        if (settled == lastSettled) return@LaunchedEffect
        lastSettled = settled
        // A página nova abre no topo, e o foco vai para o título dela (o balão na página 1).
        scrolls.forEachIndexed { index, scroll -> if (index != settled) scroll.scrollTo(0) }
        titleFocus[settled].requestFocusAfterFrame()
    }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .testTag(OnboardingTestTags.WELCOME),
    ) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stacked = lumiStacked(maxWidth - MoonglishSpacing.lg * 2, lumiSize)
            HorizontalPager(
                state = pager,
                flingBehavior = PagerDefaults.flingBehavior(state = pager, snapAnimationSpec = if (reducedMotion) snap() else tween()),
                modifier = Modifier.fillMaxSize().testTag(WelcomeCarouselTestTags.PAGER),
            ) { page ->
                WelcomePage(scroll = scrolls[page]) {
                    when (page) {
                        0 ->
                            ProblemPage(
                                lumiSize = lumiSize,
                                stacked = stacked,
                                balloonIn = balloonIn,
                                animateBalloon = playLumi && !reducedMotion,
                                focus = titleFocus[0],
                                sample = sample,
                                onSampleListen = onSampleListen,
                                reducedMotion = reducedMotion,
                            )
                        1 ->
                            TitledPage(
                                title = stringResource(R.string.welcome_page2_title),
                                body = stringResource(R.string.welcome_page2_body),
                                lumiSize = lumiSize,
                                stacked = stacked,
                                focus = titleFocus[1],
                                titleTag = WelcomeCarouselTestTags.PAGE2_TITLE,
                            )
                        else ->
                            TitledPage(
                                title = stringResource(R.string.welcome_page3_title),
                                // As duas frases num parágrafo só (textos.md, página 3).
                                body = stringResource(R.string.welcome_page3_body),
                                lumiSize = lumiSize,
                                stacked = stacked,
                                focus = titleFocus[2],
                                titleTag = WelcomeCarouselTestTags.PAGE3_TITLE,
                            )
                    }
                }
            }
            // O Lumi por cima do pager, no início do topo; sobe com a rolagem da página encaixada.
            CarouselLumi(
                size = lumiSize,
                settledPage = settled,
                play = playLumi,
                reducedMotion = reducedMotion,
                onWaved = {
                    waved = true
                    balloonIn = true
                },
                modifier =
                    Modifier
                        .padding(start = MoonglishSpacing.lg, top = MoonglishSpacing.xl)
                        .graphicsLayer { translationY = -scrolls[settled].value.toFloat() },
            )
        }
        WelcomeFooter(state = state, pager = pager, reducedMotion = reducedMotion, onStart = onStart)
    }
}

/** Uma página: o conteúdo rola, com 24 dp dos lados e 32 dp em cima e embaixo, 16 dp entre os blocos. */
@Composable
private fun WelcomePage(
    scroll: ScrollState,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
    ) { content() }
}

/** Página 1: o balão do problema, o apoio e o cartão da amostra. */
@Composable
private fun ProblemPage(
    lumiSize: Dp,
    stacked: Boolean,
    balloonIn: Boolean,
    animateBalloon: Boolean,
    focus: FocusRequester,
    sample: WelcomeSampleUiState,
    onSampleListen: () -> Unit,
    reducedMotion: Boolean,
) {
    LumiRow(lumiSize = lumiSize, stacked = stacked) {
        SpeechBalloon(
            text = stringResource(R.string.welcome_problem),
            lumiSize = lumiSize,
            tag = OnboardingLumiTestTags.WELCOME_BALLOON,
            stacked = stacked,
            shown = balloonIn,
            animate = animateBalloon,
            textModifier =
                Modifier
                    .focusRequester(focus)
                    .focusable()
                    .semantics { heading() }
                    .testTag(OnboardingTestTags.WELCOME_PROBLEM),
        )
    }
    Text(
        text = stringResource(R.string.welcome_body),
        style = MoonglishTypography.body,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    )
    AnimatedContent(
        targetState = sample,
        contentKey = { it::class },
        transitionSpec = {
            if (reducedMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                fadeIn(tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) togetherWith
                    fadeOut(tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Exit))
            }
        },
        label = "cartão da amostra",
    ) { shown ->
        when (shown) {
            WelcomeSampleUiState.Loading -> WelcomeSampleSkeleton()
            WelcomeSampleUiState.Missing -> Unit
            is WelcomeSampleUiState.Shown -> WelcomeSampleCard(state = shown, onListen = onSampleListen)
        }
    }
}

/** Páginas 2 e 3: o título ao lado do Lumi (cabeçalho, foco ao encaixar) e o apoio. */
@Composable
private fun TitledPage(
    title: String,
    body: String,
    lumiSize: Dp,
    stacked: Boolean,
    focus: FocusRequester,
    titleTag: String,
) {
    LumiRow(lumiSize = lumiSize, stacked = stacked) {
        Text(
            text = title,
            style = MoonglishTypography.screenTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .focusable()
                    .semantics { heading() }
                    .testTag(titleTag),
        )
    }
    Text(text = body, style = MoonglishTypography.body, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth())
}

/** O rodapé fixo: a faixa de aviso, a linha dos pontos e do "Pular" e, 8 dp abaixo, "Começar". */
@Composable
private fun WelcomeFooter(
    state: OnboardingUiState.Welcome,
    pager: PagerState,
    reducedMotion: Boolean,
    onStart: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val goTo: (Int) -> Unit = { page ->
        scope.launch { if (reducedMotion) pager.scrollToPage(page) else pager.animateScrollToPage(page) }
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.md),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        state.notice?.let { notice ->
            key(state.noticeCount) {
                if (notice == FailureNotice.OFFLINE) {
                    NoticeBanner(
                        title = stringResource(R.string.welcome_offline_title),
                        body = stringResource(R.string.welcome_offline_body),
                        offline = true,
                        announcement = stringResource(R.string.welcome_offline_a11y),
                        modifier = Modifier.testTag(OnboardingTestTags.WELCOME_NOTICE),
                    )
                } else {
                    NoticeBanner(
                        title = stringResource(R.string.placement_error_start_title),
                        body = stringResource(R.string.placement_error_start_body),
                        offline = false,
                        modifier = Modifier.testTag(OnboardingTestTags.WELCOME_NOTICE),
                    )
                }
            }
        }
        Row(
            // Os alvos de 48 dp começam 12 dp para dentro da margem: a pílula do primeiro ponto e o texto do "Pular"
            // ficam alinhados à margem de 24 dp.
            modifier = Modifier.fillMaxWidth().offset(x = -DOT_INSET).widthIn(min = MoonglishSize.touchMin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PageDots(current = pager.currentPage, onSelect = goTo)
            Spacer(Modifier.weight(1f))
            SkipButton(visible = pager.currentPage < WELCOME_PAGES - 1, reducedMotion = reducedMotion, onSkip = { goTo(WELCOME_PAGES - 1) })
        }
        MoonglishPrimaryButton(
            text = stringResource(if (state.notice != null) R.string.common_retry else R.string.welcome_start),
            onClick = onStart,
            enabled = !state.checking,
            modifier = Modifier.fillMaxWidth().testTag(OnboardingTestTags.WELCOME_START),
        )
    }
}

/**
 * Os pontos de página: três alvos de 48 x 48 dp, 8 dp entre eles. O atual é uma pílula de 24 x 8 dp em `primary`
 * (muda de forma e de cor); os outros, um círculo de 8 dp em `outline`. Cada um é lido como "Página X de 3", o atual
 * com "selecionado"; os outros trocam de página pelo toque ou pela ação acessível "mostrar esta página".
 */
@Composable
private fun PageDots(
    current: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val clickLabel = stringResource(R.string.welcome_page_dot_click_label)
    Row(horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
        repeat(WELCOME_PAGES) { page ->
            val selected = page == current
            val name = stringResource(R.string.welcome_page_dot_a11y, page + 1, WELCOME_PAGES)
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(MoonglishSize.touchMin)
                        .then(if (selected) Modifier else Modifier.clickable(onClickLabel = clickLabel) { onSelect(page) })
                        .semantics {
                            contentDescription = name
                            this.selected = selected
                        }.testTag(WelcomeCarouselTestTags.dot(page)),
            ) {
                Box(
                    Modifier
                        .size(width = if (selected) MoonglishSpacing.lg else MoonglishSpacing.sm, height = MoonglishSpacing.sm)
                        .background(if (selected) colors.primary else colors.outline, RoundedCornerShape(MoonglishSpacing.xs)),
                )
            }
        }
    }
}

/** "Pular": leva à página 3. Na página 3 ele some (esmaece em 150 ms; com Reduzir movimento, direto) e o lugar fica. */
@Composable
private fun SkipButton(
    visible: Boolean,
    reducedMotion: Boolean,
    onSkip: () -> Unit,
) {
    val clickLabel = stringResource(R.string.welcome_skip_click_label)
    Box(contentAlignment = Alignment.CenterEnd) {
        // O lugar reservado: o mesmo botão, invisível e fora do leitor de tela.
        Box(Modifier.alpha(0f).clearAndSetSemantics {}) {
            TextButton(onClick = {}, enabled = false, contentPadding = SKIP_PADDING) {
                Text(stringResource(R.string.welcome_skip), style = MoonglishTypography.label)
            }
        }
        AnimatedVisibility(
            visible = visible,
            enter =
                if (reducedMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(
                        tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Enter),
                    )
                },
            exit =
                if (reducedMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(
                        tween(MoonglishMotion.XSHORT_MILLIS, easing = MoonglishEasing.Exit),
                    )
                },
        ) {
            TextButton(
                onClick = onSkip,
                colors = MoonglishComponentDefaults.textButtonColors(),
                contentPadding = SKIP_PADDING,
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .semantics {
                            onClick(label = clickLabel) {
                                onSkip()
                                true
                            }
                        }.testTag(WelcomeCarouselTestTags.SKIP),
            ) { Text(stringResource(R.string.welcome_skip), style = MoonglishTypography.label) }
        }
    }
}

/**
 * O cartão "como se escreve e como se fala" (estados.md, seção 3.2): `MoonglishCard` informativo, 12 dp entre as
 * partes. O corpo é um elemento só para o leitor de tela (`welcome_sample_card_a11y`), com as frases em inglês
 * marcadas como inglês. "Ouvir" vira "Parar" tocando e "Ouvir de novo" depois do fim, sem mudar de tamanho. Sem rede
 * ou com o áudio falhando, a linha de aviso embaixo.
 */
@Composable
internal fun WelcomeSampleCard(
    state: WelcomeSampleUiState.Shown,
    onListen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sample = state.sample
    MoonglishCard(
        modifier = modifier.fillMaxWidth().testTag(WelcomeCarouselTestTags.SAMPLE_CARD),
        verticalArrangement = Arrangement.spacedBy(CARD_GAP),
    ) {
        Text(
            text = stringResource(R.string.welcome_sample_title),
            style = MoonglishTypography.itemTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        val description = sampleDescription(sample)
        Column(
            verticalArrangement = Arrangement.spacedBy(CARD_GAP),
            modifier = Modifier.fillMaxWidth().testTag(WelcomeCarouselTestTags.SAMPLE_BODY).clearAndSetSemantics { text = description },
        ) {
            SampleLine(label = stringResource(R.string.welcome_sample_written_label), value = AnnotatedString(sample.written))
            SampleLine(label = stringResource(R.string.welcome_sample_spoken_label), value = spokenWithHighlight(sample))
            SampleLine(label = stringResource(R.string.welcome_sample_meaning_label), value = AnnotatedString(sample.meaning))
        }
        ListenButton(state = state, onListen = onListen)
        state.notice?.let { notice -> key(state.noticeCount) { SampleNoticeLine(notice) } }
    }
}

/** Rótulo em `label` `on-surface-variant` e, logo abaixo, o valor em `body`. */
@Composable
private fun SampleLine(
    label: String,
    value: AnnotatedString,
) {
    Column {
        Text(text = label, style = MoonglishTypography.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MoonglishTypography.body, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** A forma falada com peso de título; a parte que encurta com fundo `highlight-container`, texto `on-highlight` e sublinhado. */
@Composable
private fun spokenWithHighlight(sample: WelcomeSample): AnnotatedString {
    val extended = MoonglishTheme.extendedColors
    return buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.Medium)) {
            if (!sample.validHighlight()) {
                append(sample.spoken)
                return@withStyle
            }
            val end = sample.highlightStart + sample.highlightLength
            append(sample.spoken.substring(0, sample.highlightStart))
            withStyle(
                SpanStyle(
                    background = extended.highlightContainer,
                    color = extended.onHighlight,
                    textDecoration = TextDecoration.Underline,
                ),
            ) { append(sample.spoken.substring(sample.highlightStart, end)) }
            append(sample.spoken.substring(end))
        }
    }
}

/**
 * A leitura do cartão: `welcome_sample_card_a11y` com a frase escrita, a falada e a parte que encurta marcadas como
 * inglês (a voz não lê em português) e o sentido em português.
 */
@Composable
private fun sampleDescription(sample: WelcomeSample): AnnotatedString {
    val markers = listOf(MARK_WRITTEN, MARK_SPOKEN, MARK_SHORT, MARK_MEANING)
    val template = stringResource(R.string.welcome_sample_card_a11y, *markers.toTypedArray())
    val values =
        mapOf(
            MARK_WRITTEN to (sample.written to true),
            MARK_SPOKEN to (sample.spoken to true),
            MARK_SHORT to (sample.shortened to true),
            MARK_MEANING to (sample.meaning to false),
        )
    return buildAnnotatedString {
        var rest = template
        while (rest.isNotEmpty()) {
            val next = values.keys.mapNotNull { mark -> rest.indexOf(mark).takeIf { it >= 0 }?.let { it to mark } }.minByOrNull { it.first }
            if (next == null) {
                append(rest)
                break
            }
            val (index, mark) = next
            append(rest.substring(0, index))
            val (value, english) = values.getValue(mark)
            if (english) withStyle(SpanStyle(localeList = ENGLISH)) { append(value) } else append(value)
            rest = rest.substring(index + mark.length)
        }
    }
}

/**
 * "Ouvir", "Parar" e "Ouvir de novo": `Button` em `listen` com texto `on-listen`, 48 dp de altura, em pílula, ícone de
 * 24 dp e 8 dp até o texto, 16 dp antes do ícone e 24 dp depois do texto. O nome para o leitor de tela diz o quê e
 * começa pelo texto visível, para o Acesso por voz achar o botão (WCAG 2.5.3): "Ouvir a frase no trecho" e, depois que
 * o trecho termina, "Ouvir de novo a frase no trecho"; sem rede, os mesmos com "Precisa de internet."; carregando,
 * anuncia "Carregando o trecho".
 */
@Composable
private fun ListenButton(
    state: WelcomeSampleUiState.Shown,
    onListen: () -> Unit,
) {
    val extended = MoonglishTheme.extendedColors
    val playing = state.audio == SampleAudio.PLAYING
    val ended = state.audio == SampleAudio.ENDED
    val label =
        stringResource(
            when (state.audio) {
                SampleAudio.PLAYING -> R.string.welcome_sample_stop
                SampleAudio.ENDED -> R.string.welcome_sample_listen_again
                else -> R.string.welcome_sample_listen
            },
        )
    val name =
        stringResource(
            when {
                playing -> R.string.welcome_sample_stop_a11y
                state.notice == SampleNotice.OFFLINE && ended -> R.string.welcome_sample_offline_again_a11y
                state.notice == SampleNotice.OFFLINE -> R.string.welcome_sample_offline_a11y
                ended -> R.string.welcome_sample_listen_again_a11y
                else -> R.string.welcome_sample_listen_a11y
            },
        )
    val loading = stringResource(R.string.welcome_sample_loading_a11y)
    Button(
        onClick = onListen,
        colors = ButtonDefaults.buttonColors(containerColor = extended.listen, contentColor = extended.onListen),
        shape = MoonglishRadius.full,
        contentPadding = LISTEN_PADDING,
        modifier =
            Modifier
                .heightIn(min = MoonglishSize.touchMin)
                .semantics {
                    contentDescription = name
                    // Só "Carregando o trecho" é anunciado (estados.md, seção 3.2). Ouvir, Parar e Ouvir de novo não:
                    // o toque já diz o que mudou; e, sem rede, quem avisa é a linha de aviso, uma leitura só.
                    if (state.audio == SampleAudio.LOADING) {
                        stateDescription = loading
                        liveRegion = LiveRegionMode.Polite
                    }
                }.testTag(WelcomeCarouselTestTags.SAMPLE_LISTEN),
    ) {
        Icon(
            painter =
                painterResource(
                    when (state.audio) {
                        SampleAudio.PLAYING -> R.drawable.ic_stop
                        SampleAudio.ENDED -> R.drawable.ic_replay
                        else -> R.drawable.ic_play_arrow
                    },
                ),
            contentDescription = null,
            modifier = Modifier.size(MoonglishSize.icon),
        )
        Spacer(Modifier.size(MoonglishSpacing.sm))
        // O leitor de tela diz o nome do botão (a descrição), no lugar do texto.
        Text(text = label, style = MoonglishTypography.label)
    }
}

/** A linha de aviso sob o "Ouvir": ícone de 20 dp e texto de apoio, anunciada de forma educada quando aparece. */
@Composable
private fun SampleNoticeLine(notice: SampleNotice) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .testTag(WelcomeCarouselTestTags.SAMPLE_NOTICE),
    ) {
        Icon(
            painter = painterResource(if (notice == SampleNotice.OFFLINE) R.drawable.ic_sym_sem_internet else R.drawable.ic_sym_aviso),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(NOTICE_ICON),
        )
        Text(
            text =
                stringResource(
                    if (notice ==
                        SampleNotice.OFFLINE
                    ) {
                        R.string.welcome_sample_offline
                    } else {
                        R.string.welcome_sample_play_error
                    },
                ),
            style = MoonglishTypography.supporting,
            color = color,
        )
    }
}

/**
 * O esqueleto do cartão, com a altura do cartão real (as mesmas partes, invisíveis), para a página não pular quando a
 * amostra chega. Lido como "Carregando o exemplo".
 */
@Composable
private fun WelcomeSampleSkeleton() {
    val description = stringResource(R.string.welcome_sample_card_loading_a11y)
    Box(Modifier.fillMaxWidth().semantics { contentDescription = description }.testTag(WelcomeCarouselTestTags.SAMPLE_SKELETON)) {
        MoonglishCardSkeleton(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
            Text(text = stringResource(R.string.welcome_sample_title), style = MoonglishTypography.itemTitle)
            listOf(
                R.string.welcome_sample_written_label,
                R.string.welcome_sample_spoken_label,
                R.string.welcome_sample_meaning_label,
            ).forEach { label ->
                SampleLine(label = stringResource(label), value = AnnotatedString(stringResource(R.string.welcome_sample_title)))
            }
            Spacer(Modifier.size(MoonglishSize.touchMin))
        }
    }
}

/** 12 dp entre as partes do cartão. */
private val CARD_GAP = MoonglishSpacing.sm + MoonglishSpacing.xs

/** O ícone da linha de aviso: 20 dp. */
private val NOTICE_ICON = MoonglishSpacing.lg - MoonglishSpacing.xs

/** O recuo que leva o alvo de 48 dp dos pontos e do "Pular" a começar 12 dp para dentro da margem. */
private val DOT_INSET = MoonglishSpacing.sm + MoonglishSpacing.xs

/** "Pular": 12 dp dos lados, para o texto ficar na margem de 24 dp. */
private val SKIP_PADDING = PaddingValues(horizontal = MoonglishSpacing.sm + MoonglishSpacing.xs)

/** "Ouvir": 16 dp antes do ícone e 24 dp depois do texto. */
private val LISTEN_PADDING = PaddingValues(start = MoonglishSpacing.md, end = MoonglishSpacing.lg)

private val ENGLISH = LocaleList("en")

/** Marcas que o modelo da leitura troca pelas frases (caracteres de controle, que não aparecem em texto). */
private const val MARK_WRITTEN = "\u0001"
private const val MARK_SPOKEN = "\u0002"
private const val MARK_SHORT = "\u0003"
private const val MARK_MEANING = "\u0004"

private val PREVIEW_SAMPLE =
    WelcomeSample(
        written = "I'm going to be late.",
        spoken = "I'm gonna be late.",
        highlightStart = 4,
        highlightLength = 5,
        meaning = "Vou me atrasar.",
        clipId = "0197c9e0-2a00-7000-8000-0000000000a1",
    )

@Preview(name = "S-02 página 1 claro")
@Preview(name = "S-02 página 1 escuro", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "S-02 página 1 fonte grande", fontScale = 2f)
@Composable
private fun WelcomeCarouselPreview() {
    MoonglishTheme {
        WelcomeScreen(
            state = OnboardingUiState.Welcome(),
            onStart = {},
            sample = WelcomeSampleUiState.Shown(PREVIEW_SAMPLE),
            reducedMotion = true,
        )
    }
}

@Preview(name = "S-02 cartão sem conexão")
@Composable
private fun WelcomeSampleOfflinePreview() {
    MoonglishTheme {
        WelcomeScreen(
            state = OnboardingUiState.Welcome(),
            onStart = {},
            sample = WelcomeSampleUiState.Shown(PREVIEW_SAMPLE, notice = SampleNotice.OFFLINE),
            reducedMotion = true,
        )
    }
}
