package com.moonglish.app.feature.today

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * O fundo do exercício (P32): o quadro em que o vídeo parou, lido da `TextureView` da página em
 * [STILL_WIDTH] x [STILL_HEIGHT] pixels, uma vez por abertura do exercício, e borrado. A tela amplia
 * a imagem com filtro bilinear, que termina de borrar. Fica só na memória da página.
 *
 * A leitura ([grab]) é na thread principal, como a `TextureView` exige, e pequena: a GPU entrega a
 * imagem já reduzida. O borrão roda em [blurDispatcher]. Sem imagem (a `TextureView` ainda sem
 * superfície, ou a leitura falhou), o fundo fica com a imagem do `poster_blurhash` (P31).
 */
class ExerciseStillFrames(
    private val grab: (TextureView) -> Bitmap? = ::grabStillFrame,
    private val blurDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    /** O quadro parado de [view], pequeno e borrado; `null` quando não deu para ler. */
    suspend fun capture(view: TextureView): ImageBitmap? {
        val small = grab(view) ?: return null
        return withContext(blurDispatcher) { blurStill(small) }.asImageBitmap()
    }

    companion object {
        /** Largura lida da `TextureView`: o suficiente para as cores e as manchas do quadro. */
        const val STILL_WIDTH = 36

        /** Altura na proporção 9:16 do trecho vertical (D-24). */
        const val STILL_HEIGHT = 64

        /** Raio do borrão em pixels da imagem pequena (cada um vira cerca de 30 na tela). */
        const val BLUR_RADIUS = 2
    }
}

/** Quem lê o quadro parado do vídeo da página. Os testes trocam pela própria leitura. */
val LocalExerciseStillFrames = staticCompositionLocalOf { ExerciseStillFrames() }

/** Lê o quadro que a [view] mostra, já reduzido; `null` sem superfície. */
fun grabStillFrame(view: TextureView): Bitmap? =
    if (view.isAvailable) {
        view.getBitmap(ExerciseStillFrames.STILL_WIDTH, ExerciseStillFrames.STILL_HEIGHT)
    } else {
        null
    }

/** [source] borrada (caixa nas duas direções), opaca, do mesmo tamanho. */
fun blurStill(
    source: Bitmap,
    radius: Int = ExerciseStillFrames.BLUR_RADIUS,
): Bitmap {
    val width = source.width
    val height = source.height
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    return Bitmap.createBitmap(boxBlur(pixels, width, height, radius), width, height, Bitmap.Config.ARGB_8888)
}

/**
 * Média de cada pixel com os vizinhos até [radius] na linha e depois na coluna; na borda, repete o
 * pixel da borda. O resultado é opaco (o vídeo não tem transparência).
 */
fun boxBlur(
    pixels: IntArray,
    width: Int,
    height: Int,
    radius: Int,
): IntArray {
    require(pixels.size == width * height)
    val rows = blurPass(pixels, width, height, radius, horizontal = true)
    return blurPass(rows, width, height, radius, horizontal = false)
}

private fun blurPass(
    pixels: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    horizontal: Boolean,
): IntArray {
    val out = IntArray(pixels.size)
    val lines = if (horizontal) height else width
    val length = if (horizontal) width else height
    val count = 2 * radius + 1
    for (line in 0 until lines) {
        for (i in 0 until length) {
            var r = 0
            var g = 0
            var b = 0
            for (k in -radius..radius) {
                val j = (i + k).coerceIn(0, length - 1)
                val pixel = if (horizontal) pixels[line * width + j] else pixels[j * width + line]
                r += (pixel shr RED_SHIFT) and CHANNEL
                g += (pixel shr GREEN_SHIFT) and CHANNEL
                b += pixel and CHANNEL
            }
            val index = if (horizontal) line * width + i else i * width + line
            out[index] = OPAQUE or ((r / count) shl RED_SHIFT) or ((g / count) shl GREEN_SHIFT) or (b / count)
        }
    }
    return out
}

private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8
private const val CHANNEL = 0xFF
private const val OPAQUE = 0xFF shl 24
