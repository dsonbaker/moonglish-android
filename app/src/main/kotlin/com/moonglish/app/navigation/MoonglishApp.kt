package com.moonglish.app.navigation

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowSizeClass
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.account.AccountPrivacySection
import com.moonglish.app.feature.comingsoon.ComingSoonScreen
import com.moonglish.app.feature.comingsoon.comingSoonContentFor
import com.moonglish.app.feature.consent.ConsentSheet
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.lesson.LessonFeedViewModel
import com.moonglish.app.feature.today.TodayScreen
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.links.LinkOpener
import com.moonglish.app.links.rememberLinkOpener
import kotlinx.coroutines.launch

/** Tags estáveis da casca. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object MoonglishAppTestTags {
    const val SNACKBAR_HOST = "app_snackbar_host"
}

/**
 * Casca do app: barra com as 4 abas e o conteúdo da aba atual.
 *
 * NavigationBar do M3 em telas compactas e médias; NavigationRail em largura expandida
 * (docs/design/licao/estados.md, seção 6). Em Hoje, a barra fica escura sobre `media-background`
 * (F2) e os ícones da barra de status ficam claros sobre o feed.
 *
 * A lição da página encaixada de Hoje toca pelo [lessonViewModel] (S-09): trocar de aba sai da
 * lição, ir para segundo plano só pausa, e o trecho espera a resposta à S-40 (Q1).
 *
 * A S-40 aparece por cima de tudo na primeira abertura (seção 18). Links externos abrem pelo
 * [linkOpener] (Custom Tabs, S-29); sem app para o endereço, uma snackbar acima da barra de abas
 * diz o que fazer, e o app segue aberto.
 */
@Composable
fun MoonglishApp(
    privacyPolicyUrl: String,
    modifier: Modifier = Modifier,
    linkOpener: LinkOpener = rememberLinkOpener(),
    todayViewModel: TodayViewModel = viewModel(factory = TodayViewModel.Factory),
    consentViewModel: ConsentViewModel = viewModel(factory = ConsentViewModel.Factory),
    lessonViewModel: LessonFeedViewModel = viewModel(factory = LessonFeedViewModel.Factory),
) {
    val navigationState = rememberNavigationState()
    val navigator = remember(navigationState) { Navigator(navigationState) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val noBrowserMessage = stringResource(R.string.account_privacy_no_browser)
    val saveErrorMessage = stringResource(R.string.account_analytics_save_error)
    val openPrivacyPolicy: () -> Unit = {
        val result = linkOpener.open(privacyPolicyUrl)
        // Um aviso por vez: tocar de novo enquanto ele aparece não empilha outro.
        if (result == LinkOpenResult.NO_APP && snackbarHostState.currentSnackbarData == null) {
            scope.launch { snackbarHostState.showSnackbar(noBrowserMessage) }
        }
    }
    val layoutType = navigationSuiteTypeFor(currentWindowAdaptiveInfo().windowSizeClass)

    val todayState by todayViewModel.uiState.collectAsStateWithLifecycle()
    val consentState by consentViewModel.uiState.collectAsStateWithLifecycle()
    val lessonState by lessonViewModel.state.collectAsStateWithLifecycle()
    // Lida só dentro da legenda e da barra de tempo (leitura adiada), não aqui.
    val lessonPosition = lessonViewModel.position.collectAsStateWithLifecycle()
    val pagePlayers by lessonViewModel.pagePlayers.collectAsStateWithLifecycle()
    val firstFramePages by lessonViewModel.firstFramePages.collectAsStateWithLifecycle()
    var todayReselectRequests by remember { mutableIntStateOf(0) }
    var todayFocusRequests by remember { mutableIntStateOf(0) }
    var consentSheetWasVisible by remember { mutableStateOf(false) }

    // Q1: o trecho só toca sozinho depois da resposta à S-40 (e 300 ms depois de ela sair).
    LaunchedEffect(consentState.playbackAllowed) { lessonViewModel.setPlaybackAllowed(consentState.playbackAllowed) }
    // Ao fechar a S-40, o foco vai para a obra da página ou o título do estado de Hoje (18.8), antes
    // de o trecho começar.
    LaunchedEffect(consentState.sheetVisible) {
        if (consentState.sheetVisible) {
            consentSheetWasVisible = true
        } else if (consentSheetWasVisible) {
            consentSheetWasVisible = false
            todayFocusRequests++
        }
    }
    // Segundo plano pausa o trecho e, na volta, ele fica pausado; não é saída da lição (Q5).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { lessonViewModel.onAppBackground() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { lessonViewModel.onAppForeground() }
    val tabLabels = TopLevelDestination.entries.map { stringResource(it.labelRes) }

    LaunchedEffect(consentState.saveFailed) {
        if (consentState.saveFailed) {
            // No escopo da tela: consumir o erro muda a chave deste efeito, e a snackbar não pode
            // ser cancelada junto.
            scope.launch { snackbarHostState.showSnackbar(saveErrorMessage) }
            consentViewModel.onSaveErrorShown()
        }
    }

    val entryProvider =
        entryProvider {
            entry(TopLevelDestination.TODAY.route) {
                TodayScreen(
                    state = todayState,
                    onRetry = todayViewModel::retry,
                    reselectRequests = todayReselectRequests,
                    lessonState = lessonState,
                    lessonActions = lessonViewModel,
                    pagePlayers = pagePlayers,
                    firstFramePages = firstFramePages,
                    focusRequests = todayFocusRequests,
                    positionMs = { lessonPosition.value },
                )
            }
            listOf(TopLevelDestination.FRIENDS, TopLevelDestination.PROGRESS).forEach { destination ->
                entry(destination.route) {
                    ComingSoonScreen(
                        content = comingSoonContentFor(destination),
                        onSeeTodayLessons = { navigator.selectTab(TopLevelDestination.TODAY) },
                    )
                }
            }
            entry(TopLevelDestination.ACCOUNT.route) {
                ComingSoonScreen(
                    content = comingSoonContentFor(TopLevelDestination.ACCOUNT),
                    onSeeTodayLessons = { navigator.selectTab(TopLevelDestination.TODAY) },
                    footer = {
                        AccountPrivacySection(
                            analyticsEnabled = consentState.analyticsEnabled,
                            onAnalyticsToggle = consentViewModel::onAnalyticsToggle,
                            onOpenPrivacyPolicy = openPrivacyPolicy,
                        )
                    },
                )
            }
        }

    val onToday = navigationState.currentDestination == TopLevelDestination.TODAY
    // Trocar de aba sai da lição sem confirmação; voltar para Hoje recomeça a lição da página.
    LaunchedEffect(onToday) { lessonViewModel.onTodayVisibilityChanged(onToday) }
    val shellDark = onToday || isSystemInDarkTheme()
    LightStatusBarIcons(enabled = !shellDark)

    // Hoje é sempre escuro, com a barra de abas sobre `media-background`; as outras abas seguem
    // o tema do sistema (F2, estados.md seção 7).
    MoonglishTheme(darkTheme = shellDark) {
        val mediaBackground = MoonglishTheme.extendedColors.mediaBackground
        NavigationSuiteScaffold(
            navigationSuiteItems = {
                TopLevelDestination.entries.forEach { destination ->
                    val selected = destination == navigationState.currentDestination
                    item(
                        selected = selected,
                        onClick = {
                            if (selected && destination == TopLevelDestination.TODAY) {
                                todayReselectRequests++
                            } else {
                                navigator.selectTab(destination)
                            }
                        },
                        icon = {
                            Icon(
                                painter =
                                    painterResource(
                                        if (selected) destination.selectedIconRes else destination.unselectedIconRes,
                                    ),
                                // O rótulo visível já nomeia a aba para o leitor de tela.
                                contentDescription = null,
                            )
                        },
                        label = { TabLabel(stringResource(destination.labelRes), tabLabels) },
                        modifier = Modifier.testTag(destination.testTag),
                    )
                }
            },
            // Raiz da UI: as testTags viram resource-id para o Maestro (plano de teste, dependência M1).
            modifier = modifier.semantics { testTagsAsResourceId = true },
            layoutType = layoutType,
            navigationSuiteColors =
                if (onToday) {
                    NavigationSuiteDefaults.colors(
                        navigationBarContainerColor = mediaBackground,
                        navigationRailContainerColor = mediaBackground,
                    )
                } else {
                    NavigationSuiteDefaults.colors()
                },
        ) {
            Box(Modifier.fillMaxSize()) {
                NavDisplay(
                    entries = navigationState.toDecoratedEntries(entryProvider),
                    onBack = navigator::goBack,
                    // Troca de aba por esmaecimento curto (motion.duration.short), sem deslizar.
                    transitionSpec = { tabFade() },
                    popTransitionSpec = { tabFade() },
                    predictivePopTransitionSpec = { tabFade() },
                )
                // Snackbar M3 acima da barra de abas, como as outras mensagens curtas (estados.md).
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .testTag(MoonglishAppTestTags.SNACKBAR_HOST),
                )
            }
        }
    }

    // A S-40 segue o tema do sistema, mesmo com Hoje escuro por trás (seção 18.8).
    if (consentState.sheetVisible) {
        ConsentSheet(
            onAccept = consentViewModel::onAccept,
            onDecline = consentViewModel::onDecline,
            onDismiss = consentViewModel::onDismiss,
            onOpenPrivacyPolicy = openPrivacyPolicy,
        )
    }
}

/**
 * Menor escala do rótulo da aba em relação ao estilo da barra. Com a fonte do sistema em 200%,
 * o rótulo no menor tamanho ainda fica do tamanho que tem com a fonte em 100%.
 */
private const val TAB_LABEL_MIN_SCALE = 0.5f

/** Passo da busca pelo tamanho do rótulo, o mesmo do `TextAutoSize.StepBased` padrão. */
private const val TAB_LABEL_STEP_SP = 0.25f

/**
 * Rótulo da aba sempre inteiro e em uma linha (Material 3, Navigation bar). Com fonte grande,
 * quando um rótulo não cabe na largura da aba, os quatro diminuem juntos, só o necessário, em vez
 * de quebrar a palavra ou cortar com reticências. Todos usam a mesma escala: a maior em que o
 * rótulo mais largo de [allLabels] cabe (estados.md, seção 6).
 */
@Composable
private fun TabLabel(
    text: String,
    allLabels: List<String>,
) {
    val barStyle = LocalTextStyle.current
    val maxFontSize =
        if (barStyle.fontSize.isSp) barStyle.fontSize else MaterialTheme.typography.labelMedium.fontSize
    val textMeasurer = rememberTextMeasurer()
    val autoSize =
        remember(allLabels, barStyle, maxFontSize, textMeasurer) {
            SharedTabLabelAutoSize(
                labels = allLabels,
                style = barStyle,
                textMeasurer = textMeasurer,
                minFontSize = maxFontSize * TAB_LABEL_MIN_SCALE,
                maxFontSize = maxFontSize,
            )
        }
    Text(
        text = text,
        maxLines = 1,
        softWrap = false,
        autoSize = autoSize,
    )
}

/**
 * Autoajuste comum às abas: em vez de medir só o próprio texto, como o `StepBased`, mede todos os
 * [labels] com a largura da aba e escolhe o maior tamanho, em passos de [TAB_LABEL_STEP_SP], em
 * que todos cabem em uma linha. As abas têm a mesma largura, então as quatro chegam ao mesmo
 * tamanho.
 */
private data class SharedTabLabelAutoSize(
    val labels: List<String>,
    val style: TextStyle,
    val textMeasurer: TextMeasurer,
    val minFontSize: TextUnit,
    val maxFontSize: TextUnit,
) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(
        constraints: Constraints,
        text: AnnotatedString,
    ): TextUnit {
        if (!constraints.hasBoundedWidth || allFit(maxFontSize, constraints.maxWidth)) return maxFontSize
        val steps = ((maxFontSize.value - minFontSize.value) / TAB_LABEL_STEP_SP).toInt()
        // Maior passo em que todos cabem; o tamanho mínimo é o piso.
        var low = 0
        var high = steps
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (allFit(sizeAt(middle), constraints.maxWidth)) low = middle else high = middle - 1
        }
        return sizeAt(low)
    }

    private fun sizeAt(step: Int): TextUnit = (minFontSize.value + step * TAB_LABEL_STEP_SP).sp

    private fun TextAutoSizeLayoutScope.allFit(
        fontSize: TextUnit,
        maxWidth: Int,
    ): Boolean =
        labels.all { label ->
            !textMeasurer
                .measure(
                    text = label,
                    style = style.copy(fontSize = fontSize),
                    maxLines = 1,
                    softWrap = false,
                    constraints = Constraints(maxWidth = maxWidth),
                    density = this,
                ).didOverflowWidth
        }
}

/** Ícones da barra de status e de navegação escuros só sobre fundo claro. */
@Composable
private fun LightStatusBarIcons(enabled: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = enabled
            isAppearanceLightNavigationBars = enabled
        }
    }
}

private fun tabFade(): ContentTransform =
    fadeIn(tween(MoonglishMotion.SHORT_MILLIS)) togetherWith fadeOut(tween(MoonglishMotion.SHORT_MILLIS))

/** Barra inferior até a largura expandida (840 dp); dali em diante, trilho lateral. */
fun navigationSuiteTypeFor(windowSizeClass: WindowSizeClass): NavigationSuiteType =
    if (windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)) {
        NavigationSuiteType.NavigationRail
    } else {
        NavigationSuiteType.NavigationBar
    }
