package com.moonglish.app.navigation

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowSizeClass
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.feature.comingsoon.ComingSoonScreen
import com.moonglish.app.feature.comingsoon.comingSoonContentFor

/**
 * Casca do app: barra com as 4 abas e o conteúdo da aba atual.
 *
 * NavigationBar do M3 em telas compactas e médias; NavigationRail em largura expandida
 * (docs/design/licao/estados.md, seção 4).
 */
@Composable
fun MoonglishApp(
    privacyPolicyUrl: String,
    modifier: Modifier = Modifier,
) {
    val navigationState = rememberNavigationState()
    val navigator = remember(navigationState) { Navigator(navigationState) }
    val uriHandler = LocalUriHandler.current
    val layoutType = navigationSuiteTypeFor(currentWindowAdaptiveInfo().windowSizeClass)

    val entryProvider =
        entryProvider {
            TopLevelDestination.entries.forEach { destination ->
                entry(destination.route) {
                    ComingSoonScreen(
                        content = comingSoonContentFor(destination),
                        onSeeTodayLessons = { navigator.selectTab(TopLevelDestination.TODAY) },
                        onOpenPrivacyPolicy = { uriHandler.openUri(privacyPolicyUrl) },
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
        modifier = modifier,
        layoutType = layoutType,
    ) {
        NavDisplay(
            entries = navigationState.toDecoratedEntries(entryProvider),
            onBack = navigator::goBack,
            // Troca de aba por esmaecimento curto (motion.duration.short), sem deslizar.
            transitionSpec = { tabFade() },
            popTransitionSpec = { tabFade() },
            predictivePopTransitionSpec = { tabFade() },
        )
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
