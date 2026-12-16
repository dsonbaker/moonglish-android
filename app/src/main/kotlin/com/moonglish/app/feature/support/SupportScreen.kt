package com.moonglish.app.feature.support

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.data.support.SupportField
import com.moonglish.app.data.support.SupportFieldError
import com.moonglish.app.data.support.SupportMessageRules
import com.moonglish.app.data.support.SupportSubject
import com.moonglish.app.designsystem.component.BringIntoViewColumn
import com.moonglish.app.designsystem.component.MoonglishCardShape
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishComponentDefaults
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.about.DestinationScaffold
import com.moonglish.app.feature.today.requestFocusAfterFrame

/** Tags estáveis da S-24. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object SupportTestTags {
    const val SCREEN = "support_screen"
    const val BACK = "support_back"
    const val SUBJECTS = "support_subjects"
    const val MESSAGE = "support_message"
    const val EMAIL = "support_email"
    const val DEADLINE = "support_deadline"
    const val ERROR = "support_error"
    const val SEND = "support_send"
    const val SENT = "support_sent"
    const val SENT_TITLE = "support_sent_title"
    const val SENT_BACK = "support_sent_back"

    /** A opção de rádio do [subject]. */
    fun subject(subject: SupportSubject): String = "support_subject_${subject.apiValue}"
}

/** Linhas mínimas do campo Mensagem (estados.md, seção 3). */
private const val MESSAGE_MIN_LINES = 5

/**
 * S-24 Fale com o suporte (telas-da-loja/estados.md, seção 7; textos.md; spec H2 e H3; P3 B, P4 A, P7 A):
 * - o assunto em botões de opção num `selectableGroup`, a mensagem (5 linhas, frase com maiúscula) e o e-mail (teclado
 *   de e-mail e preenchimento automático), com o prazo de resposta à vista: 2 dias úteis, ou 15 dias com Meus dados;
 * - com Meus dados o e-mail é obrigatório (P3 B): rótulo sem "(opcional)" e o apoio que diz para que ele serve;
 * - o erro do campo fica no apoio, em `error`, com o ícone de aviso e a semântica `error()` (o TalkBack lê "Erro: ...");
 *   o foco vai para o primeiro campo com erro ([SupportUiState.focusRequest]);
 * - enviando: botão travado com o indicador e "Enviando", lido como mensagem de status; campos só leitura; o voltar da
 *   barra travado (o do sistema, quem chama trava);
 * - erro, sem rede e 429: a faixa acima do botão, anunciada como alerta, com o texto como estava e "Tentar de novo"; a
 *   tela rola até a faixa e o botão ficarem inteiros à vista, acima da barra de abas (ajustes-do-galaxy A5);
 * - enviado: o formulário dá lugar à confirmação, com o foco no título e o botão de volta à [origin].
 *
 * Nada fica fixo embaixo: a tela rola inteira, e o `safeDrawing` do [DestinationScaffold] já inclui o teclado.
 */
@Composable
fun SupportScreen(
    state: SupportUiState,
    origin: SupportOrigin,
    onBack: () -> Unit,
    onSubjectChange: (SupportSubject) -> Unit,
    onMessageChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onSend: () -> Unit,
    onFocusRequestHandled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sent = state.status as? SupportStatus.Sent
    DestinationScaffold(
        title = stringResource(R.string.support_title),
        backLabel = stringResource(R.string.support_back_a11y),
        onBack = onBack,
        screenTag = SupportTestTags.SCREEN,
        backTag = SupportTestTags.BACK,
        backEnabled = !state.sending,
        showTitle = sent == null,
        modifier = modifier,
    ) {
        if (sent != null) {
            SupportSentContent(sent = sent, origin = origin, onBack = onBack)
        } else {
            SupportForm(
                state = state,
                onSubjectChange = onSubjectChange,
                onMessageChange = onMessageChange,
                onEmailChange = onEmailChange,
                onSend = onSend,
                onFocusRequestHandled = onFocusRequestHandled,
            )
        }
    }
}

@Composable
private fun SupportForm(
    state: SupportUiState,
    onSubjectChange: (SupportSubject) -> Unit,
    onMessageChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onSend: () -> Unit,
    onFocusRequestHandled: () -> Unit,
) {
    val messageFocus = remember { FocusRequester() }
    val emailFocus = remember { FocusRequester() }
    LaunchedEffect(state.focusRequest) {
        val field = state.focusRequest ?: return@LaunchedEffect
        when (field) {
            SupportField.MESSAGE -> messageFocus.requestFocusAfterFrame()
            SupportField.EMAIL -> emailFocus.requestFocusAfterFrame()
        }
        onFocusRequestHandled()
    }
    Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md)) {
        SubjectGroup(selected = state.subject, enabled = !state.sending, onSelect = onSubjectChange)
        MessageField(state = state, onChange = onMessageChange, focus = messageFocus)
        EmailField(state = state, onChange = onEmailChange, focus = emailFocus)
        Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
            Text(
                text =
                    stringResource(
                        if (state.subject.emailRequired) R.string.support_deadline_my_data else R.string.support_deadline,
                    ),
                style = MoonglishTypography.body,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag(SupportTestTags.DEADLINE),
            )
            Text(
                text = stringResource(R.string.support_use_note),
                style = MoonglishTypography.supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val failure = (state.status as? SupportStatus.Failed)?.failure
        // Com a faixa de erro, a tela rola até ela e o "Tentar de novo" ficarem inteiros à vista (A5).
        BringIntoViewColumn(reveal = failure != null, verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md)) {
            failure?.let { SupportErrorBanner(it) }
            val sendingA11y = stringResource(R.string.support_sending_a11y)
            MoonglishPrimaryButton(
                text = stringResource(if (failure != null) R.string.common_retry else R.string.support_send),
                onClick = onSend,
                loading = state.sending,
                loadingText = stringResource(R.string.support_sending),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(SupportTestTags.SEND)
                        .semantics { if (state.sending) contentDescription = sendingA11y },
            )
        }
    }
}

/**
 * "Assunto" e as 3 opções (P4 A): o rótulo do grupo é lido antes das opções, cada linha inteira é o alvo (48 dp) e lê
 * o nome e o apoio juntos ("Ajuda. Dúvida ou problema no app. Botão de opção, selecionado").
 */
@Composable
private fun SubjectGroup(
    selected: SupportSubject,
    enabled: Boolean,
    onSelect: (SupportSubject) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().selectableGroup().testTag(SupportTestTags.SUBJECTS)) {
        Text(
            text = stringResource(R.string.support_subject_label),
            style = MoonglishTypography.itemTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = MoonglishSpacing.xs).semantics { heading() },
        )
        SupportSubject.entries.forEach { subject ->
            val isSelected = subject == selected
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = MoonglishSize.touchMin)
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelect(subject) },
                        ).padding(vertical = MoonglishSpacing.xs)
                        .testTag(SupportTestTags.subject(subject)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                RadioButton(selected = isSelected, onClick = null, enabled = enabled)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(subject.titleRes),
                        style = MoonglishTypography.body,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(subject.bodyRes),
                        style = MoonglishTypography.supporting,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageField(
    state: SupportUiState,
    onChange: (String) -> Unit,
    focus: FocusRequester,
) {
    val error = state.messageError?.let { stringResource(it.textRes) }
    val remaining = state.remaining
    val supporting =
        when {
            error != null -> error
            remaining == 0 -> stringResource(R.string.support_message_full)
            remaining <= SupportMessageRules.REMAINING_NOTICE_FROM ->
                pluralStringResource(R.plurals.support_message_remaining, remaining, remaining)
            else -> stringResource(state.subject.messageHelperRes)
        }
    OutlinedTextField(
        value = state.message,
        onValueChange = onChange,
        readOnly = state.sending,
        label = { Text(text = stringResource(R.string.support_message_label)) },
        supportingText = { Text(text = supporting) },
        isError = error != null,
        trailingIcon = error?.let { { ErrorIcon() } },
        minLines = MESSAGE_MIN_LINES,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        textStyle = MoonglishTypography.body,
        colors = MoonglishComponentDefaults.outlinedTextFieldColors(),
        modifier =
            Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .semantics { if (error != null) error(error) }
                .testTag(SupportTestTags.MESSAGE),
    )
}

@Composable
private fun EmailField(
    state: SupportUiState,
    onChange: (String) -> Unit,
    focus: FocusRequester,
) {
    val required = state.subject.emailRequired
    val error = state.emailError?.let { stringResource(it.textRes) }
    val helper = stringResource(if (required) R.string.support_email_helper_my_data else R.string.support_email_helper)
    OutlinedTextField(
        value = state.email,
        onValueChange = onChange,
        readOnly = state.sending,
        label = {
            Text(text = stringResource(if (required) R.string.support_email_label_required else R.string.support_email_label))
        },
        supportingText = { Text(text = error ?: helper) },
        isError = error != null,
        trailingIcon = error?.let { { ErrorIcon() } },
        singleLine = true,
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Done,
            ),
        textStyle = MoonglishTypography.body,
        colors = MoonglishComponentDefaults.outlinedTextFieldColors(),
        modifier =
            Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .semantics {
                    contentType = ContentType.EmailAddress
                    if (error != null) error(error)
                }.testTag(SupportTestTags.EMAIL),
    )
}

/** O ícone de aviso no fim do campo com erro: decorativo, o texto do erro diz o que houve. */
@Composable
private fun ErrorIcon() {
    Icon(painter = painterResource(R.drawable.ic_sym_aviso), contentDescription = null)
}

/** A faixa de erro acima do botão (`error-container`, símbolo `aviso` ou `sem-internet`), anunciada como alerta. */
@Composable
private fun SupportErrorBanner(failure: SupportFailure) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
        shape = MoonglishCardShape,
        modifier = Modifier.fillMaxWidth().testTag(SupportTestTags.ERROR),
    ) {
        Row(
            modifier =
                Modifier
                    .padding(MoonglishSpacing.md)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive },
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Icon(
                painter =
                    painterResource(
                        if (failure == SupportFailure.OFFLINE) R.drawable.ic_sym_sem_internet else R.drawable.ic_sym_aviso,
                    ),
                contentDescription = null,
                tint = colors.onErrorContainer,
            )
            Text(
                text = stringResource(failure.textRes),
                style = MoonglishTypography.body,
                color = colors.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * A confirmação (201): o check em `success-container`, "Mensagem enviada" (cabeçalho, título do painel e o foco), o
 * prazo com o e-mail digitado ou o aviso de que não há como responder, e o botão de volta à origem.
 */
@Composable
private fun SupportSentContent(
    sent: SupportStatus.Sent,
    origin: SupportOrigin,
    onBack: () -> Unit,
) {
    val extended = MoonglishTheme.extendedColors
    val title = stringResource(R.string.support_sent_title)
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(titleFocus) { titleFocus.requestFocusAfterFrame() }
    val body =
        when {
            sent.replyEmail == null -> stringResource(R.string.support_sent_body_no_email)
            sent.subject.emailRequired -> stringResource(R.string.support_sent_body_my_data, sent.replyEmail)
            else -> stringResource(R.string.support_sent_body, sent.replyEmail)
        }
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = MoonglishSpacing.lg).testTag(SupportTestTags.SENT),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
    ) {
        Box(
            modifier =
                Modifier
                    .size(MoonglishSize.touchMin)
                    .background(extended.successContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = extended.onSuccessContainer,
                modifier = Modifier.size(MoonglishSpacing.lg),
            )
        }
        Text(
            text = title,
            style = MoonglishTypography.screenTitle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusRequester(titleFocus)
                    .focusable()
                    .semantics {
                        heading()
                        paneTitle = title
                    }.testTag(SupportTestTags.SENT_TITLE),
        )
        Text(
            text = body,
            style = MoonglishTypography.body,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(MoonglishSpacing.sm))
        MoonglishPrimaryButton(
            text =
                stringResource(
                    when (origin) {
                        SupportOrigin.HELP -> R.string.support_sent_back_help
                        SupportOrigin.MY_DATA -> R.string.support_sent_back_account
                    },
                ),
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().testTag(SupportTestTags.SENT_BACK),
        )
    }
}

@get:StringRes
private val SupportSubject.titleRes: Int
    get() =
        when (this) {
            SupportSubject.HELP -> R.string.support_subject_help
            SupportSubject.MY_DATA -> R.string.support_subject_my_data
            SupportSubject.OTHER -> R.string.support_subject_other
        }

@get:StringRes
private val SupportSubject.bodyRes: Int
    get() =
        when (this) {
            SupportSubject.HELP -> R.string.support_subject_help_body
            SupportSubject.MY_DATA -> R.string.support_subject_my_data_body
            SupportSubject.OTHER -> R.string.support_subject_other_body
        }

@get:StringRes
private val SupportSubject.messageHelperRes: Int
    get() =
        when (this) {
            SupportSubject.HELP -> R.string.support_message_helper_help
            SupportSubject.MY_DATA -> R.string.support_message_helper_my_data
            SupportSubject.OTHER -> R.string.support_message_helper_other
        }

@get:StringRes
private val SupportFieldError.textRes: Int
    get() =
        when (this) {
            SupportFieldError.MESSAGE_EMPTY -> R.string.support_field_message_empty
            SupportFieldError.MESSAGE_TOO_LONG -> R.string.support_message_full
            SupportFieldError.EMAIL_REQUIRED -> R.string.support_field_email_required
            SupportFieldError.EMAIL_INVALID -> R.string.support_field_email_invalid
        }

@get:StringRes
private val SupportFailure.textRes: Int
    get() =
        when (this) {
            SupportFailure.ERROR -> R.string.support_error
            SupportFailure.OFFLINE -> R.string.support_offline
            SupportFailure.RATE_LIMITED -> R.string.support_rate_limited
        }

@Preview(name = "Fale com o suporte, claro", showBackground = true)
@Preview(name = "Fale com o suporte, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Fale com o suporte, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun SupportScreenPreview() {
    SupportPreview(SupportUiState())
}

@Preview(name = "Fale com o suporte, Meus dados com erro", showBackground = true)
@Composable
private fun SupportScreenErrorPreview() {
    SupportPreview(
        SupportUiState(
            subject = SupportSubject.MY_DATA,
            messageError = SupportFieldError.MESSAGE_EMPTY,
            emailError = SupportFieldError.EMAIL_REQUIRED,
            status = SupportStatus.Failed(SupportFailure.RATE_LIMITED),
        ),
    )
}

@Preview(name = "Fale com o suporte, enviada", showBackground = true)
@Preview(name = "Fale com o suporte, enviada, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SupportScreenSentPreview() {
    SupportPreview(SupportUiState(status = SupportStatus.Sent(SupportSubject.HELP, replyEmail = null)))
}

@Composable
private fun SupportPreview(state: SupportUiState) {
    MoonglishTheme {
        Surface {
            SupportScreen(
                state = state,
                origin = SupportOrigin.HELP,
                onBack = {},
                onSubjectChange = {},
                onMessageChange = {},
                onEmailChange = {},
                onSend = {},
                onFocusRequestHandled = {},
            )
        }
    }
}
