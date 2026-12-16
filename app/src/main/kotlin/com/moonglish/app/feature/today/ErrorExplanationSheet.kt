package com.moonglish.app.feature.today

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.media3.common.Player
import com.moonglish.app.R
import com.moonglish.app.data.lessons.Clip
import com.moonglish.app.data.lessons.Credit
import com.moonglish.app.data.lessons.FocusReduction
import com.moonglish.app.data.lessons.Occurrence
import com.moonglish.app.data.lessons.Playback
import com.moonglish.app.data.lessons.TranscriptCue
import com.moonglish.app.designsystem.component.MoonglishCardShape
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.component.MoonglishSheetDefaults
import com.moonglish.app.designsystem.component.liftToSheetBottom
import com.moonglish.app.designsystem.component.measureSheetBottom
import com.moonglish.app.designsystem.component.rememberSheetVisibleBottom
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.lesson.ErrorExplanation
import com.moonglish.app.feature.lesson.ExplanationMediaState
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.OccurrenceCard
import com.moonglish.app.feature.lesson.OccurrenceStatus
import com.moonglish.app.feature.lesson.ReportSource
import com.moonglish.app.feature.lesson.SlowListenStatus
import kotlinx.coroutines.launch
import java.time.Instant

/** Tags estáveis da Explicação do erro (S-10). Com `testTagsAsResourceId`, viram resource-id. */
object ExplanationTestTags {
    const val SHEET = "explain_sheet"
    const val ANSWER = "explain_answer"
    const val TYPED = "explain_typed"
    const val PHRASE = "explain_phrase"
    const val MEANING = "explain_meaning"
    const val WHY = "explain_why"
    const val MASCOT_SLOT = "explain_mascot_slot"
    const val OCCURRENCES = "explain_occurrences"
    const val SLOW = "explain_slow"
    const val SLOW_CAPTION = "explain_slow_caption"
    const val SLOW_ERROR = "explain_slow_error"
    const val CONTINUE = "explain_continue"
    const val REPORT = "explain_report"
    const val REPORT_SENT = "explain_report_sent"

    fun occurrence(index: Int): String = "explain_occurrence_$index"

    fun occurrenceLoading(index: Int): String = "explain_occurrence_loading_$index"

    fun occurrenceError(index: Int): String = "explain_occurrence_error_$index"

    fun occurrenceRetry(index: Int): String = "explain_occurrence_retry_$index"
}

/** Ordem do leitor de tela no sheet: o conteúdo antes da alça, como em "Créditos do trecho". */
private const val EXPLANATION_CONTENT_TRAVERSAL_INDEX = -1f

/** Altura da miniatura 9:16 da ocorrência: a largura dela é o alvo mínimo de toque. */
private const val THUMBNAIL_ASPECT = 9f / 16f

/** Com fonte grande, a S-10 abre expandida, como o detent large do iOS (estados.md seção 11). */
private const val EXPANDED_FONT_SCALE = 1.3f

/**
 * Explicação do erro (S-10, estados.md seção 11): `ModalBottomSheet` sobre a página, aberto 0,9 s
 * depois da resposta errada, parcialmente expandido (expandido com fonte grande), com "Continuar" fixo
 * no rodapé. A ordem é fixa (H7): linha de abertura (resposta certa; na lacuna, também "Você
 * escreveu"), a frase com a redução destacada, o sentido, "Por que soa assim" com o Lumi pensando, as
 * 2 ou 3 ocorrências, "Ouvir a 0,75x" e o link "Reportar problema", que abre a S-12 por cima
 * ([LessonActions.onOpenReport]); ao fechar a S-12, o foco volta ao link ([reportFocusRequests]). O
 * Reporte enviado de lá confirma num Snackbar dentro da S-10 ([reportConfirmationPending]), na janela
 * dela, para não ficar escondido atrás do scrim e ser anunciado como mensagem de status.
 *
 * - "Continuar", arrastar para baixo, tocar fora e o voltar do sistema chamam
 *   [LessonActions.onCloseExplanation]: a S-10 fecha e a página continua como estava (o feed fica
 *   travado e o trecho pausado enquanto ela está aberta).
 * - Tocar numa ocorrência abre o player em tela cheia ([OccurrencePlayerDialog]) por cima; fechar
 *   volta à S-10 no mesmo ponto da rolagem, com o foco no card da ocorrência que estava na tela.
 * - Leitor de tela: o sheet se anuncia pela linha de abertura, que recebe o foco; a frase é lida em
 *   inglês com "Redução destacada: gonna, forma completa going to"; o Lumi fica oculto.
 *
 * Segue o tema do app, como os outros sheets: fundo `surface-container`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ErrorExplanationSheet(
    explanation: ErrorExplanation,
    reduction: FocusReduction?,
    clip: Clip?,
    media: ExplanationMediaState,
    actions: LessonActions,
    modifier: Modifier = Modifier,
    position: () -> Long = { 0L },
    surfacePlayer: Player? = null,
    reducedMotion: Boolean = rememberReducedMotion(),
    reportFocusRequests: Int = 0,
    reportConfirmationPending: Boolean = false,
) {
    val expanded = LocalDensity.current.fontScale >= EXPANDED_FONT_SCALE
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = expanded)
    val scope = rememberCoroutineScope()
    val latestActions by rememberUpdatedState(actions)
    MoonglishTheme(darkTheme = MoonglishTheme.isAppDark) {
        ModalBottomSheet(
            onDismissRequest = { latestActions.onCloseExplanation() },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            // Meio aberta, o recuo da barra de navegação vem no rodapé, que sobe até a borda de baixo (A3).
            contentWindowInsets = { MoonglishSheetDefaults.partialContentWindowInsets },
            // O sheet abre numa janela própria e não herda o `testTagsAsResourceId` da casca.
            modifier =
                modifier
                    .semantics { testTagsAsResourceId = true }
                    .testTag(ExplanationTestTags.SHEET),
        ) {
            ErrorExplanationContent(
                explanation = explanation,
                reduction = reduction,
                clip = clip,
                media = media,
                actions = actions,
                position = position,
                reducedMotion = reducedMotion,
                sheetState = sheetState,
                reportFocusRequests = reportFocusRequests,
                reportConfirmationPending = reportConfirmationPending,
                onContinue = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { latestActions.onCloseExplanation() }
                },
            )
        }
    }
    if (media.playerIndex != null) {
        OccurrencePlayerDialog(
            media = media,
            form = reduction?.form,
            actions = actions,
            position = position,
            surfacePlayer = surfacePlayer,
            reducedMotion = reducedMotion,
        )
    }
}

/**
 * O conteúdo da S-10, com a rolagem e o rodapé fixo. Com o sheet parcialmente expandido, a parte de
 * baixo do conteúdo fica fora da tela: o rodapé com "Continuar" sobe até a borda de baixo da tela, por
 * cima do conteúdo, para continuar à vista, e traz o recuo da barra de navegação, para nada ficar atrás
 * dos botões do sistema (A3; [sheetState] nulo nas prévias).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ErrorExplanationContent(
    explanation: ErrorExplanation,
    reduction: FocusReduction?,
    clip: Clip?,
    media: ExplanationMediaState,
    actions: LessonActions,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    position: () -> Long = { 0L },
    reducedMotion: Boolean = false,
    sheetState: SheetState? = null,
    reportFocusRequests: Int = 0,
    reportConfirmationPending: Boolean = false,
) {
    val answerLine = stringResource(R.string.explain_answer_was, explanation.expectedAnswer)
    val openingFocus = remember { FocusRequester() }
    LaunchedEffect(explanation.count) { openingFocus.requestFocusAfterFrame() }
    val reportFocus = remember { FocusRequester() }
    // O contador é da visita: só os fechamentos da S-12 depois de esta S-10 abrir devolvem o foco ao
    // link. Uma S-10 nova começa pela linha de abertura, mesmo com reportes de antes na visita.
    val seenReportFocusRequests = remember(explanation.count) { reportFocusRequests }
    LaunchedEffect(reportFocusRequests) {
        if (reportFocusRequests > seenReportFocusRequests) reportFocus.requestFocusAfterFrame()
    }
    // O Lumi toca uma vez por S-10; recompor ou recriar a Activity mostra o quadro parado.
    var mascotShown by rememberSaveable(explanation.count) { mutableStateOf(false) }
    val playMascot = remember(explanation.count) { !mascotShown }
    LaunchedEffect(explanation.count) { mascotShown = true }
    val cardFocus = remember(media.cards.size) { List(media.cards.size) { FocusRequester() } }
    // Fechar o player de ocorrência devolve o foco ao card da ocorrência que estava na tela.
    var lastPlayerIndex by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(media.playerIndex) {
        val closed = lastPlayerIndex
        lastPlayerIndex = media.playerIndex
        if (media.playerIndex == null && closed != null) cardFocus.getOrNull(closed)?.requestFocusAfterFrame()
    }
    // Quanto o rodapé sobe para ficar na borda de baixo da tela com o sheet parcialmente expandido.
    val sheetBottom = rememberSheetVisibleBottom().takeIf { sheetState != null }
    var footerHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .then(if (sheetBottom == null) Modifier else Modifier.measureSheetBottom(sheetBottom))
                .semantics {
                    paneTitle = answerLine
                    isTraversalGroup = true
                    traversalIndex = EXPLANATION_CONTENT_TRAVERSAL_INDEX
                },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MoonglishSpacing.lg)
                    .padding(bottom = with(density) { footerHeight.toDp() }),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            OpeningLine(explanation, answerLine, openingFocus)
            reduction?.phrase?.let { phrase ->
                SectionTitle(R.string.explain_section_phrase)
                HighlightedPhrase(phrase, reduction)
            }
            reduction?.meaning?.let { meaning ->
                SectionTitle(R.string.explain_section_meaning)
                Text(
                    text = meaning,
                    style = MoonglishTypography.body,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag(ExplanationTestTags.MEANING),
                )
            }
            WhySection(reduction?.explanation, playMascot = playMascot, reducedMotion = reducedMotion)
            if (media.cards.isNotEmpty()) {
                SectionTitle(R.string.explain_section_occurrences)
                Column(
                    modifier = Modifier.testTag(ExplanationTestTags.OCCURRENCES),
                    verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                ) {
                    media.cards.forEachIndexed { index, card ->
                        OccurrenceCardRow(
                            card = card,
                            index = index,
                            total = media.cards.size,
                            form = reduction?.form,
                            focus = cardFocus[index],
                            onOpen = { actions.onOpenOccurrence(index) },
                            onRetry = { actions.onRetryOccurrence(index) },
                        )
                    }
                }
            }
            if (clip != null) {
                SectionTitle(R.string.explain_section_slow)
                SlowListenRow(
                    clip = clip,
                    form = reduction?.form,
                    status = media.slow,
                    position = position,
                    onToggle = actions::onToggleSlowListen,
                )
            }
            TextButton(
                colors = MoonglishComponentDefaults.textButtonColors(),
                onClick = { actions.onOpenReport(ReportSource.EXPLANATION) },
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .focusRequester(reportFocus)
                        .testTag(ExplanationTestTags.REPORT),
            ) { Text(text = stringResource(R.string.explain_report), style = MoonglishTypography.label) }
        }
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .liftToSheetBottom(sheetBottom)
                    .fillMaxWidth()
                    .onSizeChanged { footerHeight = it.height }
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .windowInsetsPadding(MoonglishSheetDefaults.bottomWindowInsets)
                    .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.sm),
        ) {
            MoonglishPrimaryButton(
                text = stringResource(R.string.explain_continue),
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth().testTag(ExplanationTestTags.CONTINUE),
            )
        }
        // "Reporte enviado. Obrigado por avisar." logo acima do rodapé, dentro da S-10 (seção 13).
        ReportSentSnackbar(
            pending = reportConfirmationPending,
            actions = actions,
            tag = ExplanationTestTags.REPORT_SENT,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset { IntOffset(0, -((sheetBottom?.hidden ?: 0) + footerHeight)) },
        )
    }
}

/** "Resposta certa: ..." e, na lacuna, "Você escreveu: ...", com o foco inicial da S-10. */
@Composable
private fun OpeningLine(
    explanation: ErrorExplanation,
    answerLine: String,
    focus: FocusRequester,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = englishPart(answerLine, explanation.expectedAnswer, english = explanation.answerInEnglish),
        style = MoonglishTypography.itemTitle,
        color = colors.onSurface,
        modifier =
            Modifier
                .padding(top = MoonglishSpacing.sm)
                .focusRequester(focus)
                .focusable()
                .testTag(ExplanationTestTags.ANSWER),
    )
    explanation.typedAnswer?.let { typed ->
        val line = stringResource(R.string.explain_you_typed, typed)
        Text(
            text = englishPart(line, typed, english = true),
            style = MoonglishTypography.supporting,
            color = colors.onSurfaceVariant,
            modifier = Modifier.testTag(ExplanationTestTags.TYPED),
        )
    }
}

/** [line] com [part] marcado como inglês, para o leitor de tela ler com a voz certa. */
private fun englishPart(
    line: String,
    part: String,
    english: Boolean,
): AnnotatedString {
    val start = line.lastIndexOf(part)
    return buildAnnotatedString {
        append(line)
        if (english && start >= 0) addStyle(SpanStyle(localeList = LocaleList(LOCALE_EN_US)), start, start + part.length)
    }
}

@Composable
private fun SectionTitle(titleRes: Int) {
    Text(
        text = stringResource(titleRes),
        style = MoonglishTypography.label,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier
                .padding(top = MoonglishSpacing.sm)
                .semantics { heading() },
    )
}

/**
 * A frase dita, com a redução destacada por fundo `highlight-container` e sublinhado (nunca só cor).
 * O leitor de tela lê a frase em inglês e depois "Redução destacada: gonna, forma completa going to".
 */
@Composable
private fun HighlightedPhrase(
    phrase: String,
    reduction: FocusReduction,
) {
    val extended = MoonglishTheme.extendedColors
    val label = stringResource(R.string.explain_highlight_a11y, reduction.form, reduction.fullForm)
    val visible = highlightedPhrase(phrase, reduction.highlight, extended.highlightContainer, extended.onHighlight)
    val spoken =
        buildAnnotatedString {
            withStyle(SpanStyle(localeList = LocaleList(LOCALE_EN_US))) { append(phrase) }
            append(' ')
            append(label)
        }
    Text(
        text = visible,
        style = MoonglishTypography.body,
        color = MaterialTheme.colorScheme.onSurface,
        modifier =
            Modifier.clearAndSetSemantics {
                text = spoken
                testTag = ExplanationTestTags.PHRASE
            },
    )
}

/**
 * [text] em inglês (`en-US`) com o trecho [range] em destaque: fundo [background], texto [content] e
 * sublinhado. Também serve para a legenda das ocorrências.
 */
internal fun highlightedPhrase(
    text: String,
    range: IntRange?,
    background: Color,
    content: Color,
): AnnotatedString =
    buildAnnotatedString {
        withStyle(SpanStyle(localeList = LocaleList(LOCALE_EN_US))) { append(text) }
        val valid = range?.takeIf { it.first >= 0 && it.last < text.length && !it.isEmpty() } ?: return@buildAnnotatedString
        addStyle(
            SpanStyle(background = background, color = content, textDecoration = TextDecoration.Underline),
            valid.first,
            valid.last + 1,
        )
    }

/**
 * Onde a redução [form] aparece em [text], como palavra inteira e sem diferença de maiúsculas ("We're
 * gonna be late." com "gonna"); nulo se ela não aparece.
 */
internal fun reductionRangeIn(
    text: String,
    form: String?,
): IntRange? {
    if (form.isNullOrBlank()) return null
    val match = Regex("\\b" + Regex.escape(form) + "\\b", RegexOption.IGNORE_CASE).find(text) ?: return null
    return match.range
}

/** "Por que soa assim": a explicação com o Lumi pensando no espaço ao lado, decorativo (D5, D-25). */
@Composable
private fun WhySection(
    explanation: String?,
    playMascot: Boolean,
    reducedMotion: Boolean,
) {
    if (explanation == null) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            SectionTitle(R.string.explain_section_why)
            Text(
                text = explanation,
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag(ExplanationTestTags.WHY),
            )
        }
        Box(
            modifier =
                Modifier
                    .padding(top = MoonglishSpacing.sm)
                    .testTag(ExplanationTestTags.MASCOT_SLOT),
        ) {
            Mascot(expression = MascotExpression.THINKING, play = playMascot, reducedMotion = reducedMotion)
        }
    }
}

/**
 * Um card de ocorrência (estados.md seção 11): esqueleto carregando, alerta com "Tentar de novo" só
 * nele quando falha, ou a miniatura 9:16 com obra, origem, crédito e a frase em inglês. Tocar abre o
 * player em tela cheia.
 */
@Composable
private fun OccurrenceCardRow(
    card: OccurrenceCard,
    index: Int,
    total: Int,
    form: String?,
    focus: FocusRequester,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
) {
    when (val status = card.status) {
        OccurrenceStatus.Loading -> OccurrenceSkeleton(index, total)
        is OccurrenceStatus.Failed ->
            OccurrenceAlert(
                offline = status.offline,
                onRetry = onRetry,
                modifier = Modifier.focusRequester(focus).testTag(ExplanationTestTags.occurrenceError(index)),
                retryTag = ExplanationTestTags.occurrenceRetry(index),
            )
        OccurrenceStatus.Ready -> OccurrenceReady(card.occurrence, index, total, form, focus, onOpen)
    }
}

@Composable
private fun OccurrenceSkeleton(
    index: Int,
    total: Int,
) {
    val description = stringResource(R.string.explain_occurrence_loading_a11y, index + 1, total)
    val skeleton = MoonglishTheme.extendedColors.skeleton
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {
                    contentDescription = description
                    liveRegion = LiveRegionMode.Polite
                    testTag = ExplanationTestTags.occurrenceLoading(index)
                },
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(MoonglishSize.touchMin)
                .aspectRatio(THUMBNAIL_ASPECT)
                .clip(MoonglishShapes.small)
                .background(skeleton),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            Box(
                Modifier
                    .fillMaxWidth(SKELETON_META_WIDTH)
                    .heightIn(min = MoonglishSpacing.md)
                    .clip(MoonglishShapes.extraSmall)
                    .background(skeleton),
            )
            Box(
                Modifier
                    .fillMaxWidth(SKELETON_CAPTION_WIDTH)
                    .heightIn(min = MoonglishSpacing.md)
                    .clip(MoonglishShapes.extraSmall)
                    .background(skeleton),
            )
        }
    }
}

/** O alerta de uma ocorrência só: "Não deu para carregar este trecho." ou "Sem internet...". */
@Composable
internal fun OccurrenceAlert(
    offline: Boolean,
    onRetry: () -> Unit,
    retryTag: String,
    modifier: Modifier = Modifier,
    onMedia: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val container = if (onMedia) MoonglishTheme.extendedColors.mediaScrim else colors.errorContainer
    val content = if (onMedia) MoonglishTheme.extendedColors.onMedia else colors.onErrorContainer
    val message = stringResource(if (offline) R.string.explain_occurrence_offline else R.string.explain_occurrence_error)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(MoonglishCardShape)
                .background(container)
                .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusIcon(if (offline) R.drawable.ic_sym_sem_internet else R.drawable.ic_sym_aviso, content)
        Text(
            text = message,
            style = MoonglishTypography.supporting,
            color = content,
            modifier =
                Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Assertive },
        )
        TextButton(
            onClick = onRetry,
            modifier =
                Modifier
                    .heightIn(min = MoonglishSize.touchMin)
                    .testTag(retryTag),
        ) {
            Text(
                text = stringResource(R.string.common_retry),
                style = MoonglishTypography.label,
                color = content,
                textDecoration = TextDecoration.Underline,
            )
        }
    }
}

@Composable
private fun StatusIcon(
    @DrawableRes icon: Int,
    tint: Color,
) {
    Icon(painter = painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(MoonglishSpacing.lg))
}

@Composable
private fun OccurrenceReady(
    occurrence: Occurrence,
    index: Int,
    total: Int,
    form: String?,
    focus: FocusRequester,
    onOpen: () -> Unit,
) {
    val credit = occurrence.clip.credit
    val description = stringResource(R.string.explain_occurrence_play_a11y, index + 1, total, credit.workTitle, credit.origin)
    val extended = MoonglishTheme.extendedColors
    val colors = MaterialTheme.colorScheme
    val line = occurrencePhrase(occurrence, form)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = MoonglishSize.touchMin)
                .clip(MoonglishShapes.small)
                .focusRequester(focus)
                .clickable(onClick = onOpen)
                .clearAndSetSemantics {
                    contentDescription = description
                    role = Role.Button
                    onClick {
                        onOpen()
                        true
                    }
                    testTag = ExplanationTestTags.occurrence(index)
                },
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .width(MoonglishSize.touchMin)
                    .aspectRatio(THUMBNAIL_ASPECT)
                    .clip(MoonglishShapes.small)
                    .background(extended.mediaBackground),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_play_arrow),
                contentDescription = null,
                tint = extended.onMedia,
                modifier =
                    Modifier
                        .clip(MoonglishRadius.full)
                        .background(extended.mediaScrim)
                        .padding(MoonglishSpacing.xs),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
            Text(
                text = creditLine(credit),
                style = MoonglishTypography.supporting,
                color = colors.onSurfaceVariant,
            )
            if (line != null) {
                Text(
                    text = highlightedPhrase(line, reductionRangeIn(line, form), extended.highlightContainer, extended.onHighlight),
                    style = MoonglishTypography.body,
                    color = colors.onSurface,
                )
            }
        }
    }
}

/** Obra · origem · crédito, como a linha da ocorrência em tela cheia. */
@Composable
internal fun creditLine(credit: Credit): String {
    val origin = stringResource(R.string.occ_source_line, credit.workTitle, credit.origin)
    return credit.attribution?.let { stringResource(R.string.occ_source_line, origin, it) } ?: origin
}

/** A frase da ocorrência: a fala em inglês que tem a redução; sem ela, a primeira fala. */
internal fun occurrencePhrase(
    occurrence: Occurrence,
    form: String?,
): String? {
    val cues = occurrence.clip.englishCues
    return (cues.firstOrNull { reductionRangeIn(it.text, form) != null } ?: cues.firstOrNull())?.text
}

/**
 * "Ouvir a 0,75x": o trecho da lição mais devagar no player da S-10, com a legenda em inglês da fala
 * daquele ponto (redução destacada) e a barra de tempo. Tocar de novo pausa.
 */
@Composable
private fun SlowListenRow(
    clip: Clip,
    form: String?,
    status: SlowListenStatus,
    position: () -> Long,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extended = MoonglishTheme.extendedColors
    val label = stringResource(R.string.explain_slow_play)
    val playing = status == SlowListenStatus.Playing
    val state = stringResource(if (playing) R.string.lesson_toggle_on else R.string.lesson_toggle_off)
    val started = status == SlowListenStatus.Playing || status == SlowListenStatus.Paused
    Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = MoonglishSize.touchMin)
                    .clip(MoonglishShapes.small)
                    .clickable(onClick = onToggle)
                    .clearAndSetSemantics {
                        contentDescription = label
                        stateDescription = state
                        role = Role.Button
                        onClick {
                            onToggle()
                            true
                        }
                        testTag = ExplanationTestTags.SLOW
                    },
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(MoonglishSize.touchMin)
                        .clip(MoonglishRadius.full)
                        .background(colors.primary),
                contentAlignment = Alignment.Center,
            ) {
                if (status == SlowListenStatus.Loading) {
                    CircularProgressIndicator(color = colors.onPrimary, modifier = Modifier.size(MoonglishSpacing.lg))
                } else {
                    Icon(
                        painter = painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                        contentDescription = null,
                        tint = colors.onPrimary,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
                Text(
                    text = stringResource(R.string.occ_source_line, clip.credit.workTitle, clip.credit.origin),
                    style = MoonglishTypography.supporting,
                    color = colors.onSurfaceVariant,
                )
                val at = position()
                val cue = if (started) clip.englishCues.firstOrNull { at >= it.startMs && at < it.endMs } else null
                Text(
                    text =
                        cue?.let {
                            highlightedPhrase(
                                it.text,
                                reductionRangeIn(it.text, form),
                                extended.highlightContainer,
                                extended.onHighlight,
                            )
                        }
                            ?: AnnotatedString(label),
                    style = MoonglishTypography.body,
                    color = colors.onSurface,
                    modifier = Modifier.testTag(ExplanationTestTags.SLOW_CAPTION),
                )
            }
        }
        LinearProgressIndicator(
            progress = { if (clip.durationMs <= 0 || !started) 0f else (position().toFloat() / clip.durationMs).coerceIn(0f, 1f) },
            color = colors.primary,
            trackColor = extended.skeleton,
            drawStopIndicator = {},
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {},
        )
        if (status is SlowListenStatus.Failed) {
            OccurrenceAlert(
                offline = status.offline,
                onRetry = onToggle,
                retryTag = ExplanationTestTags.SLOW_ERROR,
            )
        }
    }
}

private const val LOCALE_EN_US = "en-US"
private const val SKELETON_META_WIDTH = 0.4f
private const val SKELETON_CAPTION_WIDTH = 0.75f

private val previewReduction =
    FocusReduction(
        id = "r",
        form = "gonna",
        fullForm = "going to",
        phrase = "I'm gonna grab some coffee.",
        meaning = "Vou pegar um café.",
        explanation = "Na fala rápida, going to vira gonna. O go e o to se emendam e o t quase some.",
        highlight = 4 until 9,
    )

private fun previewClip(
    id: String,
    work: String,
    line: String,
): Clip =
    Clip(
        id = id,
        durationMs = 3_000,
        credit = Credit(work, "cena 2, 1:10", "Curta fictício para testes, licença CC BY 4.0"),
        playback = Playback(id, "https://stream.example/$id.m3u8", Instant.parse("2026-12-09T13:00:00Z")),
        englishCues = listOf(TranscriptCue(300, 2_500, line)),
        portugueseCues = emptyList(),
    )

private val previewMedia =
    ExplanationMediaState(
        cards =
            listOf(
                OccurrenceCard(
                    Occurrence("o1", 1, previewClip("c1", "Curta de exemplo 5", "We're gonna be late.")),
                    OccurrenceStatus.Ready,
                ),
                OccurrenceCard(
                    Occurrence("o2", 2, previewClip("c2", "Curta de exemplo 6", "Are you gonna eat that?")),
                    OccurrenceStatus.Failed(false),
                ),
                OccurrenceCard(Occurrence("o3", 3, previewClip("c3", "Curta de exemplo 7", "It's gonna rain.")), OccurrenceStatus.Loading),
            ),
    )

@Preview(name = "S-10, claro", showBackground = true)
@Preview(name = "S-10, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "S-10, fonte 200%", fontScale = 2f, showBackground = true)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ErrorExplanationPreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            ErrorExplanationContent(
                explanation =
                    ErrorExplanation(
                        exerciseId = "e",
                        expectedAnswer = "gonna",
                        answerInEnglish = true,
                        typedAnswer = "want",
                        finalAttempt = false,
                        count = 1,
                    ),
                reduction = previewReduction,
                clip = previewClip("lesson", "Curta de exemplo 3", "I'm gonna grab some coffee."),
                media = previewMedia,
                actions = LessonActions,
                onContinue = {},
            )
        }
    }
}
