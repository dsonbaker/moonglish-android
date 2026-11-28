package com.moonglish.app.navigation

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowSizeClass
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.feature.comingsoon.ComingSoonScreen
import com.moonglish.app.feature.comingsoon.comingSoonContentFor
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
 * (docs/design/licao/estados.md, seção 4).
 *
 * Links externos abrem pelo [linkOpener] (Custom Tabs, S-29). Sem app para abrir o endereço, uma
 * snackbar acima da barra de abas diz o que fazer, e o app segue aberto.
 */
@Composable
fun MoonglishApp(
    privacyPolicyUrl: String,
    modifier: Modifier = Modifier,
    linkOpener: LinkOpener = rememberLinkOpener(),
) {
    val navigationState = rememberNavigationState()
    val navigator = remember(navigationState) { Navigator(navigationState) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val noBrowserMessage = stringResource(R.string.account_privacy_no_browser)
    val openPrivacyPolicy: () -> Unit = {
        val result = linkOpener.open(privacyPolicyUrl)
        // Um aviso por vez: tocar de novo enquanto ele aparece não empilha outro.
        if (result == LinkOpenResult.NO_APP && snackbarHostState.currentSnackbarData == null) {
            scope.launch { snackbarHostState.showSnackbar(noBrowserMessage) }
        }
    }
    val layoutType = navigationSuiteTypeFor(currentWindowAdaptiveInfo().windowSizeClass)

    val entryProvider =
        entryProvider {
            TopLevelDestination.entries.forEach { destination ->
                entry(destination.route) {
                    ComingSoonScreen(
                        content = comingSoonContentFor(destination),
                        onSeeTodayLessons = { navigator.selectTab(TopLevelDestination.TODAY) },
                        onOpenPrivacyPolicy = openPrivacyPolicy,
                    )
                }
            }
        }

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            TopLevelDestination.entries.forEach { destination ->
                val selected = destination == navigationState.currentDestination
                item(
                    selected = selected,
                    onClick = { navigator.selectTab(destination) },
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
                    label = { Text(stringResource(destination.labelRes)) },
                    modifier = Modifier.testTag(destination.testTag),
                )
            }
        },
        // Raiz da UI: as testTags viram resource-id para o Maestro (plano de teste, dependência M1).
        modifier = modifier.semantics { testTagsAsResourceId = true },
        layoutType = layoutType,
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

private fun tabFade(): ContentTransform =
    fadeIn(tween(MoonglishMotion.SHORT_MILLIS)) togetherWith fadeOut(tween(MoonglishMotion.SHORT_MILLIS))

/** Barra inferior até a largura expandida (840 dp); dali em diante, trilho lateral. */
fun navigationSuiteTypeFor(windowSizeClass: WindowSizeClass): NavigationSuiteType =
    if (windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)) {
        NavigationSuiteType.NavigationRail
    } else {
        NavigationSuiteType.NavigationBar
    }
