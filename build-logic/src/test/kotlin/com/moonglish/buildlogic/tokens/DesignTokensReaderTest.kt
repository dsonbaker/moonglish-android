package com.moonglish.buildlogic.tokens

import groovy.json.JsonSlurper
import org.junit.Assert.assertEquals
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
                "brand": { "indigo": { "${'$'}value": { "colorSpace": "srgb", "components": [0, 0, 0], "hex": "#3B5BDB" } } },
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

    @Test
    fun namesFollowKotlinConventions() {
        assertEquals("onSurfaceVariant", AndroidThemeWriter.camel("on-surface-variant"))
        assertEquals("touchMin", AndroidThemeWriter.camel("touch-min"))
        assertEquals("SHORT", AndroidThemeWriter.constant("short"))
        assertEquals("brand_indigo", AndroidThemeWriter.snake("brand.indigo"))
    }
}
