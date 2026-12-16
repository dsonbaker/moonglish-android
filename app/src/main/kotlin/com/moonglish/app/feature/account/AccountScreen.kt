package com.moonglish.app.feature.account

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.account.AvatarPhase
import com.moonglish.app.data.progress.DailyGoalRules
import com.moonglish.app.data.progress.ProgressTotals
import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.designsystem.component.ScreenTitle
import com.moonglish.app.designsystem.component.SettingsGroup
import com.moonglish.app.designsystem.component.SettingsRow
import com.moonglish.app.designsystem.component.SettingsRowTrailing
import com.moonglish.app.designsystem.component.withoutTop
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.progress.ProgressStaleNotice
import com.moonglish.app.feature.reminder.NotificationsValue
import com.moonglish.app.feature.reminder.ReminderTestTags
import com.moonglish.app.feature.reminder.notificationsValueText
import com.moonglish.app.feature.widget.AddWidgetTestTags
import com.moonglish.app.navigation.TopLevelDestination

/** Tags estáveis da Meta diária em Conta. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object AccountGoalTestTags {
    /** A linha "Meta diária", que abre o sheet. */
    const val GOAL_ROW = "account_daily_goal"
    const val GOAL_SHEET = "account_daily_goal_sheet"

    /** A opção de [goal] lições no sheet. */
    fun option(goal: Int): String = "account_daily_goal_option_$goal"
}

/**
 * S-08 Conta com rosto (componentes-cartao-e-abas, H3 e P1 a P7; conta/estados.md): o título "Conta" dentro da tela,
 * como no Progresso, logo abaixo da barra de status e rolando com o conteúdo (P7); o topo com o avatar de fase da lua
 * ([face]`.avatar`), "Aluno Moonglish" e "Plano grátis"; o cartão tocável dos 3 números da S-07, que abre o Progresso
 * ([onOpenProgress]); o cartão tocável da maior sequência, que abre a S-16
 * ([onOpenStreak]); e os ajustes de sempre, na mesma ordem e com os mesmos destinos, em lista segmentada com o disco do
 * ícone em cada linha (P6), sem divisória.
 *
 * O topo, o recorde e os ajustes vêm do aparelho e nunca esperam a rede. Só o cartão dos números depende dos totais do
 * servidor: esqueleto no carregando; sem internet ou com erro, a faixa da S-07 acima do cartão, com "Tentar de novo"
 * ([onRetryNumbers]) no erro. Tocar no avatar abre a folha "Escolha seu avatar"; escolher aplica na hora
 * ([onAvatarSelect]) e o foco volta ao avatar.
 *
 * Os ajustes (estados.md do Progresso diário, seção 10; telas da loja, estados.md seção 4): "Prática diária" com a Meta
 * diária (sheet com 3 opções que aplica na hora, [onDailyGoalChange]), "Notificações" (S-20, [onOpenNotifications]) e
 * "Widget na tela inicial" (spec adicionar-widget: abre a folha S-42, [onOpenWidget]; o apoio diz se já há widget na
 * tela, [widgetOnScreen]); "Aparência" com o "Tema" do app (spec tema-do-app: a opção atual, [theme], embaixo; a folha
 * "Tema do app" com 3 opções aplica na hora, [onThemeSelect], e o foco volta à linha);
 * "Privacidade e dados" (S-22, P2 A) com a Análise de uso, o pedido de cópia ou correção dos dados (S-24,
 * [onOpenDataRequest]) e a Política ([onOpenPrivacyPolicy]; sem ela, a linha some, P-D2); "Ajuda e informações" com
 * Ajuda (S-23, [onOpenHelp]) e Sobre (S-25, [onOpenAbout]); e, no fim, "Excluir conta e dados" (S-27,
 * [onOpenDeleteAccount]), com o mesmo disco das outras linhas, sem parecer alarme.
 */
@Composable
fun AccountScreen(
    dailyGoal: Int,
    onDailyGoalChange: (Int) -> Unit,
    analyticsEnabled: Boolean,
    onAnalyticsToggle: (Boolean) -> Unit,
    onOpenPrivacyPolicy: (() -> Unit)?,
    modifier: Modifier = Modifier,
    face: AccountUiState = AccountUiState(),
    onAvatarSelect: (AvatarPhase) -> Unit = {},
    onOpenProgress: () -> Unit = {},
    onOpenStreak: () -> Unit = {},
    onRetryNumbers: () -> Unit = {},
    notifications: NotificationsValue = NotificationsValue.Off,
    onOpenNotifications: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenDeleteAccount: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenDataRequest: () -> Unit = {},
    widgetOnScreen: Boolean = false,
    onOpenWidget: () -> Unit = {},
    theme: AppTheme = AppTheme.DEFAULT,
    onThemeSelect: (AppTheme) -> Unit = {},
) {
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var avatarSheetOpen by rememberSaveable { mutableStateOf(false) }
    var themeSheetOpen by rememberSaveable { mutableStateOf(false) }
    val avatarFocus = remember { FocusRequester() }
    val themeFocus = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    Scaffold(
        modifier =
            modifier
                .fillMaxSize()
                .testTag(AccountScreenTestTags.SCREEN),
        containerColor = colors.surface,
    ) { padding ->
        // Sem barra no topo (P7): o recuo da barra de status fica fora da rolagem; `space.md` acima do título, que rola
        // com o resto.
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(top = padding.calculateTopPadding())
                    .verticalScroll(rememberScrollState())
                    .padding(padding.withoutTop())
                    .padding(horizontal = MoonglishSpacing.md)
                    .padding(top = MoonglishSpacing.md, bottom = MoonglishSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            // O título no mesmo tamanho do "Progresso" (conta/estados.md, seção 1): as abas só têm ícone.
            ScreenTitle(
                text = stringResource(TopLevelDestination.ACCOUNT.labelRes),
                modifier = Modifier.testTag(AccountScreenTestTags.TITLE),
            )
            AccountTop(avatar = face.avatar, onAvatarClick = { avatarSheetOpen = true }, avatarFocus = avatarFocus)
            AccountNumbersBlock(numbers = face.numbers, onOpenProgress = onOpenProgress, onRetry = onRetryNumbers)
            RecordCard(longest = face.longestStreak, onOpenStreak = onOpenStreak)
            Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                DailyPracticeSection(
                    dailyGoal = dailyGoal,
                    onOpenGoal = { sheetOpen = true },
                    notifications = notifications,
                    onOpenNotifications = onOpenNotifications,
                    widgetOnScreen = widgetOnScreen,
                    onOpenWidget = onOpenWidget,
                )
                AccountAppearanceSection(theme = theme, onOpenTheme = { themeSheetOpen = true }, themeFocus = themeFocus)
                AccountPrivacySection(
                    analyticsEnabled = analyticsEnabled,
                    onAnalyticsToggle = onAnalyticsToggle,
                    onOpenPrivacyPolicy = onOpenPrivacyPolicy,
                    onOpenDataRequest = onOpenDataRequest,
                )
                AccountInfoSection(onOpenHelp = onOpenHelp, onOpenAbout = onOpenAbout)
                AccountDeleteSection(onOpenDeleteAccount = onOpenDeleteAccount)
            }
        }
    }
    if (sheetOpen) {
        DailyGoalSheet(
            selected = dailyGoal,
            onSelect = onDailyGoalChange,
            onDismiss = { sheetOpen = false },
        )
    }
    if (avatarSheetOpen) {
        AvatarSheet(
            selected = face.avatar,
            onSelect = onAvatarSelect,
            onDismiss = {
                avatarSheetOpen = false
                // A folha fechou de fato: o foco volta ao avatar, que já lê a fase nova (só onde há foco: teclado ou
                // interruptor). Se o aluno a puxa de volta no meio do fechamento, isto não roda e o foco fica nela.
                avatarFocus.requestFocus()
            },
        )
    }
    if (themeSheetOpen) {
        ThemeSheet(
            selected = theme,
            onSelect = onThemeSelect,
            onDismiss = {
                themeSheetOpen = false
                // Como no avatar: a folha fechou de fato e o foco volta à linha "Tema", que já lê a opção nova.
                themeFocus.requestFocus()
            },
        )
    }
}

/** Tags estáveis da tela da S-08. */
object AccountScreenTestTags {
    const val SCREEN = "account_screen"

    /** O título "Conta", primeiro item do conteúdo que rola (P7). */
    const val TITLE = "account_title"
}

/** Grupo "Ajuda e informações" (telas da loja, estados.md seção 4): "Ajuda" (S-23) e, depois, "Sobre" (S-25). */
@Composable
private fun AccountInfoSection(
    onOpenHelp: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    SettingsGroup(header = stringResource(R.string.account_info_section)) {
        item(key = AccountTestTags.HELP) {
            SettingsRow(
                title = stringResource(R.string.account_help_title),
                supporting = stringResource(R.string.account_help_body),
                trailing = SettingsRowTrailing.CHEVRON,
                onClick = onOpenHelp,
                leadingIcon = R.drawable.ic_settings_help,
                modifier = Modifier.testTag(AccountTestTags.HELP),
            )
        }
        item(key = AccountTestTags.ABOUT) {
            SettingsRow(
                title = stringResource(R.string.account_about_title),
                supporting = stringResource(R.string.account_about_body),
                trailing = SettingsRowTrailing.CHEVRON,
                onClick = onOpenAbout,
                leadingIcon = R.drawable.ic_settings_info,
                modifier = Modifier.testTag(AccountTestTags.ABOUT),
            )
        }
    }
}

/** Grupo sem cabeçalho no fim da Conta (telas da loja, estados.md seção 4): só "Excluir conta e dados", que abre a S-27. */
@Composable
private fun AccountDeleteSection(onOpenDeleteAccount: () -> Unit) {
    SettingsGroup(header = null) {
        item(key = AccountTestTags.DELETE) {
            SettingsRow(
                title = stringResource(R.string.account_delete_title),
                supporting = stringResource(R.string.account_delete_body),
                trailing = SettingsRowTrailing.CHEVRON,
                onClick = onOpenDeleteAccount,
                leadingIcon = R.drawable.ic_settings_delete,
                modifier = Modifier.testTag(AccountTestTags.DELETE),
            )
        }
    }
}

/**
 * Grupo "Prática diária": a linha "Meta diária", a linha "Notificações" (ticket 04) e a linha "Widget na tela
 * inicial" (spec adicionar-widget), cada uma com o valor embaixo do rótulo (que cabe com fonte grande).
 * "Notificações" diz o estado do lembrete ("Desligadas", "Lembrete às 19:30" ou "Bloqueadas no celular") e abre a
 * S-20. "Widget na tela inicial" diz "Meta de hoje sem abrir o app" ou, com um widget na tela ([widgetOnScreen]), "Já
 * está na sua tela inicial", e sempre abre a S-42, que deixa pôr outro. Sem ponto, selo nem marca de feito.
 */
@Composable
private fun DailyPracticeSection(
    dailyGoal: Int,
    onOpenGoal: () -> Unit,
    notifications: NotificationsValue,
    onOpenNotifications: () -> Unit,
    widgetOnScreen: Boolean,
    onOpenWidget: () -> Unit,
) {
    val goalValue = pluralStringResource(R.plurals.account_goal_value, dailyGoal, dailyGoal)
    val notificationsValue = notificationsValueText(notifications)
    SettingsGroup(header = stringResource(R.string.account_practice_section)) {
        item(key = AccountGoalTestTags.GOAL_ROW) {
            SettingsRow(
                title = stringResource(R.string.account_goal_title),
                supporting = goalValue,
                trailing = SettingsRowTrailing.CHEVRON,
                onClick = onOpenGoal,
                leadingIcon = R.drawable.ic_settings_flag,
                modifier = Modifier.testTag(AccountGoalTestTags.GOAL_ROW),
            )
        }
        item(key = ReminderTestTags.ACCOUNT_ROW) {
            SettingsRow(
                title = stringResource(R.string.account_notifications_title),
                supporting = notificationsValue,
                trailing = SettingsRowTrailing.CHEVRON,
                onClick = onOpenNotifications,
                leadingIcon = R.drawable.ic_settings_notifications,
                modifier = Modifier.testTag(ReminderTestTags.ACCOUNT_ROW),
            )
        }
        item(key = AddWidgetTestTags.ACCOUNT_ROW) {
            SettingsRow(
                title = stringResource(R.string.account_widget_title),
                supporting = stringResource(if (widgetOnScreen) R.string.account_widget_on else R.string.account_widget_off),
                trailing = SettingsRowTrailing.CHEVRON,
                onClick = onOpenWidget,
                leadingIcon = R.drawable.ic_settings_widgets,
                modifier = Modifier.testTag(AddWidgetTestTags.ACCOUNT_ROW),
            )
        }
    }
}

/**
 * Sheet "Meta diária" ([ChoiceSheet]): o título, o apoio e as 3 opções como botões de opção num grupo; tocar numa
 * aplica e fecha. Leitor de tela: "3 lições por dia, botão de opção, selecionado".
 */
@Composable
private fun DailyGoalSheet(
    selected: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ChoiceSheet(tag = AccountGoalTestTags.GOAL_SHEET, onDismiss = onDismiss) { close ->
        DailyGoalSheetContent(
            selected = selected,
            onSelect = { goal ->
                onSelect(goal)
                close()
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

private val previewFace =
    AccountUiState(
        avatar = AvatarPhase.QUARTO_CRESCENTE,
        longestStreak = 12,
        numbers = AccountNumbers.Shown(ProgressTotals(xpWeek = 140, xpTotal = 1240, lessonsCompleted = 23, reductionsUnderstood = 9)),
    )

@Composable
private fun AccountPreviewFrame(face: AccountUiState) {
    MoonglishTheme {
        AccountScreen(
            dailyGoal = DailyGoalRules.DEFAULT_GOAL,
            onDailyGoalChange = {},
            analyticsEnabled = false,
            onAnalyticsToggle = {},
            onOpenPrivacyPolicy = {},
            face = face,
        )
    }
}

@Preview(name = "Conta com uso, claro", showBackground = true, heightDp = 1600)
@Preview(name = "Conta com uso, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true, heightDp = 1600)
@Preview(name = "Conta com uso, fonte 200%", fontScale = 2f, showBackground = true, heightDp = 3200)
@Composable
private fun AccountScreenPreview() {
    AccountPreviewFrame(previewFace)
}

@Preview(name = "Conta, aluno novo", showBackground = true)
@Preview(name = "Conta, aluno novo, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun AccountNewLearnerPreview() {
    AccountPreviewFrame(
        AccountUiState(
            numbers = AccountNumbers.Shown(ProgressTotals(xpWeek = 0, xpTotal = 0, lessonsCompleted = 0, reductionsUnderstood = 0)),
        ),
    )
}

@Preview(name = "Conta, carregando", showBackground = true)
@Preview(name = "Conta, carregando, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun AccountLoadingPreview() {
    AccountPreviewFrame(AccountUiState(numbers = AccountNumbers.Loading))
}

@Preview(name = "Conta, sem rede com números", showBackground = true)
@Preview(name = "Conta, sem rede sem números, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun AccountOfflinePreview() {
    AccountPreviewFrame(
        previewFace.copy(numbers = (previewFace.numbers as AccountNumbers.Shown).copy(notice = ProgressStaleNotice.OFFLINE)),
    )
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
