package com.moonglish.app.media

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * A `TextureView` do trecho ([ClipFrame]), que conta os quadros novos que ela pegou do player ([frameUpdates]). O
 * sistema avisa `onSurfaceTextureUpdated` quando a `TextureView` usa um quadro novo da superfície: no desenho dela
 * ou numa leitura com `getBitmap`. Com isso a tela sabe se a superfície já desenhou um quadro (ticket 05 do Teste de
 * nível, subtarefa b3: a página que entra mostra uma imagem parada até lá).
 *
 * O `SurfaceTextureListener` continua sendo de quem o pôs (o player do Media3 põe e tira o dele): esta view só repassa
 * os avisos a ele, e [getSurfaceTextureListener] devolve o dele, para o player reconhecer o próprio na hora de tirar.
 */
class ClipTextureView(
    context: Context,
) : TextureView(context) {
    /** Quantos quadros novos a superfície já pegou desde que a view foi criada. Estado do Compose. */
    var frameUpdates by mutableIntStateOf(0)
        private set

    private var listener: SurfaceTextureListener? = null

    private val relay =
        object : SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(
                surface: SurfaceTexture,
                width: Int,
                height: Int,
            ) {
                listener?.onSurfaceTextureAvailable(surface, width, height)
            }

            override fun onSurfaceTextureSizeChanged(
                surface: SurfaceTexture,
                width: Int,
                height: Int,
            ) {
                listener?.onSurfaceTextureSizeChanged(surface, width, height)
            }

            // Sem ninguém, a `TextureView` solta a superfície, como faria sem listener.
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = listener?.onSurfaceTextureDestroyed(surface) ?: true

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                listener?.onSurfaceTextureUpdated(surface)
                onFrameUpdated()
            }
        }

    init {
        super.setSurfaceTextureListener(relay)
    }

    override fun setSurfaceTextureListener(listener: SurfaceTextureListener?) {
        this.listener = listener
    }

    override fun getSurfaceTextureListener(): SurfaceTextureListener? = listener

    /**
     * A superfície pegou um quadro novo. Quem chama é o sistema, pelo `onSurfaceTextureUpdated`; os testes chamam
     * direto, porque o Robolectric não desenha vídeo.
     */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    fun onFrameUpdated() {
        frameUpdates++
    }
}
