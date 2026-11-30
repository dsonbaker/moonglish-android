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
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager
import androidx.media3.exoplayer.source.preload.PreloadException
import androidx.media3.exoplayer.source.preload.PreloadManagerListener
import androidx.media3.exoplayer.source.preload.TargetPreloadStatusControl
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Players do trecho com Media3 ExoPlayer e a janela de pré-carga de [PreloadWindow] (P30). Toca o
 * `hls_url` assinado do contrato, sem download: tudo fica só na memória dos players e do
 * `DefaultPreloadManager` (P25), nenhum `Cache` em disco.
 *
 * - Três players, que trocam de papel conforme o feed anda: o da página da tela e os das 2
 *   vizinhas (a anterior e a seguinte), preparados e parados no primeiro quadro. Encaixar numa
 *   vizinha só passa a tocar o player dela: sem recarregar, sem esperar o decodificador e sem o
 *   estado Carregando (P30b). A outra seguinte (N+2) fica só com os dados na memória, pelo
 *   `DefaultPreloadManager`, sem decodificador. Total: no máximo 3 lições pré-carregadas.
 * - Custo: até 3 decodificadores de vídeo abertos ao mesmo tempo (o trecho tem até 15 s, em HLS
 *   vertical), o que um aparelho de entrada aguenta. Os players dividem a thread de reprodução
 *   com o `DefaultPreloadManager` e as vizinhas só são preparadas depois de o trecho da tela ficar
 *   pronto, para não disputar a rede com ele.
 * - A lição que sai volta para o início e fica parada (H9). O buffer para trás guarda o trecho já
 *   tocado na memória, então voltar ao início (e "Repetir") não busca o vídeo de novo.
 * - Áudio de mídia (`USAGE_MEDIA`): no Android, o modo silencioso cala a campainha, não a mídia,
 *   então o trecho sai com o aparelho no silencioso (D5). O player que toca pede o foco de áudio de
 *   mídia e pausa quando o fone é desconectado.
 * - Imagem borrada (P31c): cada vez que um player recebe o trecho de uma página ou volta para o
 *   início dela, a página fica coberta pela imagem do `poster_blurhash` até o player avisar que
 *   desenhou o primeiro quadro ([FirstFrameTracker]). Cobre o quadro antigo da vizinha que volta
 *   para o início e a espera do decodificador.
 * - Tudo roda na thread principal (o looper dos players), como o resto da UI.
 */
@OptIn(UnstableApi::class)
class Media3ClipPlayer(
    context: Context,
) : ClipPlayer {
    private val appContext = context.applicationContext
    private var currentIndex = 0

    private val preloadStatusControl =
        TargetPreloadStatusControl<Int, DefaultPreloadManager.PreloadStatus> { feedIndex ->
            preloadStatusFor(currentIndex, feedIndex)
        }
    private val preloadBuilder =
        DefaultPreloadManager
            .Builder(appContext, preloadStatusControl)
            .setLoadControl(
                DefaultLoadControl
                    .Builder()
                    // retainBackBufferFromKeyframe
                    .setBackBuffer(BACK_BUFFER_MS, true)
                    .build(),
            )

    /** Um player por página com trecho preparado: a da tela e as vizinhas. */
    private val slots: List<Slot> = List(PLAYER_COUNT) { Slot(it, buildPlayer()) }
    private val preloadManager: DefaultPreloadManager = preloadBuilder.build()

    /** Itens por trecho: o mesmo objeto acha a fonte pré-carregada no `DefaultPreloadManager`. */
    private val itemsByClip = mutableMapOf<String, MediaItem>()

    /** Itens no `DefaultPreloadManager` e a página de cada um. */
    private val preloaded = mutableMapOf<MediaItem, Int>()

    /** Itens que o `DefaultPreloadManager` já deixou com o começo do trecho na memória. */
    private val completedPreloads = mutableSetOf<MediaItem>()

    /** Pré-cargas que falharam: o player carrega o item do zero, para o erro aparecer na tela. */
    private val failedPreloads = mutableSetOf<MediaItem>()

    /** A janela pedida por último: página e item de cada lição. */
    private var window: Map<Int, MediaItem> = emptyMap()
    private var currentClipId: String? = null

    private val eventFlow =
        MutableSharedFlow<ClipPlayerEvent>(extraBufferCapacity = EVENT_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events: Flow<ClipPlayerEvent> = eventFlow.asSharedFlow()

    private val pagePlayersFlow = MutableStateFlow<Map<Int, Player>>(emptyMap())
    override val pagePlayers: StateFlow<Map<Int, Player>> = pagePlayersFlow.asStateFlow()

    private val firstFrames = FirstFrameTracker()
    override val firstFramePages: StateFlow<Set<Int>> = firstFrames.pages

    /** O player da página da tela, quando ela já tem um. */
    private val current: Slot? get() = slotAt(currentIndex)

    override val positionMs: Long get() = current?.player?.currentPosition ?: 0L

    override val durationMs: Long?
        get() =
            current
                ?.player
                ?.duration
                ?.takeIf { it != C.TIME_UNSET && it > 0 }

    init {
        preloadManager.addListener(
            object : PreloadManagerListener {
                override fun onCompleted(mediaItem: MediaItem) {
                    if (mediaItem in preloaded) completedPreloads += mediaItem
                }

                override fun onError(exception: PreloadException) {
                    failedPreloads += exception.mediaItem
                }
            },
        )
        slots.forEach { slot -> slot.player.addListener(SlotListener(slot)) }
    }

    override fun readiness(
        clipId: String,
        url: String,
    ): ClipReadiness {
        val item = itemsByClip[clipId]?.takeIf { it.localConfiguration?.uri?.toString() == url } ?: return ClipReadiness.NOT_LOADED
        val slot = current
        if (slot != null && slot.item == item && slot.usable) {
            val state = slot.player.playbackState
            if (state == Player.STATE_READY || (state == Player.STATE_ENDED && slot.reachedReady)) return ClipReadiness.READY
            if (slot.reachedReady || (slot.fromPreload && item in completedPreloads)) return ClipReadiness.PRELOADED
            return ClipReadiness.NOT_LOADED
        }
        val inAnotherSlot = slots.any { it !== slot && it.item == item }
        return if (!inAnotherSlot && item in completedPreloads && item !in failedPreloads) {
            ClipReadiness.PRELOADED
        } else {
            ClipReadiness.NOT_LOADED
        }
    }

    override fun load(
        clipId: String,
        url: String,
        startPositionMs: Long,
    ) {
        val previous = itemsByClip[clipId]
        val item = itemFor(clipId, url)
        currentClipId = clipId
        val slot = current
        if (slot != null && slot.item == item && slot.usable) {
            // Já preparado nesta página (a vizinha que encaixou, ou a lição de volta da outra aba):
            // nada de recarregar. Pronto e no ponto pedido, avisa na hora; senão o aviso vem do player.
            if (slot.player.currentPosition != startPositionMs) {
                reposition(slot, startPositionMs)
            } else if (slot.player.playbackState == Player.STATE_READY) {
                eventFlow.tryEmit(ClipPlayerEvent.Ready(clipId))
            }
        } else {
            // O mesmo item de novo depois de um erro carrega do zero; a pré-carga que falhou também.
            if (failedPreloads.remove(item)) releasePreload(item)
            assign(slot ?: freeSlot(), currentIndex, item, startPositionMs)
        }
        // O item da URL antiga (renovada) sai da pré-carga.
        if (previous != null && previous != item && slots.none { it.item == previous }) releasePreload(previous)
        publishPagePlayers()
    }

    override fun play() {
        current?.player?.play()
    }

    override fun pause() {
        current?.player?.pause()
    }

    override fun seekTo(positionMs: Long) {
        current?.player?.seekTo(positionMs)
    }

    override fun setSlow(slow: Boolean) {
        current?.player?.setPlaybackSpeed(if (slow) SLOW_SPEED else NORMAL_SPEED)
    }

    /**
     * Para o trecho na hora, sem soltar o decodificador: `stop()` do ExoPlayer solta o codec, e
     * trocar a superfície de vídeo logo depois fica esperando por isso na thread principal, o que
     * trava o deslizar logo depois do encaixe. A mídia continua no player: a lição que sai vira a
     * vizinha preparada (volta para o início em [preload]) ou é trocada no próximo [load].
     */
    override fun stop() {
        currentClipId = null
        current?.player?.let { player ->
            player.pause()
            player.setPlaybackSpeed(NORMAL_SPEED)
        }
    }

    override fun preload(
        requests: List<PreloadRequest>,
        currentIndex: Int,
    ) {
        this.currentIndex = currentIndex
        window = requests.associate { it.feedIndex to itemFor(it.clipId, it.url) }
        // Solta os players que não são mais da página da tela nem de uma vizinha com o mesmo trecho.
        val neighbors = neighbors()
        slots
            .filter { slot ->
                val index = slot.feedIndex
                index != null && index != currentIndex && slot.item != neighbors[index]
            }.forEach(::free)
        syncPreloadManager()
        prepareNeighbors()
        // As vizinhas ficam paradas no início, em velocidade normal (a lição recomeça, H9).
        slots
            .filter { it.feedIndex != null && it.feedIndex != currentIndex }
            .forEach { slot ->
                slot.player.pause()
                slot.player.setPlaybackSpeed(NORMAL_SPEED)
                val item = slot.item
                if (slot.player.playerError != null && item != null) {
                    // A vizinha deu erro (rede, decodificador tomado pelo sistema): prepara de novo.
                    assign(slot, requireNotNull(slot.feedIndex), item, 0)
                } else if (slot.player.playbackState != Player.STATE_IDLE && slot.player.currentPosition != 0L) {
                    // Até o quadro do início aparecer, a página fica com a imagem borrada (P31c).
                    reposition(slot, 0)
                }
            }
        preloadManager.setCurrentPlayingIndex(currentIndex)
        preloadManager.invalidate()
        publishPagePlayers()
    }

    override fun release() {
        preloadManager.release()
        slots.forEach { it.player.release() }
    }

    /** As vizinhas da janela pedida (a anterior e a seguinte), página e item. */
    private fun neighbors(): Map<Int, MediaItem> = window.filterKeys { PreloadWindow.isNeighbor(currentIndex, it) }

    /**
     * Deixa no `DefaultPreloadManager` as lições da janela, menos as que já estão num player com a
     * fonte dele (a lição que saiu da tela e virou vizinha já tem o trecho). Solta o resto, menos o
     * que um player ainda usa.
     */
    private fun syncPreloadManager() {
        val ownSource = slots.filter { !it.fromPreload }.mapNotNull { it.item }.toSet()
        val wanted = window.filterValues { it !in ownSource }.entries.associate { (index, item) -> item to index }
        val inUse = slots.mapNotNull { it.item }.toSet()
        // O item da página da tela que só estava na memória fica até o player usá-lo em [load].
        preloaded
            .filter { (item, feedIndex) -> item !in wanted && item !in inUse && feedIndex != currentIndex }
            .keys
            .forEach(::releasePreload)
        wanted.forEach { (item, feedIndex) ->
            if (preloaded[item] != feedIndex && item !in inUse) {
                if (item in preloaded) releasePreload(item)
                preloadManager.add(item, feedIndex)
                preloaded[item] = feedIndex
            }
        }
    }

    /**
     * Prepara o player das vizinhas que ainda não têm um, com a fonte pré-carregada quando existe.
     * Espera o trecho da tela ficar pronto, para não disputar a rede e o decodificador com ele;
     * enquanto isso, as vizinhas ficam só com os dados no `DefaultPreloadManager`.
     */
    private fun prepareNeighbors() {
        val screen = current ?: return
        if (!screen.reachedReady && screen.usable) return
        neighbors().forEach { (index, item) ->
            if (slotAt(index)?.item == item) return@forEach
            if (slots.any { it.item == item }) return@forEach
            val slot = slots.firstOrNull { it.feedIndex == null } ?: return@forEach
            assign(slot, index, item, 0)
        }
    }

    /** Põe [item] no player de [slot] para a página [feedIndex], parado em [startPositionMs]. */
    private fun assign(
        slot: Slot,
        feedIndex: Int,
        item: MediaItem,
        startPositionMs: Long,
    ) {
        val oldItem = slot.item
        val oldFromPreload = slot.fromPreload
        // A mesma fonte não serve para dois players.
        val usable = item !in failedPreloads && slots.none { it !== slot && it.item == item }
        val preloadedSource = if (usable && item != oldItem) preloadManager.getMediaSource(item) else null
        slot.player.pause()
        slot.player.setPlaybackSpeed(NORMAL_SPEED)
        if (preloadedSource != null) {
            slot.player.setMediaSource(preloadedSource, startPositionMs)
        } else {
            slot.player.setMediaItem(item, startPositionMs)
        }
        slot.player.prepare()
        slot.feedIndex = feedIndex
        slot.item = item
        slot.fromPreload = preloadedSource != null
        slot.reachedReady = false
        firstFrames.placed(slot.id, feedIndex)
        // Só depois de o player trocar de fonte: a pré-carga já usada sai (é usada uma vez só).
        if (oldItem != null && oldFromPreload && slots.none { it.item == oldItem }) releasePreload(oldItem)
    }

    /** Um player livre para a página da tela: a janela usa no máximo 2, para as vizinhas. */
    private fun freeSlot(): Slot =
        slots.firstOrNull { it.feedIndex == null }
            ?: slots
                .filter { it.feedIndex != currentIndex }
                .maxBy { abs((it.feedIndex ?: currentIndex) - currentIndex) }
                .also(::free)

    /** Tira a mídia do player de [slot]; a pré-carga que ele usava sai junto. */
    private fun free(slot: Slot) {
        val item = slot.item
        val fromPreload = slot.fromPreload
        slot.player.pause()
        slot.player.clearMediaItems()
        firstFrames.released(slot.id)
        slot.feedIndex = null
        slot.item = null
        slot.fromPreload = false
        slot.reachedReady = false
        if (item != null && fromPreload && slots.none { it.item == item }) releasePreload(item)
    }

    /**
     * Leva o player de [slot] para [positionMs] dentro do mesmo trecho. A superfície continua com o
     * quadro de antes até o player desenhar o do novo ponto: a página fica com a imagem borrada até
     * lá (P31c). Só para os pontos da janela (a vizinha que volta ao início, a lição que chega); o
     * "Repetir" da lição em andamento não cobre o vídeo.
     */
    private fun reposition(
        slot: Slot,
        positionMs: Long,
    ) {
        slot.player.seekTo(positionMs)
        slot.feedIndex?.let { firstFrames.placed(slot.id, it) }
    }

    private fun releasePreload(item: MediaItem) {
        failedPreloads.remove(item)
        completedPreloads.remove(item)
        if (preloaded.remove(item) != null) preloadManager.remove(item)
    }

    private fun slotAt(feedIndex: Int): Slot? = slots.firstOrNull { it.feedIndex == feedIndex }

    private fun publishPagePlayers() {
        pagePlayersFlow.value =
            slots
                .mapNotNull { slot -> slot.feedIndex?.let { it to slot.player } }
                .toMap()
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

    private fun buildPlayer(): ExoPlayer =
        preloadBuilder
            .buildExoPlayer(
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
                    ).setHandleAudioBecomingNoisy(true),
            ).apply { repeatMode = Player.REPEAT_MODE_OFF }

    /** Um player e a página que ele prepara ou toca. */
    private class Slot(
        /** Identifica o player no [FirstFrameTracker]. */
        val id: Int,
        val player: ExoPlayer,
    ) {
        var feedIndex: Int? = null
        var item: MediaItem? = null

        /** A fonte veio do `DefaultPreloadManager`: é usada uma vez só e solta quando o player troca. */
        var fromPreload = false

        /** Já ficou pronto (primeiro quadro) com este item. */
        var reachedReady = false

        /** Preparado e sem erro: dá para tocar sem recarregar. */
        val usable: Boolean get() = player.playerError == null && player.playbackState != Player.STATE_IDLE
    }

    /** Só o player da página da tela conta o que acontece com o trecho. */
    private inner class SlotListener(
        private val slot: Slot,
    ) : Player.Listener {
        /** De qualquer player com página, não só o da tela: a vizinha também tira a imagem borrada. */
        override fun onRenderedFirstFrame() {
            firstFrames.renderedFirstFrame(slot.id)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY && !slot.reachedReady) {
                slot.reachedReady = true
                // O trecho da tela ficou pronto: agora as vizinhas podem preparar o delas.
                if (slot === current) {
                    prepareNeighbors()
                    publishPagePlayers()
                }
            }
            if (slot !== current) return
            val clipId = currentClipId ?: return
            when (playbackState) {
                Player.STATE_READY -> eventFlow.tryEmit(ClipPlayerEvent.Ready(clipId))
                Player.STATE_ENDED -> eventFlow.tryEmit(ClipPlayerEvent.Ended(clipId))
                else -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (slot !== current) return
            val clipId = currentClipId ?: return
            eventFlow.tryEmit(ClipPlayerEvent.Failed(clipId, httpStatusOf(error)))
        }
    }

    internal companion object {
        /** Players: o da página da tela e os das 2 vizinhas. */
        const val PLAYER_COUNT = 3

        /** Buffer para trás: guarda o trecho inteiro (até 15 s) para voltar ao início sem rede. */
        const val BACK_BUFFER_MS = 20_000
        const val SLOW_SPEED = 0.75f
        const val NORMAL_SPEED = 1f
        const val EVENT_BUFFER = 16

        /**
         * O que o `DefaultPreloadManager` deixa carregado da página [feedIndex] com a página
         * [currentIndex] na tela: o começo do trecho, a partir do início, dentro da janela de
         * [PreloadWindow]; nada fora dela. A página da tela também não perde o que já tinha na
         * memória: o player dela pode ainda não ter pegado a fonte pré-carregada.
         */
        fun preloadStatusFor(
            currentIndex: Int,
            feedIndex: Int,
        ): DefaultPreloadManager.PreloadStatus {
            val durationMs =
                if (feedIndex == currentIndex) PreloadWindow.PRELOAD_DURATION_MS else PreloadWindow.preloadedMsFor(currentIndex, feedIndex)
            return if (durationMs > 0) {
                DefaultPreloadManager.PreloadStatus.specifiedRangeLoaded(0, durationMs)
            } else {
                DefaultPreloadManager.PreloadStatus.PRELOAD_STATUS_NOT_PRELOADED
            }
        }

        /** Status HTTP da resposta que derrubou a reprodução, se houve (401 e 403: URL recusada). */
        fun httpStatusOf(error: PlaybackException): Int? =
            generateSequence<Throwable>(error) { it.cause }
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                .firstOrNull()
                ?.responseCode
    }
}
