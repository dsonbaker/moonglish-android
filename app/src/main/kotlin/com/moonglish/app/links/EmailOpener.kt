package com.moonglish.app.links

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Como o e-mail do suporte saiu: no app de e-mail, ou copiado porque nenhum app abriu. */
enum class EmailOpenResult {
    OPENED,
    COPIED,
}

/** Abre o app de e-mail com o endereço do suporte (S-23). A UI decide o que mostrar com o resultado. */
fun interface EmailOpener {
    fun open(address: String): EmailOpenResult
}

/**
 * `ACTION_SENDTO` com `mailto:`, que só oferece apps de e-mail. Sem nenhum, o endereço vai para a área de transferência
 * e a S-23 avisa (`help_email_no_app`), em vez de a [ActivityNotFoundException] derrubar o app.
 *
 * As dependências do sistema entram como funções para o teste rodar sem aparelho.
 */
class IntentEmailOpener(
    private val startActivity: (Intent) -> Unit,
    private val copy: (String) -> Unit,
) : EmailOpener {
    override fun open(address: String): EmailOpenResult {
        // `fromParts` codifica o endereço: nada nele vira parâmetro do `mailto:` (assunto, corpo, cópia).
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", address, null))
        return try {
            startActivity(intent)
            EmailOpenResult.OPENED
        } catch (notFound: ActivityNotFoundException) {
            copy(address)
            EmailOpenResult.COPIED
        }
    }

    companion object {
        fun from(context: Context): IntentEmailOpener =
            IntentEmailOpener(
                startActivity = context::startActivity,
                copy = { address ->
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(address, address))
                },
            )
    }
}

@Composable
fun rememberEmailOpener(): EmailOpener {
    val context = LocalContext.current
    return remember(context) { IntentEmailOpener.from(context) }
}
