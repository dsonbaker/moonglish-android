package com.moonglish.app.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography

/** Tags estáveis das linhas de ajustes. */
internal object SettingsRowTestTags {
    /** O apoio que pode ser selecionado com toque longo (o e-mail do suporte na S-23). */
    const val SELECTABLE = "settings_row_selectable"

    /** O disco do ícone à frente da linha (S-08), decorativo. */
    const val LEADING_ICON = "settings_row_leading_icon"
}

/** O que fica no fim da linha (telas da loja, estados.md seção 4): seta abre tela do app, `open_in_new` abre página web. */
internal enum class SettingsRowTrailing {
    NONE,
    CHEVRON,
    OPEN_IN_NEW,
}

/** As linhas de um [SettingsGroup], na ordem em que aparecem. Cada [item] é uma peça da lista. */
internal class SettingsGroupScope {
    internal val items = mutableListOf<SettingsGroupItem>()

    /**
     * Uma linha do grupo ([SettingsRow], [SettingsSwitchRow] ou [SettingsItem]). [key] identifica a linha (a testTag
     * dela serve): quando uma linha some ou volta, as outras guardam o próprio estado em vez de herdar o da vizinha.
     */
    fun item(
        key: Any,
        content: @Composable () -> Unit,
    ) {
        items += SettingsGroupItem(key, content)
    }
}

/** Uma linha do [SettingsGroup] com a chave estável dela. */
internal class SettingsGroupItem(
    val key: Any,
    val content: @Composable () -> Unit,
)

/** Os cantos da peça de agora, dados pelo [SettingsGroup] conforme a posição dela no grupo. */
private val LocalSettingsSegmentShapes = staticCompositionLocalOf<ListItemShapes?> { null }

/**
 * Grupo de linhas como lista segmentada (componentes-cartao-e-abas, P6; conta/lista, opção `lista-segmentada`):
 * cabeçalho opcional em `label` com `heading()` e, embaixo, cada linha como uma peça própria em `surface-container`,
 * com 2 dp entre as peças (`ListItemDefaults.SegmentedGap`) e sem divisória. Cantos de 16 dp (`radius.card`) nas
 * pontas do grupo e de 8 dp (`radius.sm`) entre as peças; ao tocar ou com foco, a peça arredonda os 4 cantos para
 * 16 dp. Quem chama põe cada linha num [SettingsGroupScope.item], com uma chave estável; as linhas que somem
 * (endereço `null`, P-D2) ficam fora, e as pontas acompanham a primeira e a última que aparecem. Serve a Conta (S-08),
 * as Notificações (S-20), a Ajuda (S-23) e o Sobre (S-25).
 */
@Composable
internal fun SettingsGroup(
    header: String?,
    modifier: Modifier = Modifier,
    content: SettingsGroupScope.() -> Unit,
) {
    val items = SettingsGroupScope().apply(content).items
    Column(modifier = modifier.fillMaxWidth()) {
        if (header != null) {
            Text(
                text = header,
                style = MoonglishTypography.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.sm)
                        .semantics { heading() },
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            items.forEachIndexed { index, item ->
                key(item.key) {
                    CompositionLocalProvider(LocalSettingsSegmentShapes provides settingsSegmentShapes(index, items.size)) {
                        item.content()
                    }
                }
            }
        }
    }
}

/**
 * Os cantos de uma peça do grupo. O `ListItemDefaults.segmentedShapes` do Material põe nas pontas o `large` do tema,
 * que no Moonglish é 20 dp (`radius.lg`); a lista usa os 16 dp do cartão, então as pontas são passadas aqui.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun settingsSegmentShapes(
    index: Int,
    count: Int,
): ListItemShapes {
    val top = if (index == 0) MoonglishRadius.card else MoonglishRadius.sm
    val bottom = if (index == count - 1) MoonglishRadius.card else MoonglishRadius.sm
    val resting = RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
    return ListItemDefaults.shapes(
        shape = resting,
        selectedShape = resting,
        pressedShape = MoonglishCardShape,
        focusedShape = MoonglishCardShape,
        hoveredShape = resting,
        draggedShape = MoonglishCardShape,
    )
}

/** As cores de toda peça: `surface-container`, como o grupo de antes; o texto e os ícones seguem o tema. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun settingsSegmentColors(): ListItemColors =
    ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        supportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        trailingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

/**
 * Uma peça da lista segmentada, a base de todas as linhas. Com [onClick], a peça inteira é o alvo e é lida como um item
 * só: botão, ou interruptor com o estado quando [switchChecked] não é nulo ("Análise de uso, interruptor, desligado").
 * Sem [onClick], é só informação (a versão do app), lida junta e sem função. [leadingIcon] põe à frente o disco de 40 dp
 * em `primary-container` com o ícone de 24 dp em `on-primary-container` (S-08), decorativo. Alvo de 48 dp no mínimo;
 * título e apoio quebram linha com fonte grande em vez de cortar.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsItem(
    headline: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    supporting: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    @DrawableRes leadingIcon: Int? = null,
    onClick: (() -> Unit)? = null,
    switchChecked: Boolean? = null,
    enabled: Boolean = true,
) {
    val shapes = LocalSettingsSegmentShapes.current ?: settingsSegmentShapes(index = 0, count = 1)
    val leading: (@Composable () -> Unit)? = leadingIcon?.let { icon -> { LeadingIconDisc(icon) } }
    val base = modifier.fillMaxWidth().heightIn(min = MoonglishSize.touchMin)
    if (onClick != null) {
        SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            enabled = enabled,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            // Seta, interruptor e `open_in_new` centrados na altura da linha, também com fonte grande.
            verticalAlignment = Alignment.CenterVertically,
            colors = settingsSegmentColors(),
            modifier =
                base.semantics {
                    if (switchChecked != null) {
                        role = Role.Switch
                        toggleableState = ToggleableState(switchChecked)
                    } else {
                        role = Role.Button
                    }
                },
            content = headline,
        )
    } else {
        SegmentedListItem(
            shapes = shapes,
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = supporting,
            // Seta, interruptor e `open_in_new` centrados na altura da linha, também com fonte grande.
            verticalAlignment = Alignment.CenterVertically,
            colors = settingsSegmentColors(),
            modifier = base.semantics(mergeDescendants = true) {},
            content = headline,
        )
    }
}

/** O disco do ícone à frente da linha: 40 dp em `primary-container`, ícone de 24 dp em `on-primary-container`. */
@Composable
private fun LeadingIconDisc(
    @DrawableRes icon: Int,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier =
            Modifier
                .size(LEADING_DISC)
                .clip(MoonglishRadius.full)
                .background(colors.primaryContainer)
                .clearAndSetSemantics { testTag = SettingsRowTestTags.LEADING_ICON },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = colors.onPrimaryContainer,
            modifier = Modifier.size(MoonglishSize.icon),
        )
    }
}

/** Disco do ícone das linhas: 40 dp. */
private val LEADING_DISC = MoonglishSpacing.xl + MoonglishSpacing.sm

/**
 * Uma linha com título e apoio lidos juntos pelo TalkBack ("Sobre. Versão, termos e licenças. Botão."). Sem [onClick],
 * a linha é só informação (a versão do app) e não tem função de botão. Os ícones do fim são decorativos. Com
 * [supportingSelectable], o apoio pode ser selecionado com toque longo (o e-mail do suporte na S-23); o toque curto
 * continua sendo da linha.
 */
@Composable
internal fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    trailing: SettingsRowTrailing = SettingsRowTrailing.NONE,
    onClick: (() -> Unit)? = null,
    supportingSelectable: Boolean = false,
    @DrawableRes leadingIcon: Int? = null,
) {
    SettingsItem(
        headline = { Text(text = title, style = MoonglishTypography.itemTitle) },
        supporting =
            supporting?.let {
                {
                    if (supportingSelectable) {
                        SelectionContainer(Modifier.testTag(SettingsRowTestTags.SELECTABLE)) {
                            Text(text = it, style = MoonglishTypography.supporting)
                        }
                    } else {
                        Text(text = it, style = MoonglishTypography.supporting)
                    }
                }
            },
        trailing =
            when (trailing) {
                SettingsRowTrailing.NONE -> null
                SettingsRowTrailing.CHEVRON -> {
                    { Icon(painter = painterResource(R.drawable.ic_chevron_right), contentDescription = null) }
                }
                SettingsRowTrailing.OPEN_IN_NEW -> {
                    {
                        Icon(
                            painter = painterResource(R.drawable.ic_open_in_new),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
        leadingIcon = leadingIcon,
        onClick = onClick,
        modifier = modifier,
    )
}

/**
 * Uma linha com interruptor: a peça inteira alterna ([onCheckedChange]) e o `Switch` não recebe toque próprio, para o
 * TalkBack ler um item só, com o estado ("Análise de uso, interruptor, desligado" e o apoio). Com [enabled] falso, a
 * linha fica indisponível (o lembrete bloqueado no celular, S-20).
 */
@Composable
internal fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
    @DrawableRes leadingIcon: Int? = null,
) {
    SettingsItem(
        headline = { Text(text = title, style = MoonglishTypography.itemTitle) },
        supporting = supporting?.let { { Text(text = it, style = MoonglishTypography.supporting) } },
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                thumbContent =
                    if (checked) {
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
        leadingIcon = leadingIcon,
        onClick = { onCheckedChange(!checked) },
        switchChecked = checked,
        enabled = enabled,
        modifier = modifier,
    )
}
