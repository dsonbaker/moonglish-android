package com.moonglish.app.feature.comingsoon

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.navigation.TopLevelDestination

/** Tags estáveis para os testes de UI. */
object ComingSoonTestTags {
    const val TODAY_ACTION = "coming_soon_today_action"
    const val PRIVACY_POLICY = "coming_soon_privacy_policy"
}

/**
 * Aba ainda sem conteúdo: título da aba e aviso "chega em breve" centralizado. É o único estado
 * desta tela (estados.md, seção 7): ela é estática e não chama a API, então não tem carregando,
 * erro nem offline.
 */
@Composable
fun ComingSoonScreen(
    content: ComingSoonContent,
    onSeeTodayLessons: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .fillMaxWidth()
                    .padding(horizontal = MoonglishSpacing.md),
        ) {
            Text(
                text = stringResource(content.screenTitleRes),
                style = MoonglishTypography.screenTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier =
                    Modifier
                        .padding(top = MoonglishSpacing.md, bottom = MoonglishSpacing.xs)
                        .semantics { heading() },
            )
            Spacer(Modifier.weight(1f))
            ComingSoonNotice(
                content = content,
                onSeeTodayLessons = onSeeTodayLessons,
                onOpenPrivacyPolicy = onOpenPrivacyPolicy,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ComingSoonNotice(
    content: ComingSoonContent,
    onSeeTodayLessons: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        // Decorativo: o título logo abaixo já diz qual é a área.
        Icon(
            painter = painterResource(content.iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(MoonglishSize.touchMin),
        )
        Text(
            text = stringResource(content.titleRes),
            style = MoonglishTypography.sectionTitle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(content.bodyRes),
            style = MoonglishTypography.body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = MoonglishSpacing.sm),
        )
        if (content.showTodayAction) {
            FilledTonalButton(
                onClick = onSeeTodayLessons,
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .testTag(ComingSoonTestTags.TODAY_ACTION),
            ) {
                Text(text = stringResource(R.string.soon_action_today))
            }
        }
        if (content.showPrivacyPolicy) {
            TextButton(
                onClick = onOpenPrivacyPolicy,
                modifier =
                    Modifier
                        .heightIn(min = MoonglishSize.touchMin)
                        .testTag(ComingSoonTestTags.PRIVACY_POLICY),
            ) {
                Text(text = stringResource(R.string.account_privacy_link))
            }
        }
    }
}

@Preview(name = "Conta, claro", showBackground = true)
@Preview(name = "Conta, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Conta, fonte 200%", fontScale = 2f, showBackground = true)
@Composable
private fun ComingSoonAccountPreview() {
    MoonglishTheme {
        Surface {
            ComingSoonScreen(
                content = comingSoonContentFor(TopLevelDestination.ACCOUNT),
                onSeeTodayLessons = {},
                onOpenPrivacyPolicy = {},
            )
        }
    }
}

@Preview(name = "Amigos, claro", showBackground = true)
@Preview(name = "Amigos, escuro", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ComingSoonFriendsPreview() {
    MoonglishTheme {
        Surface {
            ComingSoonScreen(
                content = comingSoonContentFor(TopLevelDestination.FRIENDS),
                onSeeTodayLessons = {},
                onOpenPrivacyPolicy = {},
            )
        }
    }
}
