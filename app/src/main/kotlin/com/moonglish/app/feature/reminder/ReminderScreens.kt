package com.moonglish.app.feature.reminder

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.app.ActivityCompat
import com.moonglish.app.R
import com.moonglish.app.data.reminder.ReminderSource
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.today.LARGE_FONT_SCALE
import com.moonglish.app.feature.today.requestFocusAfterFrame
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Tags estáveis do lembrete. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object ReminderTestTags {
    /** O card "Ativar lembrete" (S-11 e oferta única da página da meta). */
    const val CARD = "reminder_card"
    const val CARD_ENABLE = "reminder_card_enable"
    const val CARD_LATER = "reminder_card_later"

    /** S-21. */
    const val SHEET = "reminder_sheet"
    const val SHEET_TITLE = "reminder_sheet_title"
    const val SHEET_TIME = "reminder_sheet_time"
    const val SHEET_ENABLE = "reminder_sheet_enable"
    const val SHEET_LATER = "reminder_sheet_later"

    /** O aviso de bloqueado (S-21 depois da recusa e S-20). */
    const val BLOCKED = "reminder_blocked"
    const val OPEN_SETTINGS = "reminder_open_settings"

    /** S-20. */
    const val NOTIFICATIONS = "notifications_screen"
    const val NOTIFICATIONS_BACK = "notifications_back"
    const val TOGGLE = "notifications_reminder_toggle"
    const val TIME_ROW = "notifications_time_row"
    const val DELAY_NOTE = "notifications_delay_note"
    const val TIME_DIALOG = "notifications_time_dialog"
    const val TIME_SAVE = "notifications_time_save"
    const val TIME_MODE = "notifications_time_mode"

    /** A linha "Notificações" da Conta. */
    const val ACCOUNT_ROW = "account_notifications"
}

/**
 * O card do lembrete numa tela: a hora sugerida e as ações. [onShown] avisa que a oferta única apareceu na
 * página "Meta do dia cumprida" (no card da S-11, nada).
 */
data class ReminderCardSlot(
    val time: LocalTime,
    val onEnable: () -> Unit,
    val onLater: () -> Unit,
    val onShown: () -> Unit = {},
    val onLeave: () -> Unit = {},
)

/**
 * O card saiu da tela: chama [onLeave] (L28: sair da S-11 sem responder é recusa). Recriar a tela por
 * mudança de configuração (tema, fonte, idioma) não é sair.
 */
@Composable
fun ReminderCardLeaveEffect(onLeave: () -> Unit) {
    val activity = LocalActivity.current
    val latest by rememberUpdatedState(onLeave)
    DisposableEffect(Unit) {
        onDispose { if (activity?.isChangingConfigurations != true) latest() }
    }
}

/** O horário no formato do celular (24 h ou 12 h). */
fun formatReminderTime(
    context: Context,
    time: LocalTime,
): String {
    val locale = context.resources.configuration.locales[0]
    val skeleton = if (DateFormat.is24HourFormat(context)) "Hm" else "hm"
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(time)
}

@Composable
private fun reminderTime(time: LocalTime): String {
    val context = LocalContext.current
    return remember(context, time) { formatReminderTime(context, time) }
}

/** Abre as notificações do app nos ajustes do celular (S-38); sem essa tela, os ajustes do app. */
fun openNotificationSettings(context: Context) {
    val notifications =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(notifications)
    } catch (missing: ActivityNotFoundException) {
        val details =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(details)
        } catch (alsoMissing: ActivityNotFoundException) {
            // Sem tela de ajustes: o aviso continua na tela com o que fazer.
        }
    }
}

/** Pede a POST_NOTIFICATIONS ao sistema (S-30). Nos testes, um falso que responde na hora. */
fun interface NotificationPermissionRequester {
    fun request()
}

/** O pedido real, pela API de resultado da Activity; a resposta vai a [onResult]. */
@Composable
fun rememberNotificationPermissionRequester(onResult: (Boolean) -> Unit): NotificationPermissionRequester {
    val latest by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> latest(granted) }
    return remember(launcher) { NotificationPermissionRequester { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) } }
}

/**
 * Se o sistema ainda mostra o pedido de POST_NOTIFICATIONS num novo toque: depois de 1 recusa, sim; depois
 * de 2, não (estados.md seção 12). Lido na tela, que é quem tem a Activity.
 */
@Composable
fun rememberNotificationRationale(): () -> Boolean {
    val activity = LocalActivity.current
    return remember(activity) {
        {
            activity != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/**
 * Card "Ativar lembrete" (estados.md seção 7): `OutlinedCard` com o sino e "Lembrete diário", o apoio com
 * a hora sugerida, "Ativar lembrete" (`FilledTonalButton`) e "Agora não" (`TextButton`) lado a lado quando
 * cabem, senão em duas linhas; com fonte grande, um embaixo do outro na largura toda. Agrupado para o leitor
 * de tela, com o título como cabeçalho.
 */
@Composable
fun ReminderOfferCard(
    slot: ReminderCardSlot,
    modifier: Modifier = Modifier,
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    OutlinedCard(
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MoonglishShapes.medium,
        modifier =
            modifier
                .fillMaxWidth()
                .semantics { isTraversalGroup = true }
                .testTag(ReminderTestTags.CARD),
    ) {
        Column(
            modifier = Modifier.padding(MoonglishSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_notifications),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.done_reminder_title),
                    style = MoonglishTypography.itemTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Text(
                text = stringResource(R.string.done_reminder_body, reminderTime(slot.time)),
                style = MoonglishTypography.supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val enable: @Composable (Modifier) -> Unit = { buttonModifier ->
                FilledTonalButton(
                    onClick = slot.onEnable,
                    modifier = buttonModifier.heightIn(min = MoonglishSize.touchMin).testTag(ReminderTestTags.CARD_ENABLE),
                ) { Text(text = stringResource(R.string.done_reminder_enable), style = MoonglishTypography.label) }
            }
            val later: @Composable (Modifier) -> Unit = { buttonModifier ->
                TextButton(
                    colors = MoonglishComponentDefaults.textButtonColors(),
                    onClick = slot.onLater,
                    modifier = buttonModifier.heightIn(min = MoonglishSize.touchMin).testTag(ReminderTestTags.CARD_LATER),
                ) { Text(text = stringResource(R.string.done_reminder_later), style = MoonglishTypography.label) }
            }
            if (largeFont) {
                Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
                    enable(Modifier.fillMaxWidth())
                    later(Modifier.fillMaxWidth())
                }
            } else {
                // Lado a lado quando cabem; com fonte maior numa tela estreita, "Agora não" desce para a linha de
                // baixo em vez de espremer os dois (revisão do 04f).
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
                ) {
                    enable(Modifier)
                    later(Modifier)
                }
            }
        }
    }
}

/**
 * A oferta única na página "Meta do dia cumprida", sobre o fundo escuro do feed: o mesmo card, no tema do
 * sistema (como o protótipo). Avisa [ReminderCardSlot.onShown] quando aparece.
 */
@Composable
fun GoalPageReminderCard(
    slot: ReminderCardSlot,
    modifier: Modifier = Modifier,
) {
    MoonglishTheme(darkTheme = isSystemInDarkTheme()) {
        ReminderOfferCard(slot = slot, modifier = modifier)
    }
}

/**
 * Aviso de notificações bloqueadas (S-20 e S-21 depois da recusa): sem cor de erro, fundo [container] e o
 * ícone de alerta em `on-surface-variant` (não é erro do aluno). Lido primeiro e anunciado quando aparece.
 */
@Composable
private fun BlockedNotice(
    body: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(MoonglishShapes.medium)
                .background(container)
                .padding(MoonglishSpacing.md)
                .testTag(ReminderTestTags.BLOCKED),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Row(
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_state_error),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
                Text(
                    text = stringResource(R.string.notifications_blocked_title),
                    style = MoonglishTypography.itemTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(text = body, style = MoonglishTypography.body, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        action?.invoke()
    }
}

/** "Abrir ajustes" (S-38), com o alvo mínimo. */
@Composable
private fun OpenSettingsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = MoonglishSize.touchMin).testTag(ReminderTestTags.OPEN_SETTINGS),
    ) { Text(text = stringResource(R.string.notifications_open_settings), style = MoonglishTypography.label) }
}

/**
 * S-21 Ativar lembrete, Android (estados.md seção 12): `ModalBottomSheet` no tema do sistema, aberto já
 * expandido, com o título, o apoio, o `TimeInput` do M3 com a hora proposta, "Ativar lembrete" e "Agora
 * não". Arrastar, tocar fora, o voltar e "Agora não" fecham ([onDismiss]). Com a permissão negada, o
 * conteúdo troca pelo aviso de bloqueado com "Abrir ajustes" e "Agora não".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderSheet(
    sheet: ReminderSheetState,
    onEnable: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    MoonglishTheme(darkTheme = isSystemInDarkTheme()) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            // O sheet abre numa janela própria e não herda o `testTagsAsResourceId` da casca.
            modifier =
                Modifier
                    .semantics { testTagsAsResourceId = true }
                    .testTag(ReminderTestTags.SHEET),
        ) {
            ReminderSheetContent(
                sheet = sheet,
                onEnable = onEnable,
                onLater = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
                onOpenSettings = onOpenSettings,
            )
        }
    }
}

/** O conteúdo da S-21 sem o sheet, para prévias e testes. O foco vai para o título ao abrir. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderSheetContent(
    sheet: ReminderSheetState,
    onEnable: (LocalTime) -> Unit,
    onLater: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.reminder_title)
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(titleFocus) { titleFocus.requestFocusAfterFrame() }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = MoonglishSpacing.lg, end = MoonglishSpacing.lg, bottom = MoonglishSpacing.md)
                .semantics { paneTitle = title },
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
    ) {
        Text(
            text = title,
            style = MoonglishTypography.sectionTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier
                    .focusRequester(titleFocus)
                    .focusable()
                    .semantics { heading() }
                    .testTag(ReminderTestTags.SHEET_TITLE),
        )
        if (sheet.denied) {
            BlockedNotice(
                body = stringResource(R.string.reminder_denied_body),
                container = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            OpenSettingsButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth())
        } else {
            Text(
                text = stringResource(R.string.reminder_body),
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val context = LocalContext.current
            val picker = rememberTimePickerState(sheet.time.hour, sheet.time.minute, DateFormat.is24HourFormat(context))
            TimeInput(state = picker, modifier = Modifier.testTag(ReminderTestTags.SHEET_TIME))
            Button(
                onClick = { onEnable(LocalTime.of(picker.hour, picker.minute)) },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = MoonglishSize.touchMin)
                        .testTag(ReminderTestTags.SHEET_ENABLE),
            ) { Text(text = stringResource(R.string.reminder_enable), style = MoonglishTypography.label) }
        }
        TextButton(
            colors = MoonglishComponentDefaults.textButtonColors(),
            onClick = onLater,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = MoonglishSize.touchMin)
                    .testTag(ReminderTestTags.SHEET_LATER),
        ) { Text(text = stringResource(R.string.reminder_later), style = MoonglishTypography.label) }
    }
}

/**
 * S-20 Notificações (estados.md seção 11): barra com voltar e o título; o aviso de bloqueado com "Abrir
 * ajustes" quando o celular bloqueia; a linha "Lembrete diário" inteira alterna o interruptor
 * (indisponível com o bloqueio); com o lembrete ligado, "Horário" abre o seletor de hora do M3; e a nota do
 * atraso, de até 1 h com a economia de bateria (L29). Sem carregando nem erro de rede: tudo é do aparelho.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    state: ReminderUiState,
    onBack: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onTimeChange: (LocalTime) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var timeDialogOpen by rememberSaveable { mutableStateOf(false) }
    val on = state.enabled && !state.blocked
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    Column(modifier = modifier.fillMaxSize().testTag(ReminderTestTags.NOTIFICATIONS)) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.notifications_title),
                    style = MoonglishTypography.screenTitle,
                    modifier = Modifier.semantics { heading() },
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack, modifier = Modifier.testTag(ReminderTestTags.NOTIFICATIONS_BACK)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back),
                        contentDescription = stringResource(R.string.notifications_back_a11y),
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            if (state.blocked) {
                BlockedNotice(
                    body = stringResource(R.string.notifications_blocked_body),
                    action = { OpenSettingsButton(onClick = onOpenSettings) },
                )
            }
            Column(modifier = Modifier.fillMaxWidth().clip(MoonglishShapes.medium)) {
                val rowColors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ListItem(
                    headlineContent = {
                        Text(text = stringResource(R.string.notifications_reminder_title), style = MoonglishTypography.itemTitle)
                    },
                    supportingContent = {
                        Text(text = stringResource(R.string.notifications_reminder_body), style = MoonglishTypography.supporting)
                    },
                    trailingContent = {
                        Switch(
                            checked = on,
                            onCheckedChange = null,
                            enabled = !state.blocked,
                            thumbContent =
                                if (on) {
                                    {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_check),
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize),
                                        )
                                    }
                                } else {
                                    null
                                },
                        )
                    },
                    colors = rowColors,
                    modifier =
                        Modifier
                            .heightIn(min = MoonglishSize.touchMin)
                            .toggleable(value = on, enabled = !state.blocked, role = Role.Switch, onValueChange = onToggle)
                            .testTag(ReminderTestTags.TOGGLE),
                )
                val time = state.time
                if (on && time != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    val value: @Composable () -> Unit = {
                        Text(text = reminderTime(time), style = MoonglishTypography.body, color = MaterialTheme.colorScheme.onSurface)
                    }
                    ListItem(
                        headlineContent = {
                            Text(text = stringResource(R.string.notifications_time_title), style = MoonglishTypography.itemTitle)
                        },
                        // Com fonte grande, o horário desce para baixo do rótulo.
                        supportingContent = if (largeFont) value else null,
                        trailingContent = if (largeFont) null else value,
                        colors = rowColors,
                        modifier =
                            Modifier
                                .heightIn(min = MoonglishSize.touchMin)
                                .clickable(role = Role.Button) { timeDialogOpen = true }
                                .testTag(ReminderTestTags.TIME_ROW),
                    )
                }
            }
            if (!state.blocked) {
                Text(
                    text = stringResource(R.string.notifications_delay_note),
                    style = MoonglishTypography.supporting,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = MoonglishSpacing.md).testTag(ReminderTestTags.DELAY_NOTE),
                )
            }
        }
    }
    val time = state.time
    if (timeDialogOpen && time != null) {
        ReminderTimeDialog(
            initial = time,
            onConfirm = { chosen ->
                timeDialogOpen = false
                onTimeChange(chosen)
            },
            onDismiss = { timeDialogOpen = false },
        )
    }
}

/**
 * "Horário" da S-20: `TimePickerDialog` do M3 com o relógio (`TimePicker`) e o botão de trocar para a hora
 * digitada (`TimeInput`); com fonte grande, abre já na hora digitada, que cabe sem cortar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderTimeDialog(
    initial: LocalTime,
    onConfirm: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val picker = rememberTimePickerState(initial.hour, initial.minute, DateFormat.is24HourFormat(context))
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    var typing by rememberSaveable { mutableStateOf(largeFont) }
    TimePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                colors = MoonglishComponentDefaults.textButtonColors(),
                onClick = { onConfirm(LocalTime.of(picker.hour, picker.minute)) },
                modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(ReminderTestTags.TIME_SAVE),
            ) { Text(text = stringResource(R.string.notifications_time_save), style = MoonglishTypography.label) }
        },
        title = { Text(text = stringResource(R.string.notifications_time_dialog_title), style = MoonglishTypography.label) },
        modifier =
            Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(ReminderTestTags.TIME_DIALOG),
        modeToggleButton = {
            IconButton(onClick = { typing = !typing }, modifier = Modifier.testTag(ReminderTestTags.TIME_MODE)) {
                Icon(
                    painter = painterResource(if (typing) R.drawable.ic_schedule else R.drawable.ic_keyboard),
                    contentDescription =
                        stringResource(if (typing) R.string.notifications_time_mode_clock else R.string.notifications_time_mode_keyboard),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = MoonglishComponentDefaults.textButtonColors(),
                modifier = Modifier.heightIn(min = MoonglishSize.touchMin),
            ) {
                Text(text = stringResource(R.string.notifications_time_cancel), style = MoonglishTypography.label)
            }
        },
    ) {
        if (typing) TimeInput(state = picker) else TimePicker(state = picker)
    }
}

/** Valor da linha "Notificações" da Conta. */
@Composable
fun notificationsValueText(value: NotificationsValue): String =
    when (value) {
        NotificationsValue.Off -> stringResource(R.string.account_notifications_off)
        NotificationsValue.Blocked -> stringResource(R.string.account_notifications_blocked)
        is NotificationsValue.On -> stringResource(R.string.account_notifications_on, reminderTime(value.time))
    }

private val previewTime: LocalTime = LocalTime.of(19, 30)

@Preview(name = "Card do lembrete, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Card do lembrete, claro", showBackground = true)
@Preview(name = "Card do lembrete, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun ReminderOfferCardPreview() {
    MoonglishTheme {
        Surface { ReminderOfferCard(ReminderCardSlot(previewTime, onEnable = {}, onLater = {}), Modifier.padding(MoonglishSpacing.md)) }
    }
}

@Preview(name = "S-21, claro", showBackground = true)
@Preview(name = "S-21, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "S-21, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun ReminderSheetPreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            ReminderSheetContent(
                ReminderSheetState(ReminderSource.LESSON_CARD, previewTime),
                onEnable = {},
                onLater = {},
                onOpenSettings = {},
            )
        }
    }
}

@Preview(name = "S-21 negada, claro", showBackground = true)
@Preview(name = "S-21 negada, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun ReminderSheetDeniedPreview() {
    MoonglishTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            ReminderSheetContent(
                ReminderSheetState(ReminderSource.LESSON_CARD, previewTime, denied = true),
                onEnable = {},
                onLater = {},
                onOpenSettings = {},
            )
        }
    }
}

@Preview(name = "S-20 ligado, claro", showBackground = true)
@Preview(name = "S-20 ligado, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "S-20 ligado, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun NotificationsOnPreview() {
    MoonglishTheme {
        Surface {
            NotificationsScreen(
                ReminderUiState(enabled = true, time = previewTime),
                onBack = {},
                onToggle = {},
                onTimeChange = {},
                onOpenSettings = {},
            )
        }
    }
}

@Preview(name = "S-20 bloqueado, claro", showBackground = true)
@Preview(name = "S-20 bloqueado, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun NotificationsBlockedPreview() {
    MoonglishTheme {
        Surface {
            NotificationsScreen(ReminderUiState(blocked = true), onBack = {}, onToggle = {}, onTimeChange = {}, onOpenSettings = {})
        }
    }
}
