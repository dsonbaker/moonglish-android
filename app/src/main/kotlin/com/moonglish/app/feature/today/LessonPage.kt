package com.moonglish.app.feature.today

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.TextureView
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.media3.common.Player
import com.moonglish.app.R
import com.moonglish.app.data.lessons.Clip
import com.moonglish.app.data.lessons.Exercise
import com.moonglish.app.data.progress.DailyGoalProgress
import com.moonglish.app.data.progress.StreakWeekDay
import com.moonglish.app.designsystem.component.MoonglishCardShape
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.lesson.ClipStatus
import com.moonglish.app.feature.lesson.ContentReportState
import com.moonglish.app.feature.lesson.Countdown
import com.moonglish.app.feature.lesson.CountdownTarget
import com.moonglish.app.feature.lesson.ExplanationMediaState
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.LessonDetailState
import com.moonglish.app.feature.lesson.LessonStageState
import com.moonglish.app.feature.lesson.ReportSource
import com.moonglish.app.feature.lesson.SubtitleStage
import com.moonglish.app.feature.lesson.captionCue
import com.moonglish.app.feature.lesson.pageClipStatus
import com.moonglish.app.feature.lesson.shownInARow
import com.moonglish.app.feature.reminder.ReminderCardLeaveEffect
import com.moonglish.app.feature.reminder.ReminderCardSlot
import com.moonglish.app.feature.widget.WidgetSuggestionSlot
import com.moonglish.app.media.ClipFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/** Tags estáveis da página da lição tocando. Com `testTagsAsResourceId`, viram resource-id. */
object LessonTestTags {
    const val VIDEO = "lesson_video"
    const val STAGE_LABEL = "lesson_stage_label"
    const val PLAY = "lesson_play"
    const val REPEAT = "lesson_repeat"
    const val REPEAT_HINT = "lesson_repeat_hint"
    const val LOOP_STATUS = "lesson_loop_status"
    const val SLOW = "lesson_slow"
    const val CAPTION_TOGGLE = "lesson_caption_toggle"
    const val CAPTION = "lesson_caption"
    const val STAGE_SELECTOR = "lesson_stage_selector"
    const val STAGE_MENU = "lesson_stage_menu"
    const val TIMELINE = "lesson_timeline"
    const val LOOP_START = "lesson_loop_start"
    const val LOOP_END = "lesson_loop_end"
    const val FOLLOW = "lesson_follow"
    const val FOLLOW_RING = "lesson_follow_ring"
    const val FOLLOW_SECONDS = "lesson_follow_seconds"
    const val FOLLOW_WORD = "lesson_follow_word"
    const val FOLLOW_STATUS = "lesson_follow_status"
    const val LOADING = "lesson_loading"
    const val ERROR = "lesson_error"
    const val RETRY = "lesson_retry"
    const val ERROR_NEXT = "lesson_error_next"
    const val EXERCISE = "lesson_exercise"
    const val EXERCISE_HEADING = "lesson_exercise_heading"
    const val EXERCISE_GAP_SENTENCE = "lesson_exercise_gap_sentence"
    const val EXERCISE_GAP_FIELD = "lesson_exercise_gap_field"
    const val EXERCISE_CHECK = "lesson_exercise_check"
    const val EXERCISE_CONTINUE = "lesson_exercise_continue"
    const val EXERCISE_REPEAT = "lesson_exercise_repeat"
    const val EXERCISE_FEEDBACK = "lesson_exercise_feedback"

    /** O XP do acerto na faixa do resultado ("+10 XP", Progresso diário H2). */
    const val EXERCISE_XP = "lesson_exercise_xp"

    /** A região do resultado antes da resposta: já na árvore, vazia, para o resultado ser anunciado. */
    const val EXERCISE_FEEDBACK_REGION = "lesson_exercise_feedback_region"

    /** O lugar do resultado por cima da área do vídeo (05g), com a região do resultado dentro. */
    const val EXERCISE_RESULT_AREA = "lesson_exercise_result_area"

    /** A parte que rola do painel do exercício (enunciado e resposta). */
    const val EXERCISE_SCROLL = "lesson_exercise_scroll"

    /** O rodapé fixo do painel, com o botão principal ("Conferir resposta" e os que ocupam o lugar dele). */
    const val EXERCISE_FOOTER = "lesson_exercise_footer"

    const val OFFLINE_BANNER = "lesson_offline_banner"
    const val COLLAPSE_EXERCISE = "lesson_collapse_exercise"
    const val POSTER = "lesson_poster"
    const val POSTER_BACKDROP = "lesson_poster_backdrop"
    const val CLIP_FRAME = "lesson_clip_frame"

    /** A linha da obra (P41a) usa a tag [TodayTestTags.LESSON_INFO], a mesma da obra até a versão 2.10. */
    const val MORE_OPTIONS = "lesson_more_options"
    const val MENU_REPORT = "lesson_menu_report"
    const val MENU_CREDITS = "lesson_menu_credits"
    const val MENU_NEXT = "lesson_menu_next"
    const val MENU_PREVIOUS = "lesson_menu_previous"
    const val CREDITS_SHEET = "lesson_credits_sheet"
    const val CREDITS_TITLE = "lesson_credits_title"
    const val CREDITS_WORK = "lesson_credits_work"
    const val CREDITS_ORIGIN = "lesson_credits_origin"
    const val CREDITS_LICENSE = "lesson_credits_license"
    const val CREDITS_CLOSE = "lesson_credits_close"

    fun stageSegment(stage: SubtitleStage): String = "lesson_stage_${stage.number}"

    /** O desenho de 32 dp do segmento [stage], dentro da faixa de toque de 48 dp (P41b). */
    fun stageSegmentShape(stage: SubtitleStage): String = "lesson_stage_${stage.number}_shape"

    /** A opção [index] (0, 1, ...) do exercício de escolha. */
    fun exerciseOption(index: Int): String = "lesson_exercise_option_$index"
}

/**
 * Página de uma Lição no feed (S-09, estados.md seções 4.2 e 10). Toda página mostra o quadro do
 * trecho e a linha da obra (P41a): obra e nível e, quando o detalhe chega, a origem. O crédito da
 * licença fica em "Mais opções", item "Créditos do trecho" (P41c, D-07 revisto no brief v4). A redução
 * foco não aparece antes da resposta, para não entregar a lacuna.
 *
 * Só a página encaixada ([isActive]) toca: vídeo 9:16 em tela cheia, rótulo da etapa, coluna de
 * controles com o círculo Seguir abaixo de Legenda (P39), legenda desenhada pelo app, seletor de
 * etapa e barra de tempo; depois, o exercício na metade de baixo com o trecho pausado em cima (H5,
 * [ExerciseContent]). O exercício pode ser recolhido pela seta no topo do painel (P33b): a
 * página volta ao arranjo de assistir, e o círculo Seguir leva de volta ao exercício (P33d, P40a).
 * Falha do trecho mostra o erro sem nenhum controle de resposta (H9).
 *
 * [player] é o player da própria página: o da tela, ou o de uma vizinha já preparada e parada no
 * primeiro quadro, que aparece enquanto o aluno desliza e toca assim que ela encaixa (P30b).
 *
 * [poster] é a imagem borrada do primeiro quadro do trecho (`poster_blurhash`, P31c): cobre o vídeo
 * até [firstFrameShown], quando o player avisa que desenhou o primeiro quadro do trecho no início.
 * Assim a página nunca mostra o quadro antigo da vizinha que volta ao início, nem a tela vazia
 * enquanto o vídeo se prepara. Sem imagem (código nulo ou inválido), fica o fundo de mídia de hoje.
 *
 * Leitor de tela: a linha da obra é um elemento só, com o texto inteiro e as ações "Próxima lição" e
 * "Lição anterior" (seção 4.4) para trocar de lição sem o gesto de deslizar. Ordem de leitura: linha
 * da obra, rótulo da etapa, controles (com o círculo Seguir depois de Legenda; com o exercício
 * recolhido, lido como "Voltar ao exercício", P40c), seletor, barra de tempo e "Mais opções".
 *
 * Depois de "Ver resultado", a S-11 fica sobre a página ([LessonCompletedLayout]), com "Próxima lição"
 * levando a [onNextLesson] (nulo na última lição nova; na última refeita, a página de fim de novo, L32;
 * sem [lastLessonNote], a refeita fica sem o aviso de última lição nova). O Lumi reage a cada resposta com vibração leve
 * ([MascotHapticEffect]) e as animações dele ficam no cache desde o primeiro exercício.
 *
 * [sounds] toca o som de acerto com o Lumi comemorando e o de conclusão com a comemoração da S-11 (nunca no
 * erro); o feed passa os sons carregados uma vez para todas as páginas ([rememberReactionSounds]).
 *
 * Depois de uma resposta errada, a Explicação do erro (S-10, [ErrorExplanationSheet]) abre sobre a
 * página com [explanationMedia] (as ocorrências e o "Ouvir a 0,75x"); [explanationSurface] é o player
 * da ocorrência em tela cheia e [explanationPosition], a posição da mídia da S-10.
 *
 * "Reportar problema" (S-12, [ReportProblemSheet]) abre pelo menu "Mais opções" ou pelo link da S-10,
 * por cima dela, com [report]; fechar devolve o foco a quem abriu. O envio confirmado aparece num
 * Snackbar no pé da página ("Reporte enviado. Obrigado por avisar.", 4 s, mensagem de status).
 *
 * [dailyGoal] é a faixa da meta do dia no topo (Progresso diário, [DailyGoalStrip]): assistindo e atrás do
 * `scrim` da S-11, nunca com o exercício aberto. Nula fora de Hoje. [streak] é a sequência na faixa, que
 * abre a S-16; [notice] é o aviso da abertura, logo abaixo da faixa e no lugar do rótulo da etapa enquanto
 * estiver aberto. [reminder] é o card "Ativar lembrete" da S-11, que só aparece na conclusão que o abriu.
 * [widgetSuggestion] é a sugestão única do widget (adicionar-widget, H3): a S-11 avisa Hoje quando aparece, e o
 * cartão fica no lugar do card do lembrete só na visita que Hoje escolheu.
 * [streakWeek] é a semana da sequência, para o +1 dia em tela cheia depois da S-11 (06b); [dayUp] é o +1 dia
 * como estado de Hoje (06e, do TodayViewModel), e a S-11 avisa a ele que o +1 dia desta visita é devido.
 * [noLessonCompletedYet]: nenhuma lição concluída no feed (servidor e aparelho). O valor do começo da visita
 * à lição fica guardado: se era verdade, a S-11 desta visita é a da primeira lição do app, "Primeira lição
 * concluída" (05d), mesmo com a lista já marcando esta lição como concluída.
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
    offline: Boolean = false,
    onNextLesson: (() -> Unit)? = null,
    lastLessonNote: Boolean = true,
    haptics: ReactionHaptics = rememberReactionHaptics(),
    sounds: ReactionSounds = ReactionSounds.Silent,
    explanationMedia: ExplanationMediaState = ExplanationMediaState(),
    explanationPosition: () -> Long = { 0L },
    explanationSurface: Player? = null,
    report: ContentReportState = ContentReportState(),
    dailyGoal: DailyGoalProgress? = null,
    streak: StripStreak? = null,
    notice: NoticeSlot? = null,
    reminder: ReminderCardSlot? = null,
    widgetSuggestion: WidgetSuggestionSlot? = null,
    noLessonCompletedYet: Boolean = false,
    streakWeek: List<StreakWeekDay> = emptyList(),
    dayUp: StreakDayUpSlot? = null,
) {
    val loaded = (detail as? LessonDetailState.Loaded)?.detail
    val clip = loaded?.clip
    val status: ClipStatus? = pageClipStatus(isActive, detail, session)
    val ready = status == ClipStatus.Ready && session != null
    KeepScreenOn(enabled = ready && session.playing)
    // O Lumi reage ao resultado da resposta com vibração leve, animação (D-25) e, no acerto, o som de
    // acerto (parte D), uma vez por resposta: a reação que já apareceu fica no estado salvo, e recriar
    // a Activity no resultado não a repete.
    val exerciseProgress = session?.takeIf { ready }?.exercise
    val visitId = session?.visitId.orEmpty()
    val shownReaction = rememberShownReaction()
    val reactionKey = exerciseProgress.reactionKey(visitId)
    val playReaction = reactionKey != null && reactionKey != shownReaction.value
    MascotHapticEffect(exerciseProgress, visitId, shownReaction, haptics, sounds)
    // A estrela cadente no 3º, 5º e 10º acerto seguido (05d), decidida quando o resultado chega: some no
    // exercício seguinte. Com "Remover animações", nenhuma (a pílula só esmaece).
    val pageReducedMotion = rememberReducedMotion()
    val starAnchor = remember { InARowStarAnchor() }
    val starMarker =
        remember(reactionKey) {
            if (playReaction && !pageReducedMotion) InARowStarRules.markerFor(exerciseProgress?.shownInARow) else null
        }
    val shownCompletion = rememberShownCompletion()
    // A primeira lição do app: nenhuma lição concluída quando esta visita começou (guardado com a tela).
    val firstLesson = rememberSaveable(visitId) { noLessonCompletedYet }
    // A S-11 desta visita apareceu: Hoje decide se ela mostra a sugestão do widget (adicionar-widget, H3).
    val completionShown = session?.result != null
    val latestWidgetSuggestion by rememberUpdatedState(widgetSuggestion)
    LaunchedEffect(visitId, completionShown) {
        if (completionShown) latestWidgetSuggestion?.onCompletionShown?.invoke(visitId, session?.dailyGoal, firstLesson)
    }
    if (ready && session.exercise != null) PreloadMascotAnimations()
    // A dica de deslizar da S-11 só vale com a próxima lição logo abaixo (08e): a página encaixada conta à lição.
    val hasNextLesson = onNextLesson != null
    val latestActions by rememberUpdatedState(actions)
    LaunchedEffect(isActive, lesson.id, hasNextLesson) {
        if (isActive) latestActions.onNextLessonChanged(lesson.id, hasNextLesson)
    }
    // A palavra da lacuna fica na página, não no painel: recolher e voltar mantém o que foi digitado
    // (P33d), e recriar a Activity também. Recomeça a cada exercício aberto e a cada visita à lição.
    val gapAnswer =
        rememberSaveable(visitId, session?.lessonId, session?.exercise?.openCount, saver = TextFieldState.Saver) {
            TextFieldState()
        }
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
            exercises = loaded?.exercises.orEmpty(),
            gapAnswer = gapAnswer,
            playReaction = playReaction,
            starMarker = starMarker,
            starAnchor = starAnchor,
            offline = offline && ready,
            canReport = isActive && clip != null,
            dailyGoal = dailyGoal,
            streak = streak,
            notice = notice,
        )
    // Fechar a S-12 devolve o foco a quem a abriu: "Mais opções" ou o link da S-10.
    val reportFocus = rememberReportFocusReturns(report.form?.source)
    val confirmInExplanation = report.confirmationSource == ReportSource.EXPLANATION && content.session?.explanation != null
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(MoonglishTheme.extendedColors.mediaBackground)
                .onGloballyPositioned { starAnchor.origin = it.positionInRoot() }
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
        val result = session?.result
        // O card só na S-11 da conclusão que o abriu, enquanto ele não teve resposta.
        val reminderCard = reminder?.takeIf { session?.dailyGoal?.reminderOffer != null }
        // A sugestão do widget só na S-11 da visita que a mostra, e nunca junto do card do lembrete (P3).
        val widgetCard = widgetSuggestion?.takeIf { visitId.isNotEmpty() && it.visitId == visitId && reminderCard == null }
        when {
            exerciseArrangement && session != null -> ExerciseLayout(content, session, topHeight, panelState)
            // S-11 sobre a página, depois que o painel do exercício desceu (seção 12).
            result != null -> {
                // A comemoração toca uma vez por visita, como o som: recriar a Activity mostra o quadro final.
                val celebrate = lessonCompletedSoundKey(visitId) != shownCompletion.value
                // O som de conclusão entra com a comemoração, uma vez por visita.
                LessonCompletedSoundEffect(visitId, shownCompletion, sounds)
                LessonCompletedLayout(
                    result = result,
                    delivery = session?.completionDelivery,
                    reduction = loaded?.focusReduction,
                    onNextLesson = onNextLesson,
                    lastLessonNote = lastLessonNote,
                    completedBadge = lesson.completed,
                    xpEarned = session?.exercise?.cardXp ?: 0,
                    goal = session?.dailyGoal,
                    goalStrip = dailyGoal,
                    stripStreak = streak?.days,
                    reminder = reminderCard,
                    widgetOffer = widgetCard,
                    firstLesson = firstLesson,
                    lessonTimeMillis = session?.exercise?.lessonTimeMillis,
                    // A dica de deslizar, decidida e contada pela lição (08b, 08e).
                    swipeHint = session?.exercise?.showsSwipeHint == true,
                    celebrate = celebrate,
                    streakWeek = streakWeek,
                    visitId = visitId,
                    // Sem o de Hoje (prévias e testes da página), um da própria S-11.
                    dayUp = dayUp ?: rememberStreakDayUpSlot(),
                )
                // Sair da S-11 com o card na tela, sem responder, é recusa (L28). A página inativa perde a
                // sessão, então deslizar, "Próxima lição", "Mais uma lição" e outra aba tiram o card daqui.
                reminderCard?.let { ReminderCardLeaveEffect(onLeave = it.onLeave) }
            }
            else -> WatchLayout(content)
        }
        // Por cima da página, sem corte e sem receber toque: a estrela cai na pílula do painel.
        if (exerciseArrangement && session != null) {
            content.starMarker?.let { marker -> InARowStar(marker, starAnchor, pageWidth = constraints.maxWidth.toFloat()) }
        }
        // "Mais opções" fica num lugar só da página, no canto de cima, assistindo, no exercício e na
        // faixa do teclado: trocar de arranjo (recolher, abrir o teclado da lacuna) não fecha o menu
        // nem o sheet "Créditos do trecho" (P41c). Na S-11, o cartão cobre a página.
        if (exerciseArrangement || result == null) {
            MoreOptions(
                content = content,
                reportFocusRequests = reportFocus.menu,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(top = MoonglishSpacing.xs, end = MoonglishSpacing.xs),
            )
        }
        // Confirmação do Reporte no pé da página, com o sheet já fechado (seção 13). O Reporte enviado
        // pela S-10 confirma dentro dela, que continua aberta por cima da página.
        ReportSentSnackbar(
            pending = report.confirmationPending && !confirmInExplanation,
            actions = actions,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    // S-10 sobre a página, 0,9 s depois da resposta errada (seção 11), com o trecho pausado.
    content.session?.explanation?.let { explanation ->
        ErrorExplanationSheet(
            explanation = explanation,
            reduction = loaded?.focusReduction,
            clip = clip,
            media = explanationMedia,
            actions = actions,
            position = explanationPosition,
            surfacePlayer = explanationSurface,
            reportFocusRequests = reportFocus.explanation,
            reportConfirmationPending = confirmInExplanation,
        )
    }
    // S-12 depois da S-10: aberta pelo link dela, fica por cima.
    report.form?.let { form -> ReportProblemSheet(form = form, actions = actions) }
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
    /** Os exercícios da lição, na ordem (D2). */
    val exercises: List<Exercise>,
    /** A palavra digitada na lacuna. */
    val gapAnswer: TextFieldState,
    /** A reação do Lumi ao resultado ainda não apareceu: toca a animação. */
    val playReaction: Boolean,
    /** O trecho da estrela cadente das seguidas que toca agora ("seguidas-3", "-5" ou "-10"), ou nenhum. */
    val starMarker: String?,
    /** O alvo da estrela cadente: a estrela da pílula "N seguidas". */
    val starAnchor: InARowStarAnchor,
    /** Sem rede com o trecho já carregado: a faixa do D4. */
    val offline: Boolean,
    /** A página encaixada tem a lição carregada: "Reportar problema" aparece no menu (S-12). */
    val canReport: Boolean,
    /** A meta do dia no topo (Progresso diário); nula fora de Hoje. */
    val dailyGoal: DailyGoalProgress?,
    /** A sequência na faixa do topo, que abre a S-16. */
    val streak: StripStreak?,
    /** O aviso da abertura, abaixo da faixa. */
    val notice: NoticeSlot?,
)

/**
 * Assistindo: vídeo em tela cheia (aspect fill) e os controles por cima (seção 4.2). No pé da página
 * (P41a, P41b): a legenda e a coluna de controles sobre o degradê, 8 dp acima da linha da obra; do
 * topo da linha até a barra de abas, fundo `media-scrim` cheio, com a linha (20 dp), o seletor de
 * etapa (48 dp de toque, 32 de desenho) e a barra de tempo (4 dp de trilho e 24 até a barra de abas):
 * 96 dp com a fonte padrão.
 */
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
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        // O canto da direita é de "Mais opções" (LessonPage).
                        .padding(
                            start = MoonglishSpacing.md,
                            top = MoonglishSpacing.md,
                            end = MoonglishSize.touchMin + MoonglishSpacing.sm,
                            bottom = MoonglishSpacing.md,
                        ),
                verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                content.dailyGoal?.let { DailyGoalStrip(it, streak = content.streak) }
                if (content.offline) OfflineBanner(media.mediaScrim, media.onMedia)
                // O aviso da abertura fica por cima do rótulo da etapa enquanto estiver aberto (seção 6).
                val notice = content.notice
                if (notice != null) {
                    StreakNoticeCard(notice)
                } else {
                    // O selo e o rótulo dividem a linha só quando cabem os dois; senão o rótulo desce para a
                    // linha de baixo, com a largura toda, e quebra linha sem cortar (fonte grande, seção 5).
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (content.lesson.completed) DoneBadge()
                        if (session != null) StageLabel(session.stage, session.countdown?.target)
                    }
                }
            }
        }
        WatchControlsBand(
            session = session,
            actions = content.actions,
            positionMs = content.positionMs,
            modifier = Modifier.align(Alignment.BottomStart),
            caption = { if (session != null && content.clip != null) Caption(session, content.clip, content.positionMs) },
            workLine = { WorkLine(content, Modifier.fillMaxWidth().padding(horizontal = MoonglishSpacing.md)) },
        )
        if (session != null) {
            FollowAnnouncer(session, Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.statusBars))
        }
        StatusOverlay(content, Modifier.align(Alignment.Center))
    }
}

/** Cada controle de assistir da S-09, para quem desenha a lição parada ([StillWatchControls]). */
internal enum class WatchControl {
    PLAY,
    REPEAT,
    SLOW,
    CAPTION,
    FOLLOW,
    STAGE,
    TIMELINE,
}

/**
 * O pé da página assistindo (P41a, P41b): a legenda ([caption]) e a coluna de controles sobre o degradê, e, do topo
 * da linha da obra ([workLine]) até a barra de abas, o fundo `media-scrim` cheio com o seletor de etapa e a barra de
 * tempo. Sem [session], só a linha. Com [still], o desenho parado da S-45 ([StillWatchControls]); [controlModifier]
 * vai em cada controle (o destaque da S-45). Os padrões são os da lição.
 */
@Composable
private fun WatchControlsBand(
    session: LessonStageState?,
    actions: LessonActions,
    positionMs: () -> Long,
    caption: @Composable () -> Unit,
    workLine: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    still: Boolean = false,
    controlModifier: (WatchControl) -> Modifier = { Modifier },
) {
    val media = MoonglishTheme.extendedColors
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    Column(modifier = modifier.fillMaxWidth()) {
        // As linhas dos antigos "Pular para o exercício" (P39) e "Voltar ao exercício" (P40a) saíram:
        // o círculo Seguir, na coluna de controles, faz o papel dos dois. O degradê termina no topo
        // da linha da obra (P41a): dentro dele o contraste da linha cairia num quadro claro.
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, media.mediaScrim)))
                    .padding(
                        start = MoonglishSpacing.md,
                        end = MoonglishSpacing.md,
                        top = MoonglishSpacing.xl,
                        bottom = MoonglishSpacing.sm,
                    ),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Box(Modifier.weight(1f)) { caption() }
            if (session != null) ControlRail(session, actions, still = still, itemModifier = controlModifier)
        }
        // Recuo de 16 dp dos lados na linha e no seletor; a barra de tempo (24 dp, P36a) vem com o
        // seletor na largura toda e já traz os 24 dp de baixo até a barra de abas.
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(media.mediaScrim)
                    .then(if (session == null) Modifier.padding(bottom = MoonglishSpacing.lg) else Modifier),
        ) {
            workLine()
            if (session != null) {
                // O seletor segmentado traz na própria faixa de toque os 8 dp até a barra (P41b);
                // o menu "Etapa", com fonte grande, mantém o espaço de 8 dp depois dele.
                StageAndTimeline(
                    session,
                    actions,
                    positionMs,
                    gapAfterSwitcher = largeFont,
                    timelineModifier = controlModifier(WatchControl.TIMELINE),
                ) {
                    Box(Modifier.padding(horizontal = MoonglishSpacing.md).then(controlModifier(WatchControl.STAGE))) {
                        StageSwitcher(session, actions, compact = false)
                    }
                }
            }
        }
    }
}

/**
 * Os controles de assistir da S-09 parados, para a S-45 Como funciona do onboarding (hub
 * docs/design/onboarding/estados.md, seção 7.2): a coluna (Tocar, Repetir, 0,75x, Legenda e o círculo Seguir), o
 * seletor de etapa e a barra de tempo com as duas bolinhas, com o mesmo código e a mesma medida da lição, no estado
 * de [session] e sobre o mesmo degradê e a mesma faixa `media-scrim`. Sem a linha da obra e sem legenda.
 *
 * Parados: nenhum toque chega a eles (sem ação, sem ondulação, sem a dica do toque longo), não recebem foco e ficam
 * fora da árvore de acessibilidade, como uma imagem. Tocar mostra o ícone de tocar mesmo com o anel do círculo
 * Seguir parado ([Countdown.paused]): é o trecho pausado. [controlModifier] vai em cada controle, para quem desenha
 * o destaque; [positionMs] é a posição do tempo tocado.
 */
@Composable
internal fun StillWatchControls(
    session: LessonStageState,
    modifier: Modifier = Modifier,
    positionMs: () -> Long = { session.positionMs },
    controlModifier: (WatchControl) -> Modifier = { Modifier },
) {
    Box(
        modifier =
            modifier
                .clearAndSetSemantics {}
                // Vale para cada controle de dentro: nenhum recebe o foco do teclado.
                .focusProperties { canFocus = false },
    ) {
        WatchControlsBand(
            session = session,
            actions = StillLessonActions,
            positionMs = positionMs,
            caption = {},
            workLine = {},
            still = true,
            controlModifier = controlModifier,
        )
        // Por cima de tudo, fica com todo toque: nada embaixo responde.
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    }
                },
        )
    }
}

/** Nenhuma ação: os controles parados não mudam nada. */
private object StillLessonActions : LessonActions

/**
 * Exercício na metade de baixo (seção 10): o vídeo encolhe para a parte de cima, inteiro e pausado,
 * com os controles dos dois lados; a linha da obra continua visível (P41a). O painel segue o tema do
 * sistema e traz o exercício ([ExerciseContent]) com o botão fixo no rodapé ([ExerciseFooter]).
 *
 * A legenda é uma camada sobre a parte de baixo do vídeo (P33a), então a frase entrar ou sair não
 * move a obra nem o painel. O painel sobe ao abrir e desce ao recolher em 350 ms; com "Remover
 * animações", esmaece em 200 ms, sem deslocamento (seção 5). [panelState] é o do painel na tela.
 *
 * Teclado aberto na lacuna (seção 10): a parte de cima encolhe para uma faixa com Tocar e pausar, obra
 * e origem, sem a legenda (P33-q1), e o painel termina acima do teclado (`imePadding`), com o botão
 * subindo junto. O vídeo continua no mesmo lugar da árvore, coberto pela faixa e pelo painel.
 */
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseLayout(
    content: LessonPageContent,
    session: LessonStageState,
    topHeight: Dp,
    panelState: MutableTransitionState<Boolean>,
) {
    val reducedMotion = rememberReducedMotion()
    val imeOpen = WindowInsets.isImeVisible
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            if (imeOpen) {
                KeyboardStrip(content, session)
            } else {
                ExerciseTop(content, session, topHeight)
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
                    keyboardOpen = imeOpen,
                    header = {
                        InARowRegion(
                            count = session.exercise?.shownInARow,
                            play = content.playReaction,
                            reducedMotion = reducedMotion,
                            milestone = content.starMarker != null,
                            onStarTarget = { content.starAnchor.target = it },
                            modifier = Modifier.padding(start = MoonglishSpacing.lg),
                        )
                    },
                    footer = { ExerciseFooter(content.exercises, session.exercise, content.gapAnswer, content.actions) },
                ) { headingFocus ->
                    if (content.offline) {
                        OfflineBanner(
                            container = MaterialTheme.colorScheme.surfaceContainer,
                            content = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    ExerciseContent(
                        exercises = content.exercises,
                        progress = session.exercise,
                        gapAnswer = content.gapAnswer,
                        actions = content.actions,
                        headingFocus = headingFocus,
                        playReaction = content.playReaction,
                    )
                }
            }
        }
        // O resultado da resposta por cima da área do vídeo parado (05g): entre as colunas de controles e abaixo
        // da barra de status, como a legenda, preso à borda de baixo do vídeo; lido com o painel. No tema do
        // sistema, como o painel. Não recebe toque.
        Box(
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(topHeight)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = MoonglishSize.touchMin + MoonglishSpacing.md, vertical = MoonglishSpacing.sm)
                    .testTag(LessonTestTags.EXERCISE_RESULT_AREA),
            contentAlignment = Alignment.BottomCenter,
        ) {
            MoonglishTheme(darkTheme = MoonglishTheme.isAppDark) {
                ExerciseResult(
                    exercises = content.exercises,
                    progress = session.exercise,
                    playReaction = content.playReaction,
                    modifier = Modifier.semantics { traversalIndex = TRAVERSAL_EXERCISE_PANEL },
                )
            }
        }
    }
}

/**
 * A parte de cima do exercício: vídeo pausado entre as duas colunas de controles e legenda ("Mais
 * opções" fica por cima, no canto da página); abaixo dela, a linha da obra (P41a).
 */
@Composable
private fun ExerciseTop(
    content: LessonPageContent,
    session: LessonStageState,
    topHeight: Dp,
) {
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
                RepeatButton(session, content.actions, showLabel = false)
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
    // A linha da obra entre a parte de cima e o painel, numa faixa de 28 dp com a fonte padrão: 20 dp
    // de uma linha e 4 dp acima e abaixo (P41a). A legenda é camada sobre o vídeo: entrar ou sair não
    // mexe na faixa nem no painel (P33a).
    WorkLine(
        content = content,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs),
    )
}

/**
 * Faixa de cima com o teclado aberto na lacuna (seção 10): Tocar e pausar, a linha da obra, com a
 * mesma regra do P41a (só a obra encurta), e "Mais opções", sobre o fundo de mídia, que cobre o vídeo
 * parado atrás dela.
 */
@Composable
private fun KeyboardStrip(
    content: LessonPageContent,
    session: LessonStageState,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MoonglishTheme.extendedColors.mediaBackground)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayButton(session, content.actions, showLabel = false)
        WorkLine(content, Modifier.weight(1f))
        // O lugar de "Mais opções", que fica por cima, no canto da página (LessonPage).
        Spacer(Modifier.width(MoonglishSize.touchMin))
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

/**
 * Linha da obra (P41a): obra · nível · origem, numa linha só, em `typography.label` e `on-media`, sem o
 * crédito da licença, que fica em "Créditos do trecho" (P41c). Antes do detalhe chegar, obra · nível.
 *
 * - Falta espaço: só a obra encurta, com reticências, e fica com pelo menos 48 dp; nível e origem
 *   nunca encurtam. Se uma origem fora do comum não couber nem assim, ela quebra linha, inteira.
 * - Fonte grande: um texto corrido, sem reticências, que quebra em quantas linhas precisar.
 * - Leitor de tela: um elemento só, sempre com o texto inteiro ("Obra: ... Nível ... Origem: ..."),
 *   com as ações "Próxima lição" e "Lição anterior" (seção 4.4). Recebe o foco da chegada da página e
 *   ao fechar a S-40 (18.8).
 * - Não é botão: o toque nela vale como toque no vídeo, que fica por baixo.
 */
@Composable
private fun WorkLine(
    content: LessonPageContent,
    modifier: Modifier = Modifier,
) {
    val lesson = content.lesson
    val origin = content.clip?.credit?.origin
    val nextLabel = stringResource(R.string.lesson_menu_next)
    val previousLabel = stringResource(R.string.lesson_menu_previous)
    val description =
        if (origin == null) {
            stringResource(R.string.lesson_work_line_no_origin_a11y, lesson.workTitle, lesson.cefrLevel)
        } else {
            stringResource(R.string.lesson_work_line_a11y, lesson.workTitle, lesson.cefrLevel, origin)
        }
    val onNext = content.onNext
    val onPrevious = content.onPrevious
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val color = MoonglishTheme.extendedColors.onMedia
    Row(
        modifier =
            modifier
                .then(content.infoFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                .focusable()
                .semantics(mergeDescendants = true) {
                    contentDescription = description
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
    ) {
        if (largeFont) {
            Text(
                text =
                    if (origin == null) {
                        stringResource(R.string.lesson_work_line_no_origin, lesson.workTitle, lesson.cefrLevel)
                    } else {
                        stringResource(R.string.lesson_work_line, lesson.workTitle, lesson.cefrLevel, origin)
                    },
                style = MoonglishTypography.label,
                color = color,
            )
        } else {
            Text(
                text = lesson.workTitle,
                style = MoonglishTypography.label,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
            )
            Text(
                text =
                    if (origin == null) {
                        stringResource(R.string.lesson_work_line_no_origin_tail, lesson.cefrLevel)
                    } else {
                        stringResource(R.string.lesson_work_line_tail, lesson.cefrLevel, origin)
                    },
                style = MoonglishTypography.label,
                color = color,
                modifier = Modifier.alignByBaseline().leaveRoomBefore(MoonglishSize.touchMin),
            )
        }
    }
}

/**
 * Mede o conteúdo deixando [room] livre na largura que chega: na linha da obra, nível e origem são
 * medidos primeiro e a obra fica sempre com pelo menos 48 dp para encurtar (P41a).
 */
private fun Modifier.leaveRoomBefore(room: Dp): Modifier =
    layout { measurable, constraints ->
        val max =
            if (constraints.hasBoundedWidth) {
                (constraints.maxWidth - room.roundToPx()).coerceAtLeast(0)
            } else {
                constraints.maxWidth
            }
        val placeable = measurable.measure(constraints.copy(minWidth = minOf(constraints.minWidth, max), maxWidth = max))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/**
 * "Mais opções" (seção 4.4, P41c): botão de 48 x 48 sobre o vídeo, com `more_vert`, e o menu com
 * "Reportar problema" (S-12, ticket 07), "Créditos do trecho" (só quando a lição tem crédito de licença,
 * P41-q4), "Próxima lição" e "Lição anterior" (não aparece na primeira lição).
 *
 * Enquanto o menu ou o sheet "Créditos do trecho" está aberto, o trecho e a contagem do círculo Seguir
 * ficam pausados ([LessonActions.onOptionsVisibilityChanged]); ao fechar, o trecho fica pausado no
 * mesmo ponto e a contagem retoma de onde parou (seção 5). Um sheet por vez: o menu fecha ao abrir os
 * créditos ou a S-12; a S-12 segura o trecho pelo controlador ([LessonActions.onOpenReport]), já antes
 * de o menu fechar. Fechar o sheet devolve o foco a este botão ([reportFocusRequests] sobe quando a S-12
 * aberta daqui fecha).
 */
@Composable
private fun MoreOptions(
    content: LessonPageContent,
    modifier: Modifier = Modifier,
    reportFocusRequests: Int = 0,
) {
    val actions = content.actions
    val credit = content.clip?.credit?.takeIf { it.attribution != null }
    val media = MoonglishTheme.extendedColors
    var expanded by remember { mutableStateOf(false) }
    var creditsOpen by rememberSaveable { mutableStateOf(false) }
    var focusReturns by remember { mutableIntStateOf(0) }
    // Os fechamentos da S-12 de antes de o botão entrar na tela não pedem foco (o contador é da visita).
    val seenReportFocusRequests = remember { reportFocusRequests }
    val buttonFocus = remember { FocusRequester() }
    val held = expanded || (creditsOpen && credit != null)
    DisposableEffect(held, actions) {
        if (held) actions.onOptionsVisibilityChanged(true)
        onDispose { if (held) actions.onOptionsVisibilityChanged(false) }
    }
    LaunchedEffect(focusReturns, reportFocusRequests) {
        if (focusReturns > 0 || reportFocusRequests > seenReportFocusRequests) buttonFocus.requestFocusAfterFrame()
    }
    val label = stringResource(R.string.lesson_more_a11y)
    Box(modifier.semantics { traversalIndex = TRAVERSAL_MORE }) {
        FilledIconButton(
            onClick = { expanded = true },
            modifier =
                Modifier
                    .size(MoonglishSize.touchMin)
                    .focusRequester(buttonFocus)
                    .semantics { contentDescription = label }
                    .testTag(LessonTestTags.MORE_OPTIONS),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = media.mediaScrim, contentColor = media.onMedia),
        ) { Icon(painter = painterResource(R.drawable.ic_more_vert), contentDescription = null) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (content.canReport) {
                OptionsItem(R.string.lesson_menu_report, LessonTestTags.MENU_REPORT) {
                    // Primeiro a S-12 segura o trecho; depois o menu fecha e solta o dele.
                    actions.onOpenReport(ReportSource.MENU)
                    expanded = false
                }
            }
            if (credit != null) {
                OptionsItem(R.string.lesson_menu_credits, LessonTestTags.MENU_CREDITS) {
                    expanded = false
                    creditsOpen = true
                }
            }
            OptionsItem(R.string.lesson_menu_next, LessonTestTags.MENU_NEXT) {
                expanded = false
                content.onNext()
            }
            content.onPrevious?.let { onPrevious ->
                OptionsItem(R.string.lesson_menu_previous, LessonTestTags.MENU_PREVIOUS) {
                    expanded = false
                    onPrevious()
                }
            }
        }
    }
    if (creditsOpen && credit != null) {
        LessonCreditsSheet(
            credit = credit,
            onDismiss = {
                creditsOpen = false
                focusReturns++
            },
        )
    }
}

@Composable
private fun OptionsItem(
    @StringRes textRes: Int,
    testTag: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text = stringResource(textRes), style = MoonglishTypography.body) },
        onClick = onClick,
        modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(testTag),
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

/**
 * "Etapa 1 de 3: ouça sem legenda", anunciado como status educado ao mudar (WCAG 4.1.3). Durante a
 * contagem do círculo Seguir, mostra o destino dela, "A seguir: legenda em inglês" ou "A seguir:
 * exercício" (P39): é o que diz para onde o círculo leva a quem não usa leitor de tela. Essa troca não
 * é lida pelo rótulo, porque o anúncio da contagem ([FollowAnnouncer]) já diz o mesmo, com o tempo.
 */
@Composable
private fun StageLabel(
    stage: SubtitleStage,
    countdownTarget: CountdownTarget?,
) {
    val media = MoonglishTheme.extendedColors
    val text =
        when (countdownTarget) {
            CountdownTarget.ENGLISH_STAGE -> R.string.lesson_next_stage_2
            CountdownTarget.EXERCISE -> R.string.lesson_next_exercise
            null -> stageHintRes(stage)
        }
    Text(
        text = stringResource(text),
        style = MoonglishTypography.label,
        color = media.onMedia,
        modifier =
            Modifier
                // Numa linha com a fonte padrão, o raio passa da metade da altura e a forma é a pílula de
                // sempre; quebrando linha, os cantos ficam no raio grande, e não num semicírculo que cortaria
                // o texto (fonte grande, seção 5).
                .clip(RoundedCornerShape(MoonglishRadius.lg))
                .background(media.mediaScrim)
                .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs)
                .semantics {
                    if (countdownTarget == null) liveRegion = LiveRegionMode.Polite
                    traversalIndex = TRAVERSAL_STAGE_LABEL
                }.testTag(LessonTestTags.STAGE_LABEL),
    )
}

/**
 * Coluna de controles à direita: tocar e pausar, repetir, 0,75x, legenda (seção 6) e, abaixo de
 * Legenda, o círculo Seguir quando está na página (P39, posição B, P39-q1). [still] e [itemModifier]
 * são da lição parada ([StillWatchControls]).
 */
@Composable
private fun ControlRail(
    session: LessonStageState,
    actions: LessonActions,
    still: Boolean = false,
    itemModifier: (WatchControl) -> Modifier = { Modifier },
) {
    val showLabels = LocalDensity.current.fontScale < LARGE_FONT_SCALE
    Column(
        modifier = Modifier.semantics { traversalIndex = TRAVERSAL_CONTROLS },
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlayButton(session, actions, showLabels, itemModifier(WatchControl.PLAY), still = still)
        RepeatButton(session, actions, showLabels, itemModifier(WatchControl.REPEAT))
        SlowButton(session, actions, showLabels, itemModifier(WatchControl.SLOW))
        CaptionButton(session, actions, showLabels, itemModifier(WatchControl.CAPTION))
        if (session.followCircleShown) FollowCircle(session, actions, showLabels, itemModifier(WatchControl.FOLLOW))
    }
}

/**
 * Tocar e pausar. Com o anel do círculo Seguir correndo, mostra "Pausar" (o toque para a contagem,
 * P39b) e se chama "Pausar a contagem" no leitor de tela, com o texto visível igual (WCAG 2.5.3).
 * Parado ([still], a S-45), segue só o trecho: pausado, mostra Tocar ao lado do anel parado.
 */
@Composable
private fun PlayButton(
    session: LessonStageState,
    actions: LessonActions,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
    still: Boolean = false,
) {
    val counting = session.countdown != null && !still
    val pauseShown = session.playing || counting
    val description =
        when {
            counting -> R.string.lesson_pause_countdown_a11y
            session.playing -> R.string.lesson_pause_a11y
            else -> R.string.lesson_play_a11y
        }
    RailButton(
        iconRes = if (pauseShown) R.drawable.ic_pause else R.drawable.ic_play_arrow,
        label = stringResource(if (pauseShown) R.string.lesson_pause else R.string.lesson_play),
        description = stringResource(description),
        onClick = actions::onTogglePlay,
        testTag = LessonTestTags.PLAY,
        showLabel = showLabel,
        modifier = modifier,
    )
}

/**
 * Repetir (estados.md seção 10, P36e e "Laço (P38)"). Todo toque volta ao início do trecho na hora
 * (com um pedaço escolhido, ao início do pedaço), sem esperar a janela do toque duplo; um segundo
 * toque dentro da janela do sistema só liga ou desliga o laço (P38a). Por isso nada de
 * `combinedClickable(onDoubleClick)` nem `detectTapGestures(onDoubleTap)`, que seguram o toque
 * simples: o botão age em todo toque e guarda a hora do último ([RepeatTaps]). A janela conta como
 * no `GestureDetector` do Android: do primeiro dedo soltar até o segundo dedo encostar, e o laço
 * muda já ao encostar, então segurar o segundo toque (ou a dica do toque longo aparecer) não o
 * recusa. Duas ativações seguidas pelo teclado ou pelo acesso por botão contam de uma à outra.
 *
 * Laço ligado (P38b, P38-q2): o botão inteiro em `primary` com o ícone `repeat` em `on-primary`,
 * como 0,75x e Legenda ligados; a troca esmaece em `motion.duration.short` (na hora com "Remover
 * animações"). Vibração leve ao ligar e ao desligar e anúncio educado "Laço ligado"/"Laço
 * desligado". No leitor de tela, a ação "Ligar laço"/"Desligar laço" e o estado "Laço ligado"
 * (P38c). Tocar e segurar mostra a dica do toque duplo. Com um pedaço escolhido, nada disso: o
 * segundo toque é ignorado, sem ação nem dica.
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RepeatButton(
    session: LessonStageState,
    actions: LessonActions,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
) {
    val media = MoonglishTheme.extendedColors
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val doubleTapWindow = LocalViewConfiguration.current.doubleTapTimeoutMillis
    val taps = remember { RepeatTaps() }
    val loopAllowed = session.loopRange == null
    val loopOn = session.loopOn
    val label = stringResource(R.string.lesson_repeat)
    val description = stringResource(if (loopAllowed) R.string.lesson_repeat_a11y else R.string.lesson_loop_repeat_a11y)
    val onStatus = stringResource(R.string.lesson_loop_on_status)
    val offStatus = stringResource(R.string.lesson_loop_off_status)
    val loopActionLabel = stringResource(if (loopOn) R.string.lesson_loop_turn_off_a11y else R.string.lesson_loop_turn_on_a11y)
    val hint = if (loopAllowed) stringResource(if (loopOn) R.string.lesson_repeat_hint_loop_on else R.string.lesson_repeat_hint) else null
    var announcement by remember { mutableStateOf<LoopAnnouncement?>(null) }
    val toggleLoop: () -> Unit = {
        actions.onToggleLoop()?.let { on ->
            view.performLoopHaptic(on)
            announcement = LoopAnnouncement(if (on) onStatus else offStatus, (announcement?.serial ?: 0) + 1)
        }
    }
    // O segundo toque não volta ao início de novo; com um pedaço escolhido, não faz nada (P38a).
    val onPress by rememberUpdatedState { downAtMillis: Long ->
        if (taps.onPress(downAtMillis, doubleTapWindow) && loopAllowed) toggleLoop()
    }
    val onClick: () -> Unit = {
        when (taps.onClick(SystemClock.uptimeMillis(), doubleTapWindow)) {
            RepeatTap.SINGLE -> actions.onRepeat()
            RepeatTap.SECOND -> if (loopAllowed) toggleLoop()
            RepeatTap.SECOND_PRESSED -> Unit
        }
    }
    // Escolher um pedaço com o laço ligado desliga o laço (P38-q1): o anúncio vem daqui, sem vibração.
    var loopWasOn by remember { mutableStateOf(loopOn) }
    LaunchedEffect(loopOn) {
        if (loopWasOn && !loopOn && !loopAllowed) {
            announcement = LoopAnnouncement(offStatus, (announcement?.serial ?: 0) + 1)
        }
        loopWasOn = loopOn
    }
    // O anúncio sai do leitor de tela depois de lido, para não virar mais uma parada na navegação.
    LaunchedEffect(announcement?.serial) {
        if (announcement != null) {
            delay(LOOP_ANNOUNCEMENT_MILLIS)
            announcement = null
        }
    }
    val reducedMotion = rememberReducedMotion()
    val fade: FiniteAnimationSpec<Float> = if (reducedMotion) snap() else tween(MoonglishMotion.SHORT_MILLIS)
    val colorFade: FiniteAnimationSpec<Color> = if (reducedMotion) snap() else tween(MoonglishMotion.SHORT_MILLIS)
    val containerColor by animateColorAsState(if (loopOn) colors.primary else media.mediaScrim, colorFade, label = "repeatContainer")
    val contentColor by animateColorAsState(if (loopOn) colors.onPrimary else media.onMedia, colorFade, label = "repeatContent")
    val button: @Composable () -> Unit = {
        FilledIconButton(
            onClick = onClick,
            modifier =
                Modifier
                    .size(MoonglishSize.touchMin)
                    // Só observa o dedo (passos inicial e final, sem consumir): o clique e a dica seguem
                    // iguais. Os tempos são os do evento, como no GestureDetector.
                    .pointerInput(taps) {
                        awaitEachGesture {
                            onPress(awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).uptimeMillis)
                            // No passo final, o clique do botão já passou.
                            var event: PointerEvent
                            do {
                                event = awaitPointerEvent(PointerEventPass.Final)
                            } while (event.changes.any { it.pressed })
                            taps.onRelease(event.changes.maxOf { it.uptimeMillis })
                        }
                    }.semantics {
                        contentDescription = description
                        if (loopOn) stateDescription = onStatus
                        if (loopAllowed) {
                            customActions =
                                listOf(
                                    CustomAccessibilityAction(loopActionLabel) {
                                        toggleLoop()
                                        true
                                    },
                                )
                        }
                    }.testTag(LessonTestTags.REPEAT),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = containerColor, contentColor = contentColor),
        ) {
            Crossfade(targetState = loopOn, animationSpec = fade, label = "repeatIcon") { on ->
                Icon(painter = painterResource(if (on) R.drawable.ic_repeat else R.drawable.ic_replay), contentDescription = null)
            }
        }
    }
    Box(modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val tooltipLines = listOfNotNull(label.takeUnless { showLabel }, hint)
            if (tooltipLines.isEmpty()) {
                button()
            } else {
                // A dica não entra no que o leitor de tela lê (P38c): quem usa leitor liga o laço pela ação.
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Start),
                    tooltip = {
                        PlainTooltip(modifier = Modifier.testTag(LessonTestTags.REPEAT_HINT)) {
                            Column { tooltipLines.forEach { Text(text = it, style = MoonglishTypography.label) } }
                        }
                    },
                    state = rememberTooltipState(),
                ) { button() }
            }
            if (showLabel) {
                Text(
                    text = label,
                    style = MoonglishTypography.label,
                    color = media.onMedia,
                    // O botão já tem o rótulo para o leitor de tela.
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
        // Anúncio educado do laço (WCAG 4.1.3): uma faixa fina embaixo do botão (sobre o rótulo, que não
        // é lido), fora da área dele, que só tem texto enquanto o anúncio vale. Não muda o tamanho da
        // coluna de controles.
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .width(MoonglishSize.touchMin)
                    .height(MoonglishSpacing.xs)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        announcement?.let { contentDescription = it.text }
                    }.testTag(LessonTestTags.LOOP_STATUS),
        )
    }
}

/** Um anúncio do laço; [serial] muda a cada anúncio, para o mesmo texto ser lido de novo. */
private data class LoopAnnouncement(
    val text: String,
    val serial: Int,
)

/** O que um acionamento de Repetir faz (P38a). */
internal enum class RepeatTap {
    /** Toque simples: volta ao início. */
    SINGLE,

    /** Segundo acionamento pelo teclado ou acesso por botão: liga ou desliga o laço. */
    SECOND,

    /** Dedo do segundo toque soltando: o laço já mudou quando ele encostou, nada a fazer. */
    SECOND_PRESSED,
}

/**
 * Toques em Repetir (P38a): cada toque é simples, menos o que encosta até `windowMillis` depois do
 * toque simples anterior soltar, que fecha um toque duplo (como o `GestureDetector`: do primeiro
 * dedo soltar ao segundo encostar, com o `doubleTapTimeout`). Um toque que não vira clique (toque
 * longo, dedo que sai do botão) não abre a janela. Sem dedo (teclado, acesso por botão), conta de um
 * acionamento ao outro. Depois de um toque duplo a contagem recomeça: o terceiro toque é simples e um
 * quarto dentro da janela é outro toque duplo. Todos os tempos são `uptimeMillis`, como os do evento.
 */
internal class RepeatTaps {
    private var lastTapAt: Long? = null
    private var pressed = false
    private var secondTap = false
    private var tapped = false

    /** O dedo encostou. `true` quando fecha um toque duplo. */
    fun onPress(
        atMillis: Long,
        windowMillis: Long,
    ): Boolean {
        val last = lastTapAt
        pressed = true
        tapped = false
        secondTap = last != null && atMillis - last <= windowMillis
        if (secondTap) lastTapAt = null
        return secondTap
    }

    /** O botão foi acionado: o dedo soltou num toque, ou pelo teclado ou acesso por botão. */
    fun onClick(
        atMillis: Long,
        windowMillis: Long,
    ): RepeatTap {
        if (pressed) {
            tapped = !secondTap
            return if (secondTap) RepeatTap.SECOND_PRESSED else RepeatTap.SINGLE
        }
        val last = lastTapAt
        return if (last != null && atMillis - last <= windowMillis) {
            lastTapAt = null
            RepeatTap.SECOND
        } else {
            lastTapAt = atMillis
            RepeatTap.SINGLE
        }
    }

    /** O último dedo soltou ou o gesto foi cancelado, depois do clique do botão (se houve). */
    fun onRelease(atMillis: Long) {
        if (tapped) lastTapAt = atMillis
        pressed = false
        secondTap = false
        tapped = false
    }
}

/**
 * Vibração leve ao ligar e ao desligar o laço (P38b, seção 6): `TOGGLE_ON` e `TOGGLE_OFF` a partir
 * da API 34 e `CLOCK_TICK` abaixo. Segue a configuração de vibração ao tocar do sistema.
 */
private fun View.performLoopHaptic(on: Boolean) {
    val feedback =
        when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> HapticFeedbackConstants.CLOCK_TICK
            on -> HapticFeedbackConstants.TOGGLE_ON
            else -> HapticFeedbackConstants.TOGGLE_OFF
        }
    performHapticFeedback(feedback)
}

@Composable
private fun SlowButton(
    session: LessonStageState,
    actions: LessonActions,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
) {
    RailButton(
        iconRes = R.drawable.ic_slow_motion_video,
        label = stringResource(R.string.lesson_slow),
        description = stringResource(R.string.lesson_slow_a11y),
        onClick = actions::onToggleSlow,
        testTag = LessonTestTags.SLOW,
        showLabel = showLabel,
        checked = session.slow,
        modifier = modifier,
    )
}

@Composable
private fun CaptionButton(
    session: LessonStageState,
    actions: LessonActions,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
) {
    RailButton(
        iconRes = R.drawable.ic_closed_caption,
        label = stringResource(R.string.lesson_caption),
        description = stringResource(R.string.lesson_caption),
        onClick = actions::onToggleCaption,
        testTag = LessonTestTags.CAPTION_TOGGLE,
        showLabel = showLabel,
        checked = session.captionOn,
        modifier = modifier,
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
    modifier: Modifier = Modifier,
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
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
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

/**
 * Círculo Seguir (P39, estados.md seção 10; posição B com a palavra, P39-q1 e P39-q2): disco de 48 dp
 * em `media-scrim` com a seta `arrow_forward` em `on-media`, o quinto item da coluna, abaixo de
 * Legenda, com a palavra embaixo como os rótulos da coluna. Parado (nas etapas 1 e 2 antes do
 * primeiro exercício), leva ao exercício na etapa atual (P39a). Com o anel correndo ou pausado
 * ([FollowRing]), leva ao destino da contagem: "Etapa 2" ou "Exercício" (P39b). Com o exercício
 * recolhido, fica sempre à vista, em qualquer etapa, e leva ao mesmo exercício, no lugar do antigo
 * botão "Voltar ao exercício" (P40a, P40b). Com "Remover animações", os segundos que faltam aparecem
 * no lugar da seta, sem anel (P39d).
 *
 * Leitor de tela: o nome diz o destino ("Seguir para o exercício"; com o exercício recolhido, "Voltar
 * ao exercício", P40c) e o estado, a contagem ("Contagem em andamento" ou "Contagem pausada"); o anel
 * e o número não falam. O nome é também o texto da dica no toque longo e contém a palavra visível
 * (WCAG 2.5.3). Com fonte grande, a palavra some como os rótulos da coluna; o disco e a seta não
 * mudam de tamanho. Com o exercício recolhido, o círculo aparece quando o painel termina de descer
 * e recebe o foco do leitor de tela, sem anúncio extra: o nome já diz que o exercício saiu da tela
 * (seção 10, acessibilidade).
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FollowCircle(
    session: LessonStageState,
    actions: LessonActions,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
) {
    val media = MoonglishTheme.extendedColors
    val countdown = session.countdown
    val toStage2 = session.followTarget == CountdownTarget.ENGLISH_STAGE
    val returning = session.canReturnToExercise
    val word = stringResource(if (toStage2) R.string.lesson_follow_stage_2 else R.string.lesson_follow_exercise)
    val name =
        stringResource(
            when {
                returning -> R.string.lesson_back_to_exercise
                toStage2 -> R.string.lesson_follow_stage_2_a11y
                else -> R.string.lesson_follow_exercise_a11y
            },
        )
    val status =
        countdown?.let {
            stringResource(if (it.paused) R.string.lesson_follow_paused_a11y else R.string.lesson_follow_running_a11y)
        }
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val focus = remember { FocusRequester() }
    val inputModeManager = LocalInputModeManager.current
    val baseTooltipState = rememberTooltipState()
    val tooltipState = remember(baseTooltipState) { FocusQuietTooltipState(baseTooltipState) }
    // Com o exercício recolhido, o círculo entra na página quando o painel termina de descer e pede o
    // foco do leitor de tela nesse momento, como o antigo botão "Voltar ao exercício" (P40c). A dica
    // do toque longo não aparece por causa desse foco: seria um anúncio a mais por cima do nome.
    if (returning) {
        LaunchedEffect(focus) {
            tooltipState.quietNextFocus = true
            focus.requestFocusAfterFrame()
        }
    }
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Start),
            tooltip = { PlainTooltip { Text(text = name, style = MoonglishTypography.label) } },
            state = tooltipState,
        ) {
            FilledIconButton(
                onClick = actions::onFollow,
                interactionSource = interactionSource,
                modifier =
                    Modifier
                        .size(MoonglishSize.touchMin)
                        .then(
                            if (returning) {
                                Modifier
                                    .onFocusChanged { if (!it.isFocused) tooltipState.quietNextFocus = false }
                                    .focusRequester(focus)
                                    // O botão só aceita foco fora do modo de toque; este alvo recebe o
                                    // foco pedido acima no modo de toque (o do leitor de tela), sem uma
                                    // parada a mais para o teclado.
                                    .focusProperties { canFocus = inputModeManager.inputMode == InputMode.Touch }
                                    .focusable(interactionSource = interactionSource)
                            } else {
                                Modifier
                            },
                        ).semantics {
                            contentDescription = name
                            if (status != null) stateDescription = status
                        }.testTag(LessonTestTags.FOLLOW),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = media.mediaScrim, contentColor = media.onMedia),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (!reducedMotion) FollowRing(countdown)
                    if (reducedMotion && countdown != null) {
                        FollowSeconds(countdown.remainingSeconds)
                    } else {
                        Icon(painter = painterResource(R.drawable.ic_arrow_forward), contentDescription = null)
                    }
                }
            }
        }
        if (showLabel) {
            // A outra palavra, invisível, guarda a largura da maior das duas: a coluna não muda de
            // largura (nem os botões de lugar) quando "Exercício" vira "Etapa 2".
            val otherWord = stringResource(if (toStage2) R.string.lesson_follow_exercise else R.string.lesson_follow_stage_2)
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = otherWord,
                    style = MoonglishTypography.label,
                    modifier = Modifier.alpha(0f).clearAndSetSemantics {},
                )
                Text(
                    text = word,
                    style = MoonglishTypography.label,
                    color = media.onMedia,
                    // O nome do círculo já contém a palavra para o leitor de tela.
                    modifier =
                        Modifier
                            .semantics { hideFromAccessibility() }
                            .testTag(LessonTestTags.FOLLOW_WORD),
                )
            }
        }
    }
}

/**
 * A dica do círculo Seguir sem a abertura pelo foco que a página pede ao recolher o exercício (P40c).
 * O `TooltipBox` do Material 3 mostra a dica sempre que o alvo ganha o foco (com
 * [MutatePriority.PreventUserInput], a prioridade da navegação por teclado); com [quietNextFocus],
 * a primeira dessas aberturas é ignorada. O toque longo ([MutatePriority.UserInput]) e a ação do
 * leitor de tela continuam abrindo a dica.
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
private class FocusQuietTooltipState(
    private val base: TooltipState,
) : TooltipState by base {
    var quietNextFocus = false

    override suspend fun show(mutatePriority: MutatePriority) {
        if (quietNextFocus && mutatePriority == MutatePriority.PreventUserInput) {
            quietNextFocus = false
            return
        }
        base.show(mutatePriority)
    }
}

/**
 * Anel do círculo Seguir (P39b, seção 6): `CircularProgressIndicator` determinado em `on-media` (estados.md
 * 2.12: `primary` daria 1,87:1 sobre `media-scrim` num quadro branco; `on-media` dá 9,29:1), sem
 * trilho, com traço de 4 dp e pontas arredondadas, atrás da seta. A caixa tem 44 dp porque o M3
 * desenha o traço por dentro dela: o centro do traço fica num círculo de 40 dp, a 4 dp da borda do
 * disco, e sobram 2 dp de disco por fora, para o anel nunca encostar no vídeo (seção 16). Aparece com
 * a contagem e some em 200 ms quando ela acaba ou o aluno a para. Decorativo para o leitor de tela.
 */
@Composable
private fun FollowRing(countdown: Countdown?) {
    val progress = rememberFollowProgress(countdown)
    val color = MoonglishTheme.extendedColors.onMedia
    AnimatedVisibility(
        visible = countdown != null,
        enter = fadeIn(tween(MoonglishMotion.SHORT_MILLIS)),
        exit = fadeOut(tween(MoonglishMotion.SHORT_MILLIS)),
    ) {
        CircularProgressIndicator(
            progress = { progress.floatValue },
            modifier =
                Modifier
                    .size(MoonglishSize.touchMin - MoonglishSpacing.xs)
                    .testTag(LessonTestTags.FOLLOW_RING)
                    .clearAndSetSemantics {},
            color = color,
            strokeWidth = MoonglishSpacing.xs,
            trackColor = Color.Transparent,
            strokeCap = StrokeCap.Round,
        )
    }
}

/**
 * Quanto do anel encheu, a partir da hora de início no relógio de quadro, em ritmo constante (P39b):
 * não anda por passos nem segue a escala de animação do sistema. Pausada, fica onde estava; ao
 * retomar, parte do que a lição contou. Parada, guarda o valor para o anel sumir com ele.
 */
@Composable
private fun rememberFollowProgress(countdown: Countdown?): MutableFloatState {
    val progress = remember { mutableFloatStateOf(0f) }
    val latest by rememberUpdatedState(countdown)
    val running = countdown?.running == true
    LaunchedEffect(countdown != null, running) {
        val current = latest ?: return@LaunchedEffect
        progress.floatValue = current.progress
        if (!running) return@LaunchedEffect
        val from = current.progress
        val total = current.totalMillis.toFloat()
        val startedAt = withFrameMillis { it }
        while (progress.floatValue < 1f) {
            val now = withFrameMillis { it }
            progress.floatValue = (from + (now - startedAt) / total).coerceAtMost(1f)
        }
    }
    return progress
}

/**
 * Com "Remover animações" (P39d): os segundos que faltam ("5 s" até "1 s"; "10 s" com leitor de tela)
 * no lugar da seta, mudando a cada segundo sem animar. Segue a fonte até o que cabe no disco.
 */
@Composable
private fun FollowSeconds(seconds: Int) {
    val style = MoonglishTypography.label
    BasicText(
        text = stringResource(R.string.lesson_follow_seconds, seconds),
        style = style.copy(color = MoonglishTheme.extendedColors.onMedia, textAlign = TextAlign.Center),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize / 2, maxFontSize = style.fontSize),
        modifier = Modifier.width(MoonglishSize.touchMin - MoonglishSpacing.sm).testTag(LessonTestTags.FOLLOW_SECONDS),
    )
}

/**
 * Anúncios da contagem do círculo Seguir como mensagem de status educada (WCAG 4.1.3, P39d): no
 * começo, "A seguir: exercício em 10 segundos"; quando o aluno para, "Contagem parada". Fica na
 * página assistindo, fora do círculo, e só tem texto enquanto o anúncio vale, como o do laço. O foco
 * não vai para o círculo.
 */
@Composable
private fun FollowAnnouncer(
    session: LessonStageState,
    modifier: Modifier = Modifier,
) {
    val countdown = session.countdown
    val toStage2 = session.followTarget == CountdownTarget.ENGLISH_STAGE
    val next = stringResource(if (toStage2) R.string.lesson_next_stage_2 else R.string.lesson_next_exercise)
    val startText = countdown?.let { pluralStringResource(R.plurals.lesson_follow_countdown_a11y, it.totalSeconds, next, it.totalSeconds) }
    val stoppedText = stringResource(R.string.lesson_follow_stopped_a11y)
    var announcement by remember { mutableStateOf<FollowAnnouncement?>(null) }
    LaunchedEffect(countdown != null) {
        if (startText != null) announcement = FollowAnnouncement(startText, (announcement?.serial ?: 0) + 1)
    }
    var stopsSeen by remember { mutableIntStateOf(session.countdownStops) }
    val stops = session.countdownStops
    LaunchedEffect(stops) {
        if (stops != stopsSeen) {
            stopsSeen = stops
            announcement = FollowAnnouncement(stoppedText, (announcement?.serial ?: 0) + 1)
        }
    }
    LaunchedEffect(announcement?.serial) {
        if (announcement != null) {
            delay(FOLLOW_ANNOUNCEMENT_MILLIS)
            announcement = null
        }
    }
    Box(
        modifier =
            modifier
                .size(MoonglishSpacing.xs)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    announcement?.let { contentDescription = it.text }
                }.testTag(LessonTestTags.FOLLOW_STATUS),
    )
}

/** Um anúncio do círculo Seguir; [serial] muda a cada anúncio, para o mesmo texto ser lido de novo. */
private data class FollowAnnouncement(
    val text: String,
    val serial: Int,
)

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

/**
 * Seletor de etapa compacto (P41b): três segmentos de largura igual, cada um com 32 dp de desenho no
 * meio de uma faixa de 48 dp de toque (8 dp transparentes em cima e embaixo, que tocam o segmento da
 * mesma coluna). Rótulos em `typography.label`, com 8 dp de recuo, sem ícone. Selecionado: fundo
 * `on-media` e rótulo `media-background`; os outros: fundo `media-scrim`, rótulo e contorno
 * `on-media`; o bloqueado (etapa 3 antes da resposta): rótulo `on-surface-variant` e contorno
 * `outline`, papéis do tema escuro do feed. O leitor de tela lê o nome completo de cada etapa, o
 * estado "selecionado" e, no bloqueado, "Disponível depois da resposta".
 */
@Composable
private fun StageSelector(
    session: LessonStageState,
    actions: LessonActions,
) {
    val selectorLabel = stringResource(R.string.lesson_stage_selector_a11y)
    val locked = stringResource(R.string.lesson_stage_3_locked)
    val count = SubtitleStage.entries.size
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectableGroup()
                .semantics {
                    contentDescription = selectorLabel
                    traversalIndex = TRAVERSAL_SELECTOR
                }.testTag(LessonTestTags.STAGE_SELECTOR),
    ) {
        SubtitleStage.entries.forEachIndexed { index, stage ->
            val available = stage != SubtitleStage.PORTUGUESE || session.stage3Available
            val name = stringResource(stageNameRes(stage))
            StageSegment(
                label = stringResource(stageShortRes(stage)),
                selected = session.stage == stage,
                available = available,
                shape = SegmentedButtonDefaults.itemShape(index = index, count = count),
                overlapPrevious = index > 0,
                shapeTag = LessonTestTags.stageSegmentShape(stage),
                onClick = { actions.onSelectStage(stage) },
                modifier =
                    Modifier
                        .weight(1f)
                        .semantics {
                            contentDescription = name
                            if (!available) stateDescription = locked
                        }.testTag(LessonTestTags.stageSegment(stage)),
            )
        }
    }
}

/**
 * Um segmento do seletor (P41b): a faixa de 48 dp é o alvo de toque; o desenho de 32 dp fica no meio.
 * O contorno de cada segmento cobre o do anterior ([overlapPrevious]), para a divisa ter 1 dp, como no
 * `SegmentedButton` do Material 3.
 */
@Composable
private fun StageSegment(
    label: String,
    selected: Boolean,
    available: Boolean,
    shape: Shape,
    overlapPrevious: Boolean,
    shapeTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val media = MoonglishTheme.extendedColors
    val scheme = MaterialTheme.colorScheme
    val container = if (selected) media.onMedia else media.mediaScrim
    val labelColor =
        when {
            selected -> media.mediaBackground
            available -> media.onMedia
            else -> scheme.onSurfaceVariant
        }
    val border = if (available || selected) media.onMedia else scheme.outline
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier =
            modifier
                .height(MoonglishSize.touchMin)
                .selectable(
                    selected = selected,
                    enabled = available,
                    role = Role.RadioButton,
                    interactionSource = interactions,
                    indication = null,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(MoonglishSpacing.xl)
                    .then(if (overlapPrevious) Modifier.overlapStart(SegmentedButtonDefaults.BorderWidth) else Modifier)
                    .clip(shape)
                    .background(container)
                    .border(SegmentedButtonDefaults.BorderWidth, border, shape)
                    .indication(interactions, ripple())
                    .testTag(shapeTag),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MoonglishTypography.label,
                color = labelColor,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = MoonglishSpacing.sm),
            )
        }
    }
}

/** Alarga o conteúdo [width] para o começo, por cima do fim do vizinho anterior. */
private fun Modifier.overlapStart(width: Dp): Modifier =
    layout { measurable, constraints ->
        val extra = if (constraints.hasBoundedWidth) width.roundToPx() else 0
        val placeable =
            measurable.measure(
                constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra),
            )
        layout(placeable.width - extra, placeable.height) { placeable.placeRelative(-extra, 0) }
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
                .clip(MoonglishCardShape)
                .background(media.mediaScrim)
                .padding(MoonglishSpacing.lg)
                .semantics { traversalIndex = TRAVERSAL_ERROR }
                .testTag(LessonTestTags.ERROR),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Icon(
            painter = painterResource(if (offline) R.drawable.ic_sym_sem_internet else R.drawable.ic_sym_aviso),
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
        MoonglishPrimaryButton(
            text = stringResource(R.string.common_retry),
            onClick = actions::onRetryLesson,
            modifier = Modifier.testTag(LessonTestTags.RETRY),
        )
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
    keyboardOpen: Boolean = false,
    header: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {},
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
    MoonglishTheme(darkTheme = MoonglishTheme.isAppDark) {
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
                // A seta fica no centro do topo; o [header] ("3 seguidas") à esquerda dela, sem passar do
                // espaço até a seta, e lido no fim do painel, antes da seta.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                            Modifier.weight(1f).semantics {
                                isTraversalGroup = true
                                traversalIndex = TRAVERSAL_PANEL_COLLAPSE
                            },
                        contentAlignment = Alignment.CenterStart,
                    ) { header() }
                    CollapseExerciseButton(onCollapse, keyboardOpen)
                    Spacer(Modifier.weight(1f))
                }
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .exercisePanelGesture(gestureConnection)
                            .verticalScroll(scroll)
                            .padding(start = MoonglishSpacing.lg, end = MoonglishSpacing.lg, bottom = MoonglishSpacing.md)
                            .testTag(LessonTestTags.EXERCISE_SCROLL),
                    verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                ) {
                    content(headingFocus)
                }
                // O botão do exercício fica fixo no rodapé, fora da rolagem: nunca coberto (seção 14). Em cima,
                // o mesmo espaço das laterais (`space.lg`, 05g): sem ele, o botão parecia cortado pela rolagem.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = MoonglishSpacing.lg,
                            top = MoonglishSpacing.lg,
                            end = MoonglishSpacing.lg,
                            bottom = MoonglishSpacing.md,
                        ).testTag(LessonTestTags.EXERCISE_FOOTER),
                ) {
                    footer()
                }
            }
        }
    }
}

/**
 * Seta "Recolher exercício" (P33b, seção 6): `IconButton` de 48 x 48 sem fundo, cor
 * `on-surface-variant`, rótulo para o leitor de tela e dica ao tocar e segurar, como nos controles
 * da coluna; sem texto visível. No fim da leitura do painel. Com o teclado aberto na lacuna, o
 * primeiro toque só fecha o teclado e a página continua no exercício; o seguinte recolhe (P33e).
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollapseExerciseButton(
    onCollapse: () -> Unit,
    keyboardOpen: Boolean,
) {
    val label = stringResource(R.string.exercise_collapse_a11y)
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(text = label, style = MoonglishTypography.label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(
            onClick = {
                if (keyboardOpen) {
                    keyboard?.hide()
                    focusManager.clearFocus()
                } else {
                    onCollapse()
                }
            },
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
internal fun Modifier.exercisePanelHeading(focus: FocusRequester): Modifier =
    focusRequester(focus)
        .focusable()
        .semantics { heading() }

/** Selo "Concluída" de uma lição já feita, revisitada (seção 4.2), e na S-11. */
@Composable
internal fun DoneBadge(modifier: Modifier = Modifier) {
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

/** Tempo que o anúncio do laço fica no leitor de tela antes de sair (P38b). */
private const val LOOP_ANNOUNCEMENT_MILLIS = 3_000L

/** Tempo que o anúncio da contagem do círculo Seguir fica no leitor de tela antes de sair (P39d). */
private const val FOLLOW_ANNOUNCEMENT_MILLIS = 3_000L

/**
 * Exercício: a parte de cima (vídeo e controles) ocupa 45% da página; com fonte grande, 40%. O
 * painel fica com o resto, abaixo da obra e da origem.
 */
private const val TOP_FRACTION = 0.45f
private const val TOP_FRACTION_LARGE_FONT = 0.4f

/**
 * Ordem de leitura da seção 10: linha da obra (P41a), etapa, controles (o círculo Seguir logo depois
 * de Legenda, P39; com o exercício recolhido, lido como "Voltar ao exercício", P40c), seletor, barra
 * de tempo e "Mais opções". No exercício, o painel inteiro logo depois da obra, com a seta no fim dele.
 */
private const val TRAVERSAL_ERROR = -1f
private const val TRAVERSAL_INFO = 0f
private const val TRAVERSAL_EXERCISE_PANEL = 0.5f
private const val TRAVERSAL_STAGE_LABEL = 1f
private const val TRAVERSAL_CONTROLS = 2f
private const val TRAVERSAL_SELECTOR = 3f

/** Barra de tempo e, logo depois dela, as bolinhas do pedaço escolhido (LessonTimeline.kt). */
internal const val TRAVERSAL_TIMELINE = 5f

/** "Mais opções", no fim da página, depois das bolinhas do pedaço escolhido (seção 10). */
private const val TRAVERSAL_MORE = 5.75f
private const val TRAVERSAL_VIDEO = 6f

/** Dentro do painel: o conteúdo (índice 0) e depois a seta. */
private const val TRAVERSAL_PANEL_COLLAPSE = 1f

private const val LOCALE_ENGLISH = "en-US"
private const val LOCALE_PORTUGUESE = "pt-BR"

private const val FRAME_ASPECT_RATIO = 9f / 16f
private const val FIGURE_WIDTH_FRACTION = 0.46f
private const val HEAD_WIDTH_FRACTION = 0.48f
private const val BODY_ASPECT_RATIO = 1.6f
private const val BODY_CORNER_PERCENT = 48
private const val FIGURE_ALPHA = 0.45f
