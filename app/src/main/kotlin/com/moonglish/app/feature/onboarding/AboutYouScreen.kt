package com.moonglish.app.feature.onboarding

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.onboarding.LearningGoal
import com.moonglish.app.data.onboarding.PracticePeriod
import com.moonglish.app.designsystem.component.MoonglishOption
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.today.requestFocusAfterFrame

/** Tags da S-44. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object AboutYouTestTags {
    const val SCREEN = "about_you_screen"
    const val STEP = "about_you_step"
    const val SKIP = "about_you_skip"
    const val TITLE = "about_you_title"
    const val CONTINUE = "about_you_continue"
    const val HINT = "about_you_hint"

    fun goal(goal: LearningGoal): String = "about_you_goal_${goal.apiValue}"

    fun period(period: PracticePeriod): String = "about_you_time_${period.apiValue}"
}

/**
 * S-44 Sobre você (hub docs/design/onboarding/estados.md, seção 4; spec H5): duas perguntas, uma por vez, entre a S-40
 * e o teste.
 *
 * - Cabeçalho fixo de 48 dp: "1 de 2" (lido como "Pergunta 1 de 2") e "Pular". Sem barra de progresso.
 * - O Lumi neutro com a pergunta ao lado (cabeçalho; o foco vai para ela quando a pergunta muda), o apoio e as opções:
 *   a pergunta 1 com caixas (escolha múltipla), a 2 com círculos (escolha única). Nada vem marcado; marcar não avança.
 * - "Continuar" fixo no rodapé, desativado até haver resposta; a dica embaixo diz por quê (e vai junto no botão para o
 *   leitor de tela). Com resposta, a dica sai e o lugar fica.
 * - O voltar do sistema: na pergunta 2, volta à 1 com as marcas; na 1, volta à S-02 ([onBack]).
 */
@Composable
fun AboutYouScreen(
    state: OnboardingUiState.AboutYou,
    onToggleGoal: (LearningGoal) -> Unit,
    onSelectPeriod: (PracticePeriod) -> Unit,
    onContinue: () -> Unit,
    onSkip: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    BackHandler(onBack = onBack)
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val lumiSize = onboardingLumiSize(largeFont)
    val question = state.question
    val paneTitle = stringResource(R.string.onboarding_about_title)
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(question) { titleFocus.requestFocusAfterFrame() }
    val scroll = rememberScrollState()
    LaunchedEffect(question) { scroll.scrollTo(0) }
    val nextLabel =
        stringResource(
            if (question ==
                AboutYouQuestion.GOAL
            ) {
                R.string.onboarding_about_next_click_label
            } else {
                R.string.onboarding_about_test_click_label
            },
        )
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .semantics { this.paneTitle = paneTitle }
                .testTag(AboutYouTestTags.SCREEN),
    ) {
        AboutYouHeader(question = question, skipLabel = nextLabel, onSkip = onSkip)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scroll)
                    .padding(
                        start = MoonglishSpacing.lg,
                        end = MoonglishSpacing.lg,
                        top = MoonglishSpacing.md,
                        bottom = MoonglishSpacing.xl,
                    ),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            AdaptiveLumiRow(
                lumiSize = lumiSize,
                lumi = { AboutYouLumi(size = lumiSize, question = question.number, reducedMotion = reducedMotion) },
            ) {
                Text(
                    text = stringResource(question.titleRes()),
                    style = MoonglishTypography.screenTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(titleFocus)
                            .focusable()
                            .semantics { heading() }
                            .testTag(AboutYouTestTags.TITLE),
                )
            }
            Text(
                text = stringResource(question.bodyRes()),
                style = MoonglishTypography.supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            Column(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                when (question) {
                    AboutYouQuestion.GOAL ->
                        LearningGoal.entries.forEach { goal ->
                            MoonglishOption(
                                text = stringResource(goal.labelRes()),
                                selected = goal in state.goals,
                                onSelect = { onToggleGoal(goal) },
                                multiple = true,
                                reducedMotion = reducedMotion,
                                modifier = Modifier.testTag(AboutYouTestTags.goal(goal)),
                            )
                        }
                    AboutYouQuestion.TIME ->
                        PracticePeriod.entries.forEach { period ->
                            MoonglishOption(
                                text = stringResource(period.labelRes()),
                                selected = period == state.period,
                                onSelect = { onSelectPeriod(period) },
                                reducedMotion = reducedMotion,
                                modifier = Modifier.testTag(AboutYouTestTags.period(period)),
                            )
                        }
                }
            }
        }
        AboutYouFooter(canContinue = state.canContinue, continueLabel = nextLabel, onContinue = onContinue)
    }
}

/** O cabeçalho fixo de 48 dp: "1 de 2" no início e "Pular" no fim, com o texto na margem de 24 dp. */
@Composable
private fun AboutYouHeader(
    question: AboutYouQuestion,
    skipLabel: String,
    onSkip: () -> Unit,
) {
    val stepA11y = stringResource(R.string.onboarding_about_step_a11y, question.number, AboutYouQuestion.COUNT)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = MoonglishSize.touchMin).padding(start = MoonglishSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.onboarding_about_step, question.number, AboutYouQuestion.COUNT),
            style = MoonglishTypography.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { contentDescription = stepA11y }.testTag(AboutYouTestTags.STEP),
        )
        TextButton(
            onClick = onSkip,
            colors = MoonglishComponentDefaults.textButtonColors(),
            contentPadding = HEADER_SKIP_PADDING,
            modifier =
                Modifier
                    .offset(x = -HEADER_SKIP_INSET)
                    .heightIn(min = MoonglishSize.touchMin)
                    .semantics {
                        onClick(label = skipLabel) {
                            onSkip()
                            true
                        }
                    }.testTag(AboutYouTestTags.SKIP),
        ) { Text(stringResource(R.string.onboarding_about_skip), style = MoonglishTypography.label) }
    }
}

/**
 * "Continuar" e, 8 dp abaixo, a dica "Escolha uma opção para continuar.", visível só com o botão desativado. O lugar
 * da dica fica reservado (o botão não pula ao marcar). O leitor de tela ouve a dica junto com o botão desativado, não
 * como texto à parte.
 */
@Composable
private fun AboutYouFooter(
    canContinue: Boolean,
    continueLabel: String,
    onContinue: () -> Unit,
) {
    val hint = stringResource(R.string.onboarding_about_continue_hint)
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.md),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        MoonglishPrimaryButton(
            text = stringResource(R.string.onboarding_about_continue),
            onClick = onContinue,
            enabled = canContinue,
            onClickLabel = continueLabel,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics { if (!canContinue) stateDescription = hint }
                    .testTag(AboutYouTestTags.CONTINUE),
        )
        Box(Modifier.fillMaxWidth()) {
            Text(
                text = hint,
                style = MoonglishTypography.supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (canContinue) Modifier else Modifier.testTag(AboutYouTestTags.HINT))
                        .alpha(if (canContinue) 0f else 1f)
                        .clearAndSetSemantics {},
            )
        }
    }
}

@StringRes
private fun AboutYouQuestion.titleRes(): Int =
    when (this) {
        AboutYouQuestion.GOAL -> R.string.onboarding_about_goal_title
        AboutYouQuestion.TIME -> R.string.onboarding_about_time_title
    }

@StringRes
private fun AboutYouQuestion.bodyRes(): Int =
    when (this) {
        AboutYouQuestion.GOAL -> R.string.onboarding_about_goal_body
        AboutYouQuestion.TIME -> R.string.onboarding_about_time_body
    }

@StringRes
private fun LearningGoal.labelRes(): Int =
    when (this) {
        LearningGoal.SERIES_MOVIES -> R.string.onboarding_about_goal_series_movies
        LearningGoal.WORK -> R.string.onboarding_about_goal_work
        LearningGoal.TRAVEL -> R.string.onboarding_about_goal_travel
        LearningGoal.CONVERSATION -> R.string.onboarding_about_goal_conversation
        LearningGoal.OTHER -> R.string.onboarding_about_goal_other
    }

@StringRes
private fun PracticePeriod.labelRes(): Int =
    when (this) {
        PracticePeriod.MORNING -> R.string.onboarding_about_time_morning
        PracticePeriod.AFTERNOON -> R.string.onboarding_about_time_afternoon
        PracticePeriod.EVENING -> R.string.onboarding_about_time_evening
        PracticePeriod.VARIES -> R.string.onboarding_about_time_varies
    }

/** "Pular": 12 dp dos lados; o alvo sai 12 dp para dentro da margem para o texto ficar nos 24 dp. */
private val HEADER_SKIP_INSET = MoonglishSpacing.sm + MoonglishSpacing.xs
private val HEADER_SKIP_PADDING = PaddingValues(horizontal = HEADER_SKIP_INSET)

@Preview(name = "S-44 pergunta 1")
@Preview(name = "S-44 pergunta 1 escuro", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "S-44 fonte grande", fontScale = 2f)
@Composable
private fun AboutYouGoalPreview() {
    MoonglishTheme {
        AboutYouScreen(
            state = OnboardingUiState.AboutYou(goals = setOf(LearningGoal.WORK)),
            onToggleGoal = {},
            onSelectPeriod = {},
            onContinue = {},
            onSkip = {},
            onBack = {},
            reducedMotion = true,
        )
    }
}

@Preview(name = "S-44 pergunta 2")
@Composable
private fun AboutYouTimePreview() {
    MoonglishTheme {
        AboutYouScreen(
            state = OnboardingUiState.AboutYou(question = AboutYouQuestion.TIME),
            onToggleGoal = {},
            onSelectPeriod = {},
            onContinue = {},
            onSkip = {},
            onBack = {},
            reducedMotion = true,
        )
    }
}
