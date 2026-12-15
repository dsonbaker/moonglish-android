package com.moonglish.buildlogic.tokens

import groovy.json.JsonSlurper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignTokensReaderTest {
    private fun json(text: String): Map<String, Any?> {
        @Suppress("UNCHECKED_CAST")
        return JsonSlurper().parseText(text) as Map<String, Any?>
    }

    private val core =
        json(
            """
            {
              "color": {
                "${'$'}type": "color",
                "brand": {
                  "indigo": { "${'$'}value": { "colorSpace": "srgb", "components": [0, 0, 0], "hex": "#3B5BDB" } },
                  "red": { "${'$'}value": { "colorSpace": "srgb", "components": [1, 0, 0.251], "hex": "#FF0040" } }
                },
                "palette": {
                  "white": { "${'$'}value": { "colorSpace": "srgb", "components": [1, 1, 1], "hex": "#FFFFFF" } },
                  "ink": { "${'$'}value": { "colorSpace": "srgb", "components": [0, 0, 0], "hex": "#121420" } },
                  "veil": { "${'$'}value": { "colorSpace": "srgb", "components": [0, 0, 0], "alpha": 0.45, "hex": "#0E1020" } },
                  "indigo44": { "${'$'}value": "{color.brand.indigo}" }
                }
              },
              "space": { "${'$'}type": "dimension", "md": { "${'$'}value": { "value": 16, "unit": "px" } } },
              "radius": {
                "${'$'}type": "dimension",
                "sm": { "${'$'}value": { "value": 8, "unit": "px" } },
                "full": {
                  "${'$'}value": { "value": 9999, "unit": "px" },
                  "${'$'}extensions": { "app.moonglish": { "android": "CircleShape", "ios": "Capsule" } }
                }
              },
              "size": { "${'$'}type": "dimension", "touch-min": { "${'$'}value": { "value": 48, "unit": "px" } } },
              "motion": { "duration": { "${'$'}type": "duration", "short": { "${'$'}value": { "value": 200, "unit": "ms" } } } },
              "typography": {
                "${'$'}type": "fontFamily",
                "body": {
                  "${'$'}value": "SF Pro",
                  "${'$'}extensions": { "app.moonglish": { "android": { "m3": "bodyLarge" } } }
                }
              }
            }
            """.trimIndent(),
        )

    private fun theme(
        primary: String,
        surface: String,
    ) = json(
        """
        { "color": { "${'$'}type": "color",
          "primary": { "${'$'}value": "{$primary}" },
          "surface": { "${'$'}value": "{$surface}" },
          "scrim": { "${'$'}value": "{color.palette.veil}" } } }
        """.trimIndent(),
    )

    @Test
    fun resolvesAliasesAndAlphaPerTheme() {
        val tokens =
            DesignTokensReader.parse(
                core,
                theme("color.palette.indigo44", "color.palette.white"),
                theme("color.palette.white", "color.palette.ink"),
            )

        assertEquals("FF3B5BDB", tokens.light.getValue("primary").hex)
        assertEquals("FFFFFFFF", tokens.light.getValue("surface").hex)
        assertEquals("FFFFFFFF", tokens.dark.getValue("primary").hex)
        assertEquals("FF121420", tokens.dark.getValue("surface").hex)
        // 0.45 * 255 = 114.75, arredonda para 115 = 0x73
        assertEquals("730E1020", tokens.light.getValue("scrim").hex)
        assertEquals("FF3B5BDB", tokens.coreColors.getValue("color.brand.indigo").hex)
    }

    @Test
    fun readsDimensionsDurationsShapesAndTypography() {
        val tokens =
            DesignTokensReader.parse(
                core,
                theme("color.palette.indigo44", "color.palette.white"),
                theme("color.palette.white", "color.palette.ink"),
            )

        assertEquals(mapOf("md" to 16.0), tokens.spacing)
        assertEquals(mapOf("sm" to 8.0), tokens.radius)
        assertEquals(mapOf("full" to "CircleShape"), tokens.radiusShapes)
        assertEquals(mapOf("touch-min" to 48.0), tokens.size)
        assertEquals(mapOf("short" to 200L), tokens.durationsMillis)
        assertEquals(mapOf("body" to "bodyLarge"), tokens.typography)
    }

    @Test
    fun failsWhenThemesHaveDifferentKeys() {
        val dark = json("""{ "color": { "${'$'}type": "color", "primary": { "${'$'}value": "{color.palette.white}" } } }""")

        val error =
            assertThrows(DesignTokenException::class.java) {
                DesignTokensReader.parse(core, theme("color.palette.indigo44", "color.palette.white"), dark)
            }
        assertTrue(error.message!!.contains("mesmas chaves"))
    }

    @Test
    fun colorSchemeWriterRejectsMissingRoles() {
        val tokens =
            DesignTokensReader.parse(
                core,
                theme("color.palette.indigo44", "color.palette.white"),
                theme("color.palette.white", "color.palette.ink"),
            )

        val error =
            assertThrows(DesignTokenException::class.java) {
                AndroidThemeWriter.colorSchemesKotlin("com.example", tokens)
            }
        assertTrue(error.message!!.contains("ausentes"))
    }

    /** Tema com todos os papéis que o gerador conhece (os 31 da DD-0003), mais [extra] e sem [omit]. */
    private fun fullTheme(
        overrides: Map<String, String>,
        extra: List<String> = emptyList(),
        omit: Set<String> = emptySet(),
    ): Map<String, Any?> {
        val roles =
            (AndroidThemeWriter.COLOR_SCHEME_SLOTS.map { it.second } + AndroidThemeWriter.EXTENDED_ROLES + extra)
                .distinct() - omit
        val entries =
            roles.joinToString(",\n") { role ->
                val alias = overrides[role] ?: "color.palette.ink"
                "\"$role\": { \"${'$'}value\": \"{$alias}\" }"
            }
        return json("""{ "color": { "${'$'}type": "color", $entries } }""")
    }

    private val newRoles =
        listOf("brand", "on-brand", "primary-edge", "listen", "on-listen", "reward", "on-reward", "premium", "on-premium")

    @Test
    fun extendedColorsExposeTheNineRolesOfDd0003() {
        val tokens =
            DesignTokensReader.parse(
                core,
                fullTheme(mapOf("brand" to "color.palette.indigo44", "primary-edge" to "color.palette.white")),
                fullTheme(mapOf("brand" to "color.palette.indigo44", "primary-edge" to "color.palette.ink")),
            )

        val kotlin = AndroidThemeWriter.colorSchemesKotlin("com.example", tokens)

        assertTrue(AndroidThemeWriter.EXTENDED_ROLES.containsAll(newRoles))
        listOf("brand", "onBrand", "primaryEdge", "listen", "onListen", "reward", "onReward", "premium", "onPremium")
            .forEach { assertTrue("falta $it na classe estendida", kotlin.contains("    val $it: Color,")) }
        assertTrue(kotlin.contains("brand = Color(0xFF3B5BDB),"))
        assertTrue(kotlin.contains("primaryEdge = Color(0xFFFFFFFF),"))
        assertTrue(kotlin.contains("primaryEdge = Color(0xFF121420),"))
        newRoles.forEach { role ->
            assertTrue("$role não pode ir para o ColorScheme", AndroidThemeWriter.COLOR_SCHEME_SLOTS.none { it.second == role })
        }
    }

    @Test
    fun extendedColorsExposeTheCardAndTabRoles() {
        val componentRoles = listOf("card-edge", "tab-indicator", "tab-pressed")
        val tokens =
            DesignTokensReader.parse(
                core,
                fullTheme(mapOf("card-edge" to "color.palette.white", "tab-pressed" to "color.palette.veil")),
                fullTheme(mapOf("card-edge" to "color.palette.ink", "tab-pressed" to "color.palette.veil")),
            )

        val kotlin = AndroidThemeWriter.colorSchemesKotlin("com.example", tokens)

        assertTrue(AndroidThemeWriter.EXTENDED_ROLES.containsAll(componentRoles))
        listOf("cardEdge", "tabIndicator", "tabPressed")
            .forEach { assertTrue("falta $it na classe estendida", kotlin.contains("    val $it: Color,")) }
        assertTrue(kotlin.contains("cardEdge = Color(0xFFFFFFFF),"))
        assertTrue(kotlin.contains("cardEdge = Color(0xFF121420),"))
        // O círculo de toque da aba é translúcido: o alfa do primitivo chega à cor gerada.
        assertTrue(kotlin.contains("tabPressed = Color(0x730E1020),"))
        componentRoles.forEach { role ->
            assertTrue("$role não pode ir para o ColorScheme", AndroidThemeWriter.COLOR_SCHEME_SLOTS.none { it.second == role })
        }
    }

    @Test
    fun onErrorUsesSurfaceInBothThemes() {
        assertEquals("surface", AndroidThemeWriter.COLOR_SCHEME_SLOTS.toMap().getValue("onError"))
        val tokens =
            DesignTokensReader.parse(
                core,
                fullTheme(mapOf("surface" to "color.palette.white", "on-primary" to "color.palette.ink")),
                fullTheme(mapOf("surface" to "color.palette.ink", "on-primary" to "color.palette.white")),
            )

        val kotlin = AndroidThemeWriter.colorSchemesKotlin("com.example", tokens)

        assertTrue(kotlin.contains("onError = Color(0xFFFFFFFF), // surface"))
        assertTrue(kotlin.contains("onError = Color(0xFF121420), // surface"))
    }

    @Test
    fun colorSchemeWriterRejectsRolesWithoutDestination() {
        val tokens =
            DesignTokensReader.parse(
                core,
                fullTheme(emptyMap(), extra = listOf("sparkle")),
                fullTheme(emptyMap(), extra = listOf("sparkle")),
            )

        val error =
            assertThrows(DesignTokenException::class.java) {
                AndroidThemeWriter.colorSchemesKotlin("com.example", tokens)
            }
        assertTrue(error.message!!.contains("sem destino"))
        assertTrue(error.message!!.contains("sparkle"))
    }

    @Test
    fun colorSchemeWriterRejectsMissingNewRole() {
        val withoutPremium = fullTheme(emptyMap(), omit = setOf("on-premium"))
        val tokens = DesignTokensReader.parse(core, withoutPremium, withoutPremium)

        val error =
            assertThrows(DesignTokenException::class.java) {
                AndroidThemeWriter.colorSchemesKotlin("com.example", tokens)
            }
        assertTrue(error.message!!.contains("on-premium"))
    }

    @Test
    fun colorResourcesEmitBrandRedForIconAndSplash() {
        val tokens =
            DesignTokensReader.parse(
                core,
                theme("color.palette.indigo44", "color.palette.white"),
                theme("color.palette.white", "color.palette.ink"),
            )
        val brandRed = listOf("color.brand.red")

        val light = AndroidThemeWriter.colorResourcesXml(tokens, dark = false, themedRoles = listOf("surface"), coreColors = brandRed)
        val dark = AndroidThemeWriter.colorResourcesXml(tokens, dark = true, themedRoles = listOf("surface"), coreColors = brandRed)

        assertTrue(light.contains("<color name=\"moonglish_brand_red\">#FFFF0040</color>"))
        assertFalse(light.contains("brand_indigo"))
        // Cor do núcleo não muda com o tema: só values/ a declara.
        assertFalse(dark.contains("brand_red"))
        assertTrue(dark.contains("<color name=\"moonglish_surface\">#FF121420</color>"))
    }

    @Test
    fun colorResourcesRejectUnknownCoreColor() {
        val tokens =
            DesignTokensReader.parse(
                core,
                theme("color.palette.indigo44", "color.palette.white"),
                theme("color.palette.white", "color.palette.ink"),
            )

        val error =
            assertThrows(DesignTokenException::class.java) {
                AndroidThemeWriter.colorResourcesXml(tokens, dark = false, themedRoles = emptyList(), coreColors = listOf("color.brand.blue"))
            }
        assertTrue(error.message!!.contains("color.brand.blue"))
    }

    @Test
    fun namesFollowKotlinConventions() {
        assertEquals("onSurfaceVariant", AndroidThemeWriter.camel("on-surface-variant"))
        assertEquals("touchMin", AndroidThemeWriter.camel("touch-min"))
        assertEquals("SHORT", AndroidThemeWriter.constant("short"))
        assertEquals("brand_indigo", AndroidThemeWriter.snake("brand.indigo"))
        assertEquals("brand_red", AndroidThemeWriter.snake("brand.red"))
        assertEquals("primaryEdge", AndroidThemeWriter.camel("primary-edge"))
        assertEquals("onPremium", AndroidThemeWriter.camel("on-premium"))
    }
}
