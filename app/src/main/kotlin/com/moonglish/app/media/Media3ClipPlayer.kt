package com.moonglish.app.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager
import androidx.media3.exoplayer.source.preload.PreloadException
import androidx.media3.exoplayer.source.preload.PreloadManagerListener
import androidx.media3.exoplayer.source.preload.TargetPreloadStatusControl
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Player do trecho com Media3 ExoPlayer e pré-carga das 2 lições seguintes pelo
 * `DefaultPreloadManager` (P25). Toca o `hls_url` assinado do contrato, sem download: a pré-carga
 * fica só na memória do player (nenhum `Cache` em disco).
 *
 * - Áudio de mídia (`USAGE_MEDIA`): no Android, o modo silencioso cala a campainha, não a mídia,
 *   então o trecho sai com o aparelho no silencioso (D5). O player pede o foco de áudio de mídia
 *   e pausa quando o fone é desconectado.
 * - Tudo roda na thread principal (o looper do player), como o resto da UI.
 */
@OptIn(UnstableApi::class)
class Media3ClipPlayer(
    context: Context,
) : ClipPlayer {
    private var currentIndex = 0
    private val preloadStatusControl =
        TargetPreloadStatusControl<Int, DefaultPreloadManager.PreloadStatus> { feedIndex ->
            // As 2 seguintes ficam com o começo do trecho carregado; o resto não é pré-carregado.
            if (feedIndex - currentIndex in 1..PRELOAD_AHEAD) {
                DefaultPreloadManager.PreloadStatus.specifiedRangeLoaded(PRELOAD_DURATION_MS)
            } else {
                DefaultPreloadManager.PreloadStatus.PRELOAD_STATUS_NOT_PRELOADED
            }
        }
    private val preloadBuilder = DefaultPreloadManager.Builder(context.applicationContext, preloadStatusControl)

    private val player: ExoPlayer =
        preloadBuilder.buildExoPlayer(
            ExoPlayer
                .Builder(context.applicationContext)
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    // handleAudioFocus
                    true,
                ).setHandleAudioBecomingNoisy(true),
        )
    private val preloadManager: DefaultPreloadManager = preloadBuilder.build()

    /** Itens por trecho: o mesmo objeto acha a fonte pré-carregada no `DefaultPreloadManager`. */
    private val itemsByClip = mutableMapOf<String, MediaItem>()
    private val preloaded = mutableMapOf<MediaItem, Int>()

    /** Pré-cargas que falharam: o player carrega o item do zero, para o erro aparecer na tela. */
    private val failedPreloads = mutableSetOf<MediaItem>()
    private var currentClipId: String? = null

    /** O item que está no player, tocando ou parado depois de sair da lição. */
    private var playerItem: MediaItem? = null

    /** A fonte do [playerItem] veio da pré-carga: é usada uma vez só e solta quando o player troca. */
    private var playerItemFromPreload = false

    private val eventFlow =
        MutableSharedFlow<ClipPlayerEvent>(extraBufferCapacity = EVENT_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events: Flow<ClipPlayerEvent> = eventFlow.asSharedFlow()

    override val mediaPlayer: Player get() = player

    override val positionMs: Long get() = player.currentPosition

    override val durationMs: Long? get() = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }

    init {
        preloadManager.addListener(
            object : PreloadManagerListener {
                override fun onError(exception: PreloadException) {
                    failedPreloads += exception.mediaItem
                }
            },
        )
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.addListener(
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    val clipId = currentClipId ?: return
                    when (playbackState) {
                        Player.STATE_READY -> eventFlow.tryEmit(ClipPlayerEvent.Ready(clipId))
                        Player.STATE_ENDED -> eventFlow.tryEmit(ClipPlayerEvent.Ended(clipId))
                        else -> Unit
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    val clipId = currentClipId ?: return
                    eventFlow.tryEmit(ClipPlayerEvent.Failed(clipId, httpStatusOf(error)))
                }
            },
        )
    }

    override fun load(
        clipId: String,
        url: String,
        startPositionMs: Long,
    ) {
        val previous = itemsByClip[clipId]
        val item = itemFor(clipId, url)
        val oldItem = playerItem
        val oldFromPreload = playerItemFromPreload
        currentClipId = clipId
        if (failedPreloads.remove(item)) release(item)
        // O mesmo item de novo (repetir depois de um erro, voltar à lição) carrega do zero.
        val preloadedSource = if (item == oldItem) null else preloadManager.getMediaSource(item)
        if (preloadedSource != null) {
            player.setMediaSource(preloadedSource, startPositionMs)
        } else {
            player.setMediaItem(item, startPositionMs)
        }
        playerItem = item
        playerItemFromPreload = preloadedSource != null
        player.prepare()
        // Só depois de o player trocar de fonte: a pré-carga já usada sai, e o item da URL antiga
        // (renovada) também.
        if (oldItem != null && oldFromPreload) release(oldItem)
        if (previous != null && previous != item) release(previous)
    }

    override fun play() = player.play()

    override fun pause() = player.pause()

    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    override fun setSlow(slow: Boolean) = player.setPlaybackSpeed(if (slow) SLOW_SPEED else NORMAL_SPEED)

    /**
     * Para o trecho na hora, sem soltar o decodificador: `stop()` do ExoPlayer solta o codec, e a
     * troca da superfície de vídeo na página seguinte fica esperando por isso na thread principal,
     * o que trava o deslizar logo depois do encaixe. O próximo [load] troca a mídia.
     */
    override fun stop() {
        currentClipId = null
        player.pause()
        player.setPlaybackSpeed(NORMAL_SPEED)
    }

    override fun preload(
        requests: List<PreloadRequest>,
        currentIndex: Int,
    ) {
        this.currentIndex = currentIndex
        // O item que está no player nunca é solto nem recolocado: a fonte dele está em uso.
        val playingItem = playerItem
        val wanted =
            requests
                .associate { itemFor(it.clipId, it.url) to it.feedIndex }
                .filterKeys { it != playingItem }
        // Solta o que saiu da janela das 2 seguintes.
        preloaded.keys.filter { it !in wanted && it != playingItem }.forEach(::release)
        wanted.forEach { (item, feedIndex) ->
            if (preloaded[item] != feedIndex) {
                if (item in preloaded) release(item)
                preloadManager.add(item, feedIndex)
                preloaded[item] = feedIndex
            }
        }
        preloadManager.setCurrentPlayingIndex(currentIndex)
        preloadManager.invalidate()
    }

    override fun release() {
        preloadManager.release()
        player.release()
    }

    private fun release(item: MediaItem) {
        failedPreloads.remove(item)
        if (preloaded.remove(item) != null) preloadManager.remove(item)
    }

    /** O item do trecho; uma URL nova (renovada) cria outro item, e o antigo é solto depois. */
    private fun itemFor(
        clipId: String,
        url: String,
    ): MediaItem {
        val existing = itemsByClip[clipId]
        if (existing != null && existing.localConfiguration?.uri?.toString() == url) return existing
        return MediaItem
            .Builder()
            .setMediaId(clipId)
            .setUri(url)
            .build()
            .also { itemsByClip[clipId] = it }
    }

    private companion object {
        const val PRELOAD_AHEAD = 2
        const val PRELOAD_DURATION_MS = 3_000L
        const val SLOW_SPEED = 0.75f
        const val NORMAL_SPEED = 1f
        const val EVENT_BUFFER = 16

        /** Status HTTP da resposta que derrubou a reprodução, se houve (401 e 403: URL recusada). */
        fun httpStatusOf(error: PlaybackException): Int? =
            generateSequence<Throwable>(error) { it.cause }
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                .firstOrNull()
                ?.responseCode
    }
}
