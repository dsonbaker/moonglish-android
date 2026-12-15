package com.moonglish.app.analytics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.posthog.android.PostHogAndroid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * O id do PostHog para o pedido de exclusão (P-D1, E4), lido do aparelho sem iniciar o SDK. Com o SDK de verdade: se
 * uma versão nova guardar o id noutro arquivo ou noutra chave, este teste falha.
 */
@RunWith(AndroidJUnit4::class)
class DeleteAccountDistinctIdTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun readsTheIdTheRealSdkGeneratedAndKeepsItAfterTheAnalyticsIsRefused() {
        val token = "phc_teste_exclusao"
        val config =
            requireNotNull(PostHogSetup.configFor(AnalyticsSettings(apiKey = token, host = "http://127.0.0.1:9"))).apply {
                preloadFeatureFlags = false
                optOut = false
            }
        val sdk = PostHogAndroid.with(context, config)
        try {
            val generated = sdk.distinctId()
            assertTrue("o SDK gerou um id", generated.isNotBlank())

            // O aluno recusa a análise depois de aceitar: o id continua no aparelho e vai no pedido (E4).
            sdk.optOut()

            assertEquals(generated, PostHogStoredDistinctId(context, token).read())
        } finally {
            sdk.close()
        }
    }

    @Test
    fun withoutTheSdkEverStartedThereIsNoId() {
        assertNull(PostHogStoredDistinctId(context, "phc_nunca_iniciado").read())
        // Ler não cria o arquivo do SDK.
        assertTrue(!File(context.dataDir, "shared_prefs/posthog-android-phc_nunca_iniciado.xml").exists())
    }

    @Test
    fun withoutAKeyThereIsNoId() {
        assertNull(PostHogStoredDistinctId(context, "  ").read())
    }

    @Test
    fun theIdGoesAsStoredWithoutChangingTheCase() {
        val token = "phc_caixa"
        File(context.dataDir, "shared_prefs/posthog-android-$token.xml").apply {
            parentFile?.mkdirs()
            writeText("<map><string name=\"anonymousId\">0197C9E0-7A00-7000-8000-0000000000AA</string></map>")
        }

        assertEquals("0197C9E0-7A00-7000-8000-0000000000AA", PostHogStoredDistinctId(context, token).read())
    }
}
