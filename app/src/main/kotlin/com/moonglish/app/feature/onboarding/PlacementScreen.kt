package com.moonglish.app.feature.onboarding

import android.content.res.Configuration
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.Player
import com.moonglish.app.R
import com.moonglish.app.data.lessons.ChoiceOption
import com.moonglish.app.data.lessons.Credit
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.placement.PlacementClip
import com.moonglish.app.data.placement.PlacementItem
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.LARGE_FONT_SCALE
import com.moonglish.app.feature.today.LessonCreditsSheet
import com.moonglish.app.feature.today.rememberReducedMotion
import com.moonglish.app.feature.today.rememberScreenReaderEnabled
import com.moonglish.app.feature.today.requestFocusAfterFrame
import com.moonglish.app.media.ClipFrame
import kotlinx.coroutines.CancellationException
import java.time.Instant

/** A parte de cima (barra, trecho, controles e linha da obra) fica com 44% da altura; com fonte grande, 40%. */
private const val TOP_FRACTION = 0.44f
private const val TOP_FRACTION_LARGE_FONT = 0.4f

/** O trecho fica numa área 9:16 contida, como na Lição. */
private const val CLIP_ASPECT_RATIO = 9f / 16f

/** "Sem legenda" fica sobre o vídeo: a fonte cresce até 1,3x da escala, não mais (estados.md, seção 9). */
private const val NO_SUBTITLE_MAX_FONT_SCALE = 1.3f

/** Quanto a S-03 encolhe no fim do gesto de voltar preditivo, mostrando que vai sair. */
private const val BACK_PREVIEW_SCALE = 0.1f

/** Largura do bloco do esqueleto que faz as vezes da pergunta. */
private const val SKELETON_QUESTION_FRACTION = 0.7f

/** O máximo de itens antes de a API dizer (o contrato fixa 8). */
private const val DEFAULT_MAX_ITEMS = 8

/**
 * S-03 Teste de nível (estados.md, seção 9). A parte de cima é sempre escura (P3 da Lição): barra com voltar, o
 * progresso "Trecho N de até 8" e "Mais opções"; o trecho sem legenda numa área 9:16 contida, tocar e pausar e
 * "Ouvir de novo"; a linha da obra sem o nível do item. O painel segue o tema do sistema: a pergunta, a dica no
 * item 1, as 3 alternativas como grupo de rádio e, fixos no rodapé, as faixas de erro, "Responder" e "Sou
 * iniciante, começar do A1". Nada na tela diz se a resposta estava certa.
 *
 * - Voltar (o da barra e o do sistema, com o gesto preditivo) leva à S-02 e descarta o teste. Com a confirmação,
 *   o menu ou o sheet abertos, o voltar fecha só eles (a janela deles recebe o voltar antes).
 * - Em segundo plano o trecho para e não volta a tocar sozinho.
 * - Com fonte grande, a parte de cima fica com 40% e a linha da obra desce para o começo do painel, que rola.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlacementScreen(
    state: OnboardingUiState.Placement,
    test: PlacementTestUiState,
    actions: OnboardingActions,
    modifier: Modifier = Modifier,
    player: Player? = null,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    var backProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler { gesture ->
        try {
            gesture.collect { backProgress = it.progress }
            actions.onPlacementBack()
        } catch (cancelled: CancellationException) {
            backProgress = 0f
            throw cancelled
        }
    }
    LifecycleStartEffect(actions) {
        actions.onPlacementForeground(true)
        onStopOrDispose { actions.onPlacementForeground(false) }
    }
    val screenReader = rememberScreenReaderEnabled()
    LaunchedEffect(screenReader, actions) { actions.onPlacementScreenReader(screenReader) }

    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val paneTitle = stringResource(R.string.placement_title_a11y)
    val item = test as? PlacementTestUiState.Item
    val progressFocus = remember { FocusRequester() }
    // Ao chegar cada item, o foco vai para o progresso, que o leitor anuncia antes de o trecho tocar.
    LaunchedEffect(item?.item?.id, item?.shown) { if (item?.shown == true) progressFocus.requestFocusAfterFrame() }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (!reducedMotion) {
                        val scale = 1f - BACK_PREVIEW_SCALE * backProgress
                        scaleX = scale
                        scaleY = scale
                    }
                }.background(MaterialTheme.colorScheme.surface)
                .semantics { this.paneTitle = paneTitle }
                .testTag(OnboardingTestTags.PLACEMENT),
    ) {
        MoonglishTheme(darkTheme = true) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(if (largeFont) TOP_FRACTION_LARGE_FONT else TOP_FRACTION)
                        .background(MoonglishTheme.extendedColors.mediaBackground),
            ) {
                PlacementTopBar(test = test, actions = actions, reducedMotion = reducedMotion, progressFocus = progressFocus)
                PlacementClipArea(test = test, player = player, actions = actions, modifier = Modifier.weight(1f).fillMaxWidth())
                if (item != null && !item.loading) {
                    PlacementControls(item = item, onTogglePlay = actions::onPlacementTogglePlay, onReplay = actions::onPlacementReplay)
                    if (!largeFont) {
                        PlacementSource(
                            credit = item.item.clip.credit,
                            color = MoonglishTheme.extendedColors.onMedia,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs),
                        )
                    }
                }
            }
        }
        PlacementPanel(state = state, test = test, actions = actions, largeFont = largeFont, modifier = Modifier.weight(1f).fillMaxWidth())
    }
    if (state.confirming) {
        BeginnerConfirmDialog(onConfirm = actions::onBeginnerConfirm, onCancel = actions::onBeginnerCancel)
    }
}

/**
 * Barra do topo, no tema escuro: voltar (com a dica do leitor), a barra de progresso no lugar do título e "Mais
 * opções"; embaixo, "Trecho N de até 8" (ou "Teste concluído"), que quebra em 2 linhas com fonte grande. A barra
 * mostra os itens já respondidos sobre 8 e completa no fim, também quando o teste para cedo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlacementTopBar(
    test: PlacementTestUiState,
    actions: OnboardingActions,
    reducedMotion: Boolean,
    progressFocus: FocusRequester,
) {
    val backHint = stringResource(R.string.placement_back_hint)
    val media = MoonglishTheme.extendedColors
    val item = test as? PlacementTestUiState.Item
    val maxItems = item?.item?.maxItems ?: (test as? PlacementTestUiState.Done)?.maxItems ?: DEFAULT_MAX_ITEMS
    val answered =
        when (test) {
            is PlacementTestUiState.Item -> test.answered
            is PlacementTestUiState.Done -> test.maxItems
            else -> 0
        }
    val text =
        if (test is PlacementTestUiState.Done) {
            stringResource(R.string.placement_progress_done)
        } else {
            stringResource(R.string.placement_progress, item?.shownPosition ?: 1, maxItems)
        }
    val fraction by animateFloatAsState(
        targetValue = (answered.toFloat() / maxItems).coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) snap() else tween(MoonglishMotion.MEDIUM_MILLIS, easing = LinearOutSlowInEasing),
        label = "progresso do teste",
    )
    TopAppBar(
        title = {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = MoonglishSize.touchMin)
                        .testTag(OnboardingTestTags.PLACEMENT_PROGRESS)
                        .focusRequester(progressFocus)
                        .focusable()
                        .clearAndSetSemantics {
                            contentDescription = text
                            progressBarRangeInfo = ProgressBarRangeInfo(answered.toFloat(), 0f..maxItems.toFloat())
                        },
                contentAlignment = Alignment.Center,
            ) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainer,
                )
            }
        },
        navigationIcon = {
            IconButton(
                onClick = actions::onPlacementBack,
                modifier =
                    Modifier
                        .size(MoonglishSize.touchMin)
                        .semantics {
                            onClick(label = backHint) {
                                actions.onPlacementBack()
                                true
                            }
                        }.testTag(OnboardingTestTags.PLACEMENT_BACK),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.placement_back_a11y),
                )
            }
        },
        actions = {
            val shown = item?.takeUnless { it.loading }?.item
            PlacementMoreOptions(
                itemId = shown?.id,
                credit = shown?.clip?.credit,
                onVisibilityChanged = actions::onPlacementOptionsVisible,
            )
        },
        windowInsets = WindowInsets.statusBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = media.mediaBackground,
                navigationIconContentColor = media.onMedia,
                actionIconContentColor = media.onMedia,
            ),
    )
    Text(
        text = text,
        style = MoonglishTypography.label,
        color = media.onMedia,
        textAlign = TextAlign.Center,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = MoonglishSpacing.md)
                // O leitor lê o progresso uma vez só, na barra.
                .semantics { hideFromAccessibility() }
                .testTag(OnboardingTestTags.PLACEMENT_PROGRESS_TEXT),
    )
}

/**
 * "Mais opções" com "Créditos do trecho", que abre o mesmo sheet da Lição (P41c): obra, origem e o crédito da
 * licença. Desativado enquanto não há trecho. Aberto, o trecho para e não volta sozinho ao fechar.
 *
 * O menu e o sheet são do item [itemId] na tela: sem item (enviando a resposta, carregando o trecho) ou com outro
 * item, eles começam fechados, e o reenvio automático quando a rede volta não os abre no item seguinte.
 */
@Composable
private fun PlacementMoreOptions(
    itemId: String?,
    credit: Credit?,
    onVisibilityChanged: (Boolean) -> Unit,
) {
    var expanded by remember(itemId) { mutableStateOf(false) }
    var creditsOpen by rememberSaveable(itemId) { mutableStateOf(false) }
    val held = expanded || (creditsOpen && credit != null)
    DisposableEffect(held) {
        if (held) onVisibilityChanged(true)
        onDispose { if (held) onVisibilityChanged(false) }
    }
    Box {
        IconButton(
            onClick = { expanded = true },
            enabled = credit != null,
            modifier = Modifier.size(MoonglishSize.touchMin).testTag(OnboardingTestTags.PLACEMENT_MORE),
        ) {
            Icon(painter = painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.lesson_more_a11y))
        }
        DropdownMenu(
            expanded = expanded && credit != null,
            onDismissRequest = { expanded = false },
            // O menu abre numa janela própria e não herda o `testTagsAsResourceId` da primeira abertura.
            modifier = Modifier.semantics { testTagsAsResourceId = true },
        ) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.lesson_menu_credits), style = MoonglishTypography.body) },
                onClick = {
                    expanded = false
                    creditsOpen = true
                },
                modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(OnboardingTestTags.PLACEMENT_MENU_CREDITS),
            )
        }
    }
    if (creditsOpen && credit != null) {
        LessonCreditsSheet(credit = credit, onDismiss = { creditsOpen = false })
    }
}

/**
 * A área do trecho: o vídeo 9:16 sem legenda, com o rótulo "Sem legenda" no canto e o toque que pausa e retoma;
 * ou o carregando, ou o erro com "Tentar de novo" (o teste que não começou, o trecho que não carregou).
 */
@Composable
private fun PlacementClipArea(
    test: PlacementTestUiState,
    player: Player?,
    actions: OnboardingActions,
    modifier: Modifier = Modifier,
) {
    val item = test as? PlacementTestUiState.Item
    Box(modifier = modifier.padding(horizontal = MoonglishSpacing.md), contentAlignment = Alignment.Center) {
        if (item != null && !item.loading) {
            PlacementVideo(item = item, player = player, onToggle = actions::onPlacementTogglePlay)
        }
        when {
            test is PlacementTestUiState.Starting ->
                ClipLoading(R.string.placement_loading_first)
            test is PlacementTestUiState.StartFailed ->
                key(test.noticeCount) {
                    ClipFailure(
                        title =
                            if (test.notice ==
                                FailureNotice.OFFLINE
                            ) {
                                R.string.placement_offline_title
                            } else {
                                R.string.placement_error_start_title
                            },
                        body =
                            if (test.notice ==
                                FailureNotice.OFFLINE
                            ) {
                                R.string.placement_offline_body
                            } else {
                                R.string.placement_error_start_body
                            },
                        offline = test.notice == FailureNotice.OFFLINE,
                        onRetry = actions::onPlacementRetry,
                        modifier = Modifier.testTag(OnboardingTestTags.PLACEMENT_START_ERROR),
                    )
                }
            item == null -> Unit
            item.loading ->
                ClipLoading(if (item.sending || item.afterAnswer) R.string.placement_loading_next else R.string.placement_loading_first)
            item.clip == PlacementClipStatus.Loading -> ClipLoading(R.string.placement_loading_first)
            item.clip is PlacementClipStatus.Failed -> {
                val offline = item.clip.offline
                ClipFailure(
                    title = if (offline) R.string.placement_offline_title else R.string.placement_error_clip_title,
                    body = if (offline) R.string.placement_offline_body else R.string.placement_error_clip_body,
                    offline = offline,
                    onRetry = actions::onPlacementRetry,
                    modifier = Modifier.testTag(OnboardingTestTags.PLACEMENT_CLIP_ERROR),
                )
            }
        }
    }
}

/** O vídeo do trecho (decorativo para o leitor), coberto pelo alvo do toque que pausa e retoma. */
@Composable
private fun PlacementVideo(
    item: PlacementTestUiState.Item,
    player: Player?,
    onToggle: () -> Unit,
) {
    val description = stringResource(if (item.playing) R.string.placement_clip_a11y_playing else R.string.placement_clip_a11y_paused)
    val ready = item.clip == PlacementClipStatus.Ready
    Box(
        modifier =
            Modifier
                .fillMaxHeight()
                .aspectRatio(CLIP_ASPECT_RATIO, matchHeightConstraintsFirst = true)
                .clip(RoundedCornerShape(MoonglishRadius.md))
                .background(MoonglishTheme.extendedColors.mediaBackground),
    ) {
        if (player != null && item.clip !is PlacementClipStatus.Failed) {
            ClipFrame(
                player = player,
                contentScale = ContentScale.Fit,
                onTextureView = {},
                modifier = Modifier.fillMaxSize().clearAndSetSemantics {},
                shutter = {},
            )
        }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .clickable(enabled = ready, onClick = onToggle)
                    .semantics {
                        contentDescription = description
                        role = Role.Button
                    }.testTag(OnboardingTestTags.PLACEMENT_CLIP),
        )
        NoSubtitleLabel(Modifier.align(Alignment.TopStart).padding(MoonglishSpacing.sm))
    }
}

/** "Sem legenda" sobre o vídeo, em `media-scrim`, com a fonte limitada a 1,3x; o leitor lê o mesmo texto. */
@Composable
private fun NoSubtitleLabel(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(NO_SUBTITLE_MAX_FONT_SCALE))) {
        Surface(
            color = MoonglishTheme.extendedColors.mediaScrim,
            shape = RoundedCornerShape(MoonglishRadius.sm),
            modifier = modifier.testTag(OnboardingTestTags.PLACEMENT_NO_SUBTITLE),
        ) {
            Text(
                text = stringResource(R.string.placement_no_subtitle),
                style = MoonglishTypography.label,
                color = MoonglishTheme.extendedColors.onMedia,
                modifier = Modifier.padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.xs),
            )
        }
    }
}

/** Indicador circular do sistema em `on-media` e o texto, anunciado como região viva educada. */
@Composable
private fun ClipLoading(label: Int) {
    val text = stringResource(label)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        modifier =
            Modifier
                .testTag(OnboardingTestTags.PLACEMENT_LOADING)
                .clearAndSetSemantics {
                    contentDescription = text
                    liveRegion = LiveRegionMode.Polite
                },
    ) {
        CircularProgressIndicator(color = MoonglishTheme.extendedColors.onMedia)
        Text(text = text, style = MoonglishTypography.label, color = MoonglishTheme.extendedColors.onMedia, textAlign = TextAlign.Center)
    }
}

/** O que houve, o que fazer e "Tentar de novo" na área do trecho; nuvem cortada sem rede, alerta nos outros casos. */
@Composable
private fun ClipFailure(
    title: Int,
    body: Int,
    offline: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onMedia = MoonglishTheme.extendedColors.onMedia
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        modifier =
            modifier
                .fillMaxSize()
                .background(MoonglishTheme.extendedColors.mediaBackground)
                .verticalScroll(rememberScrollState())
                .padding(MoonglishSpacing.md),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            Icon(
                painter = painterResource(if (offline) R.drawable.ic_state_offline else R.drawable.ic_state_error),
                contentDescription = null,
                tint = onMedia,
            )
            Text(text = stringResource(title), style = MoonglishTypography.itemTitle, color = onMedia, textAlign = TextAlign.Center)
            Text(text = stringResource(body), style = MoonglishTypography.supporting, color = onMedia, textAlign = TextAlign.Center)
        }
        Button(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(OnboardingTestTags.PLACEMENT_CLIP_RETRY),
        ) {
            Text(text = stringResource(R.string.common_retry), style = MoonglishTypography.label)
        }
    }
}

/** Tocar e pausar (48 dp, o rótulo muda com o estado) e "Ouvir de novo". Sem 0,75x, sem barra de tempo. */
@Composable
private fun PlacementControls(
    item: PlacementTestUiState.Item,
    onTogglePlay: () -> Unit,
    onReplay: () -> Unit,
) {
    val ready = item.clip == PlacementClipStatus.Ready
    val onMedia = MoonglishTheme.extendedColors.onMedia
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onTogglePlay,
            enabled = ready,
            colors = IconButtonDefaults.iconButtonColors(contentColor = onMedia),
            modifier = Modifier.size(MoonglishSize.touchMin).testTag(OnboardingTestTags.PLACEMENT_PLAY),
        ) {
            Icon(
                painter = painterResource(if (item.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                contentDescription = stringResource(if (item.playing) R.string.placement_pause_a11y else R.string.placement_play_a11y),
            )
        }
        FilledTonalButton(
            onClick = onReplay,
            enabled = ready,
            modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(OnboardingTestTags.PLACEMENT_REPLAY),
        ) {
            Icon(painter = painterResource(R.drawable.ic_replay), contentDescription = null)
            Spacer(Modifier.width(MoonglishSpacing.sm))
            Text(text = stringResource(R.string.placement_replay), style = MoonglishTypography.label)
        }
    }
}

/** Linha da obra: obra · origem, sem o nível do item; o leitor lê "Obra: ... Origem: ...". */
@Composable
private fun PlacementSource(
    credit: Credit,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.placement_source_a11y, credit.workTitle, credit.origin)
    Text(
        text = stringResource(R.string.placement_source, credit.workTitle, credit.origin),
        style = MoonglishTypography.label,
        color = color,
        modifier =
            modifier
                .testTag(OnboardingTestTags.PLACEMENT_SOURCE)
                .clearAndSetSemantics { contentDescription = description },
    )
}

/**
 * O painel, no tema do sistema: a pergunta (cabeçalho), a dica só no item 1 e as alternativas, que rolam com
 * fonte grande; no rodapé, fixos, as faixas de erro, "Responder" e "Sou iniciante". Carregando, o esqueleto e
 * nada no rodapé; com o teste sem começar, vazio.
 */
@Composable
private fun PlacementPanel(
    state: OnboardingUiState.Placement,
    test: PlacementTestUiState,
    actions: OnboardingActions,
    largeFont: Boolean,
    modifier: Modifier = Modifier,
) {
    val item = (test as? PlacementTestUiState.Item)?.takeUnless { it.loading }
    Column(
        modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            when {
                item != null -> {
                    if (largeFont) PlacementSource(credit = item.item.clip.credit, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PlacementQuestion(item = item, enabled = !state.confirming && !state.saving, onSelect = actions::onPlacementSelect)
                }
                test is PlacementTestUiState.StartFailed -> Unit
                else -> PlacementSkeleton()
            }
        }
        if (item != null) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                item.sendFailure?.let { failure -> SendFailureBanner(failure = failure, noticeCount = item.noticeCount) }
                state.notice?.let { notice -> BeginnerFailureBanner(notice, state.noticeCount, state.saving, actions::onBeginnerRetry) }
                AnswerButton(item = item, busy = state.confirming || state.saving, onClick = actions::onPlacementAnswer)
                BeginnerLink(saving = state.saving, onClick = actions::onBeginner)
            }
        }
    }
}

/** A pergunta da API (cabeçalho), a dica no item 1 e as 3 alternativas como grupo de escolha única. */
@Composable
private fun PlacementQuestion(
    item: PlacementTestUiState.Item,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = item.item.prompt,
        style = MoonglishTypography.itemTitle,
        color = colors.onSurface,
        modifier = Modifier.fillMaxWidth().semantics { heading() }.testTag(OnboardingTestTags.PLACEMENT_QUESTION),
    )
    if (item.item.position == 1) {
        Text(
            text = stringResource(R.string.placement_hint_first),
            style = MoonglishTypography.supporting,
            color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().testTag(OnboardingTestTags.PLACEMENT_HINT),
        )
    }
    val options = item.item.options
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectableGroup()
                .semantics { collectionInfo = CollectionInfo(rowCount = options.size, columnCount = 1) }
                .testTag(OnboardingTestTags.PLACEMENT_OPTIONS),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        options.forEachIndexed { index, option ->
            PlacementOptionRow(
                option = option,
                index = index,
                selected = option.id == item.selectedOptionId,
                enabled = enabled && item.answerable,
                onSelect = { onSelect(option.id) },
            )
        }
    }
}

/**
 * Uma alternativa: a linha inteira é o botão de opção, com 48 dp ou mais e o texto inteiro, sem reticências.
 * Escolhida: `primary-container`, contorno `primary` de 2 dp e o círculo preenchido (a cor nunca é o único sinal).
 */
@Composable
private fun PlacementOptionRow(
    option: ChoiceOption,
    index: Int,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(MoonglishRadius.md)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = MoonglishSize.touchMin)
                .clip(shape)
                .background(if (selected) colors.primaryContainer else Color.Transparent)
                .border(
                    width = if (selected) MoonglishSpacing.xs / 2 else MoonglishSpacing.xs / 4,
                    color = if (selected) colors.primary else colors.outline,
                    shape = shape,
                ).selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
                .semantics { collectionItemInfo = CollectionItemInfo(rowIndex = index, rowSpan = 1, columnIndex = 0, columnSpan = 1) }
                .padding(end = MoonglishSpacing.md)
                .testTag(OnboardingTestTags.placementOption(index)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A linha inteira é o rádio (selectable); o círculo é só desenho.
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            colors = RadioButtonDefaults.colors(selectedColor = colors.primary, unselectedColor = colors.outline),
            modifier = Modifier.size(MoonglishSize.touchMin),
        )
        Text(
            text = option.text,
            style = MoonglishTypography.body,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            modifier = Modifier.weight(1f).padding(vertical = MoonglishSpacing.sm),
        )
    }
}

/** Esqueleto da pergunta e das 3 alternativas em `skeleton`, sem brilho; fora do leitor (o carregando fala). */
@Composable
private fun PlacementSkeleton() {
    val color = MoonglishTheme.extendedColors.skeleton
    Column(
        modifier = Modifier.fillMaxWidth().testTag(OnboardingTestTags.PLACEMENT_SKELETON).clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Box(
            Modifier
                .fillMaxWidth(SKELETON_QUESTION_FRACTION)
                .height(MoonglishSpacing.lg)
                .background(color, RoundedCornerShape(MoonglishRadius.sm)),
        )
        repeat(3) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(MoonglishSize.touchMin)
                    .background(color, RoundedCornerShape(MoonglishRadius.md)),
            )
        }
    }
}

/** "Sua resposta não foi enviada" (ou "Sem internet"), acima de "Responder", anunciada ao aparecer. */
@Composable
private fun SendFailureBanner(
    failure: FailureNotice,
    noticeCount: Int,
) {
    key(noticeCount) {
        val offline = failure == FailureNotice.OFFLINE
        NoticeBanner(
            title = stringResource(if (offline) R.string.placement_offline_title else R.string.placement_error_send_title),
            body = stringResource(if (offline) R.string.placement_offline_send_body else R.string.placement_error_send_body),
            offline = offline,
            modifier = Modifier.testTag(OnboardingTestTags.PLACEMENT_SEND_NOTICE),
        )
    }
}

/** "Não deu para salvar o nível A1", com o próprio "Tentar de novo"; o item continua respondível. */
@Composable
private fun BeginnerFailureBanner(
    notice: FailureNotice,
    noticeCount: Int,
    saving: Boolean,
    onRetry: () -> Unit,
) {
    key(noticeCount) {
        val offline = notice == FailureNotice.OFFLINE
        NoticeBanner(
            title = stringResource(if (offline) R.string.placement_offline_title else R.string.placement_error_beginner_title),
            body = stringResource(R.string.placement_error_beginner_body),
            offline = offline,
            modifier = Modifier.testTag(OnboardingTestTags.PLACEMENT_NOTICE),
            action = {
                TextButton(
                    onClick = onRetry,
                    enabled = !saving,
                    modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(OnboardingTestTags.PLACEMENT_RETRY),
                ) {
                    Text(text = stringResource(R.string.common_retry), style = MoonglishTypography.label)
                }
            },
        )
    }
}

/**
 * "Responder", ativo só com uma alternativa escolhida (desativado, o leitor diz por quê). Depois de uma falha ao
 * enviar, "Tentar de novo" reenvia a mesma resposta; trocar a alternativa volta a "Responder".
 */
@Composable
private fun AnswerButton(
    item: PlacementTestUiState.Item,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val hint = stringResource(R.string.placement_answer_disabled_hint)
    val chosen = item.selectedOptionId != null
    Button(
        onClick = onClick,
        enabled = chosen && item.answerable && !busy,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = MoonglishSize.touchMin)
                .semantics { if (!chosen) stateDescription = hint }
                .testTag(OnboardingTestTags.PLACEMENT_ANSWER),
    ) {
        Text(
            text = stringResource(if (item.sendFailure != null) R.string.common_retry else R.string.placement_answer),
            style = MoonglishTypography.label,
        )
    }
}

/** "Sou iniciante, começar do A1" (M10), botão de texto; gravando, o carregando no lugar do texto. */
@Composable
private fun BeginnerLink(
    saving: Boolean,
    onClick: () -> Unit,
) {
    val hint = stringResource(R.string.placement_beginner_hint)
    TextButton(
        onClick = onClick,
        enabled = !saving,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = MoonglishSize.touchMin)
                .semantics {
                    if (!saving) {
                        onClick(label = hint) {
                            onClick()
                            true
                        }
                    }
                }.testTag(OnboardingTestTags.PLACEMENT_BEGINNER),
    ) {
        if (saving) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                CircularProgressIndicator(modifier = Modifier.size(MoonglishSpacing.md), strokeWidth = MoonglishSpacing.xs / 2)
                Text(text = stringResource(R.string.placement_beginner_saving), style = MoonglishTypography.label)
            }
        } else {
            Text(text = stringResource(R.string.placement_beginner), style = MoonglishTypography.label, textAlign = TextAlign.Center)
        }
    }
}

/**
 * "Começar do A1?" (L4): alerta do sistema com os dois botões no mesmo peso, nenhum em vermelho. Tocar fora ou
 * voltar cancela, como "Continuar o teste".
 */
@Composable
private fun BeginnerConfirmDialog(
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        // O alerta abre numa janela própria e não herda o `testTagsAsResourceId` do OnboardingFlow.
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        title = {
            Text(
                text = stringResource(R.string.placement_beginner_confirm_title),
                style = MoonglishTypography.sectionTitle,
                modifier = Modifier.semantics { heading() },
            )
        },
        text = { Text(text = stringResource(R.string.placement_beginner_confirm_body), style = MoonglishTypography.body) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(OnboardingTestTags.CONFIRM_ACCEPT),
            ) {
                Text(text = stringResource(R.string.placement_beginner_confirm_accept), style = MoonglishTypography.label)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(OnboardingTestTags.CONFIRM_CANCEL),
            ) {
                Text(text = stringResource(R.string.placement_beginner_confirm_cancel), style = MoonglishTypography.label)
            }
        },
    )
}

/** Ações vazias para as prévias. */
private object PreviewActions : OnboardingActions {
    override fun onStart() = Unit

    override fun onConsentAccept() = Unit

    override fun onConsentDecline() = Unit

    override fun onConsentDismiss() = Unit

    override fun onPlacementBack() = Unit

    override fun onPlacementSelect(optionId: String) = Unit

    override fun onPlacementAnswer() = Unit

    override fun onPlacementRetry() = Unit

    override fun onPlacementTogglePlay() = Unit

    override fun onPlacementReplay() = Unit

    override fun onPlacementOptionsVisible(visible: Boolean) = Unit

    override fun onPlacementForeground(foreground: Boolean) = Unit

    override fun onPlacementScreenReader(enabled: Boolean) = Unit

    override fun onBeginner() = Unit

    override fun onBeginnerCancel() = Unit

    override fun onBeginnerConfirm() = Unit

    override fun onBeginnerRetry() = Unit

    override fun onGoalSelected(goal: Int) = Unit

    override fun onStartLesson() = Unit
}

/** Item de exemplo do contrato (`primeiro-item`), só para as prévias. */
private val previewItem =
    PlacementItem(
        id = "0197c9e0-ca00-7000-8000-000000000001",
        position = 1,
        maxItems = 8,
        clip =
            PlacementClip(
                id = "0197c9e0-2a00-7000-8000-000000000001",
                durationMs = 4_200,
                credit =
                    Credit(
                        workTitle = "Curta de exemplo 1",
                        origin = "cena 3, 0:12",
                        attribution = "Curta fictício para testes, licença CC BY 4.0",
                    ),
                playback = Playback(clipId = "0197c9e0-2a00-7000-8000-000000000001", hlsUrl = "", expiresAt = Instant.EPOCH),
            ),
        prompt = "O que ele quis dizer?",
        options =
            listOf(
                ChoiceOption("0197c9e0-cb00-7000-8000-000000000011", "Ele pergunta se você quer ir."),
                ChoiceOption("0197c9e0-cb00-7000-8000-000000000012", "Ele diz que já vai embora."),
                ChoiceOption("0197c9e0-cb00-7000-8000-000000000013", "Ele pede para você esperar."),
            ),
    )

@Preview(name = "S-03 item, claro")
@Preview(name = "S-03 item, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "S-03 item, fonte grande", fontScale = 2f)
@Composable
private fun PlacementItemPreview() {
    MoonglishTheme {
        PlacementScreen(
            state = OnboardingUiState.Placement(),
            test =
                PlacementTestUiState.Item(
                    item = previewItem,
                    clip = PlacementClipStatus.Ready,
                    shown = true,
                    selectedOptionId = previewItem.options[1].id,
                ),
            actions = PreviewActions,
            reducedMotion = true,
        )
    }
}

@Preview(name = "S-03 resposta não enviada")
@Composable
private fun PlacementSendFailurePreview() {
    MoonglishTheme {
        PlacementScreen(
            state = OnboardingUiState.Placement(),
            test =
                PlacementTestUiState.Item(
                    item = previewItem.copy(position = 3),
                    clip = PlacementClipStatus.Ready,
                    shown = true,
                    selectedOptionId = previewItem.options[0].id,
                    sendFailure = FailureNotice.ERROR,
                ),
            actions = PreviewActions,
            reducedMotion = true,
        )
    }
}

@Preview(name = "S-03 carregando")
@Composable
private fun PlacementLoadingPreview() {
    MoonglishTheme {
        PlacementScreen(
            state = OnboardingUiState.Placement(),
            test = PlacementTestUiState.Starting,
            actions = PreviewActions,
            reducedMotion = true,
        )
    }
}

@Preview(name = "S-03 trecho não carregou")
@Composable
private fun PlacementClipFailurePreview() {
    MoonglishTheme {
        PlacementScreen(
            state = OnboardingUiState.Placement(),
            test = PlacementTestUiState.Item(item = previewItem, clip = PlacementClipStatus.Failed(offline = true)),
            actions = PreviewActions,
            reducedMotion = true,
        )
    }
}
