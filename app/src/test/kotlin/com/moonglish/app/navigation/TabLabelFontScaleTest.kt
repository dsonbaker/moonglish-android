package com.moonglish.app.navigation

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.links.LinkOpener
import com.moonglish.app.testing.FakeConnectivityMonitor
import com.moonglish.app.testing.FakeConsentRepository
import com.moonglish.app.testing.FakeLessonsRepository
import com.moonglish.app.testing.contractLessons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Bug da 03e (hub `qa/bugs/2026-11-28-abas-quebram-palavra-com-fonte-200.md`): com a fonte do
 * sistema em 200% e tela de 360 dp, "Amigos" e "Progresso" quebravam no meio da palavra. O rótulo
 * fica em uma linha, inteiro, sem reticências. Medição de texto real (gráficos nativos).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2f)
class TabLabelFontScaleTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun tabLabelsStayWholeOnOneLineWithFontAt200Percent() {
        val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
        val todayViewModel =
            TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor())
        val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
        composeRule.setContent {
            MoonglishTheme {
                MoonglishApp(
                    privacyPolicyUrl = "https://example.com/privacidade",
                    linkOpener = LinkOpener { LinkOpenResult.CUSTOM_TAB },
                    todayViewModel = todayViewModel,
                    consentViewModel = consentViewModel,
                )
            }
        }

        TopLevelDestination.entries.forEach { destination ->
            val label = context.getString(destination.labelRes)
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule
                .onNode(hasText(label) and hasAnyAncestor(hasTestTag(destination.testTag)), useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action
                ?.invoke(layouts)

            val layout = layouts.single()
            assertEquals("$label em uma linha", 1, layout.lineCount)
            assertFalse("$label sem corte na largura", layout.didOverflowWidth)
            assertFalse("$label sem reticências", layout.isLineEllipsized(0))
            assertEquals(label.length, layout.getLineEnd(0))
        }
    }
}
