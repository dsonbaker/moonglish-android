package com.moonglish.app.links

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/**
 * O e-mail do suporte na S-23 (estados.md seção 6): o toque abre só apps de e-mail (`ACTION_SENDTO` com `mailto:`);
 * sem nenhum, o endereço vai para a área de transferência e a tela avisa, em vez de o app fechar.
 */
@RunWith(AndroidJUnit4::class)
class HelpEmailOpenerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun opensOnlyEmailAppsWithTheSupportAddress() {
        val started = mutableListOf<Intent>()
        val copied = mutableListOf<String>()
        val opener = IntentEmailOpener(startActivity = { started += it }, copy = { copied += it })

        assertEquals(EmailOpenResult.OPENED, opener.open(ADDRESS))

        val intent = started.single()
        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("mailto:$ADDRESS", intent.dataString)
        assertTrue(copied.isEmpty())
    }

    @Test
    fun withoutAnEmailAppTheAddressIsCopied() {
        val copied = mutableListOf<String>()
        val opener =
            IntentEmailOpener(
                startActivity = { throw ActivityNotFoundException("sem app de e-mail") },
                copy = { copied += it },
            )

        assertEquals(EmailOpenResult.COPIED, opener.open(ADDRESS))
        assertEquals(listOf(ADDRESS), copied)
    }

    @Test
    fun onAPhoneWithoutEmailAppTheRealOpenerCopiesToTheClipboard() {
        // O Robolectric passa a recusar Intents que nenhum app instalado abre, como um celular sem app de e-mail.
        shadowOf(context as Application).checkActivities(true)
        // Na tela, o abridor usa o Context da Activity (LocalContext).
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

        assertEquals(EmailOpenResult.COPIED, IntentEmailOpener.from(activity).open(ADDRESS))

        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
        assertEquals(ADDRESS, clip?.getItemAt(0)?.text?.toString())
    }

    private companion object {
        const val ADDRESS = "suporte@moonglish.example"
    }
}
