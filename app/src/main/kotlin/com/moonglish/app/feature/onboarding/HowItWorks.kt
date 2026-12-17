package com.moonglish.app.feature.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishEasing
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.today.SwipeHint
import com.moonglish.app.feature.today.rememberScreenReaderEnabled
import com.moonglish.app.feature.today.requestFocusAfterFrame
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Tags da S-45. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object HowItWorksTestTags {
    const val SCREEN = "how_screen"
    const val FRAME = "how_frame"
    const val PANEL = "how_panel"
    const val HINT = "how_hint"
    const val GOT_IT = "how_got_it"

    /** O que entra de baixo com o gesto, no lugar da primeira lição, até Hoje aparecer. */
    const val NEXT = "how_next"
}

/** As duas páginas do gesto: a S-45 e, embaixo dela, a entrada da primeira lição. */
private const val HOW_PAGES = 2
private const val LESSON_PAGE = 1

/**
 * S-45 Como funciona (hub docs/design/onboarding/estados.md, seção 7; spec H6), de borda a borda, sem o Lumi.
 *
 * - O quadro de exemplo parado (`ill_s45_cena_exemplo`, 9:16) em tela cheia, com corte para preencher (aspect fill), e
 *   `media-background` atrás. Ele não troca com o tema: é o "vídeo" da tela.
 * - No pé, o painel em `media-scrim` (até o fim da tela, por trás da barra de navegação) com a dica de deslizar da S-11
 *   ([SwipeHint], em `on-media`; a mão sobe três vezes e para), a linha e "Entendi". A 200%, se o painel passar da metade
 *   da tela, o texto rola por dentro e "Entendi" fica sempre à vista.
 * - O gesto é o do feed da lição: um pager vertical com o mesmo `PagerDefaults.flingBehavior` (o mesmo limiar). Deslizar
 *   para cima uma vez leva o quadro com o dedo e a lição entra de baixo; soltar antes do limiar devolve o quadro.
 *   Deslizar para baixo não faz nada (o quadro resiste e volta). [onDone] recebe se foi pelo gesto.
 * - "Entendi" faz a mesma passagem; com Reduzir movimento ([reducedMotion]) a dica fica parada, o gesto encaixa sem
 *   animação e "Entendi" sai por esmaecimento de 200 ms.
 * - Leitor de tela: o sistema anuncia `onboarding_how_title` ao entrar e o foco vai para a dica (cabeçalho); depois a
 *   linha, o quadro (imagem com `onboarding_how_frame_a11y`) e "Entendi", com a ação dita. Com ele ligado, o deslize de
 *   um dedo move o foco (o pager não rola) e "Entendi" é o caminho; a mão não anima.
 */
@Composable
fun HowItWorksScreen(
    onDone: (byGesture: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
    screenReader: Boolean = rememberScreenReaderEnabled(),
) {
    val latestDone by rememberUpdatedState(onDone)
    val pager = rememberPagerState { HOW_PAGES }
    val scope = rememberCoroutineScope()
    var byButton by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.first { it == LESSON_PAGE }
        latestDone(!byButton)
    }
    val gotIt: () -> Unit = {
        if (!leaving) {
            leaving = true
            byButton = true
            scope.launch {
                if (reducedMotion) {
                    fade.animateTo(0f, tween(MoonglishMotion.SHORT_MILLIS, easing = MoonglishEasing.Exit))
                    latestDone(false)
                } else {
                    pager.animateScrollToPage(LESSON_PAGE)
                }
            }
        }
    }
    val pane = stringResource(R.string.onboarding_how_title)
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(MoonglishTheme.extendedColors.mediaBackground)
                .semantics { paneTitle = pane }
                .testTag(HowItWorksTestTags.SCREEN),
    ) {
        VerticalPager(
            state = pager,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = fade.value },
            userScrollEnabled = !screenReader && !leaving,
            // O mesmo encaixe do feed da lição (o mesmo limiar); com Reduzir movimento, sem animação ao soltar.
            flingBehavior =
                if (reducedMotion) {
                    PagerDefaults.flingBehavior(state = pager, snapAnimationSpec = snap())
                } else {
                    PagerDefaults.flingBehavior(state = pager)
                },
        ) { page ->
            if (page == LESSON_PAGE) {
                Box(Modifier.fillMaxSize().testTag(HowItWorksTestTags.NEXT))
            } else {
                HowItWorksPage(reducedMotion = reducedMotion || screenReader, onGotIt = gotIt)
            }
        }
    }
}

@Composable
private fun HowItWorksPage(
    reducedMotion: Boolean,
    onGotIt: () -> Unit,
) {
    val frameA11y = stringResource(R.string.onboarding_how_frame_a11y)
    val hintFocus = remember { FocusRequester() }
    LaunchedEffect(hintFocus) { hintFocus.requestFocusAfterFrame() }
    BoxWithConstraints(Modifier.fillMaxSize().semantics { isTraversalGroup = true }) {
        Image(
            painter = painterResource(R.drawable.ill_s45_cena_exemplo),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier
                    .fillMaxSize()
                    // A tag antes do clearAndSetSemantics: depois dele, ela seria apagada junto.
                    .testTag(HowItWorksTestTags.FRAME)
                    // Atrás do painel na tela, mas lido depois da linha (estados.md, seção 10).
                    .clearAndSetSemantics {
                        contentDescription = frameA11y
                        role = Role.Image
                        traversalIndex = 1f
                    },
        )
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight / 2)
                    .testTag(HowItWorksTestTags.PANEL)
                    .background(MoonglishTheme.extendedColors.mediaScrim)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(
                        start = MoonglishSpacing.lg,
                        end = MoonglishSpacing.lg,
                        top = MoonglishSpacing.lg,
                        bottom = MoonglishSpacing.md,
                    ),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.lg),
        ) {
            val onMedia = MoonglishTheme.extendedColors.onMedia
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SwipeHint(
                    visible = true,
                    reducedMotion = reducedMotion,
                    color = onMedia,
                    text = stringResource(R.string.onboarding_how_hint),
                    textStyle = MoonglishTypography.itemTitle,
                    textModifier =
                        Modifier
                            .focusRequester(hintFocus)
                            .focusable()
                            .semantics { heading() }
                            .testTag(HowItWorksTestTags.HINT),
                )
                Text(
                    text = stringResource(R.string.onboarding_how_body),
                    style = MoonglishTypography.supporting,
                    color = onMedia,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            MoonglishPrimaryButton(
                text = stringResource(R.string.onboarding_how_got_it),
                onClick = onGotIt,
                onClickLabel = stringResource(R.string.onboarding_how_got_it_click_label),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .semantics { traversalIndex = 2f }
                        .testTag(HowItWorksTestTags.GOT_IT),
            )
        }
    }
}

@Preview(name = "S-45", showSystemUi = true)
@Preview(name = "S-45, fonte 200%", fontScale = 2f, showSystemUi = true)
@Composable
private fun HowItWorksPreview() {
    MoonglishTheme {
        HowItWorksScreen(onDone = {}, reducedMotion = true, screenReader = false)
    }
}
