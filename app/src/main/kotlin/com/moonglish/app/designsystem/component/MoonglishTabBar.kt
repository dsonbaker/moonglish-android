package com.moonglish.app.designsystem.component

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Onde fica o ícone de cada aba, em relação à barra (ou ao trilho) que desenha o traço
 * (componentes-cartao-e-abas/componentes.md, seção 2). Cada ícone se registra com [moonglishTabIcon] e a barra com
 * [MoonglishTabIndicatorHost]; uma instância por barra: a barra curta e o trilho têm cada um a sua.
 */
@Stable
class MoonglishTabIndicatorState {
    private var host: LayoutCoordinates? = null
    private val icons = mutableMapOf<Int, LayoutCoordinates>()

    /** Limites do ícone de cada aba, pelo índice, nas coordenadas da barra. */
    internal val iconBounds = mutableStateMapOf<Int, Rect>()

    internal fun onHostPlaced(coordinates: LayoutCoordinates) {
        host = coordinates
        refresh()
    }

    internal fun onIconPlaced(
        index: Int,
        coordinates: LayoutCoordinates,
    ) {
        icons[index] = coordinates
        refresh()
    }

    private fun refresh() {
        val bar = host?.takeIf { it.isAttached } ?: return
        icons.forEach { (index, icon) ->
            if (icon.isAttached) {
                val bounds = bar.localBoundingBoxOf(icon, clipBounds = false)
                if (iconBounds[index] != bounds) iconBounds[index] = bounds
            }
        }
    }
}

/**
 * O ícone de uma aba (seção 2.1): registra onde ele fica para o traço e, com [pressed] (o dedo em cima), desenha
 * atrás dele o círculo de toque de 40 dp (`size.tab-press`) em [pressedColor] (`tab-pressed`), centrado no
 * ícone, sem onda nem crescimento. Com "Reduzir movimento", o mesmo: o círculo não se move. [pressed] é lido só
 * no desenho: tocar redesenha o ícone sem recompor a aba.
 */
fun Modifier.moonglishTabIcon(
    state: MoonglishTabIndicatorState,
    index: Int,
    pressed: () -> Boolean,
    pressedColor: Color,
): Modifier =
    onPlaced { state.onIconPlaced(index, it) }
        .drawBehind {
            if (pressed()) drawCircle(color = pressedColor, radius = MoonglishSize.tabPress.toPx() / 2)
        }

/**
 * O anel de foco da aba (seção 2.1): 3 dp (`size.focus-ring`) em [color] (`on-media`), por dentro dos limites da
 * aba, com os cantos do cartão (`radius.card`). Fica 2 dp abaixo do traço, sem encostar nele.
 */
fun Modifier.moonglishTabFocusRing(
    focused: Boolean,
    color: Color,
): Modifier = focusRing(focused = focused, color = color, cornerRadius = MoonglishRadius.card, inside = true)

/**
 * A barra (ou o trilho) com o traço sob a aba atual (componentes-cartao-e-abas/componentes.md, seções 2.1 e 2.3):
 * 20 x 3 dp (`size.tab-indicator-width` x `size.tab-indicator-height`) em `tab-indicator`, cantos em pílula,
 * centrado no ícone da aba [selectedIndex] e 4 dp (`space.xs`) abaixo dele. O traço é desenhado uma vez, por cima
 * das abas e do círculo de toque, e é decorativo: não tem leitura.
 *
 * - Troca de aba: o traço desliza da aba antiga até a nova em 200 ms (`motion.duration.short`) com a curva de
 *   entrada, sem esticar. Uma troca antes do fim muda o rumo a partir de onde ele está.
 * - [reducedMotion] ("Remover animações"): o traço não desliza; esmaece sob a aba antiga enquanto aparece sob a
 *   nova, nos mesmos 200 ms. O esmaecer roda com a escala de animação fixa em 1, porque o sistema zera a escala
 *   com "Remover animações" e o Compose terminaria a animação no primeiro quadro.
 * - Ao abrir, ao girar a tela ou ao mudar de largura, o traço já aparece sob a aba atual, sem deslizar; tocar na
 *   aba atual não o move.
 *
 * [content] é a barra com as abas, cada ícone com [moonglishTabIcon] no mesmo [state].
 */
@Composable
fun MoonglishTabIndicatorHost(
    state: MoonglishTabIndicatorState,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
    content: @Composable () -> Unit,
) {
    val gap = with(LocalDensity.current) { MoonglishSpacing.xs.toPx() }
    // Ponto de cima, no meio, do traço sob o ícone da aba atual.
    val target = state.iconBounds[selectedIndex]?.let { Offset(it.center.x, it.bottom + gap) }
    val position = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val arrival = remember { Animatable(1f) }
    var leaving by remember { mutableStateOf<LeavingIndicator?>(null) }
    var shownIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(selectedIndex, target, reducedMotion) {
        if (target == null) return@LaunchedEffect
        val from = shownIndex
        shownIndex = selectedIndex
        when {
            // Primeira vez, ou a mesma aba em outro lugar (tela girou, largura mudou): aparece sem deslizar.
            from == null || from == selectedIndex -> {
                leaving = null
                arrival.snapTo(1f)
                position.snapTo(target)
            }
            reducedMotion -> {
                leaving = LeavingIndicator(position.value, arrival.value)
                position.snapTo(target)
                arrival.snapTo(0f)
                withContext(FullMotionDurationScale) {
                    arrival.animateTo(1f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter))
                }
                leaving = null
            }
            else -> {
                leaving = null
                arrival.snapTo(1f)
                position.animateTo(target, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Enter))
            }
        }
    }

    Box(modifier.onPlaced(state::onHostPlaced)) {
        content()
        if (shownIndex != null) {
            // Sempre na composição, invisível quando não há o que esmaecer: o traço que sai aparece no mesmo
            // quadro em que o novo começa, sem um quadro vazio entre os dois.
            TabIndicator(
                tag = MoonglishComponentTestTags.TAB_INDICATOR_LEAVING,
                position = { leaving?.position ?: position.value },
                alpha = { leaving?.let { it.alpha * (1f - arrival.value) } ?: 0f },
            )
            TabIndicator(
                tag = MoonglishComponentTestTags.TAB_INDICATOR,
                position = { position.value },
                alpha = { arrival.value },
            )
        }
    }
}

/**
 * Escala de animação fixa em 1, só para o esmaecer do traço com "Remover animações": com a escala do sistema (0),
 * ele viraria uma troca na hora. O deslize normal segue a escala do sistema.
 */
private object FullMotionDurationScale : MotionDurationScale {
    override val scaleFactor: Float get() = 1f
}

/** O traço que esmaece sob a aba antiga com "Reduzir movimento", a partir da opacidade que tinha. */
private data class LeavingIndicator(
    val position: Offset,
    val alpha: Float,
)

/** O traço em [position] (ponto de cima, no meio), lido só na hora de posicionar e de desenhar. */
@Composable
private fun TabIndicator(
    tag: String,
    position: () -> Offset,
    alpha: () -> Float,
) {
    val color = MoonglishTheme.extendedColors.tabIndicator
    Box(
        Modifier
            .offset {
                val point = position()
                IntOffset((point.x - MoonglishSize.tabIndicatorWidth.toPx() / 2).roundToInt(), point.y.roundToInt())
            }.testTag(tag)
            .size(MoonglishSize.tabIndicatorWidth, MoonglishSize.tabIndicatorHeight)
            .graphicsLayer { this.alpha = alpha() }
            .clip(MoonglishRadius.full)
            .background(color),
    )
}

@Preview(name = "Claro")
@Preview(name = "Escuro", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Fonte 2x", fontScale = 2f, widthDp = 360)
@Composable
private fun MoonglishTabBarPreview() {
    val tabs =
        listOf(
            Triple(R.string.tab_today, R.drawable.ic_tab_today_filled, R.drawable.ic_tab_today_outlined),
            Triple(R.string.tab_friends, R.drawable.ic_tab_friends_filled, R.drawable.ic_tab_friends_outlined),
            Triple(R.string.tab_progress, R.drawable.ic_tab_progress_filled, R.drawable.ic_tab_progress_outlined),
            Triple(R.string.tab_account, R.drawable.ic_tab_account_filled, R.drawable.ic_tab_account_outlined),
        )
    MoonglishTheme(darkTheme = true) {
        val extended = MoonglishTheme.extendedColors
        val state = remember { MoonglishTabIndicatorState() }
        MoonglishTabIndicatorHost(state = state, selectedIndex = 0, reducedMotion = false) {
            ShortNavigationBar(
                modifier = Modifier.height(MoonglishSize.touchMin),
                containerColor = extended.mediaBackground,
            ) {
                tabs.forEachIndexed { index, (label, filled, outlined) ->
                    ShortNavigationBarItem(
                        selected = index == 0,
                        onClick = {},
                        icon = {
                            Icon(
                                painter = painterResource(if (index == 0) filled else outlined),
                                contentDescription = stringResource(label),
                                modifier =
                                    Modifier.moonglishTabIcon(
                                        state,
                                        index,
                                        pressed = { index == 1 },
                                        pressedColor = extended.tabPressed,
                                    ),
                            )
                        },
                        label = null,
                        colors =
                            ShortNavigationBarItemDefaults.colors(
                                selectedIconColor = extended.brand,
                                selectedIndicatorColor = Color.Transparent,
                            ),
                    )
                }
            }
        }
    }
}
