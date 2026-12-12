package com.moonglish.app.media

import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.modifiers.resizeWithContentScale
import androidx.media3.ui.compose.state.rememberPresentationState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * O vídeo do trecho numa `TextureView`, como o `ContentFrame` do media3-ui-compose 1.11.1 com
 * `SURFACE_TYPE_TEXTURE_VIEW` (mesma presença na árvore, mesmo redimensionamento por [contentScale],
 * mesmo [shutter] até o primeiro quadro e a mesma troca de player na `TextureView`), com uma
 * diferença: entrega a `TextureView` em [onTextureView] (`null` quando ela sai). O exercício lê dela
 * o quadro em que o vídeo parou para o fundo borrado (P32).
 *
 * A troca de player segue o `PlayerSurfaceInternal` do Media3 (Apache 2.0): a `TextureView` passa
 * para o player novo na hora e, com o player nulo, só é solta depois, na thread principal, porque o
 * player pode já ter ido para a `TextureView` de outra página (sem criar uma superfície provisória).
 */
@OptIn(UnstableApi::class)
@Composable
fun ClipFrame(
    player: Player?,
    contentScale: ContentScale,
    onTextureView: (TextureView?) -> Unit,
    modifier: Modifier = Modifier,
    shutter: @Composable () -> Unit,
) {
    val presentationState = rememberPresentationState(player)
    var view by remember { mutableStateOf<TextureView?>(null) }
    val currentOnTextureView by rememberUpdatedState(onTextureView)

    // Sempre na árvore: fora dela, o player não avisaria o primeiro quadro e a superfície nunca
    // apareceria (o mesmo motivo do ContentFrame).
    AndroidView(
        modifier = modifier.resizeWithContentScale(contentScale, presentationState.videoSizeDp),
        factory = ::ClipTextureView,
        onReset = {},
        update = { view = it },
    )

    view?.let { textureView ->
        DisposableEffect(textureView) {
            currentOnTextureView(textureView)
            onDispose { currentOnTextureView(null) }
        }
        LaunchedEffect(textureView, player) {
            if (player != null) {
                textureView.attachedPlayer?.let { previous ->
                    if (previous != player && previous.isCommandAvailable(Player.COMMAND_SET_VIDEO_SURFACE)) {
                        previous.clearVideoTextureView(textureView)
                    }
                }
                if (player.isCommandAvailable(Player.COMMAND_SET_VIDEO_SURFACE)) {
                    player.setVideoTextureView(textureView)
                    textureView.attachedPlayer = player
                }
            } else {
                withContext(Dispatchers.Main) {
                    textureView.attachedPlayer?.let { previous ->
                        if (previous.isCommandAvailable(Player.COMMAND_SET_VIDEO_SURFACE)) {
                            previous.clearVideoTextureView(textureView)
                        }
                        textureView.attachedPlayer = null
                    }
                }
            }
        }
    }

    if (presentationState.coverSurface) {
        shutter()
    }
}

/** O player que está desenhando nesta `TextureView` (guardado na própria view, como no Media3). */
private var TextureView.attachedPlayer: Player?
    get() = tag as? Player
    set(player) {
        tag = player
    }
