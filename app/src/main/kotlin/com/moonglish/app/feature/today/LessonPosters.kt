package com.moonglish.app.feature.today

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.moonglish.app.media.BlurHash
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * As imagens borradas do `poster_blurhash` das lições perto da página encaixada (P31c): a da página
 * e as [NEIGHBORS_EACH_SIDE] de cada lado, no máximo 6 vizinhas. Mais longe, a imagem é solta.
 *
 * Cada imagem é decodificada uma vez, fora da thread principal ([decodeDispatcher]), em
 * [POSTER_WIDTH] x [POSTER_HEIGHT] pixels: pequena, ampliada na tela com o enquadramento do vídeo.
 * Código nulo ou inválido não tem imagem, e a página fica com o fundo de mídia de hoje.
 */
class LessonPosters(
    private val scope: CoroutineScope,
    private val decodeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val decode: (String) -> ImageBitmap? = ::decodePoster,
) {
    private val imagesFlow = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())

    /** Imagem de cada lição já decodificada, pelo id da lição. */
    val images: StateFlow<Map<String, ImageBitmap>> = imagesFlow.asStateFlow()

    /** O código de cada lição que está na janela (decodificado, decodificando ou inválido). */
    private val hashes = mutableMapOf<String, String>()
    private val jobs = mutableMapOf<String, Job>()

    /**
     * A página [currentIndex] encaixou no feed de [lessons] (o item de fim fica depois da última):
     * decodifica as imagens da janela que faltam e solta as de fora.
     */
    fun keepAround(
        currentIndex: Int,
        lessons: List<TodayLesson>,
    ) {
        val wanted =
            windowAround(currentIndex, lessons.size)
                .mapNotNull { index -> lessons[index].let { lesson -> lesson.posterBlurHash?.let { lesson.id to it } } }
                .toMap()
        hashes.keys
            .filter { id -> wanted[id] != hashes[id] }
            .forEach { id ->
                hashes -= id
                jobs.remove(id)?.cancel()
            }
        imagesFlow.update { images -> images.filterKeys { it in hashes } }
        wanted.forEach { (id, hash) ->
            if (id in hashes) return@forEach
            hashes[id] = hash
            jobs[id] =
                scope.launch {
                    val image = withContext(decodeDispatcher) { decode(hash) }
                    jobs -= id
                    if (image != null && hashes[id] == hash) imagesFlow.update { it + (id to image) }
                }
        }
    }

    companion object {
        /** Lições de cada lado da página encaixada com a imagem pronta: 6 vizinhas no total. */
        const val NEIGHBORS_EACH_SIDE = 3

        /** Largura da imagem decodificada; a tela amplia, e o borrado não perde nada. */
        const val POSTER_WIDTH = 32

        /** Altura na proporção 9:16 do trecho vertical (D-24), para o mesmo enquadramento do vídeo. */
        val POSTER_HEIGHT: Int = (POSTER_WIDTH * VIDEO_HEIGHT_RATIO / VIDEO_WIDTH_RATIO).roundToInt()

        /**
         * As páginas de lição com a imagem pronta em volta de [currentIndex], só as que existem, da
         * mais perto para a mais longe (a página encaixada primeiro).
         */
        fun windowAround(
            currentIndex: Int,
            lessonCount: Int,
        ): List<Int> =
            (currentIndex - NEIGHBORS_EACH_SIDE..currentIndex + NEIGHBORS_EACH_SIDE)
                .filter { it in 0 until lessonCount }
                .sortedBy { abs(it - currentIndex) }
    }
}

/** Decodifica [hash] na imagem pequena da página; `null` quando o código é inválido. */
fun decodePoster(hash: String): ImageBitmap? {
    val width = LessonPosters.POSTER_WIDTH
    val height = LessonPosters.POSTER_HEIGHT
    val pixels = BlurHash.decode(hash, width, height) ?: return null
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * As imagens borradas do feed, presas à tela de Hoje: saem junto com ela.
 *
 * O escopo é o da tela, fixado na thread principal: as listas de [LessonPosters] e a imagem que a
 * tela coleta mudam só nela. Sem isso, onde o despachante da composição não fixa a thread (o dos
 * testes de Compose), a volta da decodificação seguia na thread de fundo e a tela às vezes não
 * recompunha com a imagem nova.
 */
@Composable
fun rememberLessonPosters(): LessonPosters {
    val scope = rememberCoroutineScope()
    return remember(scope) { LessonPosters(CoroutineScope(scope.coroutineContext + Dispatchers.Main.immediate)) }
}

private const val VIDEO_WIDTH_RATIO = 9f
private const val VIDEO_HEIGHT_RATIO = 16f
