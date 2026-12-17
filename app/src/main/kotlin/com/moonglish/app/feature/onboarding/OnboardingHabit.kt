package com.moonglish.app.feature.onboarding

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moonglish.app.R
import com.moonglish.app.data.onboarding.PracticePeriod
import com.moonglish.app.data.reminder.ReminderSource
import com.moonglish.app.designsystem.component.Symbol
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.reminder.NotificationPermissionRequester
import com.moonglish.app.feature.reminder.ReminderSheet
import com.moonglish.app.feature.reminder.ReminderViewModel
import com.moonglish.app.feature.reminder.openNotificationSettings
import com.moonglish.app.feature.reminder.rememberNotificationPermissionRequester
import com.moonglish.app.feature.reminder.rememberNotificationRationale
import com.moonglish.app.feature.today.requestFocusAfterFrame
import com.moonglish.app.feature.widget.AddWidgetSheet
import com.moonglish.app.feature.widget.AddWidgetViewModel
import com.moonglish.app.feature.widget.WidgetOrigin
import com.moonglish.app.feature.widget.WidgetPreviewStage
import com.moonglish.app.widget.WidgetSize
import com.moonglish.app.widget.WidgetState
import kotlinx.coroutines.launch
import java.time.LocalTime

/** Tags da S-43. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object OnboardingHabitTestTags {
    const val SCREEN = "habit_screen"
    const val TITLE = "habit_title"
    const val PREVIEW = "habit_preview"
    const val ADD_WIDGET = "habit_add_widget"
    const val WIDGET_DONE = "habit_widget_done"
    const val ENABLE_REMINDER = "habit_enable_reminder"
    const val REMINDER_DONE = "habit_reminder_done"

    /** "Agora não", que vira "Continuar" depois de um dos dois. */
    const val NEXT = "habit_next"
}

/** As duas folhas que a S-43 abre por cima dela: a S-42 (widget) e a S-21 (lembrete). */
enum class HabitSlot {
    WIDGET,
    REMINDER,
}

/**
 * O horário sugerido na S-21 aberta pela S-43 (spec H5, último critério): manhã 08:00, tarde 13:00, noite 20:00. Com
 * "varia" ou sem resposta, `null`: a S-21 abre com o horário padrão de hoje (o guardado, o sugerido pela 2ª conclusão
 * ou o de agora arredondado).
 */
object SuggestedReminderTime {
    fun forPeriod(period: PracticePeriod?): LocalTime? = period?.suggestedReminderTime
}

/**
 * O que a S-43 recebe do app para as folhas: qual está aberta por cima dela ([open]) e o que os botões "Adicionar
 * widget" e "Ativar lembrete" fazem. No app, [OnboardingHabitHost]; sem ele (prévias e testes da tela), os botões só
 * avisam as [OnboardingActions].
 */
@Immutable
data class OnboardingHabitSheets(
    val open: HabitSlot? = null,
    val onAddWidget: () -> Unit = {},
    val onEnableReminder: () -> Unit = {},
) {
    companion object {
        fun from(actions: OnboardingActions): OnboardingHabitSheets =
            OnboardingHabitSheets(
                onAddWidget = { actions.onHabitAddWidget(hadWidget = false) },
                onEnableReminder = actions::onHabitEnableReminder,
            )
    }
}

/**
 * As folhas da S-43 no app ([content] recebe o [OnboardingHabitSheets] para a tela): a S-42 pelo [addWidgetViewModel]
 * e a S-21 pelo [reminderViewModel], os mesmos da casca (escopo da Activity), sem mudar o comportamento delas.
 *
 * - "Adicionar widget" abre a S-42 com a origem do onboarding. A confirmação do sistema, ou o widget visto na tela
 *   depois dela (passo a passo da launcher), marca a S-43 ([OnboardingActions.onHabitWidgetPinned],
 *   [OnboardingActions.onHabitWidgetsOnScreen]).
 * - "Ativar lembrete" abre a S-21 com o horário sugerido pela S-44 ([OnboardingUiState.Habit.suggestedReminderTime];
 *   sem ele, o padrão de hoje). O pedido da POST_NOTIFICATIONS sai só depois do toque em "Ativar lembrete" na S-21. O
 *   lembrete ligado marca a S-43 ([OnboardingActions.onHabitReminderEnabled]): a marca é a confirmação, no lugar do
 *   aviso curto da casca. Se o sistema recusar o agendamento, o aviso curto de erro de sempre, em [snackbarHostState].
 * - Na volta ao app (ajustes do sistema, launcher), a permissão e os widgets são lidos de novo.
 *
 * Fora da S-43, nada disto age: em Hoje, quem cuida das folhas é a casca.
 */
@Composable
fun OnboardingHabitHost(
    state: OnboardingUiState,
    actions: OnboardingActions,
    snackbarHostState: SnackbarHostState,
    reminderViewModel: ReminderViewModel = viewModel(factory = ReminderViewModel.Factory),
    addWidgetViewModel: AddWidgetViewModel = viewModel(factory = AddWidgetViewModel.Factory),
    notificationRationale: () -> Boolean = rememberNotificationRationale(),
    notificationPermission: NotificationPermissionRequester =
        rememberNotificationPermissionRequester(onResult = { granted ->
            reminderViewModel.onPermissionResult(granted, notificationRationale())
        }),
    openSettings: () -> Unit = rememberSettingsOpener(),
    content: @Composable (OnboardingHabitSheets) -> Unit,
) {
    val habit = state as? OnboardingUiState.Habit
    val onHabit = habit != null
    val reminderState by reminderViewModel.uiState.collectAsStateWithLifecycle()
    val widgetState by addWidgetViewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val scheduleErrorMessage = stringResource(R.string.notifications_schedule_error)

    LaunchedEffect(onHabit, reminderState.permissionRequest) {
        if (onHabit && reminderState.permissionRequest) {
            reminderViewModel.onPermissionRequestLaunched()
            notificationPermission.request()
        }
    }
    LaunchedEffect(onHabit, reminderState.confirmation) {
        if (onHabit && reminderState.confirmation != null) {
            actions.onHabitReminderEnabled()
            reminderViewModel.onConfirmationShown()
        }
    }
    LaunchedEffect(onHabit, reminderState.scheduleError) {
        if (onHabit && reminderState.scheduleError) {
            scope.launch { snackbarHostState.showSnackbar(scheduleErrorMessage) }
            reminderViewModel.onScheduleErrorShown()
        }
    }
    val pinned = widgetState.sheet?.takeIf { it.origin == WidgetOrigin.ONBOARDING }?.added
    LaunchedEffect(onHabit, pinned) { if (onHabit && pinned != null) actions.onHabitWidgetPinned() }
    LaunchedEffect(onHabit, widgetState.hasWidget) { if (onHabit) actions.onHabitWidgetsOnScreen(widgetState.hasWidget) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (onHabit) {
            reminderViewModel.refresh(notificationRationale())
            addWidgetViewModel.refresh()
        }
    }

    val open =
        when {
            !onHabit -> null
            widgetState.sheet != null -> HabitSlot.WIDGET
            reminderState.sheet != null -> HabitSlot.REMINDER
            else -> null
        }
    val suggested = habit?.suggestedReminderTime
    val hasWidget = widgetState.hasWidget
    val sheets =
        remember(open, suggested, hasWidget, actions, reminderViewModel, addWidgetViewModel) {
            OnboardingHabitSheets(
                open = open,
                onAddWidget = {
                    actions.onHabitAddWidget(hadWidget = hasWidget)
                    addWidgetViewModel.openSheet(WidgetOrigin.ONBOARDING)
                },
                onEnableReminder = {
                    actions.onHabitEnableReminder()
                    reminderViewModel.openSheet(ReminderSource.ONBOARDING, suggested)
                },
            )
        }
    content(sheets)

    if (!onHabit) return
    reminderState.sheet?.let { sheet ->
        ReminderSheet(
            sheet = sheet,
            onEnable = reminderViewModel::onSheetEnable,
            onDismiss = reminderViewModel::onSheetDismiss,
            onOpenSettings = openSettings,
        )
    }
    widgetState.sheet?.let { sheet ->
        AddWidgetSheet(
            sheet = sheet,
            hasWidget = widgetState.hasWidget,
            onAdd = addWidgetViewModel::onAdd,
            onDismiss = addWidgetViewModel::onSheetDismiss,
        )
    }
}

/** Abre as notificações do app nos ajustes do celular (S-38), do aviso de bloqueado da S-21. */
@Composable
private fun rememberSettingsOpener(): () -> Unit {
    val context = LocalContext.current
    return remember(context) { { openNotificationSettings(context) } }
}

/**
 * S-43 Seu treino à vista (hub docs/design/onboarding/estados.md, seção 6; spec H3), depois da meta gravada na S-04.
 *
 * - O título (cabeçalho e primeiro foco), o Lumi neutro com o balão ao lado ([HabitLumi]: assenta ao chegar e pisca),
 *   o apoio, o rótulo e a prévia do widget pequeno com 0 e a meta escolhida, no palco `primary-container` (o desenho
 *   em Compose da S-42), um elemento só para o leitor de tela.
 * - No fim da coluna, que rola inteira (a 200%, tudo continua alcançável), os três botões tonais de mesmo peso:
 *   "Adicionar widget", "Ativar lembrete" e "Agora não". O que foi feito vira a marca no lugar do botão (certo em
 *   `success` e o texto), anunciada de forma educada; "Agora não" vira "Continuar". Os dois levam à S-45, e o leitor de
 *   tela diz para onde (`onboarding_habit_next_click_label`).
 * - Com uma folha aberta por cima ([openSheet]), a marca dela espera a folha fechar; na volta, o foco vai ao item que
 *   abriu a folha (o botão ou a marca) e o piscar do Lumi recomeça a contar. Recusa não marca nem mostra erro.
 * - Sem voltar próprio: o voltar do sistema fecha o app, como na S-04 (a meta já gravada não volta).
 */
@Composable
fun OnboardingHabitScreen(
    state: OnboardingUiState.Habit,
    openSheet: HabitSlot?,
    onAddWidget: () -> Unit,
    onEnableReminder: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val lumiSize = onboardingLumiSize(largeFont)
    // O Lumi assenta uma vez, ao chegar da S-04; a tela recriada mostra o neutro parado.
    var arrived by rememberSaveable { mutableStateOf(false) }
    val play = remember { !arrived }
    LaunchedEffect(Unit) { arrived = true }
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(titleFocus) { titleFocus.requestFocusAfterFrame() }
    val widgetFocus = remember { FocusRequester() }
    val reminderFocus = remember { FocusRequester() }
    var lastOpen by remember { mutableStateOf(openSheet) }
    var blinkKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(openSheet) {
        val closed = lastOpen
        lastOpen = openSheet
        if (openSheet == null && closed != null) {
            blinkKey++
            (if (closed == HabitSlot.WIDGET) widgetFocus else reminderFocus).requestFocusAfterFrame()
        }
    }
    val widgetShown = state.widgetDone && openSheet != HabitSlot.WIDGET
    val reminderShown = state.reminderDone && openSheet != HabitSlot.REMINDER
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .testTag(OnboardingHabitTestTags.SCREEN),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    // Com a fonte padrão, os botões ficam no pé da tela (zona do polegar); quando não cabe, tudo rola.
                    .heightIn(min = maxHeight)
                    .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            Text(
                text = stringResource(R.string.onboarding_habit_title),
                style = MoonglishTypography.screenTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(titleFocus)
                        .focusable()
                        .semantics { heading() }
                        .testTag(OnboardingHabitTestTags.TITLE),
            )
            AdaptiveLumiRow(
                lumiSize = lumiSize,
                lumi = { HabitLumi(size = lumiSize, play = play, reducedMotion = reducedMotion, blinkKey = blinkKey) },
            ) { stacked ->
                SpeechBalloon(
                    text = stringResource(R.string.onboarding_habit_bubble),
                    lumiSize = lumiSize,
                    tag = OnboardingLumiTestTags.HABIT_BALLOON,
                    stacked = stacked,
                )
            }
            Text(
                text = stringResource(R.string.onboarding_habit_body),
                style = MoonglishTypography.supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                Text(
                    text = stringResource(R.string.onboarding_habit_preview_label),
                    style = MoonglishTypography.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
                WidgetPreviewStage(
                    size = WidgetSize.SMALL,
                    state = WidgetState.Goal(done = 0, goal = state.goal, met = false),
                    a11yTemplate = R.string.onboarding_habit_preview_a11y,
                    modifier = Modifier.testTag(OnboardingHabitTestTags.PREVIEW),
                )
            }
            Spacer(Modifier.weight(1f))
            Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                HabitChoice(
                    text = stringResource(R.string.onboarding_habit_add_widget),
                    done = widgetShown,
                    doneText = stringResource(R.string.onboarding_habit_widget_done),
                    doneA11y = stringResource(R.string.onboarding_habit_widget_done_a11y),
                    onClick = onAddWidget,
                    focusRequester = widgetFocus,
                    tag = OnboardingHabitTestTags.ADD_WIDGET,
                    doneTag = OnboardingHabitTestTags.WIDGET_DONE,
                    reducedMotion = reducedMotion,
                )
                HabitChoice(
                    text = stringResource(R.string.onboarding_habit_enable_reminder),
                    done = reminderShown,
                    doneText = stringResource(R.string.onboarding_habit_reminder_done),
                    doneA11y = stringResource(R.string.onboarding_habit_reminder_done_a11y),
                    onClick = onEnableReminder,
                    focusRequester = reminderFocus,
                    tag = OnboardingHabitTestTags.ENABLE_REMINDER,
                    doneTag = OnboardingHabitTestTags.REMINDER_DONE,
                    reducedMotion = reducedMotion,
                )
                val nextLabel = stringResource(R.string.onboarding_habit_next_click_label)
                HabitButton(
                    text =
                        stringResource(
                            if (widgetShown ||
                                reminderShown
                            ) {
                                R.string.onboarding_habit_continue
                            } else {
                                R.string.onboarding_habit_skip
                            },
                        ),
                    onClick = onNext,
                    modifier =
                        Modifier
                            .semantics {
                                onClick(label = nextLabel) {
                                    onNext()
                                    true
                                }
                            }.testTag(OnboardingHabitTestTags.NEXT),
                )
            }
        }
    }
}

/**
 * "Adicionar widget" ou "Ativar lembrete" e, depois de feito ([done]), a marca no mesmo lugar: o certo de 24 dp em
 * `success`, 8 dp e o texto `label` em `on-surface`, centrados, com 48 dp de altura, sem face e sem toque. É o mesmo nó
 * nos dois estados (como o estado feito do botão principal): a marca, lida como [doneA11y], é anunciada de forma
 * educada e entra por esmaecimento de 200 ms (com "Remover animações", direto). O [focusRequester] fica no botão ou na
 * marca, para o foco voltar a ela quando a folha fecha.
 */
@Composable
private fun HabitChoice(
    text: String,
    done: Boolean,
    doneText: String,
    doneA11y: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester,
    tag: String,
    doneTag: String,
    reducedMotion: Boolean,
) {
    Box(
        modifier =
            Modifier.fillMaxWidth().then(
                if (done) {
                    // A tag antes do clearAndSetSemantics: depois dele, ela seria apagada junto.
                    Modifier
                        .testTag(doneTag)
                        .focusRequester(focusRequester)
                        .focusable()
                        .clearAndSetSemantics {
                            contentDescription = doneA11y
                            liveRegion = LiveRegionMode.Polite
                        }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (done) {
            HabitMark(text = doneText, reducedMotion = reducedMotion)
        } else {
            HabitButton(text = text, onClick = onClick, modifier = Modifier.focusRequester(focusRequester).testTag(tag))
        }
    }
}

/** O botão tonal da S-43 (`primary-container` com `on-primary-container`): largura toda, 48 dp de altura, pílula. */
@Composable
private fun HabitButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = MoonglishSize.touchMin)) {
        Text(text = text, style = MoonglishTypography.label, textAlign = TextAlign.Center)
    }
}

@Composable
private fun HabitMark(
    text: String,
    reducedMotion: Boolean,
) {
    val alpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(alpha) { alpha.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter)) }
    Row(
        modifier =
            Modifier
                .heightIn(min = MoonglishSize.touchMin)
                .graphicsLayer { this.alpha = alpha.value },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm, Alignment.CenterHorizontally),
    ) {
        Symbol(icon = R.drawable.ic_check, tint = MoonglishTheme.extendedColors.success, size = MoonglishSize.icon)
        Text(
            text = text,
            style = MoonglishTypography.label,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Preview(name = "S-43, nada feito, claro", heightDp = 800)
@Preview(name = "S-43, nada feito, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, heightDp = 800)
@Preview(name = "S-43, nada feito, fonte 200%", fontScale = 2f, heightDp = 800)
@Composable
private fun OnboardingHabitNothingPreview() {
    MoonglishTheme {
        OnboardingHabitScreen(
            state = OnboardingUiState.Habit(goal = 2),
            openSheet = null,
            onAddWidget = {},
            onEnableReminder = {},
            onNext = {},
            reducedMotion = true,
        )
    }
}

@Preview(name = "S-43, os dois, claro", heightDp = 800)
@Preview(name = "S-43, os dois, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, heightDp = 800)
@Composable
private fun OnboardingHabitBothPreview() {
    MoonglishTheme {
        OnboardingHabitScreen(
            state = OnboardingUiState.Habit(goal = 3, widgetDone = true, reminderDone = true),
            openSheet = null,
            onAddWidget = {},
            onEnableReminder = {},
            onNext = {},
            reducedMotion = true,
        )
    }
}
