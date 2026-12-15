package com.moonglish.app.feature.account

import android.content.res.Configuration
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.reminder.NotificationsValue
import com.moonglish.app.feature.reminder.ReminderTestTags
import com.moonglish.app.feature.reminder.notificationsValueText
import com.moonglish.app.navigation.TopLevelDestination
import kotlinx.coroutines.launch

/** Tags estáveis da Meta diária em Conta. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object AccountGoalTestTags {
    /** A linha "Meta diária", que abre o sheet. */
    const val GOAL_ROW = "account_daily_goal"
    const val GOAL_SHEET = "account_daily_goal_sheet"

    /** A opção de [goal] lições no sheet. */
    fun option(goal: Int): String = "account_daily_goal_option_$goal"
}

/**
 * S-08 Conta (estados.md do Progresso diário, seção 10; Q8; telas da loja, estados.md seção 4): o título, o grupo
 * "Prática diária" no topo com a "Meta diária", o grupo "Privacidade e dados" (S-22 dentro da Conta, P2 A) e o grupo
 * "Ajuda e informações" com "Ajuda" ([onOpenHelp], S-23) e "Sobre" ([onOpenAbout], S-25) e, no fim, "Excluir conta e
 * dados" num grupo só dela ([onOpenDeleteAccount], S-27), no mesmo estilo das outras linhas (`on-surface`): fácil de
 * achar, sem parecer alarme. O pedido de cópia ou correção dos dados ([onOpenDataRequest]) abre a S-24 com Meus dados.
 * O aviso "Conta chega em breve" saiu (P5 A). "Notificações" (ticket 04 do Progresso
 * diário) mostra o estado do lembrete ([notifications]) e abre a S-20 ([onOpenNotifications]).
 *
 * Sem [onOpenPrivacyPolicy] (endereço `null` na configuração, P-D2), a linha da Política some. Sem carregando, erro
 * nem offline nos itens novos: as telas de destino tratam a falta de rede.
 *
 * A Meta diária mostra o valor guardado no aparelho (aluno novo: 3); a linha abre um sheet com as 3
 * opções, e tocar numa aplica na hora e fecha ([onDailyGoalChange]), sem confirmação. Sem carregando nem
 * erro: a meta vale no aparelho e vai ao servidor em segundo plano.
 */
@Composable
fun AccountScreen(
    dailyGoal: Int,
    onDailyGoalChange: (Int) -> Unit,
    analyticsEnabled: Boolean,
    onAnalyticsToggle: (Boolean) -> Unit,
    onOpenPrivacyPolicy: (() -> Unit)?,
    modifier: Modifier = Modifier,
    notifications: NotificationsValue = NotificationsValue.Off,
    onOpenNotifications: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenDeleteAccount: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenDataRequest: () -> Unit = {},
) {
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MoonglishSpacing.md),
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Text(
            text = stringResource(TopLevelDestination.ACCOUNT.labelRes),
            style = MoonglishTypography.screenTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier
                    .padding(top = MoonglishSpacing.md, bottom = MoonglishSpacing.xs)
                    .semantics { heading() },
        )
        DailyPracticeSection(
            dailyGoal = dailyGoal,
            onOpenGoal = { sheetOpen = true },
            notifications = notifications,
            onOpenNotifications = onOpenNotifications,
        )
        AccountPrivacySection(
            analyticsEnabled = analyticsEnabled,
            onAnalyticsToggle = onAnalyticsToggle,
            onOpenPrivacyPolicy = onOpenPrivacyPolicy,
            onOpenDataRequest = onOpenDataRequest,
        )
        AccountInfoSection(onOpenHelp = onOpenHelp, onOpenAbout = onOpenAbout)
        AccountDeleteSection(onOpenDeleteAccount = onOpenDeleteAccount)
        Spacer(Modifier.height(MoonglishSpacing.md))
    }
    if (sheetOpen) {
        DailyGoalSheet(
            selected = dailyGoal,
            onSelect = onDailyGoalChange,
            onDismiss = { sheetOpen = false },
        )
    }
}

/** Grupo "Ajuda e informações" (telas da loja, estados.md seção 4): "Ajuda" (S-23) e, depois, "Sobre" (S-25). */
@Composable
private fun AccountInfoSection(
    onOpenHelp: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    SettingsGroup(header = stringResource(R.string.account_info_section)) {
        SettingsRow(
            title = stringResource(R.string.account_help_title),
            supporting = stringResource(R.string.account_help_body),
            trailing = SettingsRowTrailing.CHEVRON,
            onClick = onOpenHelp,
            modifier = Modifier.testTag(AccountTestTags.HELP),
        )
        SettingsDivider()
        SettingsRow(
            title = stringResource(R.string.account_about_title),
            supporting = stringResource(R.string.account_about_body),
            trailing = SettingsRowTrailing.CHEVRON,
            onClick = onOpenAbout,
            modifier = Modifier.testTag(AccountTestTags.ABOUT),
        )
    }
}

/** Grupo sem cabeçalho no fim da Conta (telas da loja, estados.md seção 4): só "Excluir conta e dados", que abre a S-27. */
@Composable
private fun AccountDeleteSection(onOpenDeleteAccount: () -> Unit) {
    SettingsGroup(header = null) {
        SettingsRow(
            title = stringResource(R.string.account_delete_title),
            supporting = stringResource(R.string.account_delete_body),
            trailing = SettingsRowTrailing.CHEVRON,
            onClick = onOpenDeleteAccount,
            modifier = Modifier.testTag(AccountTestTags.DELETE),
        )
    }
}

/**
 * Grupo "Prática diária": a linha "Meta diária" e a linha "Notificações" (ticket 04), cada uma com o valor
 * embaixo do rótulo (que cabe com fonte grande). "Notificações" diz o estado do lembrete ("Desligadas",
 * "Lembrete às 19:30" ou "Bloqueadas no celular") e abre a S-20.
 */
@Composable
private fun DailyPracticeSection(
    dailyGoal: Int,
    onOpenGoal: () -> Unit,
    notifications: NotificationsValue,
    onOpenNotifications: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.account_practice_section),
            style = MoonglishTypography.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier
                    .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm)
                    .semantics { heading() },
        )
        Column(modifier = Modifier.fillMaxWidth().clip(MoonglishShapes.medium)) {
            ListItem(
                headlineContent = {
                    Text(text = stringResource(R.string.account_goal_title), style = MoonglishTypography.itemTitle)
                },
                supportingContent = {
                    Text(
                        text = pluralStringResource(R.plurals.account_goal_value, dailyGoal, dailyGoal),
                        style = MoonglishTypography.supporting,
                    )
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = MoonglishSize.touchMin)
                        .clickable(role = Role.Button, onClick = onOpenGoal)
                        .testTag(AccountGoalTestTags.GOAL_ROW),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            ListItem(
                headlineContent = {
                    Text(text = stringResource(R.string.account_notifications_title), style = MoonglishTypography.itemTitle)
                },
                supportingContent = {
                    Text(text = notificationsValueText(notifications), style = MoonglishTypography.supporting)
                },
                trailingContent = {
                    Icon(painter = painterResource(R.drawable.ic_chevron_right), contentDescription = null)
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = MoonglishSize.touchMin)
                        .clickable(role = Role.Button, onClick = onOpenNotifications)
                        .testTag(ReminderTestTags.ACCOUNT_ROW),
            )
        }
    }
}

/**
 * Sheet "Meta diária": o título, o apoio e as 3 opções como botões de opção num grupo; tocar numa aplica e
 * fecha. Leitor de tela: "3 lições por dia, botão de opção, selecionado".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DailyGoalSheet(
    selected: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        // O sheet abre numa janela própria e não herda o `testTagsAsResourceId` da casca.
        modifier =
            Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(AccountGoalTestTags.GOAL_SHEET),
    ) {
        DailyGoalSheetContent(
            selected = selected,
            onSelect = { goal ->
                onSelect(goal)
                scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
            },
        )
    }
}

@Composable
internal fun DailyGoalSheetContent(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.account_goal_sheet_title)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = MoonglishSpacing.md)
                .semantics { paneTitle = title },
    ) {
        Text(
            text = title,
            style = MoonglishTypography.sectionTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier
                    .padding(horizontal = MoonglishSpacing.lg)
                    .semantics { heading() },
        )
        Text(
            text = stringResource(R.string.account_goal_help),
            style = MoonglishTypography.supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.sm),
        )
        Column(Modifier.selectableGroup()) {
            DailyGoalRules.GOAL_OPTIONS.forEach { goal ->
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = MoonglishSize.touchMin)
                            .selectable(selected = goal == selected, role = Role.RadioButton, onClick = { onSelect(goal) })
                            .padding(horizontal = MoonglishSpacing.lg)
                            .testTag(AccountGoalTestTags.option(goal)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
                ) {
                    RadioButton(selected = goal == selected, onClick = null)
                    Text(
                        text = pluralStringResource(R.plurals.account_goal_value, goal, goal),
                        style = MoonglishTypography.body,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Preview(name = "Conta, claro", showBackground = true)
@Preview(name = "Conta, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Conta, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun AccountScreenPreview() {
    MoonglishTheme {
        Surface {
            AccountScreen(
                dailyGoal = DailyGoalRules.DEFAULT_GOAL,
                onDailyGoalChange = {},
                analyticsEnabled = false,
                onAnalyticsToggle = {},
                onOpenPrivacyPolicy = {},
            )
        }
    }
}

@Preview(name = "Meta diária, sheet", showBackground = true)
@Preview(name = "Meta diária, sheet, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Meta diária, sheet, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun DailyGoalSheetPreview() {
    MoonglishTheme {
        Surface { Box { DailyGoalSheetContent(selected = 2, onSelect = {}) } }
    }
}
