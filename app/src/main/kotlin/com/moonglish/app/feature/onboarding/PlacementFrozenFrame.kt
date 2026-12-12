package com.moonglish.app.feature.onboarding

import android.view.TextureView
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Lê o quadro que a `TextureView` do trecho mostra agora, no tamanho dela, para a página do item respondido ficar
 * parada nele (ticket 05, subtarefa b2). O player da S-03 é um só e carrega o próximo trecho antes de a página sair;
 * sem esta imagem, a página que sai mostraria o primeiro quadro do trecho novo.
 *
 * A leitura é na thread principal, como a `TextureView` exige, uma vez por "Responder". Os testes trocam a leitura
 * (o Robolectric não desenha vídeo).
 */
fun interface PlacementFrameGrabber {
    /** O quadro de [view]; `null` sem superfície ou quando a leitura falha. */
    fun grab(view: TextureView): ImageBitmap?
}

/** Quem lê o último quadro do trecho na S-03. */
val LocalPlacementFrameGrabber =
    staticCompositionLocalOf {
        PlacementFrameGrabber { view -> if (view.isAvailable) view.bitmap?.asImageBitmap() else null }
    }

/**
 * Lê da `TextureView` escondida da página do item respondido o primeiro quadro do trecho novo, no tamanho [width] x
 * [height] (o do vídeo), para a página que entra mostrá-lo parado até a superfície dela desenhar (ticket 05,
 * subtarefa b3). Na thread principal, uma vez por troca. Os testes trocam a leitura (o Robolectric não desenha vídeo).
 */
fun interface PlacementIncomingFrameReader {
    /** O quadro de [view]; `null` sem superfície ou quando a leitura falha. */
    fun read(
        view: TextureView,
        width: Int,
        height: Int,
    ): ImageBitmap?
}

/** Quem lê o primeiro quadro do trecho novo na S-03. */
val LocalPlacementIncomingFrameReader =
    staticCompositionLocalOf {
        PlacementIncomingFrameReader { view, width, height ->
            if (view.isAvailable && width > 0 && height > 0) view.getBitmap(width, height)?.asImageBitmap() else null
        }
    }
