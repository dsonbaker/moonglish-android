package com.moonglish.app.feature.consent

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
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
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.R
import com.moonglish.app.designsystem.theme.MoonglishTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Conteúdo da S-40 (estados.md, seções 18.3 a 18.8). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ConsentSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val choices = mutableListOf<String>()

    private fun text(id: Int) = context.getString(id)

    private fun setContent(fontScale: Float = 1f) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    ConsentSheetContent(
                        onAccept = { choices += "aceitar" },
                        onDecline = { choices += "agora não" },
                        onOpenPrivacyPolicy = { choices += "política" },
                    )
                }
            }
        }
    }

    @Test
    fun showsTheApprovedTextWithTheTitleAsHeading() {
        setContent()

        composeRule.onNodeWithTag(ConsentTestTags.TITLE).assert(hasText(text(R.string.analytics_consent_title))).assert(isHeading())
        listOf(
            R.string.analytics_consent_intro,
            R.string.analytics_consent_item_lessons,
            // Teste de nível, L5: os eventos do teste entram entre as lições e as respostas.
            R.string.analytics_consent_item_placement,
            R.string.analytics_consent_item_answers,
            R.string.analytics_consent_item_stages,
            R.string.analytics_consent_item_reports,
            // Telas da loja, E1: meta do dia, lembrete e widget, depois do que acontece dentro da lição.
            R.string.analytics_consent_item_goal,
            R.string.analytics_consent_item_reminder,
            R.string.analytics_consent_item_widget,
            R.string.analytics_consent_private,
            R.string.analytics_consent_why,
            R.string.analytics_consent_choice,
        ).forEach { composeRule.onNodeWithText(text(it)).performScrollTo().assertIsDisplayed() }
    }

    @Test
    fun itemsFollowTheE1OrderAndAreReadAsAListOfEight() {
        // telas-da-loja/textos.md, "Ordem da lista na S-40": primeiro dentro da lição, depois fora dela.
        assertEquals(
            listOf(
                R.string.analytics_consent_item_lessons,
                R.string.analytics_consent_item_placement,
                R.string.analytics_consent_item_answers,
                R.string.analytics_consent_item_stages,
                R.string.analytics_consent_item_reports,
                R.string.analytics_consent_item_goal,
                R.string.analytics_consent_item_reminder,
                R.string.analytics_consent_item_widget,
            ),
            consentItems,
        )
        setContent()

        val list =
            composeRule
                .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.CollectionInfo))
                .fetchSemanticsNode()
        assertEquals(8, list.config[SemanticsProperties.CollectionInfo].rowCount)
        // Cada item é um elemento só, na posição dele, com o texto novo.
        consentItems.forEachIndexed { index, item ->
            val node = composeRule.onNodeWithText(text(item)).performScrollTo().fetchSemanticsNode()
            assertEquals(index, node.config[SemanticsProperties.CollectionItemInfo].rowIndex)
        }
    }

    @Test
    fun newTextNamesTheGoalTheReminderAndTheWidget() {
        // E1: o texto cita tudo o que o app envia, inclusive fora da lição.
        assertTrue(text(R.string.analytics_consent_item_goal).contains("meta do dia"))
        assertTrue(text(R.string.analytics_consent_item_reminder).contains("lembrete"))
        assertTrue(text(R.string.analytics_consent_item_widget).contains("widget"))
        assertTrue(text(R.string.analytics_consent_item_answers).contains("Repetir e 0,75x"))
        listOf("meta do dia", "lembrete", "widget").forEach { assertTrue(text(R.string.account_analytics_body).contains(it)) }
    }

    @Test
    fun withLargeFontTheEightItemsScrollAndTheButtonsStayVisible() {
        setContent(fontScale = 2f)

        // O texto rola; os botões ficam fixos embaixo dele, sem corte.
        composeRule.onNodeWithText(text(R.string.analytics_consent_item_widget)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(ConsentTestTags.ACCEPT).assertIsDisplayed()
        composeRule.onNodeWithTag(ConsentTestTags.DECLINE).assertIsDisplayed()
    }

    @Test
    fun titleIsTheFirstScreenReaderFocus() {
        setContent()

        composeRule
            .onNodeWithTag(ConsentTestTags.TITLE)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, -1f))
    }

    @Test
    fun bothButtonsHaveTheSameSizeAndLabelsThatStartWithTheVisibleText() {
        setContent()

        val decline =
            composeRule
                .onNodeWithTag(ConsentTestTags.DECLINE)
                .assertIsDisplayed()
                .assert(hasText(text(R.string.analytics_consent_decline)))
                .assert(hasContentDescription(text(R.string.analytics_consent_decline_a11y)))
        val accept =
            composeRule
                .onNodeWithTag(ConsentTestTags.ACCEPT)
                .assertIsDisplayed()
                .assert(hasText(text(R.string.analytics_consent_accept)))
                .assert(hasContentDescription(text(R.string.analytics_consent_accept_a11y)))

        val declineBounds = decline.getUnclippedBoundsInRoot()
        val acceptBounds = accept.getUnclippedBoundsInRoot()
        // Metade do rodapé cada; o arredondamento do pixel pode dar 1 dp de diferença.
        assertEquals(declineBounds.width.value, acceptBounds.width.value, 1f)
        assertEquals(declineBounds.height, acceptBounds.height)
        // "Agora não" no começo da linha, "Aceitar" no fim.
        assertTrue(declineBounds.left < acceptBounds.left)
        assertEquals(declineBounds.top, acceptBounds.top)
        assertTrue(text(R.string.analytics_consent_accept_a11y).startsWith(text(R.string.analytics_consent_accept)))
        assertTrue(text(R.string.analytics_consent_decline_a11y).startsWith(text(R.string.analytics_consent_decline)))
    }

    @Test
    fun withLargeFontTheButtonsStackInTheSameOrder() {
        setContent(fontScale = 2f)

        val decline = composeRule.onNodeWithTag(ConsentTestTags.DECLINE).getUnclippedBoundsInRoot()
        val accept = composeRule.onNodeWithTag(ConsentTestTags.ACCEPT).getUnclippedBoundsInRoot()

        assertTrue(decline.top < accept.top)
        assertEquals(decline.width.value, accept.width.value, 1f)
    }

    @Test
    fun buttonsAndLinkReportTheChoice() {
        setContent()

        composeRule.onNodeWithTag(ConsentTestTags.DECLINE).performClick()
        composeRule.onNodeWithTag(ConsentTestTags.ACCEPT).performClick()
        composeRule
            .onNodeWithTag(ConsentTestTags.POLICY)
            .performScrollTo()
            .assert(hasText(text(R.string.analytics_consent_policy)))
            .performClick()

        assertEquals(listOf("agora não", "aceitar", "política"), choices)
    }
}
