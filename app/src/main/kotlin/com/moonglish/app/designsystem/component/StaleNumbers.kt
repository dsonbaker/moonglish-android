package com.moonglish.app.designsystem.component

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme

/** Por que os números na tela são os da última vez: o servidor falhou, ou não há internet. */
internal enum class StaleNumbersReason {
    ERROR,
    OFFLINE,
}

/**
 * Erro ([StaleNumbersReason.ERROR]): "Não deu para atualizar" com "Tentar de novo"; sem internet
 * ([StaleNumbersReason.OFFLINE]): "Sem internet", sem ação (06b): o símbolo próprio (`aviso` ou `sem-internet`, 24 dp,
 * `on-surface-variant`, decorativo) e o texto, num cartão `highlight-container` com texto `on-highlight` (número
 * desatualizado não é erro do aluno: sem cor de erro), anunciado como mensagem educada. "Tentar de novo" é um botão de
 * contorno de 2 dp, 40 dp de desenho e 48 de alvo (aqui com os 48 dp no desenho, como os outros botões de 48). A
 * Sequência (S-16), o Progresso (S-07) e a Conta (S-08) usam o mesmo aviso, cada uma com as tags dela ([tag],
 * [retryTag]); a S-08 troca o texto ([message]) quando não há números guardados.
 */
@Composable
internal fun StaleNumbers(
    reason: StaleNumbersReason,
    onRetry: () -> Unit,
    tag: String,
    retryTag: String,
    @StringRes message: Int? = null,
) {
    val (icon, defaultText) =
        when (reason) {
            StaleNumbersReason.ERROR -> R.drawable.ic_sym_aviso to R.string.progress_stale_error
            StaleNumbersReason.OFFLINE -> R.drawable.ic_sym_sem_internet to R.string.progress_stale_offline
        }
    val text = message ?: defaultText
    val extended = MoonglishTheme.extendedColors
    Surface(
        color = extended.highlightContainer,
        contentColor = extended.onHighlight,
        shape = MoonglishCardShape,
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .testTag(tag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = MoonglishSpacing.md, vertical = STALE_PADDING_VERTICAL),
            horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Symbol(icon, MaterialTheme.colorScheme.onSurfaceVariant, MoonglishSpacing.lg)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                Text(text = stringResource(text), style = MoonglishTypography.supporting, color = extended.onHighlight)
                if (reason == StaleNumbersReason.ERROR) {
                    OutlinedButton(
                        onClick = onRetry,
                        border = BorderStroke(RETRY_BORDER, extended.onHighlight),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = extended.onHighlight),
                        modifier =
                            Modifier
                                .heightIn(min = MoonglishSize.touchMin)
                                .testTag(retryTag),
                    ) { Text(text = stringResource(R.string.common_retry), style = MoonglishTypography.label) }
                }
            }
        }
    }
}

/** O recuo vertical do aviso de números antigos: 12 dp. */
private val STALE_PADDING_VERTICAL = MoonglishSpacing.sm + MoonglishSpacing.xs

/** O contorno de 2 dp do "Tentar de novo". */
private val RETRY_BORDER = MoonglishSpacing.xs / 2
