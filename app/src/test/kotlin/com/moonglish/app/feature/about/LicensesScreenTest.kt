package com.moonglish.app.feature.about

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.data.licenses.AssetOssLicensesSource
import com.moonglish.app.data.licenses.OssLibrary
import com.moonglish.app.data.licenses.OssLicense
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.account.AccountTestTags
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.links.LinkOpener
import com.moonglish.app.navigation.TopLevelDestination
import com.moonglish.app.testing.hasTextLabel
import com.moonglish.app.testing.setStoreApp
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** S-26 Licenças: a lista gerada no build (plugin `moonglish.oss-licenses`), a tela da lista e a de cada licença. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
class LicensesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int) = context.getString(id)

    private fun plural(
        id: Int,
        count: Int,
    ) = context.resources.getQuantityString(id, count, count)

    @Test
    fun theListGeneratedAtBuildTimeIsInTheAppAssets() =
        runTest {
            val libraries = AssetOssLicensesSource(context.assets, StandardTestDispatcher(testScheduler)).load()

            assertTrue("lista curta demais: ${libraries.size}", libraries.size > 50)
            // Bibliotecas do app, com a licença de cada uma.
            val okhttp = libraries.single { it.coordinates.startsWith("com.squareup.okhttp3:okhttp-android:") }
            assertEquals("Apache-2.0", okhttp.licenses.single().id)
            assertTrue(
                okhttp.licenses
                    .single()
                    .text!!
                    .contains("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION"),
            )
            val posthog = libraries.single { it.coordinates.startsWith("com.posthog:posthog-android:") }
            assertEquals("MIT", posthog.licenses.single().id)
            assertNull(posthog.licenses.single().text)
            assertEquals("https://opensource.org/licenses/MIT", posthog.licenses.single().url)
            // Sem BOMs, sem repetição, toda biblioteca com licença, em ordem de nome.
            assertFalse(libraries.any { it.coordinates.contains("-bom:") })
            assertEquals(libraries.size, libraries.map { it.coordinates }.toSet().size)
            assertTrue(libraries.all { it.licenses.isNotEmpty() })
            assertEquals(libraries.map { it.name.lowercase() }.sorted(), libraries.map { it.name.lowercase() })
        }

    @Test
    fun unreadableFileGivesAnEmptyListInsteadOfCrashing() {
        assertTrue(AssetOssLicensesSource.parse("{quebrado").isEmpty())
        val parsed =
            AssetOssLicensesSource.parse(
                """{"libraries":[{"name":"A","coordinates":"a:a:1","licenses":["MIT","X"]}],"licenses":[{"id":"MIT","name":"MIT License"}]}""",
            )
        assertEquals(listOf(OssLibrary("A", "a:a:1", listOf(OssLicense("MIT", "MIT License")))), parsed)
    }

    @Test
    fun listShowsTheCountAndEachLibraryWithItsLicense() {
        val openedLibraries = mutableListOf<String>()
        composeRule.setContent {
            MoonglishTheme { LicensesScreen(libraries = LIBRARIES, onBack = {}, onOpenLibrary = { openedLibraries += it.coordinates }) }
        }

        composeRule.onNode(hasText(text(R.string.licenses_title)) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText(plural(R.plurals.licenses_intro, 2)).assertIsDisplayed()
        composeRule
            .onNodeWithTag(AboutTestTags.library("com.posthog:posthog-android:4.1.0"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(hasTextLabel("posthog-android"))
            .assert(hasTextLabel("MIT License"))
            .performClick()
        composeRule
            .onNodeWithTag(AboutTestTags.LICENSES_BACK)
            .assert(hasContentDescription(text(R.string.licenses_back_a11y)))

        assertEquals(listOf("com.posthog:posthog-android:4.1.0"), openedLibraries)
    }

    @Test
    fun introUsesThePluralForOneLibrary() {
        composeRule.setContent { MoonglishTheme { LicensesScreen(libraries = LIBRARIES.take(1), onBack = {}, onOpenLibrary = {}) } }

        composeRule.onNodeWithText(plural(R.plurals.licenses_intro, 1)).assertIsDisplayed()
    }

    @Test
    fun whileTheFileIsReadOnlyTheTitleShows() {
        composeRule.setContent { MoonglishTheme { LicensesScreen(libraries = null, onBack = {}, onOpenLibrary = {}) } }

        composeRule.onNode(hasText(text(R.string.licenses_title)) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithTag(AboutTestTags.library("com.posthog:posthog-android:4.1.0")).assertDoesNotExist()
    }

    @Test
    fun licenseScreenShowsTheTextAndOpensTheAddress() {
        val urls = mutableListOf<String>()
        val okhttp = LIBRARIES.first()
        composeRule.setContent { MoonglishTheme { LicenseScreen(library = okhttp, onBack = {}, onOpenUrl = { urls += it }) } }

        composeRule.onNode(hasText(okhttp.name) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText(okhttp.coordinates).assertIsDisplayed()
        composeRule.onNode(hasText(okhttp.licenses.single().name) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText(APACHE_TEXT).assertIsDisplayed()
        composeRule.onNodeWithTag(AboutTestTags.licenseUrl("Apache-2.0")).performClick()

        assertEquals(listOf("https://www.apache.org/licenses/LICENSE-2.0"), urls)
    }

    @Test
    fun rowsAreAtLeast48dpAndDoNotClipWithLargeFont() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MoonglishTheme { LicensesScreen(libraries = LIBRARIES, onBack = {}, onOpenLibrary = {}) }
            }
        }

        LIBRARIES.forEach { library ->
            val row =
                composeRule
                    .onNodeWithTag(AboutTestTags.library(library.coordinates))
                    .performScrollTo()
                    .assertHeightIsAtLeast(MoonglishSize.touchMin)
                    .getUnclippedBoundsInRoot()
            val name = composeRule.onNodeWithText(library.name, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("${library.name} cortou", name.top >= row.top && name.bottom <= row.bottom)
        }
    }

    @Test
    fun fromAboutTheGeneratedListOpensALicenseAndBackReturns() {
        composeRule.setStoreApp(LinkOpener { LinkOpenResult.CUSTOM_TAB })
        composeRule.onNodeWithTag(TopLevelDestination.ACCOUNT.testTag).performClick()
        composeRule.onNodeWithTag(AccountTestTags.ABOUT).performScrollTo().performClick()
        composeRule.onNodeWithTag(AboutTestTags.LICENSES).performScrollTo().performClick()

        // A lista sai do arquivo gerado no build, lido fora da thread principal.
        composeRule.waitUntil(WAIT_MILLIS) {
            composeRule
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Role))
                .fetchSemanticsNodes()
                .any { node ->
                    node.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith("licenses_library_") == true
                }
        }
        val okhttp = "licenses_library_com.squareup.okhttp3:okhttp-android:"
        val tag =
            composeRule
                .onAllNodes(
                    SemanticsMatcher("biblioteca okhttp") {
                        it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith(okhttp) ==
                            true
                    },
                ).fetchSemanticsNodes()
                .single()
                .config[SemanticsProperties.TestTag]
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()

        composeRule.onNodeWithTag(AboutTestTags.LICENSE_SCREEN).assertIsDisplayed()
        assertNotNull(composeRule.onNodeWithTag(AboutTestTags.licenseUrl("Apache-2.0")).fetchSemanticsNode())
        composeRule.onNodeWithTag(AboutTestTags.LICENSE_BACK).performClick()
        composeRule.onNodeWithTag(AboutTestTags.LICENSES_SCREEN).assertIsDisplayed()
        composeRule.onNodeWithTag(AboutTestTags.LICENSES_BACK).performClick()
        composeRule.onNodeWithTag(AboutTestTags.ABOUT).assertIsDisplayed()
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
        const val APACHE_TEXT = "Apache License, Version 2.0, January 2004"

        val LIBRARIES =
            listOf(
                OssLibrary(
                    name = "OkHttp",
                    coordinates = "com.squareup.okhttp3:okhttp:5.5.1",
                    licenses =
                        listOf(
                            OssLicense("Apache-2.0", "Apache License 2.0", "https://www.apache.org/licenses/LICENSE-2.0", APACHE_TEXT),
                        ),
                ),
                OssLibrary(
                    name = "posthog-android",
                    coordinates = "com.posthog:posthog-android:4.1.0",
                    licenses = listOf(OssLicense("MIT", "MIT License", "https://opensource.org/licenses/MIT")),
                ),
            )
    }
}
