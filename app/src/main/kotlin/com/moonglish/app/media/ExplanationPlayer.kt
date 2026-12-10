package com.moonglish.app.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * O player da Explicação do erro (S-10): toca uma mídia por vez, a ocorrência em tela cheia ou o
 * trecho da lição a 0,75x ("Ouvir a 0,75x"). O trecho da página fica pausado enquanto a S-10 está
 * aberta, então só uma mídia toca no app (estados.md seção 11). Os eventos usam os mesmos tipos do
 * player do feed, sempre com o id do trecho carregado. A implementação real é [Media3ExplanationPlayer];
 * os testes usam um falso.
 */
interface ExplanationPlayer {
    val events: Flow<ClipPlayerEvent>

    /** O player do Media3 para a superfície de vídeo da ocorrência; nulo até o primeiro [load] e nos testes. */
    val surfacePlayer: StateFlow<Player?>

    /** Posição da mídia carregada, em milissegundos. */
    val positionMs: Long

    /**
     * Carrega o trecho [clipId] pela URL assinada, parado no início, na velocidade [speed] (1 na
     * ocorrência, 0,75 no trecho da lição). Sem download: só streaming, como no feed (P25).
     */
    fun load(
        clipId: String,
        url: String,
        speed: Float,
    )

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    /** Para e tira a mídia (a S-10 fechou ou a ocorrência mudou). */
    fun stop()

    fun release()

    /** Sem player: prévias e testes de tela que não tocam a S-10. */
    companion object None : ExplanationPlayer {
        override val events: Flow<ClipPlayerEvent> = MutableSharedFlow()
        override val surfacePlayer: StateFlow<Player?> = MutableStateFlow(null)
        override val positionMs: Long = 0

        override fun load(
            clipId: String,
            url: String,
            speed: Float,
        ) = Unit

        override fun play() = Unit

        override fun pause() = Unit

        override fun seekTo(positionMs: Long) = Unit

        override fun stop() = Unit

        override fun release() = Unit
    }
}

/**
 * [ExplanationPlayer] com um ExoPlayer só, criado no primeiro [load]: quem nunca erra não abre outro
 * decodificador. Áudio de mídia com foco de áudio, como o player do feed (toca no modo silencioso, D5),
 * pausa quando o fone é desconectado ou outro app toma o foco (e avisa com
 * [ClipPlayerEvent.PausedBySystem]) e não toca em laço. Nada vai para disco (P25).
 */
@OptIn(UnstableApi::class)
class Media3ExplanationPlayer(
    context: Context,
) : ExplanationPlayer {
    private val appContext = context.applicationContext
    private var player: ExoPlayer? = null
    private var clipId: String? = null

    private val eventFlow =
        MutableSharedFlow<ClipPlayerEvent>(extraBufferCapacity = EVENT_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events: Flow<ClipPlayerEvent> = eventFlow.asSharedFlow()

    private val surfaceFlow = MutableStateFlow<Player?>(null)
    override val surfacePlayer: StateFlow<Player?> = surfaceFlow.asStateFlow()

    override val positionMs: Long get() = player?.currentPosition ?: 0L

    override fun load(
        clipId: String,
        url: String,
        speed: Float,
    ) {
        val exo = player ?: buildPlayer().also { player = it }
        this.clipId = clipId
        exo.pause()
        exo.setMediaItem(
            MediaItem
                .Builder()
                .setMediaId(clipId)
                .setUri(url)
                .build(),
        )
        exo.setPlaybackSpeed(speed)
        exo.prepare()
        surfaceFlow.value = exo
    }

    override fun play() {
        player?.play()
    }

    override fun pause() {
        player?.pause()
    }

    override fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs)
    }

    override fun stop() {
        clipId = null
        player?.let { exo ->
            exo.pause()
            exo.clearMediaItems()
        }
    }

    override fun release() {
        player?.release()
        player = null
        surfaceFlow.value = null
    }

    private fun buildPlayer(): ExoPlayer =
        ExoPlayer
            .Builder(appContext)
            .setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                // handleAudioFocus
                true,
            ).setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_OFF
                addListener(Listener())
            }

    private inner class Listener : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val id = clipId ?: return
            when (playbackState) {
                Player.STATE_READY -> eventFlow.tryEmit(ClipPlayerEvent.Ready(id))
                Player.STATE_ENDED -> if (player?.playWhenReady == true) eventFlow.tryEmit(ClipPlayerEvent.Ended(id))
                else -> Unit
            }
        }

        /**
         * Pausa que o app não pediu (foco de áudio perdido, fone desconectado): avisa o controlador, que
         * mostra o controle de tocar. As pausas do próprio app chegam como `USER_REQUEST` e ficam de fora.
         */
        override fun onPlayWhenReadyChanged(
            playWhenReady: Boolean,
            reason: Int,
        ) {
            val id = clipId ?: return
            if (!playWhenReady && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                eventFlow.tryEmit(ClipPlayerEvent.PausedBySystem(id))
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val id = clipId ?: return
            eventFlow.tryEmit(ClipPlayerEvent.Failed(id, Media3ClipPlayer.httpStatusOf(error)))
        }
    }

    private companion object {
        const val EVENT_BUFFER = 16
    }
}
