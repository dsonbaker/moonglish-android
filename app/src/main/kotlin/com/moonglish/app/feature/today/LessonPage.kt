package com.moonglish.app.feature.today

import android.provider.Settings
import android.view.TextureView
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.media3.common.Player
import com.moonglish.app.R
import com.moonglish.app.data.lessons.Clip
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.Countdown
import com.moonglish.app.feature.lesson.CountdownTarget
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.SubtitleStage
import com.moonglish.app.feature.lesson.captionCue
import com.moonglish.app.feature.lesson.pageClipStatus
import com.moonglish.app.media.ClipFrame
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/** Tags estáveis da página da lição tocando. Com `testTagsAsResourceId`, viram resource-id. */
object LessonTestTags {
    const val VIDEO = "lesson_video"
    const val STAGE_LABEL = "lesson_stage_label"
    const val PLAY = "lesson_play"
    const val REPEAT = "lesson_repeat"
    const val SLOW = "lesson_slow"
    const val CAPTION_TOGGLE = "lesson_caption_toggle"
    const val CAPTION = "lesson_caption"
    const val SOURCE = "lesson_source"
    const val SKIP = "lesson_skip"
    const val STAGE_SELECTOR = "lesson_stage_selector"
    const val STAGE_MENU = "lesson_stage_menu"
    const val TIMELINE = "lesson_timeline"
    const val COUNTDOWN = "lesson_countdown"
    const val COUNTDOWN_GO = "lesson_countdown_go"
    const val COUNTDOWN_PAUSE = "lesson_countdown_pause"
    const val LOADING = "lesson_loading"
    const val ERROR = "lesson_error"
    const val RETRY = "lesson_retry"
    const val ERROR_NEXT = "lesson_error_next"
    const val EXERCISE = "lesson_exercise"
    const val EXERCISE_HEADING = "lesson_exercise_heading"
    const val COLLAPSE_EXERCISE = "lesson_collapse_exercise"
    const val BACK_TO_EXERCISE = "lesson_back_to_exercise"
    const val POSTER = "lesson_poster"
    const val POSTER_BACKDROP = "lesson_poster_backdrop"
    const val CLIP_FRAME = "lesson_clip_frame"

    fun stageSegment(stage: SubtitleStage): String = "lesson_stage_${stage.number}"
}

/**
 * Página de uma Lição no feed (S-09, estados.md seções 4.2 e 10). Toda página mostra o quadro do
 * trecho, a obra e o nível e, quando o detalhe chega, a origem e o crédito (D-07). A redução foco
 * não aparece antes da resposta, para não entregar a lacuna.
 *
 * Só a página encaixada ([isActive]) toca: vídeo 9:16 em tela cheia, rótulo da etapa, coluna de
 * controles, legenda desenhada pelo app, "Pular para o exercício", seletor de etapa e barra de
 * tempo; depois, o exercício na metade de baixo com o trecho pausado em cima (no ticket 04, um
 * marcador). O exercício pode ser recolhido pela seta no topo do painel (P33b): a página volta ao
 * arranjo de assistir e "Voltar ao exercício" fica no lugar de "Pular" (P33d). Falha do trecho
 * mostra o erro sem nenhum controle de resposta (H9).
 *
 * [player] é o player da própria página: o da tela, ou o de uma vizinha já preparada e parada no
 * primeiro quadro, que aparece enquanto o aluno desliza e toca assim que ela encaixa (P30b).
 *
 * [poster] é a imagem borrada do primeiro quadro do trecho (`poster_blurhash`, P31c): cobre o vídeo
 * até [firstFrameShown], quando o player avisa que desenhou o primeiro quadro do trecho no início.
 * Assim a página nunca mostra o quadro antigo da vizinha que volta ao início, nem a tela vazia
 * enquanto o vídeo se prepara. Sem imagem (código nulo ou inválido), fica o fundo de mídia de hoje.
 *
 * Leitor de tela: a obra e o nível são lidos juntos, com as ações "Próxima lição" e "Lição
 * anterior" (seção 4.4) para trocar de lição sem o gesto de deslizar. Ordem de leitura: obra e
 * crédito, rótulo da etapa, controles, seletor e "Pular".
 */
@Composable
fun LessonPage(
    lesson: TodayLesson,
    onNext: () -> Unit,
    onPrevious: (() -> Unit)?,
    modifier: Modifier = Modifier,
    detail: LessonDetailState? = null,
    isActive: Boolean = false,
    session: LessonStageState? = null,
    player: Player? = null,
    poster: ImageBitmap? = null,
    firstFrameShown: Boolean = false,
    actions: LessonActions = LessonActions,
    infoFocusRequester: FocusRequester? = null,
    onErrorNext: () -> Unit = onNext,
    positionMs: () -> Long = { session?.positionMs ?: 0L },
    exerciseGesture: ExercisePanelGesture? = null,
) {
    val clip = (detail as? LessonDetailState.Loaded)?.detail?.clip
    val status: ClipStatus? = pageClipStatus(isActive, detail, session)
    val ready = status == ClipStatus.Ready && session != null
    KeepScreenOn(enabled = ready && session.playing)
    val content =
        LessonPageContent(
            lesson = lesson,
            clip = clip,
            status = status,
            session = session?.takeIf { ready },
            player = player,
            actions = actions,
            onNext = onNext,
            onPrevious = onPrevious,
            onErrorNext = onErrorNext,
            infoFocusRequester = infoFocusRequester,
            positionMs = positionMs,
            exerciseGesture = exerciseGesture,
        )
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(MoonglishTheme.extendedColors.mediaBackground)
                .semantics { isTraversalGroup = true },
    ) {
        val session = content.session
        // Painel do exercício subindo e descendo (P33b, P33d); de novo a cada vez que a página fica
        // pronta, para não animar um painel que já estava aberto.
        val panelState = remember(session != null) { MutableTransitionState(session?.inExercise == true) }
        panelState.targetState = session?.inExercise == true
        // O arranjo do exercício vale enquanto o painel está na tela, inclusive descendo ao recolher:
        // o vídeo volta à tela cheia (e o fundo borrado some) quando o painel termina de descer.
        val exerciseArrangement = session != null && (panelState.currentState || panelState.targetState)
        val topHeight = maxHeight * if (largeFont) TOP_FRACTION_LARGE_FONT else TOP_FRACTION
        val videoView = remember { mutableStateOf<TextureView?>(null) }
        val stillFrame = rememberExerciseStillFrame(exerciseArrangement, videoView, firstFrameShown)
        // Atrás do vídeo, a área de mídia inteira: a página toda assistindo (coberta pelo vídeo) e a
        // parte de cima no exercício (P32). Sempre no mesmo lugar da árvore, para já estar lá no
        // primeiro quadro em que o vídeo encolhe, com a imagem do poster até o quadro parado chegar.
        MediaBackdrop(
            image = stillFrame ?: poster,
            modifier =
                if (exerciseArrangement) {
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(topHeight)
                } else {
                    Modifier.fillMaxSize()
                },
        )
        // O vídeo fica sempre no mesmo lugar da árvore: ao abrir o exercício ele só encolhe, sem
        // recriar a superfície, e o quadro pausado continua na tela.
        ClipVideo(
            player = content.player,
            onTextureView = { videoView.value = it },
            poster = poster,
            covered = !firstFrameShown,
            contentScale = if (exerciseArrangement) ContentScale.Fit else ContentScale.Crop,
            modifier =
                if (exerciseArrangement) {
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(topHeight)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = MoonglishSize.touchMin + MoonglishSpacing.md, vertical = MoonglishSpacing.sm)
                } else {
                    Modifier.fillMaxSize()
                },
        )
        if (exerciseArrangement && session != null) {
            ExerciseLayout(content, session, topHeight, panelState)
        } else {
            WatchLayout(content)
        }
    }
}

/** Tudo o que os dois arranjos da página (assistindo e exercício) usam. */
private class LessonPageContent(
    val lesson: TodayLesson,
    val clip: Clip?,
    val status: ClipStatus?,
    /** Só com o trecho pronto. */
    val session: LessonStageState?,
    val player: Player?,
    val actions: LessonActions,
    val onNext: () -> Unit,
    val onPrevious: (() -> Unit)?,
    val onErrorNext: () -> Unit,
    val infoFocusRequester: FocusRequester?,
    /** Lida só pela legenda e pela barra de tempo, para o resto da página não recompor a cada leitura. */
    val positionMs: () -> Long,
    /** Gesto que começa no painel do exercício (P29); nulo fora do feed. */
    val exerciseGesture: ExercisePanelGesture?,
)

/** Assistindo: vídeo em tela cheia (aspect fill) e os controles por cima (seção 4.2). */
@Composable
private fun WatchLayout(content: LessonPageContent) {
    val media = MoonglishTheme.extendedColors
    val session = content.session
    Box(Modifier.fillMaxSize()) {
        if (session != null) {
            VideoTapTarget(onToggle = content.actions::onTogglePlay, modifier = Modifier.fillMaxSize())
        }
        Row(
            modifier =
                Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(MoonglishSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (content.lesson.completed) DoneBadge()
            if (session != null) StageLabel(session.stage)
        }
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, media.mediaScrim)))
                    .padding(
                        start = MoonglishSpacing.md,
                        end = MoonglishSpacing.md,
                        top = MoonglishSpacing.xl,
                        bottom = MoonglishSpacing.lg,
                    ),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                    if (session != null && content.clip != null) Caption(session, content.clip, content.positionMs)
                    LessonInfo(content)
                    content.clip?.let { SourceLine(it) }
                }
                if (session != null) ControlRail(session, content.actions)
            }
            if (session != null) {
                when {
                    session.canSkip -> SkipButton(content.actions::onSkipToExercise)
                    session.canReturnToExercise -> BackToExerciseButton(content.actions::onReturnToExercise)
                }
                StageSwitcher(session, content.actions, compact = false)
                Timeline(session, content.positionMs)
            }
        }
        session?.countdown?.let { countdown ->
            // Abaixo do rótulo da etapa, para não cobrir a obra, a origem e o crédito.
            CountdownNotice(
                countdown = countdown,
                actions = content.actions,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(
                            start = MoonglishSpacing.lg,
                            end = MoonglishSpacing.lg,
                            top = MoonglishSize.touchMin + MoonglishSpacing.md,
                        ),
            )
        }
        StatusOverlay(content, Modifier.align(Alignment.Center))
    }
}

/**
 * Exercício na metade de baixo (seção 10): o vídeo encolhe para a parte de cima, inteiro e pausado,
 * com os controles dos dois lados; obra e origem continuam visíveis. O painel segue o tema do
 * sistema. No ticket 04 o painel é só um marcador: o exercício chega no ticket 05.
 *
 * A legenda é uma camada sobre a parte de baixo do vídeo (P33a), então a frase entrar ou sair não
 * move a obra nem o painel. O painel sobe ao abrir e desce ao recolher em 350 ms; com "Remover
 * animações", esmaece em 200 ms, sem deslocamento (seção 5). [panelState] é o do painel na tela.
 */
@Composable
private fun ExerciseLayout(
    content: LessonPageContent,
    session: LessonStageState,
    topHeight: Dp,
    panelState: MutableTransitionState<Boolean>,
) {
    val reducedMotion = rememberReducedMotion()
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .height(topHeight)
                .fillMaxWidth(),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                    PlayButton(session, content.actions, showLabel = false)
                    RepeatButton(content.actions, showLabel = false)
                    StageSwitcher(session, content.actions, compact = true)
                }
                // O vídeo está desenhado por baixo (na raiz da página); aqui só o toque nele.
                VideoTapTarget(onToggle = content.actions::onTogglePlay, modifier = Modifier.weight(1f).fillMaxHeight())
                Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                    SlowButton(session, content.actions, showLabel = false)
                    CaptionButton(session, content.actions, showLabel = false)
                }
            }
            content.clip?.let { ExerciseCaption(session, it, content.positionMs) }
        }
        Column(
            modifier = Modifier.padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
        ) {
            LessonInfo(content)
            content.clip?.let { SourceLine(it) }
        }
        AnimatedVisibility(
            visibleState = panelState,
            enter =
                if (reducedMotion) {
                    fadeIn(tween(MoonglishMotion.SHORT_MILLIS))
                } else {
                    slideInVertically(tween(MoonglishMotion.MEDIUM_MILLIS)) { fullHeight -> fullHeight }
                },
            exit =
                if (reducedMotion) {
                    fadeOut(tween(MoonglishMotion.SHORT_MILLIS))
                } else {
                    slideOutVertically(tween(MoonglishMotion.MEDIUM_MILLIS)) { fullHeight -> fullHeight }
                },
            modifier = Modifier.weight(1f).clipToBounds(),
        ) {
            ExercisePanel(
                onCollapse = content.actions::onCollapseExercise,
                gesture = content.exerciseGesture,
                focusContentOnOpen = session.exerciseReopened,
                opened = { panelState.isIdle && panelState.currentState },
            ) { headingFocus -> ExercisePlaceholder(headingFocus) }
        }
    }
}

/**
 * Legenda no exercício (P33a): presa à borda de baixo da área do vídeo, entre as duas colunas de
 * controles (o mesmo recuo do vídeo), crescendo para cima quando a frase quebra linha. É camada por
 * cima: não ocupa linha no layout e nunca empurra a obra nem o painel. Com fonte grande, pode cobrir
 * mais do vídeo, sem cortar a frase.
 */
@Composable
private fun ExerciseCaption(
    session: LessonStageState,
    clip: Clip,
    positionMs: () -> Long,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = MoonglishSize.touchMin + MoonglishSpacing.md, vertical = MoonglishSpacing.sm),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Caption(
            session = session,
            clip = clip,
            positionMs = positionMs,
            modifier = Modifier.wrapContentHeight(align = Alignment.Bottom, unbounded = true),
        )
    }
}

/**
 * Vídeo do trecho (da página da tela ou de uma vizinha preparada) ou o quadro de espera e, com
 * [covered], a imagem borrada [poster] por cima até o player desenhar o primeiro quadro (P31c).
 * Sem player, ou com a superfície ainda sem quadro, o fundo é a própria imagem borrada quando há
 * uma. Decorativo para o leitor.
 *
 * `TextureView`, recortado na página: com as vizinhas também com vídeo, a sobra do aspect fill de
 * uma `SurfaceView` (que não respeita o recorte do Compose) furava a página do lado e cobria os
 * controles dela.
 */
@Composable
private fun ClipVideo(
    player: Player?,
    onTextureView: (TextureView?) -> Unit,
    poster: ImageBitmap?,
    covered: Boolean,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
) {
    Box(modifier.clipToBounds().testTag(LessonTestTags.CLIP_FRAME)) {
        if (player == null) {
            ClipStill(poster, contentScale, Modifier.fillMaxSize())
        } else {
            ClipFrame(
                player = player,
                contentScale = contentScale,
                onTextureView = onTextureView,
                modifier = Modifier.fillMaxSize().clearAndSetSemantics {},
                shutter = { ClipStill(poster, contentScale, Modifier.fillMaxSize()) },
            )
        }
        ClipPoster(poster?.takeIf { covered }, contentScale)
    }
}

/**
 * O quadro em que o vídeo parou, lido da `TextureView` da página uma vez a cada abertura do
 * exercício (P32), assim que ela mostra um quadro do trecho. Fora do exercício, ou até a leitura
 * chegar, `null`: o fundo usa a imagem do `poster_blurhash`.
 */
@Composable
private fun rememberExerciseStillFrame(
    exerciseOpen: Boolean,
    videoView: State<TextureView?>,
    firstFrameShown: Boolean,
): ImageBitmap? {
    val stills = LocalExerciseStillFrames.current
    val frameShown = rememberUpdatedState(firstFrameShown)
    val still = remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(exerciseOpen, stills) {
        still.value = null
        if (!exerciseOpen) return@LaunchedEffect
        // Sem quadro do trecho na superfície, a leitura pegaria o quadro antigo de outra página.
        val view = snapshotFlow { videoView.value?.takeIf { frameShown.value } }.filterNotNull().first()
        still.value = stills.capture(view)
    }
    return still.value
}

/**
 * Fundo da área de mídia (P32): o quadro parado borrado no exercício ou, sem ele, a mesma imagem
 * borrada do primeiro quadro que cobre o vídeo (P31c), já decodificada; com corte para preencher a
 * área toda. No exercício, o vídeo encolhe para caber inteiro na parte de cima e as laterais mostram
 * esta imagem, não um vazio. Os controles por cima têm o próprio fundo `media-scrim`. Sem imagem,
 * nada: fica o fundo de mídia da página. Não anima (aparece e muda de tamanho junto com o vídeo) e é
 * decorativa: nada para o leitor de tela.
 */
@Composable
private fun MediaBackdrop(
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    if (image == null) return
    Image(
        bitmap = image,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier =
            modifier
                .clipToBounds()
                .testTag(LessonTestTags.POSTER_BACKDROP)
                .clearAndSetSemantics {},
    )
}

/** O que fica no lugar do vídeo sem quadro: a imagem borrada, ou o quadro de espera sem ela. */
@Composable
private fun ClipStill(
    poster: ImageBitmap?,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
) {
    if (poster == null) {
        ClipFramePlaceholder(modifier)
    } else {
        Image(bitmap = poster, contentDescription = null, contentScale = contentScale, modifier = modifier)
    }
}

/**
 * A imagem borrada do primeiro quadro do trecho, pequena (32 px de largura) e ampliada com o mesmo
 * enquadramento do vídeo ([contentScale]). Aparece na hora, para nunca deixar ver o quadro antigo,
 * e some em esmaecimento curto quando o vídeo mostra o primeiro quadro; com "Remover animações",
 * some na hora. Decorativa: nada para o leitor de tela.
 */
@Composable
private fun ClipPoster(
    poster: ImageBitmap?,
    contentScale: ContentScale,
) {
    val reducedMotion = rememberReducedMotion()
    // A última imagem fica desenhada durante o esmaecimento de saída.
    val lastPoster = remember { mutableStateOf<ImageBitmap?>(null) }
    SideEffect { if (poster != null) lastPoster.value = poster }
    val image = poster ?: lastPoster.value
    AnimatedVisibility(
        visible = poster != null,
        enter = EnterTransition.None,
        exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(MoonglishMotion.SHORT_MILLIS)),
        modifier = Modifier.fillMaxSize(),
    ) {
        image?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = contentScale,
                // Sem descrição: decorativa, o leitor de tela passa direto.
                modifier = Modifier.fillMaxSize().testTag(LessonTestTags.POSTER),
            )
        }
    }
}

/** Toque no vídeo, fora dos controles: pausa ou volta a tocar (seção 4.3). */
@Composable
private fun VideoTapTarget(
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.lesson_video_label)
    val action = stringResource(R.string.lesson_video_action)
    Box(
        modifier
            .clickable(onClickLabel = action, onClick = onToggle)
            .semantics {
                contentDescription = label
                traversalIndex = TRAVERSAL_VIDEO
            }.testTag(LessonTestTags.VIDEO),
    )
}

/** Obra e nível, com as ações de troca de lição; recebe o foco ao fechar a S-40 (18.8). */
@Composable
private fun LessonInfo(content: LessonPageContent) {
    val nextLabel = stringResource(R.string.lesson_menu_next)
    val previousLabel = stringResource(R.string.lesson_menu_previous)
    val onNext = content.onNext
    val onPrevious = content.onPrevious
    Row(
        modifier =
            Modifier
                .then(content.infoFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                .focusable()
                .semantics(mergeDescendants = true) {
                    traversalIndex = TRAVERSAL_INFO
                    customActions =
                        buildList {
                            add(
                                CustomAccessibilityAction(nextLabel) {
                                    onNext()
                                    true
                                },
                            )
                            if (onPrevious != null) {
                                add(
                                    CustomAccessibilityAction(previousLabel) {
                                        onPrevious()
                                        true
                                    },
                                )
                            }
                        }
                }.testTag(TodayTestTags.LESSON_INFO),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Text(
            text = content.lesson.workTitle,
            style = MoonglishTypography.itemTitle,
            color = MoonglishTheme.extendedColors.onMedia,
            modifier = Modifier.weight(1f, fill = false),
        )
        LevelChip(level = content.lesson.cefrLevel)
    }
}

/** Origem e crédito da licença, visíveis durante todo o trecho (D-07). */
@Composable
private fun SourceLine(clip: Clip) {
    val credit = clip.credit
    val attribution = credit.attribution
    val text = if (attribution == null) credit.origin else stringResource(R.string.lesson_source_line, credit.origin, attribution)
    val description =
        if (attribution == null) {
            stringResource(R.string.lesson_origin_a11y, credit.origin)
        } else {
            stringResource(R.string.lesson_origin_credit_a11y, credit.origin, attribution)
        }
    Text(
        text = text,
        style = MoonglishTypography.supporting,
        color = MoonglishTheme.extendedColors.onMedia,
        modifier =
            Modifier
                .semantics {
                    contentDescription = description
                    traversalIndex = TRAVERSAL_INFO
                }.testTag(LessonTestTags.SOURCE),
    )
}

/**
 * Legenda desenhada pelo app (seção 10): a frase da fala atual, marcada como inglês ou português
 * para o leitor de tela (WCAG 3.1.2). Não é região viva: o leitor não a lê enquanto o trecho toca;
 * o aluno pode tocar nela depois.
 */
@Composable
private fun Caption(
    session: LessonStageState,
    clip: Clip,
    positionMs: () -> Long,
    modifier: Modifier = Modifier,
) {
    // Só recompõe quando a frase muda, não a cada leitura da posição.
    val cue by remember(session, clip) { derivedStateOf { session.captionCue(clip, positionMs()) } }
    val current = cue ?: return
    val locale = if (session.stage == SubtitleStage.PORTUGUESE) LOCALE_PORTUGUESE else LOCALE_ENGLISH
    val media = MoonglishTheme.extendedColors
    Text(
        text = buildAnnotatedString { withStyle(SpanStyle(localeList = LocaleList(locale))) { append(current.text) } },
        style = MoonglishTypography.body,
        color = media.onMedia,
        modifier =
            modifier
                .clip(MoonglishShapes.small)
                .background(media.mediaScrim)
                .padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.xs)
                .semantics { traversalIndex = TRAVERSAL_INFO }
                .testTag(LessonTestTags.CAPTION),
    )
}

/** "Etapa 1 de 3: ouça sem legenda", anunciado como status educado ao mudar (WCAG 4.1.3). */
@Composable
private fun StageLabel(stage: SubtitleStage) {
    val media = MoonglishTheme.extendedColors
    Text(
        text = stringResource(stageHintRes(stage)),
        style = MoonglishTypography.label,
        color = media.onMedia,
        modifier =
            Modifier
                .clip(MoonglishRadius.full)
                .background(media.mediaScrim)
                .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    traversalIndex = TRAVERSAL_STAGE_LABEL
                }.testTag(LessonTestTags.STAGE_LABEL),
    )
}

/** Coluna de controles à direita: tocar e pausar, repetir, 0,75x e legenda (seção 6). */
@Composable
private fun ControlRail(
    session: LessonStageState,
    actions: LessonActions,
) {
    val showLabels = LocalDensity.current.fontScale < LARGE_FONT_SCALE
    Column(
        modifier = Modifier.semantics { traversalIndex = TRAVERSAL_CONTROLS },
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlayButton(session, actions, showLabels)
        RepeatButton(actions, showLabels)
        SlowButton(session, actions, showLabels)
        CaptionButton(session, actions, showLabels)
    }
}

@Composable
private fun PlayButton(
    session: LessonStageState,
    actions: LessonActions,
    showLabel: Boolean,
) {
    RailButton(
        iconRes = if (session.playing) R.drawable.ic_pause else R.drawable.ic_play_arrow,
        label = stringResource(if (session.playing) R.string.lesson_pause else R.string.lesson_play),
        description = stringResource(if (session.playing) R.string.lesson_pause_a11y else R.string.lesson_play_a11y),
        onClick = actions::onTogglePlay,
        testTag = LessonTestTags.PLAY,
        showLabel = showLabel,
    )
}

@Composable
private fun RepeatButton(
    actions: LessonActions,
    showLabel: Boolean,
) {
    RailButton(
        iconRes = R.drawable.ic_replay,
        label = stringResource(R.string.lesson_repeat),
        description = stringResource(R.string.lesson_repeat_a11y),
        onClick = actions::onRepeat,
        testTag = LessonTestTags.REPEAT,
        showLabel = showLabel,
    )
}

@Composable
private fun SlowButton(
    session: LessonStageState,
    actions: LessonActions,
    showLabel: Boolean,
) {
    RailButton(
        iconRes = R.drawable.ic_slow_motion_video,
        label = stringResource(R.string.lesson_slow),
        description = stringResource(R.string.lesson_slow_a11y),
        onClick = actions::onToggleSlow,
        testTag = LessonTestTags.SLOW,
        showLabel = showLabel,
        checked = session.slow,
    )
}

@Composable
private fun CaptionButton(
    session: LessonStageState,
    actions: LessonActions,
    showLabel: Boolean,
) {
    RailButton(
        iconRes = R.drawable.ic_closed_caption,
        label = stringResource(R.string.lesson_caption),
        description = stringResource(R.string.lesson_caption),
        onClick = actions::onToggleCaption,
        testTag = LessonTestTags.CAPTION_TOGGLE,
        showLabel = showLabel,
        checked = session.captionOn,
    )
}

/**
 * Botão de 48 x 48 sobre o vídeo, com fundo `media-scrim`. Com fonte grande, o rótulo visível some
 * e aparece ampliado ao tocar e segurar (dica com `TooltipBox`, seção 10). [checked] liga o estado
 * "ligada" ou "desligada" para o leitor de tela.
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RailButton(
    @DrawableRes iconRes: Int,
    label: String,
    description: String,
    onClick: () -> Unit,
    testTag: String,
    showLabel: Boolean,
    checked: Boolean? = null,
) {
    val media = MoonglishTheme.extendedColors
    val onText = stringResource(R.string.lesson_toggle_on)
    val offText = stringResource(R.string.lesson_toggle_off)
    val buttonModifier =
        Modifier
            .size(MoonglishSize.touchMin)
            .semantics {
                contentDescription = description
                if (checked != null) stateDescription = if (checked) onText else offText
            }.testTag(testTag)
    val button: @Composable () -> Unit = {
        if (checked == null) {
            FilledIconButton(
                onClick = onClick,
                modifier = buttonModifier,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = media.mediaScrim, contentColor = media.onMedia),
            ) { Icon(painter = painterResource(iconRes), contentDescription = null) }
        } else {
            FilledIconToggleButton(
                checked = checked,
                onCheckedChange = { onClick() },
                modifier = buttonModifier,
                colors =
                    IconButtonDefaults.filledIconToggleButtonColors(
                        containerColor = media.mediaScrim,
                        contentColor = media.onMedia,
                        checkedContainerColor = MaterialTheme.colorScheme.primary,
                        checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
            ) { Icon(painter = painterResource(iconRes), contentDescription = null) }
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (showLabel) {
            button()
            Text(
                text = label,
                style = MoonglishTypography.label,
                color = media.onMedia,
                // O botão já tem o rótulo para o leitor de tela.
                modifier = Modifier.clearAndSetSemantics {},
            )
        } else {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Start),
                tooltip = { PlainTooltip { Text(text = label, style = MoonglishTypography.label) } },
                state = rememberTooltipState(),
            ) { button() }
        }
    }
}

@Composable
private fun SkipButton(onSkip: () -> Unit) {
    FilledTonalButton(
        onClick = onSkip,
        modifier =
            Modifier
                .heightIn(min = MoonglishSize.touchMin)
                .semantics { traversalIndex = TRAVERSAL_SKIP }
                .testTag(LessonTestTags.SKIP),
    ) {
        Text(text = stringResource(R.string.lesson_skip), style = MoonglishTypography.label)
    }
}

/**
 * "Voltar ao exercício" (P33d), no lugar e no estilo de "Pular para o exercício". Aparece quando o
 * painel termina de descer e recebe o foco do leitor de tela, sem anúncio extra: o rótulo já diz
 * que o exercício saiu da tela (seção 10, acessibilidade).
 */
@Composable
private fun BackToExerciseButton(onReturn: () -> Unit) {
    val focus = remember { FocusRequester() }
    val interactionSource = remember { MutableInteractionSource() }
    val inputModeManager = LocalInputModeManager.current
    LaunchedEffect(focus) { focus.requestFocusAfterFrame() }
    FilledTonalButton(
        onClick = onReturn,
        interactionSource = interactionSource,
        modifier =
            Modifier
                .heightIn(min = MoonglishSize.touchMin)
                .focusRequester(focus)
                // O botão só aceita foco fora do modo de toque; este alvo recebe o foco pedido acima
                // no modo de toque (o do leitor de tela), sem uma parada a mais para o teclado.
                .focusProperties { canFocus = inputModeManager.inputMode == InputMode.Touch }
                .focusable(interactionSource = interactionSource)
                .semantics { traversalIndex = TRAVERSAL_SKIP }
                .testTag(LessonTestTags.BACK_TO_EXERCISE),
    ) {
        Text(text = stringResource(R.string.lesson_back_to_exercise), style = MoonglishTypography.label)
    }
}

/**
 * Trocar de etapa: seletor segmentado; em fonte grande e no exercício, o menu "Etapa: Sem legenda"
 * (seção 6). A etapa 3 fica indisponível até a resposta. Abrir o menu pausa o trecho e a contagem.
 */
@Composable
private fun StageSwitcher(
    session: LessonStageState,
    actions: LessonActions,
    compact: Boolean,
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    if (compact || largeFont) {
        StageMenu(session, actions, iconOnly = compact)
    } else {
        StageSelector(session, actions)
    }
}

@Composable
private fun StageSelector(
    session: LessonStageState,
    actions: LessonActions,
) {
    val selectorLabel = stringResource(R.string.lesson_stage_selector_a11y)
    val locked = stringResource(R.string.lesson_stage_3_locked)
    val media = MoonglishTheme.extendedColors
    val colors =
        SegmentedButtonDefaults.colors(
            activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
            activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            activeBorderColor = media.onMedia,
            inactiveContainerColor = media.mediaScrim,
            inactiveContentColor = media.onMedia,
            inactiveBorderColor = media.onMedia,
            disabledInactiveContainerColor = media.mediaScrim,
            disabledInactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            disabledInactiveBorderColor = MaterialTheme.colorScheme.outline,
        )
    SingleChoiceSegmentedButtonRow(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = selectorLabel
                    traversalIndex = TRAVERSAL_SELECTOR
                }.testTag(LessonTestTags.STAGE_SELECTOR),
    ) {
        SubtitleStage.entries.forEachIndexed { index, stage ->
            val available = stage != SubtitleStage.PORTUGUESE || session.stage3Available
            val name = stringResource(stageNameRes(stage))
            SegmentedButton(
                selected = session.stage == stage,
                onClick = { actions.onSelectStage(stage) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = SubtitleStage.entries.size),
                enabled = available,
                colors = colors,
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .semantics {
                            contentDescription = name
                            if (!available) stateDescription = locked
                        }.testTag(LessonTestTags.stageSegment(stage)),
                // Sem a marca de seleção: o texto inteiro cabe e o selecionado já muda de cor e é
                // anunciado como selecionado.
                icon = {},
                label = { Text(text = stringResource(stageShortRes(stage)), style = MoonglishTypography.label) },
            )
        }
    }
}

@Composable
private fun StageMenu(
    session: LessonStageState,
    actions: LessonActions,
    iconOnly: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    val menuLabel = stringResource(R.string.lesson_stage_menu, stringResource(stageNameRes(session.stage)))
    val locked = stringResource(R.string.lesson_stage_3_locked)
    val open: (Boolean) -> Unit = { value ->
        expanded = value
        actions.onStageMenuVisibilityChanged(value)
    }
    Box(Modifier.semantics { traversalIndex = TRAVERSAL_SELECTOR }) {
        if (iconOnly) {
            RailButton(
                iconRes = R.drawable.ic_arrow_drop_down,
                label = menuLabel,
                description = menuLabel,
                onClick = { open(true) },
                testTag = LessonTestTags.STAGE_MENU,
                showLabel = false,
            )
        } else {
            FilledTonalButton(
                onClick = { open(true) },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = MoonglishSize.touchMin)
                        .testTag(LessonTestTags.STAGE_MENU),
            ) {
                Text(text = menuLabel, style = MoonglishTypography.label, modifier = Modifier.weight(1f, fill = false))
                Icon(painter = painterResource(R.drawable.ic_arrow_drop_down), contentDescription = null)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { open(false) }) {
            SubtitleStage.entries.forEach { stage ->
                val available = stage != SubtitleStage.PORTUGUESE || session.stage3Available
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(text = stringResource(stageNameRes(stage)), style = MoonglishTypography.body)
                            if (!available) Text(text = locked, style = MoonglishTypography.supporting)
                        }
                    },
                    onClick = {
                        open(false)
                        actions.onSelectStage(stage)
                    },
                    enabled = available,
                    leadingIcon =
                        if (session.stage == stage) {
                            { Icon(painter = painterResource(R.drawable.ic_check), contentDescription = null) }
                        } else {
                            null
                        },
                    modifier = Modifier.heightIn(min = MoonglishSize.touchMin),
                )
            }
        }
    }
}

/**
 * Barra de tempo do trecho, só leitura: "Tempo do trecho: 4 de 6 segundos" (a descrição muda a
 * cada segundo). O preenchimento acompanha o vídeo de forma contínua (04p): lê a posição contínua
 * ([positionMs]) e completa entre as leituras quadro a quadro ([rememberTimelineFraction]). A
 * fração é lida só no desenho (`graphicsLayer`), então a página não recompõe a cada quadro, o que
 * deixava o deslizar do feed travado em aparelho lento.
 *
 * Com "Remover animações", o preenchimento anda a cada segundo, pela posição do estado da lição,
 * como antes da 04p (P34e): a barra não se mexe a cada quadro e a tela fica parada entre um segundo
 * e outro. Os fluxos Maestro rodam assim.
 */
@Composable
private fun Timeline(
    session: LessonStageState,
    positionMs: () -> Long,
) {
    val duration = session.durationMs.coerceAtLeast(1)
    val fraction: () -> Float
    if (rememberReducedMotion()) {
        val perSecond = (session.positionMs.toFloat() / duration).coerceIn(0f, 1f)
        fraction = { perSecond }
    } else {
        val continuous = rememberTimelineFraction(session, positionMs)
        fraction = { continuous.floatValue }
    }
    val totalSeconds = ((duration + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt()
    val description =
        pluralStringResource(
            R.plurals.lesson_timeline_a11y,
            totalSeconds,
            (session.positionMs / MILLIS_PER_SECOND).toInt(),
            totalSeconds,
        )
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(MoonglishSpacing.xs)
                .clip(MoonglishRadius.full)
                .background(MoonglishTheme.extendedColors.mediaScrim)
                .semantics {
                    contentDescription = description
                    traversalIndex = TRAVERSAL_TIMELINE
                }.testTag(LessonTestTags.TIMELINE),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = fraction()
                    transformOrigin = TransformOrigin(0f, TIMELINE_ORIGIN_Y)
                }.background(MaterialTheme.colorScheme.primary),
        )
    }
}

/**
 * Fração do trecho já tocada, para a barra de tempo. Pausado, é a posição lida ([positionMs]).
 * Tocando, a cada quadro: a última posição lida (a cada 50 ms) mais o tempo desde que ela chegou,
 * na velocidade do trecho (0,75x com [LessonStageState.slow]), sem passar da duração nem ir mais de
 * [TIMELINE_MAX_EXTRAPOLATION_MS] além da leitura (se o vídeo travar para carregar, a barra espera).
 * Não volta para trás por diferença pequena entre a estimativa e a leitura; volta quando a leitura
 * recua de verdade (repetir).
 */
@Composable
private fun rememberTimelineFraction(
    session: LessonStageState,
    positionMs: () -> Long,
): MutableFloatState {
    val duration = session.durationMs.coerceAtLeast(1)
    val latestPosition by rememberUpdatedState(positionMs)

    fun fractionOf(position: Long): Float = (position.toFloat() / duration).coerceIn(0f, 1f)
    val fraction = remember { mutableFloatStateOf(fractionOf(positionMs())) }
    LaunchedEffect(session.playing, session.slow, duration) {
        if (!session.playing) {
            snapshotFlow { latestPosition() }.collect { fraction.floatValue = fractionOf(it) }
            return@LaunchedEffect
        }
        val speed = if (session.slow) TIMELINE_SLOW_SPEED else 1f
        var shown = latestPosition()
        fraction.floatValue = fractionOf(shown)
        while (true) {
            // Anda quadro a quadro enquanto a leitura muda; se ela parar (vídeo carregando, ou nos
            // testes), para de pedir quadros e espera a próxima leitura.
            var sample = latestPosition()
            var sampleNanos = withFrameNanos { it }
            var waiting = false
            while (!waiting) {
                withFrameNanos { now ->
                    val read = latestPosition()
                    if (read != sample) {
                        sample = read
                        sampleNanos = now
                    }
                    val elapsedMs = ((now - sampleNanos) / NANOS_PER_MILLI * speed).toLong()
                    val ahead = elapsedMs.coerceAtMost(TIMELINE_MAX_EXTRAPOLATION_MS)
                    val estimate = (sample + ahead).coerceAtMost(duration)
                    shown = if (estimate < shown - TIMELINE_REWIND_THRESHOLD_MS) estimate else maxOf(shown, estimate)
                    fraction.floatValue = fractionOf(shown)
                    waiting = elapsedMs >= TIMELINE_MAX_EXTRAPOLATION_MS || estimate >= duration
                }
            }
            val stalledAt = sample
            snapshotFlow { latestPosition() }.first { it != stalledAt }
        }
    }
    return fraction
}

/**
 * Aviso "A seguir" com a contagem do protótipo (D1): barra, "em 2 s", "Seguir agora" e "Pausar".
 * Com "Remover animações", a contagem fica só em texto.
 */
@Composable
private fun CountdownNotice(
    countdown: Countdown,
    actions: LessonActions,
    modifier: Modifier = Modifier,
) {
    val media = MoonglishTheme.extendedColors
    val reducedMotion = rememberReducedMotion()
    Column(
        modifier =
            modifier
                .clip(MoonglishShapes.large)
                .background(media.mediaScrim)
                .padding(MoonglishSpacing.md)
                .semantics { traversalIndex = TRAVERSAL_COUNTDOWN }
                .testTag(LessonTestTags.COUNTDOWN),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Text(
            text =
                stringResource(
                    if (countdown.target == CountdownTarget.ENGLISH_STAGE) R.string.lesson_next_stage_2 else R.string.lesson_next_exercise,
                ),
            style = MoonglishTypography.itemTitle,
            color = media.onMedia,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (!reducedMotion) {
            Box(
                Modifier
                    .fillMaxWidth(COUNTDOWN_BAR_WIDTH_FRACTION)
                    .height(MoonglishSpacing.xs)
                    .clip(MoonglishRadius.full)
                    .background(media.mediaScrim)
                    .clearAndSetSemantics {},
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(countdown.remainingFraction)
                        .fillMaxHeight()
                        .background(media.onMedia),
                )
            }
        }
        if (!countdown.paused) {
            Text(
                text = stringResource(R.string.lesson_next_in, countdown.remainingSeconds),
                style = MoonglishTypography.supporting,
                color = media.onMedia,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            Button(
                onClick = actions::onCountdownGoNow,
                modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(LessonTestTags.COUNTDOWN_GO),
            ) { Text(text = stringResource(R.string.lesson_next_go), style = MoonglishTypography.label) }
            FilledTonalButton(
                onClick = actions::onCountdownTogglePause,
                modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(LessonTestTags.COUNTDOWN_PAUSE),
            ) {
                Text(
                    text = stringResource(if (countdown.paused) R.string.lesson_next_resume else R.string.lesson_next_pause),
                    style = MoonglishTypography.label,
                )
            }
        }
    }
}

/** Carregando e erro do trecho na página encaixada (seção 10, estados). */
@Composable
private fun StatusOverlay(
    content: LessonPageContent,
    modifier: Modifier = Modifier,
) {
    when (val status = content.status) {
        ClipStatus.Loading -> LoadingNotice(modifier)
        is ClipStatus.Failed ->
            ErrorNotice(
                offline = status.offline,
                actions = content.actions,
                onNext = content.onErrorNext,
                modifier = modifier,
            )
        // Pré-carregada, esperando o decodificador: só o quadro do trecho, sem aviso (P30b).
        ClipStatus.Preparing, ClipStatus.Ready, null -> Unit
    }
}

@Composable
private fun LoadingNotice(modifier: Modifier = Modifier) {
    val media = MoonglishTheme.extendedColors
    Column(
        modifier = modifier.padding(MoonglishSpacing.lg).testTag(LessonTestTags.LOADING),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        CircularProgressIndicator(color = media.onMedia, modifier = Modifier.clearAndSetSemantics {})
        Text(
            text = stringResource(R.string.lesson_loading),
            style = MoonglishTypography.body,
            color = media.onMedia,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/**
 * Erro do trecho: sem nenhum controle de resposta, porque não dá para responder sem o trecho (H9).
 * "Tentar de novo" é a ação principal; "Ir para a próxima lição" e o deslizar levam à próxima.
 */
@Composable
private fun ErrorNotice(
    offline: Boolean,
    actions: LessonActions,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val media = MoonglishTheme.extendedColors
    Column(
        modifier =
            modifier
                .padding(MoonglishSpacing.lg)
                .clip(MoonglishShapes.large)
                .background(media.mediaScrim)
                .padding(MoonglishSpacing.lg)
                .semantics { traversalIndex = TRAVERSAL_ERROR }
                .testTag(LessonTestTags.ERROR),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Icon(
            painter = painterResource(if (offline) R.drawable.ic_state_offline else R.drawable.ic_state_error),
            contentDescription = null,
            tint = media.onMedia,
            modifier = Modifier.size(MoonglishSize.touchMin),
        )
        Text(
            text = stringResource(if (offline) R.string.common_offline_title else R.string.lesson_error_title),
            style = MoonglishTypography.sectionTitle,
            color = media.onMedia,
            textAlign = TextAlign.Center,
            modifier =
                Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Assertive
                },
        )
        Text(
            text = stringResource(if (offline) R.string.lesson_offline_body else R.string.lesson_error_body),
            style = MoonglishTypography.body,
            color = media.onMedia,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = actions::onRetryLesson,
            modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(LessonTestTags.RETRY),
        ) { Text(text = stringResource(R.string.common_retry), style = MoonglishTypography.label) }
        OutlinedButton(
            onClick = onNext,
            modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(LessonTestTags.ERROR_NEXT),
        ) { Text(text = stringResource(R.string.lesson_error_next), style = MoonglishTypography.label, color = media.onMedia) }
    }
}

/**
 * Painel do exercício na metade de baixo (seção 10), que o exercício do ticket 05 herda: segue o tema
 * do sistema (seção 7), com a seta "Recolher exercício" fixa no topo, fora da rolagem (P33b), e o
 * conteúdo rolando por baixo dela. A rolagem passa pelo [gesture] do feed (P29): o arrasto que começa
 * rolando o painel fica nele até soltar. A seta não é alça: o arrasto que começa nela é do feed.
 *
 * Leitor de tela: o painel inteiro vem logo depois da obra e antes dos controles do player, com a
 * seta no fim, para o enunciado continuar sendo o primeiro item depois da obra. Com
 * [focusContentOnOpen] (o exercício voltando, P33d), o foco vai para o cabeçalho do conteúdo
 * assim que [opened] diz que o painel terminou de subir: [content] marca o cabeçalho com
 * [exercisePanelHeading] e o `FocusRequester` que recebe.
 */
@Composable
private fun ExercisePanel(
    onCollapse: () -> Unit,
    gesture: ExercisePanelGesture?,
    focusContentOnOpen: Boolean,
    opened: () -> Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(headingFocus: FocusRequester) -> Unit,
) {
    val scroll = rememberScrollState()
    val gestureConnection = rememberExercisePanelConnection(gesture, scroll)
    val headingFocus = remember { FocusRequester() }
    val latestOpened by rememberUpdatedState(opened)
    LaunchedEffect(focusContentOnOpen) {
        if (!focusContentOnOpen) return@LaunchedEffect
        snapshotFlow { latestOpened() }.first { it }
        headingFocus.requestFocusAfterFrame()
    }
    MoonglishTheme(darkTheme = isSystemInDarkTheme()) {
        Surface(
            modifier =
                modifier
                    .fillMaxSize()
                    .semantics { traversalIndex = TRAVERSAL_EXERCISE_PANEL }
                    .testTag(LessonTestTags.EXERCISE),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = MoonglishRadius.lg, topEnd = MoonglishRadius.lg),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CollapseExerciseButton(onCollapse)
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .exercisePanelGesture(gestureConnection)
                            .verticalScroll(scroll)
                            .padding(start = MoonglishSpacing.lg, end = MoonglishSpacing.lg, bottom = MoonglishSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                ) {
                    content(headingFocus)
                }
            }
        }
    }
}

/**
 * Seta "Recolher exercício" (P33b, seção 6): `IconButton` de 48 x 48 sem fundo, cor
 * `on-surface-variant`, rótulo para o leitor de tela e dica ao tocar e segurar, como nos controles
 * da coluna; sem texto visível. No fim da leitura do painel.
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollapseExerciseButton(onCollapse: () -> Unit) {
    val label = stringResource(R.string.exercise_collapse_a11y)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(text = label, style = MoonglishTypography.label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(
            onClick = onCollapse,
            modifier =
                Modifier
                    .size(MoonglishSize.touchMin)
                    .semantics {
                        contentDescription = label
                        traversalIndex = TRAVERSAL_PANEL_COLLAPSE
                    }.testTag(LessonTestTags.COLLAPSE_EXERCISE),
            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        ) { Icon(painter = painterResource(R.drawable.ic_keyboard_arrow_down), contentDescription = null) }
    }
}

/**
 * Cabeçalho do conteúdo do painel (o enunciado): recebe o foco quando o exercício volta (P33d).
 * Focável também no modo de toque, para o foco pedido pelo app chegar com o leitor de tela.
 */
private fun Modifier.exercisePanelHeading(focus: FocusRequester): Modifier =
    focusRequester(focus)
        .focusable()
        .semantics { heading() }

/** Marcador do exercício (ticket 04): o exercício de verdade chega no ticket 05. */
@Composable
private fun ExercisePlaceholder(headingFocus: FocusRequester) {
    Text(
        text = stringResource(R.string.exercise_placeholder_title),
        style = MoonglishTypography.sectionTitle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier =
            Modifier
                .exercisePanelHeading(headingFocus)
                .testTag(LessonTestTags.EXERCISE_HEADING),
    )
    Text(
        text = stringResource(R.string.exercise_placeholder_body),
        style = MoonglishTypography.body,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun LevelChip(
    level: String,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.lesson_level_a11y, level)
    val onMedia = MoonglishTheme.extendedColors.onMedia
    Text(
        text = stringResource(R.string.lesson_level, level),
        style = MoonglishTypography.label,
        color = onMedia,
        modifier =
            modifier
                .border(Dp.Hairline, onMedia, MoonglishShapes.small)
                .padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.xs)
                .semantics { contentDescription = description },
    )
}

/** Selo "Concluída" de uma lição já feita, revisitada (seção 4.2). */
@Composable
private fun DoneBadge(modifier: Modifier = Modifier) {
    val media = MoonglishTheme.extendedColors
    Row(
        modifier =
            modifier
                .clip(MoonglishRadius.full)
                .background(media.mediaScrim)
                .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_check),
            // O texto ao lado já diz o estado.
            contentDescription = null,
            tint = media.onMedia,
            modifier = Modifier.size(MoonglishSpacing.md),
        )
        Text(
            text = stringResource(R.string.lesson_done_badge),
            style = MoonglishTypography.label,
            color = media.onMedia,
        )
    }
}

/**
 * Quadro de espera do trecho vertical 9:16 (aspect fill, quem fala no centro), como o protótipo.
 * Aparece nas páginas que não estão tocando e até o primeiro quadro do vídeo. Decorativo.
 */
@Composable
private fun ClipFramePlaceholder(modifier: Modifier = Modifier) {
    val figure = MaterialTheme.colorScheme.outline
    Box(modifier = modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Box(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(FRAME_ASPECT_RATIO, matchHeightConstraintsFirst = true)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(FIGURE_WIDTH_FRACTION),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(HEAD_WIDTH_FRACTION)
                        .aspectRatio(1f)
                        .clip(MoonglishRadius.full)
                        .background(figure.copy(alpha = FIGURE_ALPHA)),
                )
                Box(
                    Modifier
                        .padding(top = MoonglishSpacing.sm)
                        .fillMaxWidth()
                        .aspectRatio(BODY_ASPECT_RATIO)
                        .clip(RoundedCornerShape(topStartPercent = BODY_CORNER_PERCENT, topEndPercent = BODY_CORNER_PERCENT))
                        .background(figure.copy(alpha = FIGURE_ALPHA)),
                )
            }
        }
    }
}

/** A tela não apaga só enquanto o trecho toca (seção 10, plataforma). */
@Composable
private fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

/** "Remover animações" do Android: a escala de animação em zero. */
@Composable
private fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

private fun stageHintRes(stage: SubtitleStage): Int =
    when (stage) {
        SubtitleStage.NONE -> R.string.lesson_stage_hint_1
        SubtitleStage.ENGLISH -> R.string.lesson_stage_hint_2
        SubtitleStage.PORTUGUESE -> R.string.lesson_stage_hint_3
    }

private fun stageNameRes(stage: SubtitleStage): Int =
    when (stage) {
        SubtitleStage.NONE -> R.string.lesson_stage_1
        SubtitleStage.ENGLISH -> R.string.lesson_stage_2
        SubtitleStage.PORTUGUESE -> R.string.lesson_stage_3
    }

private fun stageShortRes(stage: SubtitleStage): Int =
    when (stage) {
        SubtitleStage.NONE -> R.string.lesson_stage_1
        SubtitleStage.ENGLISH -> R.string.lesson_stage_2_short
        SubtitleStage.PORTUGUESE -> R.string.lesson_stage_3_short
    }

/** Fonte grande (seção 10): rótulos da coluna viram dica e o seletor vira menu. */
private const val LARGE_FONT_SCALE = 1.5f

/**
 * Exercício: a parte de cima (vídeo e controles) ocupa 45% da página; com fonte grande, 40%. O
 * painel fica com o resto, abaixo da obra e da origem.
 */
private const val TOP_FRACTION = 0.45f
private const val TOP_FRACTION_LARGE_FONT = 0.4f

/**
 * Ordem de leitura da seção 10: obra e crédito, etapa, controles, seletor, "Pular" (ou "Voltar ao
 * exercício"). No exercício, o painel inteiro logo depois da obra, com a seta no fim dele.
 */
private const val TRAVERSAL_ERROR = -1f
private const val TRAVERSAL_INFO = 0f
private const val TRAVERSAL_EXERCISE_PANEL = 0.5f
private const val TRAVERSAL_STAGE_LABEL = 1f
private const val TRAVERSAL_COUNTDOWN = 1.5f
private const val TRAVERSAL_CONTROLS = 2f
private const val TRAVERSAL_SELECTOR = 3f
private const val TRAVERSAL_SKIP = 4f
private const val TRAVERSAL_TIMELINE = 5f
private const val TRAVERSAL_VIDEO = 6f

/** Dentro do painel: o conteúdo (índice 0) e depois a seta. */
private const val TRAVERSAL_PANEL_COLLAPSE = 1f

/** Barra de contagem com 70% da largura do aviso, como o protótipo. */
private const val COUNTDOWN_BAR_WIDTH_FRACTION = 0.7f

/** A barra de tempo cresce a partir da esquerda, no meio da altura. */
private const val TIMELINE_ORIGIN_Y = 0.5f

/** Velocidade do trecho com 0,75x ligado (a mesma do player). */
private const val TIMELINE_SLOW_SPEED = 0.75f

/** Quanto a barra pode andar além da última posição lida, se a leitura parar de mudar. */
private const val TIMELINE_MAX_EXTRAPOLATION_MS = 250L

/** Recuo da leitura que conta como volta de verdade (repetir), e não diferença da estimativa. */
private const val TIMELINE_REWIND_THRESHOLD_MS = 300L

private const val NANOS_PER_MILLI = 1_000_000f

private const val LOCALE_ENGLISH = "en-US"
private const val LOCALE_PORTUGUESE = "pt-BR"
private const val MILLIS_PER_SECOND = 1_000L

private const val FRAME_ASPECT_RATIO = 9f / 16f
private const val FIGURE_WIDTH_FRACTION = 0.46f
private const val HEAD_WIDTH_FRACTION = 0.48f
private const val BODY_ASPECT_RATIO = 1.6f
private const val BODY_CORNER_PERCENT = 48
private const val FIGURE_ALPHA = 0.45f
