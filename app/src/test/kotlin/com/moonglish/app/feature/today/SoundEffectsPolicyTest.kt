package com.moonglish.app.feature.today

import android.content.Context
import android.media.AudioManager
import android.media.SoundPool
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSoundPool

/**
 * C3 da 04b: no silencioso ou no vibrar, nenhum som; no modo normal, o som toca pelo [SoundPool] com
 * volume abaixo de 1 (mais baixo que o trecho), sem laço. Um som que ainda não carregou é pulado e não
 * toca atrasado; depois de liberado, nada toca.
 */
@RunWith(AndroidJUnit4::class)
class SoundEffectsPolicyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val audioManager = requireNotNull(context.getSystemService(AudioManager::class.java))
    private lateinit var pool: SoundPool
    private lateinit var sounds: SoundPoolReactionSounds

    private val shadowPool: ShadowSoundPool get() = Shadow.extract(pool)

    @Before
    fun setUp() {
        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
        pool = newReactionSoundPool()
        sounds = SoundPoolReactionSounds(context, pool)
    }

    @After
    fun tearDown() {
        sounds.close()
        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
    }

    private fun loadAll() {
        ReactionSound.entries.forEach { shadowPool.notifyResourceLoaded(it.raw, true) }
    }

    private fun playAll() = ReactionSound.entries.forEach(sounds::play)

    private fun nothingPlayed() = ReactionSound.entries.none { shadowPool.wasResourcePlayed(it.raw) }

    @Test
    fun onlyTheNormalRingerModeAllowsSounds() {
        assertTrue(soundEffectsAllowed(AudioManager.RINGER_MODE_NORMAL))
        assertFalse(soundEffectsAllowed(AudioManager.RINGER_MODE_VIBRATE))
        assertFalse(soundEffectsAllowed(AudioManager.RINGER_MODE_SILENT))
    }

    @Test
    fun inNormalModeEachSoundPlaysOnceBelowFullVolumeWithoutLooping() {
        loadAll()

        playAll()

        ReactionSound.entries.forEach { sound ->
            val playbacks = shadowPool.getResourcePlaybacks(sound.raw)
            assertEquals("$sound toca uma vez", 1, playbacks.size)
            val playback = playbacks.single()
            assertEquals(REACTION_SOUND_VOLUME, playback.leftVolume)
            assertEquals(REACTION_SOUND_VOLUME, playback.rightVolume)
            assertTrue("mais baixo que o trecho", playback.leftVolume < 1f)
            assertEquals("sem laço", 0, playback.loop)
        }
    }

    @Test
    fun inSilentModeNothingPlays() {
        loadAll()
        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT

        playAll()

        assertTrue(nothingPlayed())
    }

    @Test
    fun inVibrateModeNothingPlays() {
        loadAll()
        audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE

        playAll()

        assertTrue(nothingPlayed())
    }

    @Test
    fun aSoundThatHasNotLoadedYetIsSkippedInsteadOfDelayed() {
        playAll()
        assertTrue("antes de carregar, nada", nothingPlayed())

        // Carregou depois: o som pulado não toca atrasado; o próximo, sim.
        loadAll()
        assertTrue(nothingPlayed())
        sounds.play(ReactionSound.CORRECT)
        assertTrue(shadowPool.wasResourcePlayed(R.raw.sfx_acerto))
    }

    @Test
    fun aSoundThatFailedToLoadNeverPlays() {
        shadowPool.notifyResourceLoaded(R.raw.sfx_acerto, false)

        sounds.play(ReactionSound.CORRECT)

        assertFalse(shadowPool.wasResourcePlayed(R.raw.sfx_acerto))
    }

    @Test
    fun afterReleaseNothingPlays() {
        loadAll()
        sounds.close()

        playAll()

        assertTrue(nothingPlayed())
    }
}
