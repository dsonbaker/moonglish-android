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

/** Confere o tema gerado contra os valores da decisão DD-0002, paleta A (hub, design/tokens). */
class MoonglishThemeTest {
    @Test
    fun lightThemeUsesBrandIndigoAndWhiteSurface() {
        val scheme = MoonglishLightColorScheme

        assertEquals(Color(0xFF2F4FF0), scheme.primary)
        assertEquals(Color(0xFFFFFFFF), scheme.onPrimary)
        assertEquals(Color(0xFFFFFFFF), scheme.surface)
        assertEquals(Color(0xFF161A2E), scheme.onSurface)
        assertEquals(Color(0xFFD9261C), scheme.error)
    }

    @Test
    fun darkThemeUsesLightIndigoOnDarkSurface() {
        val scheme = MoonglishDarkColorScheme

        assertEquals(Color(0xFF94A6FF), scheme.primary)
        assertEquals(Color(0xFF0A1670), scheme.onPrimary)
        assertEquals(Color(0xFF0F1222), scheme.surface)
        assertEquals(Color(0xFFE8EAF5), scheme.onSurface)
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

        assertEquals(Color(0xFF00965A), light.success)
        assertEquals(Color(0xFF4EE29A), dark.success)
        assertEquals(Color(0xFFFFE08A), light.highlightContainer)
        // Mídia tem o mesmo valor nos dois temas.
        assertEquals(light.mediaBackground, dark.mediaBackground)
        assertEquals(light.mediaScrim, dark.mediaScrim)
    }

    @Test
    fun dimensionsAndMotionComeFromTokens() {
        assertEquals(48f, MoonglishSize.touchMin.value)
        assertEquals(16f, MoonglishSpacing.md.value)
        assertEquals(200, MoonglishMotion.SHORT_MILLIS)
        assertEquals(350, MoonglishMotion.MEDIUM_MILLIS)
    }
}
