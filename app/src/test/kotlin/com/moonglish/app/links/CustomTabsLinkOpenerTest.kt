package com.moonglish.app.links

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.designsystem.theme.moonglishColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Lógica de abrir a Política de privacidade (S-29) sem derrubar o app quando falta navegador. */
@RunWith(AndroidJUnit4::class)
class CustomTabsLinkOpenerTest {
    private val started = mutableListOf<Intent>()

    private fun opener(
        customTabsPackage: String?,
        canStart: (Intent) -> Boolean = { true },
    ) = CustomTabsLinkOpener(
        colors = COLORS,
        startActivity = { intent ->
            if (!canStart(intent)) throw ActivityNotFoundException("sem app para ${intent.data}")
            started += intent
        },
        customTabsPackage = { customTabsPackage },
    )

    @Test
    fun opensCustomTabInTheBrowserThatSupportsIt() {
        val result = opener(customTabsPackage = CHROME).open(PRIVACY_URL)

        assertEquals(LinkOpenResult.CUSTOM_TAB, result)
        val intent = started.single()
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(PRIVACY_URL, intent.dataString)
        assertEquals(CHROME, intent.`package`)
        // A sessão é o extra que faz o navegador abrir como Custom Tab, e não como app separado.
        assertTrue(intent.hasExtra(CustomTabsIntent.EXTRA_SESSION))
        assertEquals(
            CustomTabsIntent.SHOW_PAGE_TITLE,
            intent.getIntExtra(CustomTabsIntent.EXTRA_TITLE_VISIBILITY_STATE, CustomTabsIntent.NO_TITLE),
        )
    }

    @Test
    fun customTabToolbarUsesTheThemeSurfaceInLightAndDark() {
        opener(customTabsPackage = CHROME).open(PRIVACY_URL)
        val intent = started.single()

        assertEquals(COLORS.lightToolbar, toolbarColor(intent, CustomTabsIntent.COLOR_SCHEME_LIGHT))
        assertEquals(COLORS.darkToolbar, toolbarColor(intent, CustomTabsIntent.COLOR_SCHEME_DARK))
    }

    @Test
    fun withoutCustomTabsSupportFallsBackToPlainView() {
        val result = opener(customTabsPackage = null).open(PRIVACY_URL)

        assertEquals(LinkOpenResult.BROWSER, result)
        val intent = started.single()
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(PRIVACY_URL, intent.dataString)
        assertNull(intent.`package`)
        assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
        assertFalse(intent.hasExtra(CustomTabsIntent.EXTRA_SESSION))
    }

    @Test
    fun customTabBrowserGoneFallsBackToPlainView() {
        // O pacote achado sumiu entre a consulta e o toque: a Custom Tab lança, o ACTION_VIEW abre.
        val result =
            opener(customTabsPackage = CHROME, canStart = { it.`package` == null }).open(PRIVACY_URL)

        assertEquals(LinkOpenResult.BROWSER, result)
        assertNull(started.single().`package`)
    }

    @Test
    fun noAppForHttpsReturnsNoAppInsteadOfThrowingActivityNotFoundException() {
        val result = opener(customTabsPackage = null, canStart = { false }).open(PRIVACY_URL)

        assertEquals(LinkOpenResult.NO_APP, result)
        assertTrue(started.isEmpty())
    }

    @Test
    fun noAppAtAllEvenWithStaleCustomTabsPackageReturnsNoApp() {
        val result = opener(customTabsPackage = CHROME, canStart = { false }).open(PRIVACY_URL)

        assertEquals(LinkOpenResult.NO_APP, result)
    }

    @Test
    fun moonglishColorsComeFromTheGeneratedSurfaceTokens() {
        val colors = moonglishCustomTabColors()

        assertEquals(moonglishColorScheme(darkTheme = false).surface.toArgb(), colors.lightToolbar)
        assertEquals(moonglishColorScheme(darkTheme = true).surface.toArgb(), colors.darkToolbar)
    }

    private fun toolbarColor(
        intent: Intent,
        colorScheme: Int,
    ): Int? {
        val params: CustomTabColorSchemeParams = CustomTabsIntent.getColorSchemeParams(intent, colorScheme)
        return params.toolbarColor
    }

    private companion object {
        const val PRIVACY_URL = "https://example.com/teste/privacidade"
        const val CHROME = "com.android.chrome"
        val COLORS = CustomTabColors(lightToolbar = 0xFFFAFAFA.toInt(), darkToolbar = 0xFF121212.toInt())
    }
}
