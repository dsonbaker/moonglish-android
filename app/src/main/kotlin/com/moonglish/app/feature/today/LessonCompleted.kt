package com.moonglish.app.feature.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import com.moonglish.app.R
import com.moonglish.app.data.completions.CompletionDelivery
import com.moonglish.app.data.lessons.FocusReduction
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.feature.lesson.LessonResult

/** Tags estáveis da S-11. */
object LessonCompletedTestTags {
    const val CARD = "lesson_done_card"
    const val TITLE = "lesson_done_title"
    const val SCORE = "lesson_done_score"
    const val REDUCTION = "lesson_done_reduction"
    const val NEXT = "lesson_done_next"
    const val LAST_LESSON = "lesson_done_last_lesson"
    const val SYNC_NOTE = "lesson_done_sync_note"

    /** A região da nota de envio sem nota: já na árvore, vazia, para a nota ser anunciada quando chegar. */
    const val SYNC_NOTE_REGION = "lesson_done_sync_note_region"

    const val SCRIM = "lesson_done_scrim"
}

/**
 * S-11 Lição concluída (estados.md seção 12): confirmação curta sobre a parte de baixo da página, com o
 * vídeo pausado e escurecido por trás (`scrim`). Não é modal: nada aqui recebe o arrasto, então o feed
 * continua deslizando e o cartão some com a página (a lição recomeça na volta, H9). Sem XP, sequência,
 * meta, lembrete ou pedido de avaliação.
 *
 * O cartão traz o Lumi comemorando à esquerda do título (a comemoração toca uma vez, decorativa, sem
 * receber toque), "Lição concluída" com os acertos da primeira tentativa (D5), a redução entendida e
 * "Próxima lição" ([onNextLesson], a seguinte na ordem fixa, D5); na última lição, sem o botão, o aviso
 * de que era a última. Com a conclusão esperando a rede ou o reenvio, a nota discreta acima do botão.
 *
 * Entrada: sobe em 350 ms; com "Remover animações", esmaece em 200 ms. O foco vai para o título, lido
 * com os acertos.
 */
@Composable
internal fun LessonCompletedLayout(
    result: LessonResult,
    delivery: CompletionDelivery?,
    reduction: FocusReduction?,
    onNextLesson: (() -> Unit)?,
    completedBadge: Boolean,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim)
                .testTag(LessonCompletedTestTags.SCRIM),
        )
        if (completedBadge) {
            DoneBadge(
                Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(MoonglishSpacing.md),
            )
        }
        val visible = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            visibleState = visible,
            enter =
                if (reducedMotion) {
                    fadeIn(tween(MoonglishMotion.SHORT_MILLIS))
                } else {
                    slideInVertically(tween(MoonglishMotion.MEDIUM_MILLIS)) { fullHeight -> fullHeight }
                },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            LessonCompletedCard(
                result = result,
                delivery = delivery,
                reduction = reduction,
                onNextLesson = onNextLesson,
                reducedMotion = reducedMotion,
                modifier = Modifier.padding(MoonglishSpacing.md),
            )
        }
    }
}

@Composable
private fun LessonCompletedCard(
    result: LessonResult,
    delivery: CompletionDelivery?,
    reduction: FocusReduction?,
    onNextLesson: (() -> Unit)?,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(titleFocus) { titleFocus.requestFocusAfterFrame() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MoonglishShapes.large,
        modifier = modifier.fillMaxWidth().testTag(LessonCompletedTestTags.CARD),
    ) {
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(MoonglishSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                Mascot(expression = MascotExpression.CELEBRATING, play = true, reducedMotion = reducedMotion)
                Column(
                    modifier =
                        Modifier
                            .focusRequester(titleFocus)
                            .focusable()
                            .semantics(mergeDescendants = true) { heading() }
                            .testTag(LessonCompletedTestTags.TITLE),
                ) {
                    Text(text = stringResource(R.string.done_title), style = MoonglishTypography.sectionTitle)
                    Text(
                        text = stringResource(R.string.done_score, result.correctCount, result.total),
                        style = MoonglishTypography.body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(LessonCompletedTestTags.SCORE),
                    )
                }
            }
            reduction?.let { ReductionUnderstood(it) }
            // A nota e o botão juntos, sem espaço entre eles: a região vazia da nota não ocupa nada, e com
            // a nota traz o mesmo espaço de antes.
            Column(Modifier.fillMaxWidth()) {
                SyncNote(delivery)
                if (onNextLesson != null) {
                    Button(
                        onClick = onNextLesson,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = MoonglishSize.touchMin)
                                .testTag(LessonCompletedTestTags.NEXT),
                    ) {
                        Text(text = stringResource(R.string.done_next), style = MoonglishTypography.label)
                    }
                } else {
                    Text(
                        text = stringResource(R.string.done_last_lesson),
                        style = MoonglishTypography.body,
                        modifier = Modifier.testTag(LessonCompletedTestTags.LAST_LESSON),
                    )
                }
            }
            Text(
                text = stringResource(R.string.done_swipe_hint),
                style = MoonglishTypography.supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * "Redução entendida", a forma e a forma completa e a frase do trecho, em inglês. O leitor de tela lê
 * "Redução entendida: gonna, forma completa going to", com as partes em inglês marcadas como inglês.
 */
@Composable
private fun ReductionUnderstood(reduction: FocusReduction) {
    val spoken = stringResource(R.string.done_reduction_a11y, reduction.form, reduction.fullForm)
    val description = spoken.withEnglish(reduction.form, reduction.fullForm)
    Column(
        modifier =
            Modifier
                .testTag(LessonCompletedTestTags.REDUCTION)
                .clearAndSetSemantics { text = description },
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        Text(
            text = stringResource(R.string.done_reduction_label),
            style = MoonglishTypography.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.done_reduction_value, reduction.form, reduction.fullForm),
            style = MoonglishTypography.itemTitle.copy(localeList = LocaleList(LOCALE_ENGLISH)),
        )
        reduction.phrase?.let { phrase ->
            Text(
                text = stringResource(R.string.done_reduction_phrase, phrase),
                style = MoonglishTypography.body.copy(localeList = LocaleList(LOCALE_ENGLISH)),
            )
        }
    }
}

/**
 * Nota discreta do envio pendente (seção 12, Erro e Offline), anunciada como mensagem de status
 * educada. A região viva já está no cartão desde que ele aparece (a conclusão ainda sem resposta) e a
 * nota entra nela quando o primeiro envio responde: assim o leitor de tela a anuncia.
 */
@Composable
private fun SyncNote(delivery: CompletionDelivery?) {
    val note =
        when (delivery) {
            CompletionDelivery.WAITING_FOR_NETWORK -> R.string.done_sync_offline
            CompletionDelivery.RETRYING -> R.string.done_sync_error
            CompletionDelivery.SENT, CompletionDelivery.REFUSED, null -> null
        }
    PoliteStatusRegion(
        shownTag = LessonCompletedTestTags.SYNC_NOTE,
        emptyTag = LessonCompletedTestTags.SYNC_NOTE_REGION,
        content =
            note?.let { text ->
                {
                    Text(
                        text = stringResource(text),
                        style = MoonglishTypography.supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(MoonglishSpacing.sm))
                }
            },
    )
}

/** [this] com as ocorrências de [parts] marcadas como inglês, para o leitor de tela usar a voz certa. */
private fun String.withEnglish(vararg parts: String): AnnotatedString =
    buildAnnotatedString {
        append(this@withEnglish)
        var from = 0
        parts.forEach { part ->
            val start = this@withEnglish.indexOf(part, startIndex = from)
            if (start >= 0) {
                addStyle(SpanStyle(localeList = LocaleList(LOCALE_ENGLISH)), start, start + part.length)
                from = start + part.length
            }
        }
    }

private const val LOCALE_ENGLISH = "en-US"
