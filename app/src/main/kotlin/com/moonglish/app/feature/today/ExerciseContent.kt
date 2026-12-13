package com.moonglish.app.feature.today

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import com.moonglish.app.R
import com.moonglish.app.data.lessons.ChoiceOption
import com.moonglish.app.data.lessons.Exercise
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.lesson.ExerciseNextAction
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.LessonActions

/**
 * O exercício da tela, dentro do painel da metade de baixo (estados.md seção 10): o enunciado da API
 * como cabeçalho e, na escolha, as opções numa lista de rádio; na lacuna, a frase com a lacuna e o
 * campo "Palavra que falta". Depois de conferir, a faixa "Você acertou." ou "Não era essa resposta."
 * (com a resposta certa na segunda tentativa errada), anunciada pelo leitor de tela; cor nunca é o
 * único sinal (ícone e texto). No acerto, a faixa traz o XP ganho ("+10 XP", "+5 XP" na volta; Progresso
 * diário H2). Na repetição do fim, o aviso "Este exercício volta uma vez".
 *
 * [progress] nulo (prévias, testes de tela) mostra o primeiro exercício sem resposta. A cada exercício
 * novo o foco vai para o enunciado ([headingFocus]). [playReaction]: a reação do Lumi ao resultado
 * ainda não apareceu e toca a animação; depois (pausa do D1 acabada, painel reaberto, Activity
 * recriada), o quadro parado.
 */
@Composable
internal fun ExerciseContent(
    exercises: List<Exercise>,
    progress: ExerciseProgress?,
    gapAnswer: TextFieldState,
    actions: LessonActions,
    headingFocus: FocusRequester,
    playReaction: Boolean = false,
) {
    val current = progress ?: ExerciseProgress(index = 0, total = exercises.size)
    LaunchedEffect(current.openCount) {
        // O primeiro exercício recebe o foco pelo painel (P33d); os seguintes, aqui, ao abrir.
        if (current.openCount > 1) headingFocus.requestFocusAfterFrame()
    }
    if (current.phase == ExercisePhase.REPEAT_INTRO) {
        RepeatIntro(headingFocus)
        return
    }
    val exercise = exercises.getOrNull(current.index)
    Prompt(exercise, headingFocus)
    // A resposta e a região do resultado juntas, sem espaço entre elas: a região vazia não ocupa nada,
    // e com o resultado traz o mesmo espaço de antes.
    Column(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
            when (exercise) {
                is Exercise.MeaningChoice -> ChoiceOptions(exercise, current, actions)
                is Exercise.ListenGap -> Gap(exercise, current, gapAnswer, actions)
                null -> Unit
            }
        }
        val outcome = current.outcome
        PoliteStatusRegion(
            shownTag = LessonTestTags.EXERCISE_FEEDBACK,
            emptyTag = LessonTestTags.EXERCISE_FEEDBACK_REGION,
            content =
                outcome?.let { answered ->
                    {
                        Spacer(Modifier.height(MoonglishSpacing.sm))
                        FeedbackBanner(
                            correct = answered.correct,
                            xp = current.outcomeXp?.takeIf { answered.correct && it > 0 },
                            expectedAnswer = answered.expectedAnswer.takeIf { current.showsExpectedAnswer },
                            expectedInEnglish = exercise is Exercise.ListenGap,
                            reaction = current.mascotReaction(),
                            playReaction = playReaction,
                        )
                    }
                },
        )
    }
}

/**
 * Região viva educada que fica sempre na árvore, vazia (sem tamanho) até ter o que mostrar. O leitor de
 * tela anuncia quando o conteúdo dela muda; um nó novo que já nasce com `liveRegion` não seria
 * anunciado, então a faixa do resultado e a nota de envio da S-11 entram aqui dentro. Com [content]
 * (que traz o próprio espaço em volta), a região recebe [shownTag], a de sempre da faixa ou da nota;
 * vazia, [emptyTag].
 */
@Composable
internal fun PoliteStatusRegion(
    shownTag: String,
    emptyTag: String,
    modifier: Modifier = Modifier,
    content: (@Composable ColumnScope.() -> Unit)?,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                // Vazia, a região não junta nada e o leitor de tela não para nela; com conteúdo, é lida inteira.
                .semantics(mergeDescendants = content != null) { liveRegion = LiveRegionMode.Polite }
                .testTag(if (content != null) shownTag else emptyTag),
    ) {
        content?.invoke(this)
    }
}

/**
 * O botão fixo no rodapé do painel, fora da rolagem: "Conferir resposta" (com a correção chegando,
 * desativado e com indicador), "Próximo exercício" ou "Ver resultado" depois da pausa do D1 e
 * "Responder de novo" na repetição. Durante a pausa, nenhum: nada avança antes dela.
 */
@Composable
internal fun ExerciseFooter(
    exercises: List<Exercise>,
    progress: ExerciseProgress?,
    gapAnswer: TextFieldState,
    actions: LessonActions,
) {
    val current = progress ?: ExerciseProgress(index = 0, total = exercises.size)
    val modifier = Modifier.fillMaxWidth().heightIn(min = MoonglishSize.touchMin)
    when (current.phase) {
        ExercisePhase.ANSWERING, ExercisePhase.CHECKING -> {
            val exercise = exercises.getOrNull(current.index)
            val typed = gapAnswer.text.toString()
            val hasAnswer =
                when (exercise) {
                    is Exercise.MeaningChoice -> current.selectedOptionId != null
                    is Exercise.ListenGap -> typed.isNotBlank()
                    null -> false
                }
            val checking = current.phase == ExercisePhase.CHECKING
            Button(
                onClick = { actions.onCheckAnswer(typed) },
                enabled = hasAnswer && !checking,
                modifier = modifier.testTag(LessonTestTags.EXERCISE_CHECK),
            ) {
                if (checking) {
                    CircularProgressIndicator(
                        modifier =
                            Modifier
                                .padding(end = MoonglishSpacing.sm)
                                .size(MoonglishSpacing.md)
                                .clearAndSetSemantics {},
                    )
                }
                Text(text = stringResource(R.string.exercise_check), style = MoonglishTypography.label)
            }
        }
        ExercisePhase.ANSWERED -> {
            val label = if (current.nextAction == ExerciseNextAction.NEXT) R.string.exercise_next else R.string.exercise_finish
            Button(onClick = actions::onContinueAfterAnswer, modifier = modifier.testTag(LessonTestTags.EXERCISE_CONTINUE)) {
                Text(text = stringResource(label), style = MoonglishTypography.label)
            }
        }
        ExercisePhase.REPEAT_INTRO ->
            Button(onClick = actions::onStartRepeat, modifier = modifier.testTag(LessonTestTags.EXERCISE_REPEAT)) {
                Text(text = stringResource(R.string.exercise_repeat_action), style = MoonglishTypography.label)
            }
        ExercisePhase.FEEDBACK, ExercisePhase.FINISHED -> Unit
    }
}

/** O enunciado vem da API (pergunta 1 do contrato); vazio, o texto reserva do tipo (P8). */
@Composable
private fun Prompt(
    exercise: Exercise?,
    headingFocus: FocusRequester,
) {
    val fallback =
        stringResource(
            if (exercise is Exercise.ListenGap) R.string.exercise_gap_prompt_fallback else R.string.exercise_choice_prompt_fallback,
        )
    Text(
        text = exercise?.prompt?.takeIf { it.isNotBlank() } ?: fallback,
        style = MoonglishTypography.itemTitle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier =
            Modifier
                .exercisePanelHeading(headingFocus)
                .testTag(LessonTestTags.EXERCISE_HEADING),
    )
}

/** Opções do exercício de escolha: linhas de rádio inteiras tocáveis, de pelo menos 48 dp (seção 6). */
@Composable
private fun ChoiceOptions(
    exercise: Exercise.MeaningChoice,
    progress: ExerciseProgress,
    actions: LessonActions,
) {
    val answering = progress.phase == ExercisePhase.ANSWERING
    val outcome = progress.outcome
    Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        exercise.options.forEachIndexed { index, option ->
            val selected = option.id == progress.selectedOptionId
            val mark =
                when {
                    outcome == null -> null
                    option.id == exercise.correctOptionId && (outcome.correct || progress.attemptNumber == 2) -> OptionMark.CORRECT
                    selected && !outcome.correct -> OptionMark.WRONG
                    else -> null
                }
            ChoiceOptionRow(
                option = option,
                index = index,
                selected = selected,
                mark = mark,
                enabled = answering,
                onSelect = { actions.onSelectOption(option.id) },
            )
        }
    }
}

private enum class OptionMark {
    CORRECT,
    WRONG,
}

@Composable
private fun ChoiceOptionRow(
    option: ChoiceOption,
    index: Int,
    selected: Boolean,
    mark: OptionMark?,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extended = MoonglishTheme.extendedColors
    // Texto de acerto em on-success-container sobre success-container; nunca success como texto (DD-0002).
    val container: Color
    val content: Color
    when (mark) {
        OptionMark.CORRECT -> {
            container = extended.successContainer
            content = extended.onSuccessContainer
        }
        OptionMark.WRONG -> {
            container = colors.errorContainer
            content = colors.onErrorContainer
        }
        null -> {
            container = Color.Transparent
            content = colors.onSurface
        }
    }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = MoonglishSize.touchMin)
                .clip(MoonglishShapes.medium)
                .background(container)
                .border(Dp.Hairline, if (selected) colors.primary else colors.outline, MoonglishShapes.medium)
                .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
                .padding(end = MoonglishSpacing.md)
                .testTag(LessonTestTags.exerciseOption(index)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A linha inteira é o rádio (selectable); o círculo é só desenho.
        RadioButton(selected = selected, onClick = null, modifier = Modifier.size(MoonglishSize.touchMin))
        Text(
            text = option.text,
            style = MoonglishTypography.body,
            color = content,
            modifier = Modifier.weight(1f).padding(vertical = MoonglishSpacing.sm),
        )
        mark?.let { OutcomeIcon(it == OptionMark.CORRECT, tint = content) }
    }
}

/**
 * Lacuna: a frase em inglês com o espaço da palavra que falta (o leitor de tela lê "lacuna" nele) e o
 * campo com rótulo visível, sem correção automática nem maiúscula automática (seção 6). Depois de
 * conferir, o campo fica só para leitura, com a palavra digitada.
 */
@Composable
private fun Gap(
    exercise: Exercise.ListenGap,
    progress: ExerciseProgress,
    gapAnswer: TextFieldState,
    actions: LessonActions,
) {
    val blank = stringResource(R.string.exercise_gap_blank)
    val blankDescription = stringResource(R.string.exercise_gap_blank_a11y)
    // O leitor de tela lê a frase com a voz do inglês nos trechos em inglês e "lacuna", em português,
    // no lugar do espaço (como a redução da S-11): uma descrição em texto simples perderia o inglês.
    val spokenSentence =
        buildAnnotatedString {
            withStyle(SpanStyle(localeList = LocaleList(LOCALE_ENGLISH))) { append(exercise.textBefore) }
            append(blankDescription)
            withStyle(SpanStyle(localeList = LocaleList(LOCALE_ENGLISH))) { append(exercise.textAfter) }
        }
    Text(
        text =
            buildAnnotatedString {
                withStyle(SpanStyle(localeList = LocaleList(LOCALE_ENGLISH))) {
                    append(exercise.textBefore)
                    append(blank)
                    append(exercise.textAfter)
                }
            },
        style = MoonglishTypography.body,
        color = MaterialTheme.colorScheme.onSurface,
        modifier =
            Modifier
                .testTag(LessonTestTags.EXERCISE_GAP_SENTENCE)
                .clearAndSetSemantics { text = spokenSentence },
    )
    val answering = progress.phase == ExercisePhase.ANSWERING
    OutlinedTextField(
        colors = MoonglishComponentDefaults.outlinedTextFieldColors(),
        state = gapAnswer,
        modifier = Modifier.fillMaxWidth().testTag(LessonTestTags.EXERCISE_GAP_FIELD),
        readOnly = !answering,
        textStyle = MoonglishTypography.body.copy(localeList = LocaleList(LOCALE_ENGLISH)),
        label = { Text(text = stringResource(R.string.exercise_gap_label)) },
        isError = progress.outcome?.correct == false,
        inputTransformation = InputTransformation.maxLength(MAX_ANSWER_LENGTH),
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Done,
                hintLocales = LocaleList(LOCALE_ENGLISH),
            ),
        onKeyboardAction = {
            val typed = gapAnswer.text.toString()
            if (answering && typed.isNotBlank()) actions.onCheckAnswer(typed)
        },
        lineLimits = TextFieldLineLimits.SingleLine,
    )
}

/**
 * "Você acertou." ou "Não era essa resposta.", com ícone de marca ou de alerta, como mensagem de status
 * educada (WCAG 4.1.3), anunciada pela região viva em volta ([PoliteStatusRegion]). Na segunda
 * tentativa errada, "Resposta certa: ..." logo abaixo (H8). O Lumi
 * reage no fim da faixa ([reaction]: feliz no acerto, encorajando no erro, D-25), decorativo: o leitor
 * de tela lê só o texto.
 */
@Composable
private fun FeedbackBanner(
    correct: Boolean,
    xp: Int?,
    expectedAnswer: String?,
    expectedInEnglish: Boolean,
    reaction: MascotReaction?,
    playReaction: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val extended = MoonglishTheme.extendedColors
    val container = if (correct) extended.successContainer else colors.errorContainer
    val content = if (correct) extended.onSuccessContainer else colors.onErrorContainer
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(MoonglishShapes.medium)
                .background(container)
                .padding(MoonglishSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutcomeIcon(correct, tint = content)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
            Text(
                text = stringResource(if (correct) R.string.exercise_correct else R.string.exercise_wrong),
                style = MoonglishTypography.label,
                color = content,
            )
            if (xp != null) {
                // "+10 XP" (ou "+5 XP" no acerto na volta), lido junto com o resultado. No erro, nada (H2).
                Text(
                    text = stringResource(R.string.done_xp, xp),
                    style = MoonglishTypography.supporting,
                    color = content,
                    modifier = Modifier.testTag(LessonTestTags.EXERCISE_XP),
                )
            }
            if (expectedAnswer != null) {
                val line = stringResource(R.string.exercise_answer_was, expectedAnswer)
                val start = line.indexOf(expectedAnswer)
                Text(
                    text =
                        buildAnnotatedString {
                            append(line)
                            if (expectedInEnglish && start >= 0) {
                                addStyle(SpanStyle(localeList = LocaleList(LOCALE_ENGLISH)), start, start + expectedAnswer.length)
                            }
                        },
                    style = MoonglishTypography.supporting,
                    color = content,
                )
            }
        }
        reaction?.let { Mascot(expression = it.expression, play = playReaction) }
    }
}

/** Ícone de acerto (marca) ou de erro (alerta), decorativo: o texto ao lado já diz o resultado. */
@Composable
private fun OutcomeIcon(
    correct: Boolean,
    tint: Color,
) {
    @DrawableRes val icon = if (correct) R.drawable.ic_check else R.drawable.ic_state_error
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(MoonglishSpacing.lg),
    )
}

/** Aviso da repetição no fim (H8), com o foco no título ao aparecer. */
@Composable
private fun RepeatIntro(headingFocus: FocusRequester) {
    Text(
        text = stringResource(R.string.exercise_repeat_title),
        style = MoonglishTypography.itemTitle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier =
            Modifier
                .exercisePanelHeading(headingFocus)
                .testTag(LessonTestTags.EXERCISE_HEADING),
    )
    Text(
        text = stringResource(R.string.exercise_repeat_body),
        style = MoonglishTypography.body,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * "Sem internet. Suas respostas vão ser enviadas quando a conexão voltar." (D4): a rede caiu com o
 * trecho já carregado, e a lição segue. Anunciada ao aparecer, como mensagem de status educada.
 */
@Composable
internal fun OfflineBanner(
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .clip(MoonglishShapes.medium)
                .background(container)
                .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .testTag(LessonTestTags.OFFLINE_BANNER),
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_state_offline),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(MoonglishSpacing.lg),
        )
        Text(text = stringResource(R.string.lesson_offline_banner), style = MoonglishTypography.supporting, color = content)
    }
}

/** Limite do contrato para a resposta (`ExerciseAttemptRequest.answer`). */
private const val MAX_ANSWER_LENGTH = 200
private const val LOCALE_ENGLISH = "en-US"
