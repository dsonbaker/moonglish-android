package com.moonglish.app.feature.widget

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.AppThemeRoot
import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.data.theme.PhoneTheme
import com.moonglish.app.designsystem.generated.MoonglishDarkColorScheme
import com.moonglish.app.designsystem.generated.MoonglishLightColorScheme
import com.moonglish.app.widget.WidgetSize
import com.moonglish.app.widget.WidgetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalTime
import kotlin.math.abs

/**
 * Tema do app 01c (spec tema-do-app, O7): a prévia do widget na folha S-42 segue o tema do celular, como o widget de
 * verdade, e não o tema escolhido na Conta. O palco em `primary-container` atrás dela e a folha seguem o app.
 *
 * Com "Claro" ou "Escuro" no Android 12+, o sistema sobrescreve a configuração do app com a escolha
 * (`setApplicationNightMode`): aqui a configuração do app fica na escolha e o celular só aparece no `UiModeManager`,
 * como no aparelho.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "pt-rBR-w411dp-h891dp")
class AddWidgetPreviewThemeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val uiModes: UiModeManager = context.getSystemService(UiModeManager::class.java)

    /** A configuração que o app recebe: escura ou não. */
    @Composable
    private fun AppConfiguration(
        dark: Boolean,
        content: @Composable () -> Unit,
    ) {
        val base = LocalConfiguration.current
        val config =
            remember(base, dark) {
                Configuration(base).apply {
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                        (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
                }
            }
        CompositionLocalProvider(LocalConfiguration provides config, content = content)
    }

    /** A folha S-42 aberta na escolha, dentro da raiz do app no [theme], com a configuração do app escura ou não. */
    private fun showSheet(
        theme: AppTheme,
        configDark: () -> Boolean,
    ) {
        composeRule.setContent {
            AppConfiguration(dark = configDark()) {
                AppThemeRoot(theme = theme) {
                    AddWidgetSheet(
                        sheet = AddWidgetSheetState(origin = WidgetOrigin.ACCOUNT, preview = GOAL, pinSupported = true),
                        hasWidget = false,
                        onAdd = {},
                        onDismiss = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** O fundo da prévia de [size], na margem de dentro (entre a borda e o desenho), no meio da altura. */
    private fun previewBackground(size: WidgetSize): Color = pixel(WidgetPreviewTestTags.preview(size), x = EDGE_PX)

    /** O palco atrás da prévia de [size], na margem lateral dele, no meio da altura. */
    private fun stage(size: WidgetSize): Color = pixel(WidgetPreviewTestTags.stage(size), x = STAGE_EDGE_PX)

    /** O fundo da folha, na margem lateral dela, no meio da altura. */
    private fun sheet(): Color = pixel(AddWidgetTestTags.SHEET, x = EDGE_PX)

    private fun pixel(
        tag: String,
        x: Int,
    ): Color {
        val image = composeRule.onNodeWithTag(tag).captureToImage().toPixelMap()
        return image[x, image.height / 2]
    }

    private fun assertClose(
        what: String,
        expected: Color,
        actual: Color,
    ) {
        val close =
            abs(expected.red - actual.red) < COLOR_TOLERANCE &&
                abs(expected.green - actual.green) < COLOR_TOLERANCE &&
                abs(expected.blue - actual.blue) < COLOR_TOLERANCE
        assertTrue("$what: esperava $expected, veio $actual", close)
    }

    @Test
    fun appLightWithThePhoneDarkShowsADarkPreviewOnALightStageAndSheet() {
        uiModes.nightMode = UiModeManager.MODE_NIGHT_YES

        showSheet(theme = AppTheme.LIGHT, configDark = { false })

        WidgetSize.entries.forEach { size ->
            assertClose("prévia $size", MoonglishDarkColorScheme.surface, previewBackground(size))
            assertClose("palco $size", MoonglishLightColorScheme.primaryContainer, stage(size))
        }
        assertClose("folha", MoonglishLightColorScheme.surfaceContainer, sheet())
    }

    @Test
    fun appDarkWithThePhoneLightShowsALightPreviewOnADarkStageAndSheet() {
        uiModes.nightMode = UiModeManager.MODE_NIGHT_NO

        showSheet(theme = AppTheme.DARK, configDark = { true })

        WidgetSize.entries.forEach { size ->
            assertClose("prévia $size", MoonglishLightColorScheme.surface, previewBackground(size))
            assertClose("palco $size", MoonglishDarkColorScheme.primaryContainer, stage(size))
        }
        assertClose("folha", MoonglishDarkColorScheme.surfaceContainer, sheet())
    }

    @Test
    fun followingThePhoneThePreviewChangesWithThePhone() {
        val phoneDark = mutableStateOf(true)
        showSheet(theme = AppTheme.SYSTEM, configDark = { phoneDark.value })
        assertClose("prévia no escuro", MoonglishDarkColorScheme.surface, previewBackground(WidgetSize.SMALL))
        assertClose("palco no escuro", MoonglishDarkColorScheme.primaryContainer, stage(WidgetSize.SMALL))

        phoneDark.value = false
        composeRule.waitForIdle()

        assertClose("prévia no claro", MoonglishLightColorScheme.surface, previewBackground(WidgetSize.SMALL))
        assertClose("palco no claro", MoonglishLightColorScheme.primaryContainer, stage(WidgetSize.SMALL))
    }

    @Test
    fun thePhoneThemeReadsTheSystemWhenTheChoiceOverridesTheConfiguration() {
        val phone = PhoneTheme(context, sdkInt = Build.VERSION_CODES.S, now = { LocalTime.of(23, 0) })

        uiModes.nightMode = UiModeManager.MODE_NIGHT_YES
        assertTrue(phone.isDark(AppTheme.LIGHT, configDark = false))
        uiModes.nightMode = UiModeManager.MODE_NIGHT_NO
        assertFalse(phone.isDark(AppTheme.DARK, configDark = true))
        // "Igual ao celular": a configuração do app já é a do celular.
        assertTrue(phone.isDark(AppTheme.SYSTEM, configDark = true))
        // Escuro programado das 22h às 7h, às 23h.
        uiModes.nightMode = UiModeManager.MODE_NIGHT_CUSTOM
        uiModes.customNightModeStart = LocalTime.of(22, 0)
        uiModes.customNightModeEnd = LocalTime.of(7, 0)
        assertTrue(phone.isDark(AppTheme.LIGHT, configDark = false))
        // O automático do pôr do sol não tem horário que o app leia: fica a configuração.
        uiModes.nightMode = UiModeManager.MODE_NIGHT_AUTO
        assertFalse(phone.isDark(AppTheme.LIGHT, configDark = false))
    }

    @Test
    fun belowAndroid12TheConfigurationIsThePhone() {
        uiModes.nightMode = UiModeManager.MODE_NIGHT_NO
        val phone = PhoneTheme(context, sdkInt = ANDROID_11)

        assertTrue(phone.isDark(AppTheme.LIGHT, configDark = true))
    }

    @Test
    fun theScheduleCanCrossMidnight() {
        val night = LocalTime.of(22, 0) to LocalTime.of(7, 0)
        assertTrue(PhoneTheme.inSchedule(night.first, night.second, LocalTime.of(23, 30)))
        assertTrue(PhoneTheme.inSchedule(night.first, night.second, LocalTime.of(6, 59)))
        assertFalse(PhoneTheme.inSchedule(night.first, night.second, LocalTime.of(7, 0)))
        assertFalse(PhoneTheme.inSchedule(night.first, night.second, LocalTime.of(12, 0)))
        val afternoon = LocalTime.of(13, 0) to LocalTime.of(15, 0)
        assertTrue(PhoneTheme.inSchedule(afternoon.first, afternoon.second, LocalTime.of(14, 0)))
        assertFalse(PhoneTheme.inSchedule(afternoon.first, afternoon.second, LocalTime.of(16, 0)))
        assertEquals(false, PhoneTheme.inSchedule(afternoon.first, afternoon.second, LocalTime.of(12, 59)))
    }

    private companion object {
        val GOAL = WidgetState.Goal(done = 1, goal = 3, met = false, streak = 5)
        const val EDGE_PX = 4
        const val STAGE_EDGE_PX = 2
        const val COLOR_TOLERANCE = 0.02f
        const val ANDROID_11 = 30
    }
}
