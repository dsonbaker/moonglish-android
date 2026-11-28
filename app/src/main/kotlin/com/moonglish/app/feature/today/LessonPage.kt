package com.moonglish.app.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.moonglish.app.R
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishShapes
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.MoonglishTheme

/**
 * Página parada de uma Lição no feed (S-09, estados.md seções 4.2 e 10): quadro do trecho (por
 * enquanto um quadro de espera, a lista não traz imagem), obra e nível. A redução foco não
 * aparece antes da resposta, para não entregar a lacuna. Tocar o trecho, etapas e exercícios
 * chegam no ticket 04.
 *
 * Leitor de tela: a obra e o nível são lidos juntos, com as ações "Próxima lição" e "Lição
 * anterior" (seção 4.4) para trocar de lição sem o gesto de deslizar.
 */
@Composable
fun LessonPage(
    lesson: TodayLesson,
    onNext: () -> Unit,
    onPrevious: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val nextLabel = stringResource(R.string.lesson_menu_next)
    val previousLabel = stringResource(R.string.lesson_menu_previous)
    val media = MoonglishTheme.extendedColors
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(media.mediaBackground),
    ) {
        ClipFramePlaceholder(Modifier.fillMaxSize())
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, media.mediaScrim)))
                    .padding(
                        start = MoonglishSpacing.md,
                        end = MoonglishSpacing.md,
                        top = MoonglishSpacing.xl,
                        bottom = MoonglishSpacing.lg,
                    ).semantics(mergeDescendants = true) {
                        customActions =
                            buildList {
                                add(
                                    CustomAccessibilityAction(nextLabel) {
                                        onNext()
                                        true
                                    },
                                )
                                if (onPrevious != null) {
                                    add(
                                        CustomAccessibilityAction(previousLabel) {
                                            onPrevious()
                                            true
                                        },
                                    )
                                }
                            }
                    }.testTag(TodayTestTags.LESSON_INFO),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            ) {
                Text(
                    text = lesson.workTitle,
                    style = MoonglishTypography.itemTitle,
                    color = media.onMedia,
                    modifier = Modifier.weight(1f, fill = false),
                )
                LevelChip(level = lesson.cefrLevel)
            }
        }
        if (lesson.completed) {
            DoneBadge(
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(MoonglishSpacing.md),
            )
        }
    }
}

@Composable
private fun LevelChip(
    level: String,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.lesson_level_a11y, level)
    val onMedia = MoonglishTheme.extendedColors.onMedia
    Text(
        text = stringResource(R.string.lesson_level, level),
        style = MoonglishTypography.label,
        color = onMedia,
        modifier =
            modifier
                .border(Dp.Hairline, onMedia, MoonglishShapes.small)
                .padding(horizontal = MoonglishSpacing.sm, vertical = MoonglishSpacing.xs)
                .semantics { contentDescription = description },
    )
}

/** Selo "Concluída" de uma lição já feita, revisitada (seção 4.2). */
@Composable
private fun DoneBadge(modifier: Modifier = Modifier) {
    val media = MoonglishTheme.extendedColors
    Row(
        modifier =
            modifier
                .clip(MoonglishRadius.full)
                .background(media.mediaScrim)
                .padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_check),
            // O texto ao lado já diz o estado.
            contentDescription = null,
            tint = media.onMedia,
            modifier = Modifier.size(MoonglishSpacing.md),
        )
        Text(
            text = stringResource(R.string.lesson_done_badge),
            style = MoonglishTypography.label,
            color = media.onMedia,
        )
    }
}

/**
 * Quadro de espera do trecho vertical 9:16 (aspect fill, quem fala no centro), como o protótipo.
 * Decorativo: o leitor de tela não passa por ele.
 */
@Composable
private fun ClipFramePlaceholder(modifier: Modifier = Modifier) {
    val figure = MaterialTheme.colorScheme.outline
    Box(modifier = modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Box(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(FRAME_ASPECT_RATIO, matchHeightConstraintsFirst = true)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(FIGURE_WIDTH_FRACTION),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(HEAD_WIDTH_FRACTION)
                        .aspectRatio(1f)
                        .clip(MoonglishRadius.full)
                        .background(figure.copy(alpha = FIGURE_ALPHA)),
                )
                Box(
                    Modifier
                        .padding(top = MoonglishSpacing.sm)
                        .fillMaxWidth()
                        .aspectRatio(BODY_ASPECT_RATIO)
                        .clip(RoundedCornerShape(topStartPercent = BODY_CORNER_PERCENT, topEndPercent = BODY_CORNER_PERCENT))
                        .background(figure.copy(alpha = FIGURE_ALPHA)),
                )
            }
        }
    }
}

private const val FRAME_ASPECT_RATIO = 9f / 16f
private const val FIGURE_WIDTH_FRACTION = 0.46f
private const val HEAD_WIDTH_FRACTION = 0.48f
private const val BODY_ASPECT_RATIO = 1.6f
private const val BODY_CORNER_PERCENT = 48
private const val FIGURE_ALPHA = 0.45f
