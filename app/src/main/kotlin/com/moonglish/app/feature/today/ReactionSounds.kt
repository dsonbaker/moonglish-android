package com.moonglish.app.feature.today

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import androidx.annotation.RawRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import com.moonglish.app.R
import java.util.concurrent.ConcurrentHashMap

/**
 * Os sons da reação (identidade visual, parte D): originais do Moonglish, gerados por script no hub
 * (`assets/audio/src/build_sfx.py`, opção 2, marimba) e copiados byte a byte para `res/raw`. Não há
 * som de erro (R3.3, D-16).
 */
enum class ReactionSound(
    @param:RawRes val raw: Int,
) {
    /** Acerto no exercício, com o Lumi comemorando e a vibração: 0,44 s. */
    CORRECT(R.raw.sfx_acerto),

    /** Comemoração da S-11: 1,6 s, dentro dos 3 s da comemoração. */
    LESSON_COMPLETED(R.raw.sfx_conclusao),
}

/**
 * Quem toca os sons da reação. O real é [SoundPoolReactionSounds]; os testes trocam por um falso.
 * O som só acompanha: o acerto e a lição concluída continuam no texto da tela, que o leitor de tela lê.
 */
fun interface ReactionSounds {
    fun play(sound: ReactionSound)

    companion object {
        /** Sem som: previews e telas que não recebem os sons do feed. */
        val Silent: ReactionSounds = ReactionSounds {}
    }
}

/** Volume de reprodução (0 a 1) sobre o volume de mídia: o som fica abaixo do áudio do trecho (R3.4). */
internal const val REACTION_SOUND_VOLUME = 0.6f

/**
 * Toca só com a campainha no modo normal: no silencioso ou no vibrar, nada (R3.5). "Remover animações"
 * não entra aqui: o som não é movimento.
 */
internal fun soundEffectsAllowed(ringerMode: Int): Boolean = ringerMode == AudioManager.RINGER_MODE_NORMAL

/**
 * Os sons da reação num [SoundPool], de baixa latência: os dois arquivos são carregados uma vez, na
 * criação, e liberados em [close]. Atributos de jogo com conteúdo de sonificação: segue o volume de
 * mídia (R3.5) e não pede foco de áudio, então mistura por cima sem pausar nem abaixar o trecho e o
 * leitor de tela. Um som que ainda não terminou de carregar é pulado, sem atrasar a reação.
 */
class SoundPoolReactionSounds internal constructor(
    context: Context,
    private val pool: SoundPool,
) : ReactionSounds,
    AutoCloseable {
    constructor(context: Context) : this(context, newReactionSoundPool())

    private val audioManager: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val loaded: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    @Volatile
    private var released = false

    private val soundIds: Map<ReactionSound, Int>

    init {
        // O aviso de carregado vem antes de qualquer `load`, para não perder o primeiro.
        pool.setOnLoadCompleteListener { _, soundId, status -> if (status == LOAD_SUCCESS) loaded += soundId }
        soundIds = ReactionSound.entries.associateWith { pool.load(context, it.raw, LOAD_PRIORITY) }
    }

    override fun play(sound: ReactionSound) {
        if (released) return
        if (!soundEffectsAllowed(audioManager?.ringerMode ?: AudioManager.RINGER_MODE_SILENT)) return
        val id = soundIds[sound]?.takeIf { it in loaded } ?: return
        pool.play(id, REACTION_SOUND_VOLUME, REACTION_SOUND_VOLUME, PLAY_PRIORITY, NO_LOOP, NORMAL_RATE)
    }

    override fun close() {
        if (released) return
        released = true
        loaded.clear()
        pool.release()
    }

    private companion object {
        const val LOAD_SUCCESS = 0
        const val LOAD_PRIORITY = 1
        const val PLAY_PRIORITY = 1
        const val NO_LOOP = 0
        const val NORMAL_RATE = 1f
    }
}

/** No máximo os dois sons ao mesmo tempo (o último acerto e a conclusão). */
private const val MAX_REACTION_STREAMS = 2

internal fun newReactionSoundPool(): SoundPool =
    SoundPool
        .Builder()
        .setMaxStreams(MAX_REACTION_STREAMS)
        .setAudioAttributes(
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        ).build()

/**
 * Os sons da reação do feed, carregados uma vez enquanto a tela está na composição e liberados quando
 * ela sai. Nos previews, [ReactionSounds.Silent].
 */
@Composable
fun rememberReactionSounds(): ReactionSounds {
    if (LocalInspectionMode.current) return ReactionSounds.Silent
    val context = LocalContext.current.applicationContext
    return remember(context) { RememberedReactionSounds(SoundPoolReactionSounds(context)) }
}

/** Libera o [SoundPool] quando a composição esquece os sons (ou nunca chega a guardá-los). */
private class RememberedReactionSounds(
    private val sounds: SoundPoolReactionSounds,
) : ReactionSounds by sounds,
    RememberObserver {
    override fun onRemembered() = Unit

    override fun onForgotten() = sounds.close()

    override fun onAbandoned() = sounds.close()
}

/**
 * A chave da S-11 na tela: uma por visita à lição ([visitId]), porque a lição só termina uma vez por
 * visita e recomeça na volta (H9).
 */
internal fun lessonCompletedSoundKey(visitId: String): String = "$visitId:completed"

/**
 * A última S-11 que já tocou o som (a chave de [lessonCompletedSoundKey]), guardada com o estado salvo
 * da tela: recriar a Activity na S-11 não toca de novo.
 */
@Composable
internal fun rememberShownCompletion(): MutableState<String?> = rememberSaveable { mutableStateOf(null) }

/**
 * Toca o som de conclusão uma vez quando a S-11 aparece, junto com a comemoração do Lumi. Recompor ou
 * recriar a Activity ([shown], salvo) não repete; uma visita nova à lição, sim.
 */
@Composable
internal fun LessonCompletedSoundEffect(
    visitId: String,
    shown: MutableState<String?>,
    sounds: ReactionSounds,
) {
    val key = lessonCompletedSoundKey(visitId)
    LaunchedEffect(key) {
        if (key == shown.value) return@LaunchedEffect
        shown.value = key
        sounds.play(ReactionSound.LESSON_COMPLETED)
    }
}
