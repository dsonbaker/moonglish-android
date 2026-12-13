package com.moonglish.app.feature.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ExplanationMediaState
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.OccurrenceCard
import com.moonglish.app.feature.lesson.OccurrenceStatus
import com.moonglish.app.media.ClipFrame
import kotlinx.coroutines.launch

/** Tags estáveis do player de ocorrência em tela cheia (S-10, estados.md seção 11.1). */
object OccurrencePlayerTestTags {
    const val DIALOG = "occ_player"
    const val CLOSE = "occ_close"
    const val TITLE = "occ_title"
    const val PAGER = "occ_pager"
    const val PLAY = "occ_play"
    const val REPEAT = "occ_repeat"
    const val SWIPE_HINT = "occ_swipe_hint"

    fun page(index: Int): String = "occ_page_$index"

    fun caption(index: Int): String = "occ_caption_$index"

    fun work(index: Int): String = "occ_work_$index"

    fun source(index: Int): String = "occ_source_$index"

    fun loading(index: Int): String = "occ_loading_$index"

    fun error(index: Int): String = "occ_error_$index"

    fun retry(index: Int): String = "occ_retry_$index"

    fun video(index: Int): String = "occ_video_$index"
}

/** Com fonte grande, os rótulos dos controles saem (como na coluna da S-09) e a dica fica no leitor de tela. */
private const val LABELS_MAX_FONT_SCALE = 1.5f

/**
 * Ocorrência em tela cheia sobre a S-10 (estados.md seção 11.1): `Dialog` em tela cheia, edge-to-edge,
 * com um `VerticalPager` das 2 ou 3 ocorrências, a S-10 continuando aberta por baixo.
 *
 * - Abre na ocorrência tocada, que toca sozinha uma vez com a legenda em inglês (redução destacada),
 *   obra, origem e crédito na tela. Deslizar para cima passa para a próxima, para baixo para a anterior;
 *   nas pontas o mini-feed resiste e volta (efeito de borda do sistema). Nada avança sozinho.
 * - Fechar (X, voltar do sistema ou Esc) volta à S-10 no mesmo ponto, com o foco no card da ocorrência
 *   da tela. Abre e fecha deslizando de baixo; com "Remover animações", por esmaecimento de 200 ms, e a
 *   troca de ocorrência pelas ações também esmaece em 200 ms.
 * - Leitor de tela: diálogo anunciado "Ocorrência 1 de 3", foco no X (48 dp), ações "Próxima
 *   ocorrência" e "Ocorrência anterior", e cada troca anuncia a posição de novo.
 * - Uma ocorrência que falha mostra o alerta só na página dela; deslizar e fechar continuam valendo.
 */
@Composable
internal fun OccurrencePlayerDialog(
    media: ExplanationMediaState,
    form: String?,
    actions: LessonActions,
    position: () -> Long,
    surfacePlayer: Player?,
    reducedMotion: Boolean,
) {
    val openIndex = media.playerIndex ?: return
    val latestActions by rememberUpdatedState(actions)
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val close: () -> Unit = { visible.targetState = false }
    // A saída terminou: o player fecha de verdade e a S-10 volta.
    LaunchedEffect(visible.currentState, visible.targetState) {
        if (!visible.targetState && !visible.currentState && visible.isIdle) latestActions.onCloseOccurrence()
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        MoonglishTheme(darkTheme = true) {
            AnimatedVisibility(
                visibleState = visible,
                enter =
                    if (reducedMotion) {
                        fadeIn(tween(MoonglishMotion.SHORT_MILLIS))
                    } else {
                        slideInVertically(tween(MoonglishMotion.MEDIUM_MILLIS)) { it }
                    },
                exit =
                    if (reducedMotion) {
                        fadeOut(tween(MoonglishMotion.SHORT_MILLIS))
                    } else {
                        slideOutVertically(tween(MoonglishMotion.MEDIUM_MILLIS)) { it }
                    },
            ) {
                OccurrencePlayerContent(
                    media = media,
                    initialIndex = openIndex,
                    form = form,
                    actions = actions,
                    position = position,
                    surfacePlayer = surfacePlayer,
                    reducedMotion = reducedMotion,
                    onClose = close,
                )
            }
        }
    }
}

@Composable
private fun OccurrencePlayerContent(
    media: ExplanationMediaState,
    initialIndex: Int,
    form: String?,
    actions: LessonActions,
    position: () -> Long,
    surfacePlayer: Player?,
    reducedMotion: Boolean,
    onClose: () -> Unit,
) {
    val total = media.cards.size
    val pagerState = rememberPagerState(initialPage = initialIndex) { total }
    val scope = rememberCoroutineScope()
    val latestActions by rememberUpdatedState(actions)
    val current = pagerState.settledPage
    val title = stringResource(R.string.occ_player_title_a11y, current + 1, total)
    val nextLabel = stringResource(R.string.occ_next_action)
    val previousLabel = stringResource(R.string.occ_previous_action)
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(closeFocus) { closeFocus.requestFocusAfterFrame() }
    // O player toca a ocorrência da página encaixada (a anterior para).
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { latestActions.onShowOccurrence(it) }
    }
    val goTo: (Int) -> Unit = { page ->
        scope.launch { if (reducedMotion) pagerState.scrollToPage(page) else pagerState.animateScrollToPage(page) }
    }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MoonglishTheme.extendedColors.mediaBackground)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp && event.key == Key.Escape) {
                        onClose()
                        true
                    } else {
                        false
                    }
                }.semantics {
                    paneTitle = title
                    testTagsAsResourceId = true
                    customActions =
                        buildList {
                            if (current < total - 1) {
                                add(
                                    CustomAccessibilityAction(nextLabel) {
                                        goTo(current + 1)
                                        true
                                    },
                                )
                            }
                            if (current > 0) {
                                add(
                                    CustomAccessibilityAction(previousLabel) {
                                        goTo(current - 1)
                                        true
                                    },
                                )
                            }
                        }
                }.testTag(OccurrencePlayerTestTags.DIALOG),
    ) {
        VerticalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            key = { page ->
                media.cards
                    .getOrNull(page)
                    ?.occurrence
                    ?.id ?: page
            },
            modifier = Modifier.fillMaxSize().testTag(OccurrencePlayerTestTags.PAGER),
        ) { page ->
            val card = media.cards.getOrNull(page) ?: return@VerticalPager
            OccurrencePage(
                card = card,
                index = page,
                total = total,
                isCurrent = page == current && media.playerIndex == page,
                media = media,
                form = form,
                actions = actions,
                position = position,
                surfacePlayer = surfacePlayer,
                pagerState = pagerState,
                reducedMotion = reducedMotion,
            )
        }
        PlayerTopBar(title = title, closeFocus = closeFocus, onClose = onClose)
        PageDots(current = current, total = total, modifier = Modifier.align(Alignment.CenterEnd))
    }
}

/** X (48 dp, foco ao abrir) e a posição "Ocorrência 1 de 3", anunciada a cada troca. */
@Composable
private fun PlayerTopBar(
    title: String,
    closeFocus: FocusRequester,
    onClose: () -> Unit,
) {
    val extended = MoonglishTheme.extendedColors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = MoonglishSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledIconButton(
            onClick = onClose,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = extended.mediaScrim, contentColor = extended.onMedia),
            modifier =
                Modifier
                    .size(MoonglishSize.touchMin)
                    .focusRequester(closeFocus)
                    .testTag(OccurrencePlayerTestTags.CLOSE),
        ) { Icon(painter = painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.occ_close_a11y)) }
        Text(
            text = title,
            style = MoonglishTypography.label,
            color = extended.onMedia,
            modifier =
                Modifier
                    .clip(MoonglishRadius.full)
                    .background(extended.mediaScrim)
                    .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag(OccurrencePlayerTestTags.TITLE),
        )
    }
}

/** Indicador vertical das 2 ou 3 ocorrências, decorativo (a posição já está no título). */
@Composable
private fun PageDots(
    current: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    val extended = MoonglishTheme.extendedColors
    Column(
        modifier = modifier.padding(end = MoonglishSpacing.md).clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        repeat(total) { index ->
            Box(
                Modifier
                    .size(MoonglishSpacing.sm)
                    .clip(MoonglishRadius.full)
                    .background(if (index == current) extended.onMedia else extended.mediaScrim),
            )
        }
    }
}

/**
 * Uma página do mini-feed: o vídeo 9:16 da ocorrência (só na página encaixada, que é a que toca), o
 * estado dela (carregando, erro ou sem internet só nela) e, embaixo, a legenda em inglês, a obra, a
 * origem com o crédito, a dica de deslizar (só na primeira) e a barra de tempo, só de leitura.
 */
@Composable
private fun OccurrencePage(
    card: OccurrenceCard,
    index: Int,
    total: Int,
    isCurrent: Boolean,
    media: ExplanationMediaState,
    form: String?,
    actions: LessonActions,
    position: () -> Long,
    surfacePlayer: Player?,
    pagerState: PagerState,
    reducedMotion: Boolean,
) {
    val extended = MoonglishTheme.extendedColors
    // "Remover animações": a ocorrência que chega esmaece em 200 ms (seção 11.1).
    val alpha = remember(index) { Animatable(1f) }
    LaunchedEffect(isCurrent, reducedMotion) {
        if (isCurrent && reducedMotion && pagerState.settledPage == index) {
            alpha.snapTo(0f)
            alpha.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS))
        }
    }
    val ready = card.status == OccurrenceStatus.Ready && isCurrent && media.occurrenceReady
    val loading = card.status == OccurrenceStatus.Loading || (isCurrent && card.status == OccurrenceStatus.Ready && !media.occurrenceReady)
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha.value }
                .testTag(OccurrencePlayerTestTags.page(index)),
    ) {
        if (isCurrent && surfacePlayer != null && card.status == OccurrenceStatus.Ready) {
            ClipFrame(
                player = surfacePlayer,
                contentScale = ContentScale.Crop,
                onTextureView = {},
                modifier = Modifier.fillMaxSize().clearAndSetSemantics {},
                shutter = { Box(Modifier.fillMaxSize().background(extended.mediaBackground)) },
            )
        }
        if (ready) {
            val label = stringResource(R.string.lesson_video_label)
            val action = stringResource(R.string.lesson_video_action)
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(onClickLabel = action, onClick = actions::onToggleOccurrencePlay)
                    .semantics { contentDescription = label }
                    .testTag(OccurrencePlayerTestTags.video(index)),
            )
        }
        when {
            card.status is OccurrenceStatus.Failed ->
                OccurrenceAlert(
                    offline = (card.status as OccurrenceStatus.Failed).offline,
                    onRetry = { actions.onRetryOccurrence(index) },
                    retryTag = OccurrencePlayerTestTags.retry(index),
                    onMedia = true,
                    modifier =
                        Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = MoonglishSpacing.lg)
                            .testTag(OccurrencePlayerTestTags.error(index)),
                )
            loading -> {
                val description = stringResource(R.string.explain_occurrence_loading_a11y, index + 1, total)
                Column(
                    modifier =
                        Modifier
                            .align(Alignment.Center)
                            .clearAndSetSemantics {
                                contentDescription = description
                                liveRegion = LiveRegionMode.Polite
                                testTag = OccurrencePlayerTestTags.loading(index)
                            },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                ) {
                    CircularProgressIndicator(color = extended.onMedia)
                    Text(text = description, style = MoonglishTypography.supporting, color = extended.onMedia)
                }
            }
        }
        PageBottom(
            card = card,
            index = index,
            isCurrent = isCurrent,
            ready = ready,
            media = media,
            form = form,
            actions = actions,
            position = position,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun PageBottom(
    card: OccurrenceCard,
    index: Int,
    isCurrent: Boolean,
    ready: Boolean,
    media: ExplanationMediaState,
    form: String?,
    actions: LessonActions,
    position: () -> Long,
    modifier: Modifier = Modifier,
) {
    val extended = MoonglishTheme.extendedColors
    val clip = card.occurrence.clip
    val credit = clip.credit
    val sourceLabel =
        credit.attribution?.let { stringResource(R.string.lesson_source_a11y, credit.workTitle, credit.origin, it) }
            ?: stringResource(R.string.lesson_source_no_credit_a11y, credit.workTitle, credit.origin)
    val originLine = credit.attribution?.let { stringResource(R.string.occ_source_line, credit.origin, it) } ?: credit.origin
    val showLabels = LocalDensity.current.fontScale < LABELS_MAX_FONT_SCALE
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.md)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                // Legenda sempre ligada, em inglês, desenhada pelo app a partir das falas com tempo.
                val at = if (isCurrent) position() else -1L
                val cue = clip.englishCues.firstOrNull { at >= it.startMs && at < it.endMs }
                val caption = cue?.text
                if (caption != null) {
                    Text(
                        text =
                            highlightedPhrase(
                                caption,
                                reductionRangeIn(caption, form),
                                extended.highlightContainer,
                                extended.onHighlight,
                            ),
                        style = MoonglishTypography.body,
                        color = extended.onMedia,
                        modifier =
                            Modifier
                                .clip(MoonglishRadius.full)
                                .background(extended.mediaScrim)
                                .padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.xs)
                                .semantics { testTag = OccurrencePlayerTestTags.caption(index) },
                    )
                }
                Column(
                    modifier =
                        Modifier.clearAndSetSemantics {
                            contentDescription = sourceLabel
                            text = AnnotatedString(credit.workTitle + " " + originLine)
                            testTag = OccurrencePlayerTestTags.source(index)
                        },
                ) {
                    Text(text = credit.workTitle, style = MoonglishTypography.itemTitle, color = extended.onMedia)
                    Text(text = originLine, style = MoonglishTypography.supporting, color = extended.onMedia)
                }
            }
            if (ready) PlayerControls(playing = media.occurrencePlaying, actions = actions, showLabels = showLabels)
        }
        if (index == 0) {
            Text(
                text = stringResource(R.string.occ_swipe_hint),
                style = MoonglishTypography.supporting,
                color = extended.onMedia,
                modifier = Modifier.testTag(OccurrencePlayerTestTags.SWIPE_HINT),
            )
        }
        LinearProgressIndicator(
            progress = {
                val duration = clip.durationMs
                if (!isCurrent || duration <= 0) 0f else (position().toFloat() / duration).coerceIn(0f, 1f)
            },
            // Tempo já tocado em brand, como na barra do trecho (estados.md 2.12, DD-0003 item 2).
            color = extended.brand,
            trackColor = extended.mediaScrim,
            drawStopIndicator = {},
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
        )
    }
}

/** Pausar/Tocar e Repetir, como a coluna da S-09: `media-scrim` com ícone `on-media` e o rótulo embaixo. */
@Composable
private fun PlayerControls(
    playing: Boolean,
    actions: LessonActions,
    showLabels: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
        ControlButton(
            icon = if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow,
            label = stringResource(if (playing) R.string.lesson_pause else R.string.lesson_play),
            description = stringResource(if (playing) R.string.lesson_pause_a11y else R.string.lesson_play_a11y),
            onClick = actions::onToggleOccurrencePlay,
            tag = OccurrencePlayerTestTags.PLAY,
            showLabel = showLabels,
        )
        ControlButton(
            icon = R.drawable.ic_replay,
            label = stringResource(R.string.lesson_repeat),
            description = stringResource(R.string.lesson_repeat_a11y),
            onClick = actions::onRepeatOccurrence,
            tag = OccurrencePlayerTestTags.REPEAT,
            showLabel = showLabels,
        )
    }
}

@Composable
private fun ControlButton(
    icon: Int,
    label: String,
    description: String,
    onClick: () -> Unit,
    tag: String,
    showLabel: Boolean,
) {
    val extended = MoonglishTheme.extendedColors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            colors = IconButtonDefaults.iconButtonColors(containerColor = extended.mediaScrim, contentColor = extended.onMedia),
            modifier =
                Modifier
                    .size(MoonglishSize.touchMin)
                    .semantics { contentDescription = description }
                    .testTag(tag),
        ) { Icon(painter = painterResource(icon), contentDescription = null) }
        if (showLabel) {
            Text(text = label, style = MoonglishTypography.label, color = extended.onMedia, modifier = Modifier.clearAndSetSemantics {})
        }
    }
}
