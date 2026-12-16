package com.moonglish.app.feature.onboarding

import android.content.res.Configuration
import android.view.TextureView
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.Player
import com.moonglish.app.R
import com.moonglish.app.data.lessons.ChoiceOption
import com.moonglish.app.data.lessons.Credit
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.placement.PlacementClip
import com.moonglish.app.data.placement.PlacementItem
import com.moonglish.app.designsystem.component.MoonglishOption
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.component.MoonglishProgressBar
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
import com.moonglish.app.feature.today.LessonCreditsSheet
import com.moonglish.app.feature.today.LocalExerciseStillFrames
import com.moonglish.app.feature.today.exercisePanelHeading
import com.moonglish.app.feature.today.rememberScreenReaderEnabled
import com.moonglish.app.feature.today.requestFocusAfterFrame
import com.moonglish.app.media.ClipFrame
import com.moonglish.app.media.ClipTextureView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import java.time.Instant

/**
 * Modo respondendo: a parte de cima (trecho inteiro e pausado) fica com 40% da altura e o painel com o resto, como o
 * exercício da S-09 com 5% a mais para as 3 alternativas caberem sem rolar no Galaxy A26 (V7). Igual com fonte grande:
 * o painel rola por dentro e a parte de cima nunca fica abaixo de 30%.
 */
private const val TOP_FRACTION = 0.4f

/** Quanto a S-03 encolhe no fim do gesto de voltar preditivo, mostrando que vai sair. */
private const val BACK_PREVIEW_SCALE = 0.1f

/** Os tempos da S-03 que a tela conta (rodada R4 da identidade nova), em ms. */
object PlacementMotion {
    /**
     * R4.2: com a resposta aceita, a tela fica parada este tempo no item respondido, com a alternativa marcada e
     * "Resposta enviada", antes de o próximo item entrar. O mesmo para qualquer resposta, com ou sem "Remover
     * animações"; o próximo trecho carrega por trás enquanto isso.
     */
    const val ANSWER_SENT_PAUSE_MILLIS = 1_000L
}

/** O máximo de itens antes de a API dizer (o contrato fixa 8). */
private const val DEFAULT_MAX_ITEMS = 8

/** A página do teste sem item: o carregando do item 1 e o teste que não começou. */
private const val PAGE_START = "placement_start"

/**
 * Ordem do leitor de tela (estados.md, seção 9): a linha do topo primeiro; no modo respondendo, o painel antes dos
 * controles do trecho; depois "Sem legenda", o trecho, Tocar e "Ouvir de novo" e o pé (ou a linha da obra).
 */
private const val TRAVERSAL_TOP_ROW = -2f
private const val TRAVERSAL_PANEL = -1f
private const val TRAVERSAL_NO_SUBTITLE = 0f
private const val TRAVERSAL_CLIP = 1f
private const val TRAVERSAL_CONTROLS = 2f
private const val TRAVERSAL_FOOT = 3f

/**
 * Como o vídeo do trecho está enquadrado: [ContentScale.Crop] em tela cheia no modo ouvindo, [ContentScale.Fit] na
 * parte de cima no modo respondendo. Só para os testes; o leitor de tela não lê.
 */
val PlacementClipContentScale = SemanticsPropertyKey<ContentScale>("PlacementClipContentScale")
private var SemanticsPropertyReceiver.clipContentScale by PlacementClipContentScale

/** De que item é a página da camada do item (o id dele), para os testes da troca. O leitor de tela não lê. */
val PlacementPageKey = SemanticsPropertyKey<String>("PlacementPageKey")
private var SemanticsPropertyReceiver.placementPageKey by PlacementPageKey

/**
 * Se a superfície do player aparece ([OnboardingTestTags.PLACEMENT_VIDEO_SURFACE]): escondida na página do item
 * respondido, que mostra o último quadro parado. Só para os testes; o leitor de tela não lê.
 */
val PlacementSurfaceShown = SemanticsPropertyKey<Boolean>("PlacementSurfaceShown")
private var SemanticsPropertyReceiver.surfaceShown by PlacementSurfaceShown

/**
 * Se a superfície do player ([OnboardingTestTags.PLACEMENT_VIDEO_SURFACE]) já desenhou um quadro: até lá, a página que
 * entra mostra o primeiro quadro do trecho parado ([OnboardingTestTags.PLACEMENT_INCOMING_FRAME]). Só para os testes;
 * o leitor de tela não lê.
 */
val PlacementSurfaceDrawn = SemanticsPropertyKey<Boolean>("PlacementSurfaceDrawn")
private var SemanticsPropertyReceiver.surfaceHasDrawn by PlacementSurfaceDrawn

/**
 * S-03 Teste de nível no formato vertical do feed e da Lição (estados.md, seção 9, versão 1.1; spec 13c, V1 a V7).
 *
 * - **Camada fixa**, por cima de tudo e parada em todas as transições: voltar, a barra do progresso (só a barra; o
 *   leitor lê "Trecho N de até 8", R4.1) e "Mais opções" em discos e pílula `media-scrim`, e "Sem legenda" embaixo,
 *   à esquerda.
 * - **Modo ouvindo**, até o primeiro fim do trecho: o trecho em tela cheia, cortado como no feed (Crop), com Tocar e
 *   "Ouvir de novo" na coluna da direita e o pé com a dica (só no item 1), a linha da obra e "Sou iniciante". Sem
 *   pergunta na tela.
 * - **Modo respondendo**, depois do primeiro fim: o trecho inteiro e pausado na parte de cima (40%), com o fundo
 *   borrado (P32) e os controles à esquerda; a linha da obra numa faixa de 28 dp; o painel com a pergunta, a dica no
 *   item 1, as 3 alternativas e, fixos no rodapé, as faixas de erro, "Responder" e "Sou iniciante". O painel sobe em
 *   350 ms, como o exercício da S-09; com "Remover animações", esmaece em 200 ms. "Ouvir de novo" não o esconde.
 * - **Troca de item**: com a resposta aceita, o item respondido fica parado [PlacementMotion.ANSWER_SENT_PAUSE_MILLIS]
 *   com a alternativa marcada e "Resposta enviada", anunciado (R4.2), e depois até o próximo trecho ter o primeiro
 *   quadro, com teto de 1 s (Q19, [PlacementTestUiState.Item.waitingToEnter]); então ele sai pela borda de cima e o
 *   próximo entra de baixo, em 350 ms com a curva de entrada, sem pager, gesto nem ação de rolagem. Com "Remover
 *   animações", a pausa é a mesma e a troca é por esmaecimento de 200 ms. O item 1, o recomeço do 409 e o fim não
 *   deslizam. No fim, o item respondido fica parado com "Resposta enviada" ("Teste concluído" para o leitor).
 *
 * Voltar (o disco e o do sistema, com o gesto preditivo) leva à S-02 e descarta o teste. Com a confirmação, o menu ou
 * o sheet abertos, o voltar fecha só eles. Nada na tela diz se a resposta estava certa.
 */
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

    val paneTitle = stringResource(R.string.placement_title_a11y)
    val incoming = remember { mutableStateOf<IncomingFrame?>(null) }
    val (page, readIncomingFor) = rememberPlacementPage(test, incomingRead = incoming.value?.itemId)
    val slowClipFor = rememberSlowNextClip(test)
    val pageItem = page as? PlacementTestUiState.Item
    val progressFocus = remember { FocusRequester() }
    // Ao chegar cada item, o foco vai para o progresso, que o leitor anuncia antes de o trecho tocar.
    LaunchedEffect(pageItem?.item?.id, pageItem?.shown) { if (pageItem?.shown == true) progressFocus.requestFocusAfterFrame() }
    // O trecho começa abaixo da linha do topo no modo respondendo (e, com fonte grande, abaixo de "Sem legenda").
    var topRowHeight by remember { mutableIntStateOf(0) }
    var noSubtitleHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val topInset = WindowInsets.safeDrawing.getTop(density)
    val largeFont = density.fontScale >= LARGE_FONT_SCALE
    val videoTop =
        with(density) {
            val belowRow = (topInset + topRowHeight).toDp() + MoonglishSpacing.sm
            if (largeFont) belowRow + noSubtitleHeight.toDp() + MoonglishSpacing.sm else belowRow
        }
    MoonglishTheme(darkTheme = true) {
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (!reducedMotion) {
                            val scale = 1f - BACK_PREVIEW_SCALE * backProgress
                            scaleX = scale
                            scaleY = scale
                        }
                    }.background(MoonglishTheme.extendedColors.mediaBackground)
                    .semantics {
                        this.paneTitle = paneTitle
                        isTraversalGroup = true
                    }.testTag(OnboardingTestTags.PLACEMENT),
        ) {
            PlacementPages(
                page = page,
                state = state,
                actions = actions,
                player = player,
                reducedMotion = reducedMotion,
                videoTop = videoTop,
                incoming = incoming.value,
                readIncomingFor = readIncomingFor,
                onIncomingFrame = { incoming.value = it },
                slowClipFor = slowClipFor,
            )
            PlacementFixedLayer(
                test = test,
                page = page,
                actions = actions,
                reducedMotion = reducedMotion,
                progressFocus = progressFocus,
                onTopRowHeight = { topRowHeight = it },
                onNoSubtitleHeight = { noSubtitleHeight = it },
            )
        }
    }
    if (state.confirming) {
        BeginnerConfirmDialog(onConfirm = actions::onBeginnerConfirm, onCancel = actions::onBeginnerCancel)
    }
}

/**
 * O que a S-03 mostra na camada do item ([page]) e, num quadro só, de que item a página do item respondido lê o
 * primeiro quadro do trecho novo ([readIncomingFor]).
 */
private data class ShownPage(
    val page: PlacementTestUiState,
    val readIncomingFor: String?,
)

/**
 * O que a S-03 mostra agora a partir do estado do controlador ([test]):
 * - o item que chegou depois de uma resposta, durante a pausa de [PlacementMotion.ANSWER_SENT_PAUSE_MILLIS]
 *   (R4.2): o item respondido, parado com a alternativa marcada e "Resposta enviada";
 * - o mesmo item, depois da pausa, enquanto ainda espera o primeiro quadro (Q19): o item respondido, igual;
 * - o mesmo item, já liberado, até a página do item respondido ler da superfície escondida dela o primeiro quadro
 *   do trecho novo ([incomingRead] é o item da última leitura): um quadro a mais, para a página que entra ter esse
 *   quadro desde o começo da troca (ticket 05, subtarefa b3);
 * - o fim do teste: o item respondido, parado com "Resposta enviada" ("Teste concluído" fica na camada fixa);
 * - o item 1 (ou o do recomeço do 409) antes de o trecho ficar pronto: o carregando da página sem item;
 * - o resto, como está.
 */
@Composable
private fun rememberPlacementPage(
    test: PlacementTestUiState,
    incomingRead: String?,
): ShownPage {
    val last = remember { mutableStateOf<PlacementTestUiState.Item?>(null) }
    // O item respondido depois de o servidor aceitar a resposta, também quando a tela não chegou a desenhar o envio
    // (resposta rápida): tudo desativado, a alternativa marcada, "Resposta enviada" no lugar de "Responder", menu
    // fechado. A mesma página para qualquer resposta: nada diz se ela estava certa.
    val answered = last.value?.copy(sending = true, playing = false, sent = true)
    // A pausa começa quando o próximo item chega e vale uma vez por item.
    val lastId = last.value?.item?.id
    val arrivedId = (test as? PlacementTestUiState.Item)?.takeIf { it.afterAnswer && lastId != null && lastId != it.item.id }?.item?.id
    var pausedFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(arrivedId) {
        val itemId = arrivedId ?: return@LaunchedEffect
        delay(PlacementMotion.ANSWER_SENT_PAUSE_MILLIS)
        pausedFor = itemId
    }
    var readIncomingFor: String? = null
    val page =
        when (test) {
            is PlacementTestUiState.Done -> answered ?: test
            is PlacementTestUiState.Item ->
                when {
                    last.value?.item?.id == test.item.id -> test
                    test.afterAnswer && answered != null && pausedFor != test.item.id -> answered
                    test.waitingToEnter && answered != null -> answered
                    test.afterAnswer && answered != null && incomingRead != test.item.id -> {
                        readIncomingFor = test.item.id
                        answered
                    }
                    !test.afterAnswer && !test.shown && test.clip == PlacementClipStatus.Loading -> PlacementTestUiState.Starting
                    else -> test
                }
            else -> test
        }
    SideEffect { if (page is PlacementTestUiState.Item) last.value = page }
    return ShownPage(page, readIncomingFor)
}

/**
 * R4.3 com a decisão do dono (I1 do code review, 2026-12-15): de que item o carregando entre trechos já mostra o
 * Lumi. O tempo conta da chegada do item depois de uma resposta (o fim da resposta), não da entrada da página: a
 * página entra depois da pausa de cerca de 1 s e da troca de até 1 s, e contar dali somava um fundo vazio na carga
 * lenta. A espera começa quando o trecho começa a carregar e a página que entra depois espera só o que falta
 * (`max(0, 500 - decorrido)`): na carga lenta o Lumi já está lá quando a página entra; pronto antes de
 * [OnboardingLumiMotion.PLACEMENT_DELAY_MILLIS], o trecho nunca mostra o Lumi.
 *
 * Cada carregamento do item conta do próprio começo: o "Tentar de novo" do trecho e a renovação da reprodução
 * esperam de novo, como antes. Nulo quando nenhum trecho passou desse tempo carregando.
 */
@Composable
private fun rememberSlowNextClip(test: PlacementTestUiState): String? {
    val loadingFor =
        (test as? PlacementTestUiState.Item)
            ?.takeIf { it.afterAnswer && it.clip == PlacementClipStatus.Loading }
            ?.item
            ?.id
    var slowFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(loadingFor) {
        slowFor = null
        val itemId = loadingFor ?: return@LaunchedEffect
        delay(OnboardingLumiMotion.PLACEMENT_DELAY_MILLIS)
        slowFor = itemId
    }
    return slowFor?.takeIf { it == loadingFor }
}

/**
 * O primeiro quadro do trecho do item [itemId], lido da superfície escondida da página do item respondido quando a
 * troca foi liberada. [image] é `null` quando não deu para ler ou quando a superfície ainda não tinha quadro do
 * trecho novo (a troca pelo teto de 1 s).
 */
private class IncomingFrame(
    val itemId: String,
    val image: ImageBitmap?,
)

/** A chave da página: o item, ou a página sem item. Mudar de item com os dois na tela é a troca de baixo para cima. */
private fun PlacementTestUiState.pageKey(): String = (this as? PlacementTestUiState.Item)?.item?.id ?: PAGE_START

/**
 * A camada do item. Troca de item a item de baixo para cima, em 350 ms com a curva de entrada do guia (Q18, R4.2), sem
 * `VerticalPager`: é animação, não página arrastável, e o leitor de tela não ganha ação de rolagem nem "Próximo
 * trecho". Com "Remover animações", e entre o carregando e um item (item 1, recomeço do 409), esmaecimento de 200 ms.
 * A página que sai fica com o último estado que mostrou.
 *
 * A página que entra nunca aparece vazia (ticket 05, subtarefa b3): do primeiro quadro da troca até a superfície dela
 * desenhar, ela mostra parado o primeiro quadro do trecho novo ([incoming]), que a página do item respondido leu da
 * superfície escondida dela ([readIncomingFor]) e entregou em [onIncomingFrame].
 */
@Composable
private fun PlacementPages(
    page: PlacementTestUiState,
    state: OnboardingUiState.Placement,
    actions: OnboardingActions,
    player: Player?,
    reducedMotion: Boolean,
    videoTop: Dp,
    incoming: IncomingFrame?,
    readIncomingFor: String?,
    onIncomingFrame: (IncomingFrame) -> Unit,
    slowClipFor: String?,
) {
    val key = page.pageKey()
    val shownPages = remember { mutableMapOf<String, PlacementTestUiState>() }
    SideEffect { shownPages[key] = page }
    val transition = updateTransition(targetState = key, label = "item do teste")
    // O fim da troca (o deslize ou, com "Remover animações", o esmaecimento) é o que libera o toque automático do item
    // que entrou, 300 ms depois (estados.md, seção 9, momento 5). A página que abre parada (a Activity recriada)
    // avisa logo; o controlador ignora o aviso de quem não trocou.
    val latestActions by rememberUpdatedState(actions)
    LaunchedEffect(transition) {
        snapshotFlow { transition.currentState.takeIf { it == transition.targetState && !transition.isRunning } }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { settled -> if (settled != PAGE_START) latestActions.onPlacementItemSettled(settled) }
    }
    transition.AnimatedContent(
        transitionSpec = {
            // Curvas do guia (R4.2): as duas páginas andam juntas com a de entrada; no esmaecimento, a que entra usa a de
            // entrada e a que sai, a de saída.
            if (!reducedMotion && initialState != PAGE_START && targetState != PAGE_START) {
                val slide = tween<IntOffset>(MoonglishMotion.MEDIUM_MILLIS, easing = MoonglishEasing.Enter)
                slideInVertically(slide) { height -> height } togetherWith slideOutVertically(slide) { height -> -height }
            } else {
                fadeIn(tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) togetherWith
                    fadeOut(tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Exit))
            }
        },
    ) { pageKey ->
        val shown = if (pageKey == key) page else shownPages[pageKey] ?: page
        Box(
            Modifier
                .fillMaxSize()
                .semantics { placementPageKey = pageKey }
                .testTag(OnboardingTestTags.PLACEMENT_PAGE),
        ) {
            when (shown) {
                is PlacementTestUiState.Item ->
                    PlacementItemPage(
                        item = shown,
                        state = state,
                        actions = actions,
                        player = player,
                        reducedMotion = reducedMotion,
                        videoTop = videoTop,
                        outgoing = pageKey != key,
                        incomingFrame = incoming?.takeIf { it.itemId == pageKey }?.image,
                        readIncomingFor = readIncomingFor.takeIf { pageKey == key },
                        onIncomingFrame = onIncomingFrame,
                        slowClip = slowClipFor == shown.item.id,
                    )
                is PlacementTestUiState.StartFailed ->
                    key(shown.noticeCount) {
                        val offline = shown.notice == FailureNotice.OFFLINE
                        ClipFailure(
                            title = if (offline) R.string.placement_offline_title else R.string.placement_error_start_title,
                            body = if (offline) R.string.placement_offline_body else R.string.placement_error_start_body,
                            offline = offline,
                            onRetry = actions::onPlacementRetry,
                            modifier = Modifier.fillMaxSize().testTag(OnboardingTestTags.PLACEMENT_START_ERROR),
                        )
                    }
                else -> ClipLoading(R.string.placement_loading_first, Modifier.align(Alignment.Center))
            }
        }
    }
}

/**
 * Camada fixa (sempre no tema escuro): voltar, a pílula do progresso e "Mais opções" numa linha logo abaixo da barra
 * de status e, com um item na tela, "Sem legenda" embaixo dela, à esquerda. A barra mostra os itens já respondidos
 * sobre 8 e anda junto com a troca de item; no fim, completa, também quando o teste para cedo. Na tela, só a barra
 * (R4.1); o leitor lê "Trecho N de até 8" e, no fim, "Teste concluído". "Sem legenda" cresce sem teto (V1).
 */
@Composable
private fun PlacementFixedLayer(
    test: PlacementTestUiState,
    page: PlacementTestUiState,
    actions: OnboardingActions,
    reducedMotion: Boolean,
    progressFocus: FocusRequester,
    onTopRowHeight: (Int) -> Unit,
    onNoSubtitleHeight: (Int) -> Unit,
) {
    val item = page as? PlacementTestUiState.Item
    val done = test is PlacementTestUiState.Done
    val maxItems = item?.item?.maxItems ?: (test as? PlacementTestUiState.Done)?.maxItems ?: DEFAULT_MAX_ITEMS
    val answered =
        when {
            done -> maxItems
            item != null -> item.item.position - 1
            else -> 0
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MoonglishSpacing.sm)
                    .onSizeChanged { onTopRowHeight(it.height) }
                    .semantics {
                        isTraversalGroup = true
                        traversalIndex = TRAVERSAL_TOP_ROW
                    },
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            verticalAlignment = Alignment.Top,
        ) {
            BackDisc(onBack = actions::onPlacementBack)
            ProgressPill(
                answered = answered,
                maxItems = maxItems,
                text =
                    if (done) {
                        stringResource(R.string.placement_progress_done)
                    } else {
                        stringResource(R.string.placement_progress, answered + 1, maxItems)
                    },
                reducedMotion = reducedMotion,
                focus = progressFocus,
                modifier = Modifier.weight(1f),
            )
            val shown = item?.takeUnless { it.loading }?.item
            PlacementMoreOptions(
                itemId = shown?.id,
                credit = shown?.clip?.credit,
                onVisibilityChanged = actions::onPlacementOptionsVisible,
            )
        }
        if (item != null) {
            NoSubtitleLabel(
                Modifier
                    .padding(start = MoonglishSpacing.md, top = MoonglishSpacing.sm)
                    .onSizeChanged { onNoSubtitleHeight(it.height) }
                    .semantics { traversalIndex = TRAVERSAL_NO_SUBTITLE },
            )
        }
    }
}

/** Voltar num disco `media-scrim` de 48 dp, com a dica do leitor ("Sai do teste..."). */
@Composable
private fun BackDisc(onBack: () -> Unit) {
    val backHint = stringResource(R.string.placement_back_hint)
    FilledIconButton(
        onClick = onBack,
        colors = mediaDiscColors(),
        modifier =
            Modifier
                .size(MoonglishSize.touchMin)
                .semantics {
                    onClick(label = backHint) {
                        onBack()
                        true
                    }
                }.testTag(OnboardingTestTags.PLACEMENT_BACK),
    ) {
        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.placement_back_a11y))
    }
}

/**
 * A barra grossa da identidade nova ([MoonglishProgressBar]) numa pílula `media-scrim`, só a barra, sem texto na tela
 * (identidade nova, rodada R4.1). O leitor lê [text] ("Trecho N de até 8" ou "Teste concluído") uma vez, no
 * elemento que cobre a pílula, com o valor do progresso e sem porcentagem; a barra cresce em 350 ms com o reflexo
 * (com "Remover animações", o preenchimento novo aparece por esmaecimento, sem crescer).
 */
@Composable
private fun ProgressPill(
    answered: Int,
    maxItems: Int,
    text: String,
    reducedMotion: Boolean,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val media = MoonglishTheme.extendedColors
    Box(
        modifier =
            modifier
                .heightIn(min = MoonglishSize.touchMin)
                .clip(MoonglishRadius.full)
                .background(media.mediaScrim),
    ) {
        // O leitor lê o progresso uma vez só, no elemento da pílula inteira: a barra fica de fora.
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = MoonglishSize.touchMin)
                    .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm)
                    .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            MoonglishProgressBar(
                progress = answered.toFloat() / maxItems,
                stateDescription = text,
                reducedMotion = reducedMotion,
            )
        }
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .testTag(OnboardingTestTags.PLACEMENT_PROGRESS)
                    .focusRequester(focus)
                    .focusable()
                    .clearAndSetSemantics {
                        contentDescription = text
                        progressBarRangeInfo = ProgressBarRangeInfo(answered.toFloat(), 0f..maxItems.toFloat())
                    },
        )
    }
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
        FilledIconButton(
            onClick = { expanded = true },
            enabled = credit != null,
            colors = mediaDiscColors(),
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

/** "Sem legenda" em `media-scrim`, com a fonte do sistema sem teto (V1); o leitor lê o mesmo texto. */
@Composable
private fun NoSubtitleLabel(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.placement_no_subtitle),
        style = MoonglishTypography.label,
        color = MoonglishTheme.extendedColors.onMedia,
        modifier =
            modifier
                .clip(RoundedCornerShape(MoonglishRadius.sm))
                .background(MoonglishTheme.extendedColors.mediaScrim)
                .padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.xs)
                .testTag(OnboardingTestTags.PLACEMENT_NO_SUBTITLE),
    )
}

/**
 * A página de um item. O vídeo fica sempre no mesmo lugar da árvore: no primeiro fim ele só encolhe da tela cheia
 * (Crop) para a parte de cima (Fit), sem recriar a superfície, e o quadro pausado continua na tela.
 *
 * O player é um só, e o próximo trecho carrega nele antes de esta página sair. Por isso, de "Responder" até sair
 * (enviando, à espera do primeiro quadro do próximo trecho, "Teste concluído" e a troca), a página fica parada no
 * último quadro do trecho ([rememberFrozenFrame]), e a superfície do player fica escondida atrás dele: ela continua
 * recebendo o trecho novo, cujo primeiro quadro libera a troca (Q19), sem mostrá-lo. Na troca, a página que sai
 * ([outgoing]) solta a superfície, e a que entra é a única com o player. Se o envio falha, a superfície volta, ainda
 * com o quadro do trecho do item.
 *
 * Liberada a troca, a página do item respondido lê da superfície escondida o primeiro quadro do trecho novo
 * ([readIncomingFor], [onIncomingFrame]). A página que entra recebe esse quadro ([incomingFrame]) e o mostra parado
 * por cima da superfície dela até ela desenhar o primeiro quadro; a superfície nova leva alguns quadros para isso, e
 * sem a imagem a página entraria vazia, só com o fundo.
 */
@Composable
private fun PlacementItemPage(
    item: PlacementTestUiState.Item,
    state: OnboardingUiState.Placement,
    actions: OnboardingActions,
    player: Player?,
    reducedMotion: Boolean,
    videoTop: Dp,
    outgoing: Boolean,
    incomingFrame: ImageBitmap?,
    readIncomingFor: String?,
    onIncomingFrame: (IncomingFrame) -> Unit,
    slowClip: Boolean,
) {
    val answering = item.questionShown
    // A pergunta sobe (com a animação e o foco nela) só na página que o aluno ouviu até o fim aqui.
    val listenedHere = remember { !item.questionShown }
    val videoView = remember { mutableStateOf<TextureView?>(null) }
    val still = rememberStillFrame(answering = answering, view = videoView, frameShown = item.shown)
    val frozen = item.sending || outgoing
    val frozenFrame = rememberFrozenFrame(frozen = frozen, view = videoView)
    // Só o "já desenhou" invalida a página, não cada quadro do trecho tocando.
    val surfaceDrawn by remember { derivedStateOf { ((videoView.value as? ClipTextureView)?.frameUpdates ?: 0) > 0 } }
    val showIncoming = rememberIncomingFrameShown(incomingFrame != null, surfaceDrawn = surfaceDrawn, playing = item.playing)
    val incomingReader = LocalPlacementIncomingFrameReader.current
    val latestFrozenFrame by rememberUpdatedState(frozenFrame)
    val latestOnIncomingFrame by rememberUpdatedState(onIncomingFrame)
    LaunchedEffect(readIncomingFor) {
        val itemId = readIncomingFor ?: return@LaunchedEffect
        val image = readIncomingFrame(videoView.value, latestFrozenFrame, incomingReader, player)
        latestOnIncomingFrame(IncomingFrame(itemId, image))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val topHeight = maxHeight * TOP_FRACTION
        val videoArea =
            if (answering) {
                Modifier
                    .fillMaxWidth()
                    .height(topHeight)
                    .padding(
                        top = videoTop,
                        bottom = MoonglishSpacing.sm,
                        start = MoonglishSize.touchMin + MoonglishSpacing.md,
                        end = MoonglishSize.touchMin + MoonglishSpacing.md,
                    )
            } else {
                Modifier.fillMaxSize()
            }
        if (answering && still != null) {
            // Fundo borrado das laterais (P32): o quadro em que o trecho parou, cortado para preencher a parte de cima.
            Image(
                bitmap = still,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(topHeight)
                        .clipToBounds()
                        .clearAndSetSemantics {},
            )
        }
        PlacementVideo(
            player = player.takeIf { item.clip !is PlacementClipStatus.Failed && !outgoing },
            contentScale = if (answering) ContentScale.Fit else ContentScale.Crop,
            onTextureView = { videoView.value = it },
            frozenFrame = frozenFrame?.image,
            // A superfície só some depois da leitura do quadro, para a página não piscar sem imagem.
            showSurface = !frozen || frozenFrame == null,
            surfaceDrawn = surfaceDrawn,
            incomingFrame = incomingFrame.takeIf { showIncoming },
            modifier = videoArea,
        )
        if (answering) {
            AnsweringLayout(
                item = item,
                state = state,
                actions = actions,
                reducedMotion = reducedMotion,
                rises = listenedHere,
                topHeight = topHeight,
                videoTop = videoTop,
                slowClip = slowClip,
            )
        } else {
            ListeningLayout(item = item, state = state, actions = actions, slowClip = slowClip)
        }
    }
}

/**
 * O vídeo do trecho, decorativo para o leitor: o toque fica no alvo por cima ([ClipTapTarget]). Com [frozenFrame], o
 * último quadro do trecho parado por cima, no mesmo enquadramento; sem [showSurface], a superfície do player fica
 * na árvore (e recebe os quadros), mas não aparece. Com [incomingFrame], o primeiro quadro do trecho parado por cima
 * da superfície que ainda não desenhou ([surfaceDrawn]), também no mesmo enquadramento.
 */
@Composable
private fun PlacementVideo(
    player: Player?,
    contentScale: ContentScale,
    onTextureView: (TextureView?) -> Unit,
    frozenFrame: ImageBitmap?,
    showSurface: Boolean,
    surfaceDrawn: Boolean,
    incomingFrame: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clipToBounds()
            .semantics { clipContentScale = contentScale }
            .testTag(OnboardingTestTags.PLACEMENT_VIDEO),
    ) {
        if (player != null) {
            ClipFrame(
                player = player,
                contentScale = contentScale,
                onTextureView = onTextureView,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (showSurface) 1f else 0f }
                        .testTag(OnboardingTestTags.PLACEMENT_VIDEO_SURFACE)
                        .clearAndSetSemantics {
                            surfaceShown = showSurface
                            surfaceHasDrawn = surfaceDrawn
                        },
                shutter = {},
            )
            if (incomingFrame != null) {
                Image(
                    bitmap = incomingFrame,
                    contentDescription = null,
                    contentScale = contentScale,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .testTag(OnboardingTestTags.PLACEMENT_INCOMING_FRAME)
                            .clearAndSetSemantics {},
                )
            }
        }
        if (frozenFrame != null) {
            Image(
                bitmap = frozenFrame,
                contentDescription = null,
                contentScale = contentScale,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .testTag(OnboardingTestTags.PLACEMENT_FROZEN_FRAME)
                        .clearAndSetSemantics {},
            )
        }
    }
}

/**
 * A leitura do último quadro do trecho; [image] é `null` quando ela falhou (sem superfície, por exemplo).
 * [frameUpdates]: quantos quadros a superfície tinha pegado logo depois da leitura (`null` sem superfície); um a mais
 * depois disso só pode ser do trecho novo, que o player carrega por cima com o antigo pausado.
 */
private class FrozenFrame(
    val image: ImageBitmap?,
    val frameUpdates: Int?,
)

/**
 * O primeiro quadro do trecho novo, lido da superfície escondida [view] da página do item respondido, no tamanho do
 * vídeo. Só vale se a superfície pegou um quadro depois da leitura do último quadro do trecho do item ([frozen]):
 * na troca pelo teto de 1 s (Q19), sem o primeiro quadro, ela ainda tem o trecho antigo, que não pode aparecer na
 * página que entra.
 */
private fun readIncomingFrame(
    view: TextureView?,
    frozen: FrozenFrame?,
    reader: PlacementIncomingFrameReader,
    player: Player?,
): ImageBitmap? {
    val surface = view as? ClipTextureView ?: return null
    val before = frozen?.frameUpdates ?: return null
    val video = player?.videoSize?.takeIf { it.width > 0 && it.height > 0 }
    // A leitura pode pegar o quadro que acabou de chegar (o `getBitmap` usa o mais novo): a conta vem depois dela.
    val image = reader.read(surface, video?.width ?: surface.width, video?.height ?: surface.height)
    return image.takeIf { surface.frameUpdates > before }
}

/**
 * Se a página mostra o primeiro quadro do trecho parado ([hasFrame]): só até a superfície dela desenhar um quadro
 * ([surfaceDrawn]) ou o trecho tocar, e não volta mais (uma superfície nova, depois de uma falha, não o traz de volta).
 */
@Composable
private fun rememberIncomingFrameShown(
    hasFrame: Boolean,
    surfaceDrawn: Boolean,
    playing: Boolean,
): Boolean {
    var gone by remember { mutableStateOf(false) }
    val done = surfaceDrawn || playing
    LaunchedEffect(done) { if (done) gone = true }
    return hasFrame && !gone && !done
}

/**
 * O quadro em que o trecho estava quando a página ficou parada ([frozen]), lido da `TextureView` uma vez, antes de o
 * player receber o próximo trecho (o carregando de "Responder" dura pelo menos 300 ms). `null` enquanto a página não
 * está parada ou a leitura ainda não aconteceu.
 */
@Composable
private fun rememberFrozenFrame(
    frozen: Boolean,
    view: State<TextureView?>,
): FrozenFrame? {
    val grabber = LocalPlacementFrameGrabber.current
    val frame = remember { mutableStateOf<FrozenFrame?>(null) }
    LaunchedEffect(frozen, grabber) {
        frame.value =
            if (frozen) {
                val surface = view.value
                val image = surface?.let(grabber::grab)
                FrozenFrame(image, (surface as? ClipTextureView)?.frameUpdates)
            } else {
                null
            }
    }
    return frame.value
}

/**
 * O quadro em que o trecho parou, lido da `TextureView` uma vez a cada vez que a pergunta sobe (P32), assim que ela
 * mostra um quadro do trecho. Sem leitura (ainda, ou nos testes), o fundo da parte de cima fica em `media-background`.
 */
@Composable
private fun rememberStillFrame(
    answering: Boolean,
    view: State<TextureView?>,
    frameShown: Boolean,
): ImageBitmap? {
    val stills = LocalExerciseStillFrames.current
    val shown by rememberUpdatedState(frameShown)
    val still = remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(answering, stills) {
        still.value = null
        if (!answering) return@LaunchedEffect
        val textureView = snapshotFlow { view.value?.takeIf { shown } }.filterNotNull().first()
        still.value = stills.capture(textureView)
    }
    return still.value
}

/**
 * Modo ouvindo: o toque no trecho pausa e retoma; carregando ou erro do trecho no meio da tela (a pergunta não sobe
 * sem ouvir); a coluna de Tocar e "Ouvir de novo" à direita; o degradê decorativo e o pé `media-scrim` até a borda
 * de baixo, com a dica do item 1, a linha da obra, a faixa de erro do A1 e "Sou iniciante" em `on-media`.
 */
@Composable
private fun ListeningLayout(
    item: PlacementTestUiState.Item,
    state: OnboardingUiState.Placement,
    actions: OnboardingActions,
    slowClip: Boolean,
) {
    val media = MoonglishTheme.extendedColors
    val locked = item.sending || state.saving
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            ClipTapTarget(item = item, enabled = !locked, onToggle = actions::onPlacementTogglePlay, modifier = Modifier.fillMaxSize())
            when (val clip = item.clip) {
                is PlacementClipStatus.Failed ->
                    ClipFailure(
                        title = if (clip.offline) R.string.placement_offline_title else R.string.placement_error_clip_title,
                        body = if (clip.offline) R.string.placement_offline_body else R.string.placement_error_clip_body,
                        offline = clip.offline,
                        onRetry = actions::onPlacementRetry,
                        modifier = Modifier.fillMaxSize().testTag(OnboardingTestTags.PLACEMENT_CLIP_ERROR),
                    )
                PlacementClipStatus.Loading ->
                    ClipLoading(
                        R.string.placement_loading_first,
                        Modifier.align(Alignment.Center),
                        afterAnswer = item.afterAnswer,
                        slow = slowClip,
                    )
                PlacementClipStatus.Ready -> Unit
            }
            ClipControls(
                item = item,
                enabled = !locked,
                actions = actions,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = MoonglishSpacing.sm, bottom = MoonglishSpacing.md),
            )
        }
        // Nenhum texto no degradê: dentro dele o contraste cai num quadro claro (P41).
        Box(
            Modifier
                .fillMaxWidth()
                .height(MoonglishSpacing.xl)
                .background(Brush.verticalGradient(listOf(Color.Transparent, media.mediaScrim))),
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(media.mediaScrim)
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = MoonglishSpacing.md)
                    .semantics {
                        isTraversalGroup = true
                        traversalIndex = TRAVERSAL_FOOT
                    },
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
        ) {
            if (item.item.position == 1 && item.clip == PlacementClipStatus.Ready) {
                Text(
                    text = stringResource(R.string.placement_hint_listen),
                    style = MoonglishTypography.supporting,
                    color = media.onMedia,
                    modifier = Modifier.fillMaxWidth().testTag(OnboardingTestTags.PLACEMENT_HINT_LISTEN),
                )
            }
            PlacementSource(credit = item.item.clip.credit, modifier = Modifier.fillMaxWidth())
            state.notice?.let { notice -> BeginnerFailureBanner(notice, state.noticeCount, state.saving, actions::onBeginnerRetry) }
            BeginnerLink(saving = state.saving, enabled = !item.sending, color = media.onMedia, onClick = actions::onBeginner)
        }
    }
}

/**
 * Modo respondendo: a parte de cima com o toque no trecho, o carregando ou o erro curto do trecho no lugar dele
 * (o painel continua respondível) e os controles à esquerda; a linha da obra na faixa de 28 dp; o painel, que sobe
 * como o exercício da S-09. Quando ele termina de subir, o foco vai para a pergunta (P33d), sem anúncio extra.
 */
@Composable
private fun AnsweringLayout(
    item: PlacementTestUiState.Item,
    state: OnboardingUiState.Placement,
    actions: OnboardingActions,
    reducedMotion: Boolean,
    rises: Boolean,
    topHeight: Dp,
    videoTop: Dp,
    slowClip: Boolean,
) {
    val media = MoonglishTheme.extendedColors
    val locked = item.sending || state.saving
    // [rises]: a pergunta sobe agora, com a animação e depois o foco nela. A página que já abre respondendo (a
    // Activity recriada) mostra o painel parado.
    val panelState = remember { MutableTransitionState(!rises) }
    panelState.targetState = true
    val questionFocus = remember { FocusRequester() }
    LaunchedEffect(rises) {
        if (!rises) return@LaunchedEffect
        snapshotFlow { panelState.isIdle && panelState.currentState }.first { it }
        questionFocus.requestFocusAfterFrame()
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(topHeight)) {
            val clipArea =
                Modifier.fillMaxSize().padding(
                    top = videoTop,
                    bottom = MoonglishSpacing.sm,
                    start = MoonglishSize.touchMin + MoonglishSpacing.md,
                    end = MoonglishSize.touchMin + MoonglishSpacing.md,
                )
            ClipTapTarget(item = item, enabled = !locked, onToggle = actions::onPlacementTogglePlay, modifier = clipArea)
            when (item.clip) {
                is PlacementClipStatus.Failed ->
                    CompactClipFailure(
                        onRetry = actions::onPlacementRetry,
                        modifier = clipArea.testTag(OnboardingTestTags.PLACEMENT_CLIP_ERROR),
                    )
                PlacementClipStatus.Loading ->
                    Box(clipArea, contentAlignment = Alignment.Center) {
                        ClipLoading(R.string.placement_loading_first, afterAnswer = item.afterAnswer, slow = slowClip)
                    }
                PlacementClipStatus.Ready -> Unit
            }
            ClipControls(
                item = item,
                enabled = !locked,
                actions = actions,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = MoonglishSpacing.sm, bottom = MoonglishSpacing.sm),
            )
        }
        PlacementSource(
            credit = item.item.clip.credit,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics { traversalIndex = TRAVERSAL_FOOT }
                    .background(media.mediaScrim)
                    .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs),
        )
        AnimatedVisibility(
            visibleState = panelState,
            enter =
                if (reducedMotion) {
                    fadeIn(tween(MoonglishMotion.SHORT_MILLIS))
                } else {
                    slideInVertically(tween(MoonglishMotion.MEDIUM_MILLIS, easing = LinearOutSlowInEasing)) { height -> height }
                },
            modifier = Modifier.weight(1f).clipToBounds(),
        ) {
            PlacementPanel(item = item, state = state, actions = actions, questionFocus = questionFocus, reducedMotion = reducedMotion)
        }
    }
}

/** O trecho inteiro é alvo de tocar e pausar, fora dos controles: "Trecho sem legenda, tocando" ou "pausado". */
@Composable
private fun ClipTapTarget(
    item: PlacementTestUiState.Item,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(if (item.playing) R.string.placement_clip_a11y_playing else R.string.placement_clip_a11y_paused)
    Box(
        modifier =
            modifier
                .clickable(enabled = enabled && item.clip == PlacementClipStatus.Ready, onClick = onToggle)
                .semantics {
                    contentDescription = description
                    role = Role.Button
                    traversalIndex = TRAVERSAL_CLIP
                }.testTag(OnboardingTestTags.PLACEMENT_CLIP),
    )
}

/**
 * Tocar e pausar e "Ouvir de novo" em discos `media-scrim` de 48 dp, com o rótulo embaixo, como a coluna da S-09.
 * Com fonte grande os rótulos somem e aparecem ampliados ao tocar e segurar. Sem 0,75x, legenda nem barra de tempo.
 */
@Composable
private fun ClipControls(
    item: PlacementTestUiState.Item,
    enabled: Boolean,
    actions: OnboardingActions,
    modifier: Modifier = Modifier,
) {
    val ready = enabled && item.clip == PlacementClipStatus.Ready
    val showLabels = LocalDensity.current.fontScale < LARGE_FONT_SCALE
    Column(
        modifier =
            modifier.semantics {
                isTraversalGroup = true
                traversalIndex = TRAVERSAL_CONTROLS
            },
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MediaDisc(
            iconRes = if (item.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow,
            label = stringResource(if (item.playing) R.string.lesson_pause else R.string.lesson_play),
            description = stringResource(if (item.playing) R.string.placement_pause_a11y else R.string.placement_play_a11y),
            enabled = ready,
            onClick = actions::onPlacementTogglePlay,
            testTag = OnboardingTestTags.PLACEMENT_PLAY,
            showLabel = showLabels,
        )
        MediaDisc(
            iconRes = R.drawable.ic_replay,
            label = stringResource(R.string.placement_replay),
            description = stringResource(R.string.placement_replay),
            enabled = ready,
            onClick = actions::onPlacementReplay,
            testTag = OnboardingTestTags.PLACEMENT_REPLAY,
            showLabel = showLabels,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaDisc(
    iconRes: Int,
    label: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    showLabel: Boolean,
) {
    val media = MoonglishTheme.extendedColors
    val disc: @Composable () -> Unit = {
        FilledIconButton(
            onClick = onClick,
            enabled = enabled,
            colors = mediaDiscColors(),
            modifier =
                Modifier
                    .size(MoonglishSize.touchMin)
                    .semantics { contentDescription = description }
                    .testTag(testTag),
        ) { Icon(painter = painterResource(iconRes), contentDescription = null) }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (showLabel) {
            disc()
            Text(
                text = label,
                style = MoonglishTypography.label,
                color = media.onMedia,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(MoonglishRadius.sm))
                        .background(media.mediaScrim)
                        .padding(horizontal = MoonglishSpacing.xs)
                        // O disco já tem o nome para o leitor de tela.
                        .semantics { hideFromAccessibility() },
            )
        } else {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(text = label, style = MoonglishTypography.label) } },
                state = rememberTooltipState(),
            ) { disc() }
        }
    }
}

/** Disco `media-scrim` com o ícone em `on-media`, como os controles por cima do vídeo da S-09. */
@Composable
private fun mediaDiscColors() =
    IconButtonDefaults.filledIconButtonColors(
        containerColor = MoonglishTheme.extendedColors.mediaScrim,
        contentColor = MoonglishTheme.extendedColors.onMedia,
    )

/** Linha da obra: obra · origem, sem o nível do item; o leitor lê "Obra: ... Origem: ...". */
@Composable
private fun PlacementSource(
    credit: Credit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.placement_source_a11y, credit.workTitle, credit.origin)
    Text(
        text = stringResource(R.string.placement_source, credit.workTitle, credit.origin),
        style = MoonglishTypography.label,
        color = MoonglishTheme.extendedColors.onMedia,
        modifier =
            modifier
                .testTag(OnboardingTestTags.PLACEMENT_SOURCE)
                .clearAndSetSemantics { contentDescription = description },
    )
}

/**
 * O carregando do trecho, anunciado como região viva educada: no primeiro trecho, o indicador circular do sistema
 * em `on-media` e "Carregando o trecho"; entre um trecho e outro ([afterAnswer], depois de Responder), o Lumi
 * neutro que respira ([PlacementLumi], 07b) e "Carregando o próximo trecho", só com o trecho carregando há
 * [OnboardingLumiMotion.PLACEMENT_DELAY_MILLIS] desde a chegada do item ([slow], [rememberSlowNextClip], R4.3): a
 * troca rápida não pisca o Lumi, e até lá a página fica só com o quadro do trecho ou o fundo. O Lumi é o mesmo
 * depois de qualquer resposta: nada reage a acerto ou erro (D-05).
 */
@Composable
private fun ClipLoading(
    label: Int,
    modifier: Modifier = Modifier,
    afterAnswer: Boolean = false,
    slow: Boolean = false,
) {
    if (afterAnswer && !slow) return
    val text = stringResource(if (afterAnswer) R.string.placement_loading_next else label)
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        modifier =
            modifier
                .testTag(OnboardingTestTags.PLACEMENT_LOADING)
                .clearAndSetSemantics {
                    contentDescription = text
                    liveRegion = LiveRegionMode.Polite
                },
    ) {
        if (afterAnswer) {
            PlacementLumi(size = if (largeFont) MoonglishSize.touchMin * 2 else PLACEMENT_LUMI, reducedMotion = rememberReducedMotion())
        } else {
            CircularProgressIndicator(color = MoonglishTheme.extendedColors.onMedia)
        }
        Text(text = text, style = MoonglishTypography.label, color = MoonglishTheme.extendedColors.onMedia, textAlign = TextAlign.Center)
    }
}

/** O que houve, o que fazer e "Tentar de novo" sobre `media-background`; nuvem cortada sem rede, alerta nos outros. */
@Composable
private fun ClipFailure(
    title: Int,
    body: Int,
    offline: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onMedia = MoonglishTheme.extendedColors.onMedia
    Box(modifier = modifier.background(MoonglishTheme.extendedColors.mediaBackground), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.md),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
                modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Icon(
                    painter = painterResource(if (offline) R.drawable.ic_sym_sem_internet else R.drawable.ic_sym_aviso),
                    contentDescription = null,
                    tint = onMedia,
                )
                Text(text = stringResource(title), style = MoonglishTypography.itemTitle, color = onMedia, textAlign = TextAlign.Center)
                Text(text = stringResource(body), style = MoonglishTypography.supporting, color = onMedia, textAlign = TextAlign.Center)
            }
            RetryButton(onRetry)
        }
    }
}

/**
 * O trecho que não toca de novo depois do primeiro fim: só a parte de cima muda, com o alerta, o título e "Tentar de
 * novo" no lugar do trecho, sem o texto longo (o espaço é menor). O painel continua respondível.
 */
@Composable
private fun CompactClipFailure(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onMedia = MoonglishTheme.extendedColors.onMedia
    Column(
        modifier = modifier.background(MoonglishTheme.extendedColors.mediaBackground),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs, Alignment.CenterVertically),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            Icon(painter = painterResource(R.drawable.ic_sym_aviso), contentDescription = null, tint = onMedia)
            Text(
                text = stringResource(R.string.placement_error_clip_title),
                style = MoonglishTypography.label,
                color = onMedia,
                textAlign = TextAlign.Center,
            )
        }
        RetryButton(onRetry)
    }
}

@Composable
private fun RetryButton(onRetry: () -> Unit) {
    MoonglishPrimaryButton(
        text = stringResource(R.string.common_retry),
        onClick = onRetry,
        modifier = Modifier.testTag(OnboardingTestTags.PLACEMENT_CLIP_RETRY),
    )
}

/**
 * O painel, no tema do sistema: a pergunta (cabeçalho), a dica só no item 1 e as alternativas, que rolam por dentro
 * quando não cabem (fonte grande); no rodapé, fixos e acima da navegação, as faixas de erro, "Responder" e "Sou
 * iniciante". As margens são as da medida V7: 16 dp em cima e dos lados, 4 da pergunta até a dica, 16 até a 1ª
 * alternativa, 8 entre elas e 8 + 8 da última até "Responder".
 */
@Composable
private fun PlacementPanel(
    item: PlacementTestUiState.Item,
    state: OnboardingUiState.Placement,
    actions: OnboardingActions,
    questionFocus: FocusRequester,
    reducedMotion: Boolean,
) {
    MoonglishTheme(darkTheme = isSystemInDarkTheme()) {
        Surface(
            modifier =
                Modifier
                    .fillMaxSize()
                    .semantics { traversalIndex = TRAVERSAL_PANEL }
                    .testTag(OnboardingTestTags.PLACEMENT_PANEL),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = MoonglishRadius.lg, topEnd = MoonglishRadius.lg),
        ) {
            Column {
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag(OnboardingTestTags.PLACEMENT_PANEL_SCROLL)
                            .verticalScroll(rememberScrollState())
                            .padding(
                                start = MoonglishSpacing.md,
                                end = MoonglishSpacing.md,
                                top = MoonglishSpacing.md,
                                bottom = MoonglishSpacing.sm,
                            ),
                ) {
                    PlacementQuestion(
                        item = item,
                        enabled = !state.confirming && !state.saving,
                        focus = questionFocus,
                        reducedMotion = reducedMotion,
                        onSelect = actions::onPlacementSelect,
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                            .padding(start = MoonglishSpacing.md, end = MoonglishSpacing.md, top = MoonglishSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
                ) {
                    item.sendFailure?.let { failure -> SendFailureBanner(failure = failure, noticeCount = item.noticeCount) }
                    state.notice?.let { notice -> BeginnerFailureBanner(notice, state.noticeCount, state.saving, actions::onBeginnerRetry) }
                    // "Responder" e "Sou iniciante" sem espaço entre eles: a base de 4 dp do botão já separa os dois
                    // e o painel do pior caso continua cabendo sem rolar no A26 (V7; decisão do PM na 04b2).
                    Column {
                        AnswerButton(item = item, busy = state.confirming || state.saving, onClick = actions::onPlacementAnswer)
                        BeginnerLink(
                            saving = state.saving,
                            enabled = !item.sending,
                            color = MaterialTheme.colorScheme.onSurface,
                            onClick = actions::onBeginner,
                        )
                    }
                }
            }
        }
    }
}

/** A pergunta da API (cabeçalho), a dica no item 1 e as 3 alternativas como grupo de escolha única. */
@Composable
private fun PlacementQuestion(
    item: PlacementTestUiState.Item,
    enabled: Boolean,
    focus: FocusRequester,
    reducedMotion: Boolean,
    onSelect: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = item.item.prompt,
        style = MoonglishTypography.itemTitle,
        color = colors.onSurface,
        modifier = Modifier.fillMaxWidth().exercisePanelHeading(focus).testTag(OnboardingTestTags.PLACEMENT_QUESTION),
    )
    if (item.item.position == 1) {
        Text(
            text = stringResource(R.string.placement_hint_first),
            style = MoonglishTypography.supporting,
            color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(top = MoonglishSpacing.xs).testTag(OnboardingTestTags.PLACEMENT_HINT),
        )
    }
    Spacer(Modifier.height(MoonglishSpacing.md))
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
            // Sem resultado: no teste de nível nada reage a acerto ou erro (spec, parte C, item 7).
            key(option.id) {
                MoonglishOption(
                    text = option.text,
                    selected = option.id == item.selectedOptionId,
                    onSelect = { onSelect(option.id) },
                    enabled = enabled && item.answerable,
                    reducedMotion = reducedMotion,
                    modifier =
                        Modifier
                            .semantics {
                                collectionItemInfo =
                                    CollectionItemInfo(rowIndex = index, rowSpan = 1, columnIndex = 0, columnSpan = 1)
                            }.testTag(OnboardingTestTags.placementOption(index)),
                )
            }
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
                    colors = MoonglishComponentDefaults.textButtonColors(contentColor = LocalContentColor.current),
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
 * "Responder", ativo só com uma alternativa escolhida (desativado, o leitor diz por quê). Enviando, o estado
 * carregando do botão principal: o indicador e "Carregando o próximo trecho", anunciado; nada sobre acerto. Depois de
 * uma falha ao enviar, "Tentar de novo" reenvia a mesma resposta; trocar a alternativa volta a "Responder".
 *
 * Na pausa depois da resposta aceita (R4.2), o mesmo nó vira "Resposta enviada" (o estado feito do botão): o mesmo
 * texto, a mesma cor e nenhum ícone para qualquer resposta, porque o teste nunca diz se ela estava certa (D-05). Ocupa
 * a altura do botão, para nada no painel se mexer, entra por esmaecimento de 200 ms e não é alvo de toque. Como é o
 * nó que tinha "Responder" e só troca de texto, com `liveRegion`, o TalkBack anuncia a troca.
 */
@Composable
private fun AnswerButton(
    item: PlacementTestUiState.Item,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val hint = stringResource(R.string.placement_answer_disabled_hint)
    val chosen = item.selectedOptionId != null
    MoonglishPrimaryButton(
        text = stringResource(if (item.sendFailure != null) R.string.common_retry else R.string.placement_answer),
        onClick = onClick,
        enabled = chosen && item.answerable && !busy,
        loading = item.sending,
        loadingText = stringResource(R.string.placement_loading_next),
        doneText = if (item.sent) stringResource(R.string.placement_answer_sent) else null,
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { if (!item.sending && !chosen) stateDescription = hint }
                .testTag(if (item.sent) OnboardingTestTags.PLACEMENT_ANSWER_SENT else OnboardingTestTags.PLACEMENT_ANSWER),
    )
}

/**
 * "Sou iniciante, começar do A1" (M10), botão de texto em [color] (`on-media` no pé, `on-surface` no painel, DD-0003); gravando,
 * o carregando no lugar do texto. Desativado enquanto a resposta é enviada.
 */
@Composable
private fun BeginnerLink(
    saving: Boolean,
    enabled: Boolean,
    color: Color,
    onClick: () -> Unit,
) {
    val hint = stringResource(R.string.placement_beginner_hint)
    val active = enabled && !saving
    TextButton(
        onClick = onClick,
        enabled = active,
        colors = ButtonDefaults.textButtonColors(contentColor = color),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = MoonglishSize.touchMin)
                .semantics {
                    if (active) {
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
                colors = MoonglishComponentDefaults.textButtonColors(),
                onClick = onConfirm,
                modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(OnboardingTestTags.CONFIRM_ACCEPT),
            ) {
                Text(text = stringResource(R.string.placement_beginner_confirm_accept), style = MoonglishTypography.label)
            }
        },
        dismissButton = {
            TextButton(
                colors = MoonglishComponentDefaults.textButtonColors(),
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

    override fun onPlacementItemSettled(itemId: String) = Unit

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

@Preview(name = "S-03 ouvindo", heightDp = 832, widthDp = 384)
@Preview(name = "S-03 ouvindo, fonte grande", heightDp = 832, widthDp = 384, fontScale = 2f)
@Composable
private fun PlacementListeningPreview() {
    MoonglishTheme {
        PlacementScreen(
            state = OnboardingUiState.Placement(),
            test = PlacementTestUiState.Item(item = previewItem, clip = PlacementClipStatus.Ready, shown = true, playing = true),
            actions = PreviewActions,
            reducedMotion = true,
        )
    }
}

@Preview(name = "S-03 respondendo, claro", heightDp = 832, widthDp = 384)
@Preview(name = "S-03 respondendo, escuro", heightDp = 832, widthDp = 384, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "S-03 respondendo, fonte grande", heightDp = 832, widthDp = 384, fontScale = 2f)
@Composable
private fun PlacementAnsweringPreview() {
    MoonglishTheme {
        PlacementScreen(
            state = OnboardingUiState.Placement(),
            test =
                PlacementTestUiState.Item(
                    item = previewItem,
                    clip = PlacementClipStatus.Ready,
                    shown = true,
                    questionShown = true,
                    selectedOptionId = previewItem.options[1].id,
                ),
            actions = PreviewActions,
            reducedMotion = true,
        )
    }
}

@Preview(name = "S-03 resposta não enviada", heightDp = 832, widthDp = 384)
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
                    questionShown = true,
                    selectedOptionId = previewItem.options[0].id,
                    sendFailure = FailureNotice.ERROR,
                ),
            actions = PreviewActions,
            reducedMotion = true,
        )
    }
}

@Preview(name = "S-03 carregando", heightDp = 832, widthDp = 384)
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

@Preview(name = "S-03 trecho não carregou", heightDp = 832, widthDp = 384)
@Composable
private fun PlacementClipFailurePreview() {
    MoonglishTheme {
        PlacementScreen(
            state = OnboardingUiState.Placement(),
            test = PlacementTestUiState.Item(item = previewItem, clip = PlacementClipStatus.Failed(offline = true), shown = true),
            actions = PreviewActions,
            reducedMotion = true,
        )
    }
}

/** O Lumi neutro do carregando entre trechos: 140 dp (prévia 07a); 96 dp com fonte grande. */
private val PLACEMENT_LUMI = MoonglishSize.touchMin * 3 - MoonglishSpacing.xs
