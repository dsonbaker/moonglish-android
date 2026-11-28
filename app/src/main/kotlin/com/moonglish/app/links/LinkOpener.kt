package com.moonglish.app.links

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.ColorInt
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.moonglish.app.designsystem.theme.moonglishColorScheme

/** Como o link saiu: no navegador do app, num navegador comum ou em lugar nenhum. */
enum class LinkOpenResult {
    CUSTOM_TAB,
    BROWSER,
    NO_APP,
}

/** Abre um endereço web fora da árvore do Compose. A UI decide o que mostrar com o resultado. */
fun interface LinkOpener {
    fun open(url: String): LinkOpenResult
}

/** Cor da barra do Custom Tabs nos temas claro e escuro, vinda dos tokens. */
data class CustomTabColors(
    @param:ColorInt val lightToolbar: Int,
    @param:ColorInt val darkToolbar: Int,
)

/**
 * Navegador no app (S-29): Custom Tabs quando há navegador com suporte; senão, um `ACTION_VIEW`
 * comum. Sem app nenhum para o endereço, devolve [LinkOpenResult.NO_APP] em vez de deixar a
 * [ActivityNotFoundException] derrubar o app (bug do QA de 2026-11-28).
 *
 * As dependências do sistema entram como funções para o teste rodar sem aparelho.
 */
class CustomTabsLinkOpener(
    private val colors: CustomTabColors,
    private val startActivity: (Intent) -> Unit,
    private val customTabsPackage: () -> String?,
) : LinkOpener {
    override fun open(url: String): LinkOpenResult {
        val uri = url.toUri()
        val customTabsPackage = customTabsPackage()
        if (customTabsPackage != null) {
            val intent =
                customTabsIntent().intent.apply {
                    data = uri
                    setPackage(customTabsPackage)
                }
            if (tryStart(intent)) return LinkOpenResult.CUSTOM_TAB
        }
        val browserIntent =
            Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        return if (tryStart(browserIntent)) LinkOpenResult.BROWSER else LinkOpenResult.NO_APP
    }

    private fun customTabsIntent(): CustomTabsIntent =
        CustomTabsIntent
            .Builder()
            .setShowTitle(true)
            .setColorScheme(CustomTabsIntent.COLOR_SCHEME_SYSTEM)
            .setColorSchemeParams(CustomTabsIntent.COLOR_SCHEME_LIGHT, toolbarParams(colors.lightToolbar))
            .setColorSchemeParams(CustomTabsIntent.COLOR_SCHEME_DARK, toolbarParams(colors.darkToolbar))
            .build()

    private fun toolbarParams(
        @ColorInt toolbarColor: Int,
    ): CustomTabColorSchemeParams = CustomTabColorSchemeParams.Builder().setToolbarColor(toolbarColor).build()

    private fun tryStart(intent: Intent): Boolean =
        try {
            startActivity(intent)
            true
        } catch (notFound: ActivityNotFoundException) {
            false
        }

    companion object {
        /** Abre a partir de [context] (a atividade), com o navegador com Custom Tabs preferido. */
        fun from(
            context: Context,
            colors: CustomTabColors = moonglishCustomTabColors(),
        ): CustomTabsLinkOpener =
            CustomTabsLinkOpener(
                colors = colors,
                startActivity = context::startActivity,
                customTabsPackage = { CustomTabsClient.getPackageName(context, null) },
            )
    }
}

/** Barra do Custom Tabs com o `surface` do tema, a mesma cor do fundo das telas do app. */
fun moonglishCustomTabColors(): CustomTabColors =
    CustomTabColors(
        lightToolbar = moonglishColorScheme(darkTheme = false).surface.toArgb(),
        darkToolbar = moonglishColorScheme(darkTheme = true).surface.toArgb(),
    )

@Composable
fun rememberLinkOpener(): LinkOpener {
    val context = LocalContext.current
    return remember(context) { CustomTabsLinkOpener.from(context) }
}
