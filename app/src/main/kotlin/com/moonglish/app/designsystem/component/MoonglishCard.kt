package com.moonglish.app.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import kotlin.math.roundToInt

/**
 * Os cantos do cartão (`radius.card`, 16 dp), também usados pelas faixas de aviso (D4 de
 * componentes-cartao-e-abas): faixa não é cartão, mas tem os mesmos cantos.
 */
val MoonglishCardShape: Shape = RoundedCornerShape(MoonglishRadius.card)

/** As variações do cartão que só mostram (componentes-cartao-e-abas/componentes.md do hub, seção 1). */
enum class MoonglishCardVariant {
    /** Informativo: liso em `surface-container`, sem borda, sem base, sem sombra. Também o contêiner de um grupo de linhas. */
    INFORMATIVE,

    /** Informativo dentro de uma sheet, cujo fundo já é `surface-container`: liso em `surface`. */
    IN_SHEET,

    /**
     * Informativo sobre o feed escuro do Hoje (`media-background`): `surface-container`; no tema escuro, onde ele
     * quase some contra o feed (1,15:1), ganha contorno de 1 dp em `outline` (`size.border-hairline`).
     */
    OVER_MEDIA,

    /** Destaque: `reward` com o conteúdo em `on-reward`, para o número que é a recompensa da tela. Nunca tocável. */
    HIGHLIGHT,
}

/**
 * Cartão que só mostra (componentes-cartao-e-abas/componentes.md, seção 1): agrupa conteúdo que se lê junto.
 * Cantos de 16 dp (`radius.card`), sem sombra, sem elevação, sem toque nem foco próprios; pode ter botões dentro.
 * Cresce com o conteúdo (fonte a 200%: nada corta). A leitura do TalkBack é de quem chama, como antes do cartão
 * (por exemplo, `semantics(mergeDescendants = true)` no [modifier] para ser um item só).
 *
 * O texto e os ícones herdam `on-surface` (`on-reward` no destaque) como cor de conteúdo; apoio em
 * `on-surface-variant` é passado por quem chama. [contentPadding] é 16 dp (`space.md`); os cartões de número
 * da S-11 usam 8 dp (`space.sm`); um grupo de linhas usa zero, porque as linhas já têm o recuo delas.
 */
@Composable
fun MoonglishCard(
    modifier: Modifier = Modifier,
    variant: MoonglishCardVariant = MoonglishCardVariant.INFORMATIVE,
    contentPadding: PaddingValues = PaddingValues(MoonglishSpacing.md),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extended = MoonglishTheme.extendedColors
    val container =
        when (variant) {
            MoonglishCardVariant.INFORMATIVE, MoonglishCardVariant.OVER_MEDIA -> colors.surfaceContainer
            MoonglishCardVariant.IN_SHEET -> colors.surface
            MoonglishCardVariant.HIGHLIGHT -> extended.reward
        }
    val contentColor = if (variant == MoonglishCardVariant.HIGHLIGHT) extended.onReward else colors.onSurface
    val outlined = variant == MoonglishCardVariant.OVER_MEDIA && isDarkTheme()
    Column(
        modifier =
            modifier
                .clip(MoonglishCardShape)
                .background(container)
                .then(
                    if (outlined) Modifier.border(MoonglishSize.borderHairline, colors.outline, MoonglishCardShape) else Modifier,
                ).padding(contentPadding),
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) { content() }
    }
}

/**
 * Cartão tocável (componentes-cartao-e-abas/componentes.md, seções 1.1 a 1.4): o cartão inteiro abre outra
 * tela. A face (`surface`, contorno de 2 dp em `card-edge` por dentro) fica sobre uma base de 4 dp em
 * `card-edge`, com a mesma largura e os mesmos cantos (`radius.card`), que aparece só embaixo. Ao toque, a
 * face desce 4 dp (`size.press-depth`) e cobre a base, como o botão principal: desce em 150 ms e volta em
 * 200 ms, com a curva de entrada, e a volta espera a descida terminar. O clique conta ao soltar, sem esperar
 * a animação; se o dedo sai ou a tela rola, a face volta sem clicar. Sem ripple, sem sombra, sem escala.
 *
 * - [reducedMotion] ("Remover animações"): a face não se move; com o dedo em cima, o fundo dela fica
 *   `surface-container` e volta a `surface` ao soltar.
 * - Foco (teclado ou acesso com interruptor): anel de 3 dp em `on-surface`, a 2 dp da face e da base.
 * - TalkBack: um item só (o clique junta o conteúdo), com papel de botão; o nome é o conteúdo ou a
 *   `contentDescription` que quem chama põe no [modifier]. A base e o contorno não são lidos.
 * - Alvo: face e base, com a largura que o [modifier] der e a face com 48 dp ou mais (`size.touch-min`).
 *
 * Não existe tocável desativado: sem o que abrir, a tela mostra [MoonglishCardSkeleton] ou o informativo.
 */
@Composable
fun MoonglishTappableCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(MoonglishSpacing.md),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    reducedMotion: Boolean = rememberReducedMotion(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val edgeColor = MoonglishTheme.extendedColors.cardEdge
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val sink = rememberPressSink(interactions, active = true, reducedMotion = reducedMotion)
    val face = if (reducedMotion && pressed) colors.surfaceContainer else colors.surface
    val edge = MoonglishSize.edge
    Box(
        modifier =
            modifier
                .focusRing(focused = focused, color = colors.onSurface, cornerRadius = MoonglishRadius.card)
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
        propagateMinConstraints = true,
    ) {
        Box(
            Modifier
                .matchParentSize()
                .padding(top = edge)
                .clip(MoonglishCardShape)
                .background(edgeColor)
                .testTag(MoonglishComponentTestTags.CARD_EDGE),
        )
        Column(
            modifier =
                Modifier
                    .padding(bottom = edge)
                    .offset { IntOffset(0, (sink.value * MoonglishSize.pressDepth.toPx()).roundToInt()) }
                    .heightIn(min = MoonglishSize.touchMin)
                    .testTag(MoonglishComponentTestTags.CARD_FACE)
                    .clip(MoonglishCardShape)
                    .background(face)
                    .border(MoonglishSize.border, edgeColor, MoonglishCardShape)
                    .padding(contentPadding),
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) { content() }
        }
    }
}

/**
 * Esqueleto do cartão, no carregando (componentes-cartao-e-abas/componentes.md, seção 1.2): a mesma forma e
 * os mesmos cantos, em `skeleton`, sem contorno, sem texto e sem toque. O [content] é o do cartão real, medido
 * mas invisível e fora da leitura, para o esqueleto ter o tamanho dele. Com [tappable], deixa 4 dp vazios
 * embaixo (`size.edge`), o lugar da base, para a tela não pular quando os números chegam. A leitura do
 * carregando é de quem chama.
 */
@Composable
fun MoonglishCardSkeleton(
    modifier: Modifier = Modifier,
    tappable: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(MoonglishSpacing.md),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .then(if (tappable) Modifier.padding(bottom = MoonglishSize.edge) else Modifier)
                .clip(MoonglishCardShape)
                .background(MoonglishTheme.extendedColors.skeleton)
                .padding(contentPadding)
                .alpha(0f)
                .clearAndSetSemantics {},
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        content = content,
    )
}

/** O tema atual é escuro: `surface` escura. O tema não expõe a escolha, só as cores. */
@Composable
private fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.surface.luminance() < HALF_LUMINANCE

private const val HALF_LUMINANCE = 0.5f

@Preview(name = "Claro")
@Preview(name = "Escuro", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Fonte 2x", fontScale = 2f, widthDp = 360)
@Composable
private fun MoonglishCardPreview() {
    MoonglishTheme {
        Column(
            modifier = Modifier.background(MaterialTheme.colorScheme.surface).padding(MoonglishSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
        ) {
            val title = stringResource(R.string.progress_intro_title)
            val body = stringResource(R.string.progress_intro_body)
            MoonglishCard(modifier = Modifier.fillMaxWidth()) {
                Text(text = title, style = MoonglishTypography.itemTitle)
                Text(text = body, style = MoonglishTypography.body, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            MoonglishTappableCard(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                Text(text = stringResource(R.string.progress_streak_open), style = MoonglishTypography.itemTitle)
            }
            MoonglishCard(variant = MoonglishCardVariant.HIGHLIGHT, contentPadding = PaddingValues(MoonglishSpacing.sm)) {
                Text(text = stringResource(R.string.done_xp, XP_PREVIEW), style = MoonglishTypography.itemTitle)
            }
            MoonglishCardSkeleton(modifier = Modifier.fillMaxWidth(), tappable = true) {
                Text(text = title, style = MoonglishTypography.itemTitle)
            }
        }
    }
}

private const val XP_PREVIEW = 15
