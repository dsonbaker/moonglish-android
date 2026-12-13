package com.moonglish.app.designsystem

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.moonglish.app.designsystem.generated.MoonglishDarkColorScheme
import com.moonglish.app.designsystem.generated.MoonglishLightColorScheme
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.theme.moonglishColorScheme
import com.moonglish.app.designsystem.theme.moonglishExtendedColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Confere o tema gerado contra os valores da decisão DD-0003, paleta A "Cereja" (hub, design/tokens). */
class MoonglishThemeTest {
    @Test
    fun lightThemeUsesCherryButtonOnWhiteSurfaceAndOrangeError() {
        val scheme = MoonglishLightColorScheme

        assertEquals(Color(0xFFE00038), scheme.primary)
        assertEquals(Color(0xFFFFFFFF), scheme.onPrimary)
        assertEquals(Color(0xFFFFFFFF), scheme.surface)
        assertEquals(Color(0xFF24161B), scheme.onSurface)
        assertEquals(Color(0xFFBD5900), scheme.error)
    }

    @Test
    fun darkThemeUsesTheSameButtonWithWhiteTextOnWarmGraphite() {
        val scheme = MoonglishDarkColorScheme

        assertEquals(Color(0xFFE00038), scheme.primary)
        assertEquals(Color(0xFFFFFFFF), scheme.onPrimary)
        assertEquals(Color(0xFF181114), scheme.surface)
        assertEquals(Color(0xFFF5EAED), scheme.onSurface)
        assertEquals(Color(0xFFFFA061), scheme.error)
    }

    @Test
    fun onErrorIsSurfaceSoTextOnErrorPassesInBothThemes() {
        // DD-0003: branco (on-primary) sobre o erro do escuro dá 2,01:1; surface passa nos dois temas.
        assertEquals(MoonglishLightColorScheme.surface, MoonglishLightColorScheme.onError)
        assertEquals(MoonglishDarkColorScheme.surface, MoonglishDarkColorScheme.onError)
    }

    @Test
    fun navigationIndicatorUsesPrimaryContainerInsteadOfDefaultPurple() {
        val m3Default = lightColorScheme()

        assertEquals(MoonglishLightColorScheme.primaryContainer, MoonglishLightColorScheme.secondaryContainer)
        assertNotEquals(m3Default.secondaryContainer, MoonglishLightColorScheme.secondaryContainer)
        assertNotEquals(m3Default.tertiary, MoonglishLightColorScheme.tertiary)
    }

    @Test
    fun dynamicColorIsOffSoSchemeIsAlwaysTheGeneratedOne() {
        assertSame(MoonglishLightColorScheme, moonglishColorScheme(darkTheme = false))
        assertSame(MoonglishDarkColorScheme, moonglishColorScheme(darkTheme = true))
    }

    @Test
    fun extendedColorsCoverSuccessHighlightAndMedia() {
        val light = moonglishExtendedColors(darkTheme = false)
        val dark = moonglishExtendedColors(darkTheme = true)

        assertEquals(Color(0xFF0A9A55), light.success)
        assertEquals(Color(0xFF3DDC84), dark.success)
        assertEquals(Color(0xFFFFE08A), light.highlightContainer)
        assertEquals(Color(0xFF160D11), light.mediaBackground)
        // Mídia tem o mesmo valor nos dois temas.
        assertEquals(light.mediaBackground, dark.mediaBackground)
        assertEquals(light.mediaScrim, dark.mediaScrim)
    }

    @Test
    fun extendedColorsCoverTheNineRolesOfDd0003() {
        val light = moonglishExtendedColors(darkTheme = false)
        val dark = moonglishExtendedColors(darkTheme = true)

        // Marca igual nos dois temas, com on-brand branco (só texto grande).
        assertEquals(Color(0xFFFF0040), light.brand)
        assertEquals(light.brand, dark.brand)
        assertEquals(Color(0xFFFFFFFF), light.onBrand)
        assertEquals(Color(0xFFFFFFFF), dark.onBrand)
        // Base do botão principal, mais escura que primary em cada tema.
        assertEquals(Color(0xFFA3002A), light.primaryEdge)
        assertEquals(Color(0xFF7D0020), dark.primaryEdge)
        // Cores de apoio: ouvir, XP e sequência, premium.
        assertEquals(Color(0xFF0B6BEA), light.listen)
        assertEquals(Color(0xFF1A6FF0), dark.listen)
        assertEquals(Color(0xFFFFFFFF), light.onListen)
        assertEquals(Color(0xFFFFFFFF), dark.onListen)
        assertEquals(Color(0xFFFFC21A), light.reward)
        assertEquals(Color(0xFFFFC933), dark.reward)
        assertEquals(Color(0xFF3D2900), light.onReward)
        assertEquals(Color(0xFF3D2900), dark.onReward)
        assertEquals(Color(0xFF7C3AED), light.premium)
        assertEquals(light.premium, dark.premium)
        assertEquals(Color(0xFFFFFFFF), light.onPremium)
        assertEquals(Color(0xFFFFFFFF), dark.onPremium)
    }

    @Test
    fun dimensionsAndMotionComeFromTokens() {
        assertEquals(48f, MoonglishSize.touchMin.value)
        assertEquals(16f, MoonglishSpacing.md.value)
        assertEquals(200, MoonglishMotion.SHORT_MILLIS)
        assertEquals(350, MoonglishMotion.MEDIUM_MILLIS)
    }
}
