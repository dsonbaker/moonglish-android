package com.moonglish.app.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import com.moonglish.app.R
import com.moonglish.app.data.lessons.Exercise
import com.moonglish.app.designsystem.component.MoonglishOption
import com.moonglish.app.designsystem.component.MoonglishOptionResult
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.lesson.ExerciseNextAction
import com.moonglish.app.feature.lesson.ExercisePhase
import com.moonglish.app.feature.lesson.ExerciseProgress
import com.moonglish.app.feature.lesson.LessonActions
import com.moonglish.app.feature.lesson.shownInARow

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
    // O resultado da resposta não fica aqui: aparece por cima da área do vídeo ([ExerciseResult], 05g).
    Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
        when (exercise) {
            is Exercise.MeaningChoice -> ChoiceOptions(exercise, current, actions)
            is Exercise.ListenGap -> Gap(exercise, current, gapAnswer, actions)
            null -> Unit
        }
    }
}

/**
 * O resultado da resposta (identidade nova, 05g, pedido do dono): por cima da área do vídeo parado, não no
 * painel. Depois de conferir, a faixa "Você acertou." com o XP ("+10 XP") e o Lumi comemorando, ou "Não era
 * essa resposta." (com a resposta certa na segunda tentativa errada) e o Lumi encorajando, anunciada pelo
 * leitor de tela como mensagem de status educada ([PoliteStatusRegion], sempre na árvore). [modifier] diz
 * onde: a área do vídeo entre as colunas de controles. A explicação do erro continua no painel (S-10).
 */
@Composable
internal fun ExerciseResult(
    exercises: List<Exercise>,
    progress: ExerciseProgress?,
    playReaction: Boolean,
    modifier: Modifier = Modifier,
) {
    val current = progress ?: return
    val exercise = exercises.getOrNull(current.index)
    val outcome = current.outcome.takeIf { current.phase != ExercisePhase.REPEAT_INTRO }
    PoliteStatusRegion(
        shownTag = LessonTestTags.EXERCISE_FEEDBACK,
        emptyTag = LessonTestTags.EXERCISE_FEEDBACK_REGION,
        modifier = modifier,
        content =
            outcome?.let { answered ->
                {
                    FeedbackBanner(
                        correct = answered.correct,
                        xp = current.outcomeXp?.takeIf { answered.correct && it > 0 },
                        expectedAnswer = answered.expectedAnswer.takeIf { current.showsExpectedAnswer },
                        expectedInEnglish = exercise is Exercise.ListenGap,
                        reaction = current.mascotReaction(),
                        playReaction = playReaction,
                        inARow = current.shownInARow.takeIf { answered.correct },
                    )
                }
            },
    )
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
    val modifier = Modifier.fillMaxWidth()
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
            // Com a correção chegando, o estado carregando do botão, com o mesmo texto (estados.md, seção 10).
            MoonglishPrimaryButton(
                text = stringResource(R.string.exercise_check),
                onClick = { actions.onCheckAnswer(typed) },
                enabled = hasAnswer,
                loading = checking,
                modifier = modifier.testTag(LessonTestTags.EXERCISE_CHECK),
            )
        }
        ExercisePhase.ANSWERED -> {
            val label = if (current.nextAction == ExerciseNextAction.NEXT) R.string.exercise_next else R.string.exercise_finish
            MoonglishPrimaryButton(
                text = stringResource(label),
                onClick = actions::onContinueAfterAnswer,
                modifier = modifier.testTag(LessonTestTags.EXERCISE_CONTINUE),
            )
        }
        ExercisePhase.REPEAT_INTRO ->
            MoonglishPrimaryButton(
                text = stringResource(R.string.exercise_repeat_action),
                onClick = actions::onStartRepeat,
                modifier = modifier.testTag(LessonTestTags.EXERCISE_REPEAT),
            )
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

/**
 * Opções do exercício de escolha: as alternativas da identidade nova ([MoonglishOption]), a linha inteira
 * tocável, com 56 dp ou mais (seção 6; componentes.md, seção 2). Depois de conferir, a opção marcada ganha
 * ícone e cor (seção 10): a certa e a escolhida errada; as outras ficam respondidas, sem marca.
 */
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
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        exercise.options.forEachIndexed { index, option ->
            val selected = option.id == progress.selectedOptionId
            val result =
                when {
                    outcome == null -> null
                    option.id == exercise.correctOptionId && (outcome.correct || progress.attemptNumber == 2) ->
                        MoonglishOptionResult.CORRECT
                    selected && !outcome.correct -> MoonglishOptionResult.WRONG
                    else -> MoonglishOptionResult.UNMARKED
                }
            // Cada alternativa é dela: a do exercício seguinte não herda as cores da anterior.
            key(option.id) {
                MoonglishOption(
                    text = option.text,
                    selected = selected,
                    onSelect = { actions.onSelectOption(option.id) },
                    enabled = answering,
                    result = result,
                    modifier = Modifier.testTag(LessonTestTags.exerciseOption(index)),
                )
            }
        }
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
    // Conferida a resposta, o teclado sai: o vídeo volta inteiro e o resultado aparece sobre ele (05g).
    val keyboard = LocalSoftwareKeyboardController.current
    val answered = progress.outcome != null
    LaunchedEffect(answered) { if (answered) keyboard?.hide() }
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
 * "Você acertou." ou "Não era essa resposta.", com o selo do ✓ ou do ! ([OutcomeBadge]), como mensagem de
 * status educada (WCAG 4.1.3), anunciada pela região viva em volta ([PoliteStatusRegion]). Na segunda
 * tentativa errada, "Resposta certa: ..." logo abaixo (H8). O Lumi reage no fim da faixa ([reaction]:
 * comemorando no acerto, encorajando no erro, D-25), decorativo: o leitor de tela lê só o texto. Cor nunca
 * é o único sinal: sempre selo e texto; o erro usa o laranja de erro do tema, nunca o vermelho da marca.
 *
 * Com [playReaction] (o resultado acabou de chegar), a faixa de acerto sobe com quique e o ✓ se desenha;
 * a de erro sobe e treme de leve ([rememberFeedbackBandMotion]). Com "Remover animações", só esmaece.
 * O movimento é só de desenho: o lugar da faixa no layout não muda e nada nela recebe toque.
 */
@Composable
private fun FeedbackBanner(
    correct: Boolean,
    xp: Int?,
    expectedAnswer: String?,
    expectedInEnglish: Boolean,
    reaction: MascotReaction?,
    playReaction: Boolean,
    reducedMotion: Boolean = rememberReducedMotion(),
    inARow: Int? = null,
) {
    val colors = MaterialTheme.colorScheme
    val extended = MoonglishTheme.extendedColors
    val container = if (correct) extended.successContainer else colors.errorContainer
    val resultText = stringResource(if (correct) R.string.exercise_correct else R.string.exercise_wrong)
    // Com a pílula "N seguidas" aparecendo junto (05h), um anúncio só: "Você acertou. 3 acertos seguidos",
    // na descrição do próprio texto da faixa (um nó real), lida pela região viva dela; a pílula não anuncia.
    val inARowRead =
        inARow?.let {
            stringResource(
                R.string.exercise_correct_in_a_row_a11y,
                resultText,
                pluralStringResource(R.plurals.lesson_in_a_row_a11y, it, it),
            )
        }
    val content = if (correct) extended.onSuccessContainer else colors.onErrorContainer
    val motion = rememberFeedbackBandMotion(correct = correct, play = playReaction, reducedMotion = reducedMotion)
    Row(
        modifier =
            Modifier
                .feedbackBandMotion(motion, shakeUnit = MoonglishSpacing.xs)
                .fillMaxWidth()
                .clip(MoonglishShapes.medium)
                .background(container)
                .padding(MoonglishSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutcomeBadge(correct = correct, color = if (correct) extended.success else colors.error, check = { motion.check.value })
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
            Text(
                text = resultText,
                style = MoonglishTypography.label,
                color = content,
                modifier = if (inARowRead != null) Modifier.semantics { contentDescription = inARowRead } else Modifier,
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
        reaction?.let {
            Mascot(expression = it.expression, play = playReaction, size = resultMascotSize(), reducedMotion = reducedMotion)
        }
    }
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
            painter = painterResource(R.drawable.ic_sym_sem_internet),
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
