package com.moonglish.app.feature.update

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.BuildConfig
import com.moonglish.app.MainActivity
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.data.config.AppConfig
import com.moonglish.app.data.config.MinAppVersionGate
import com.moonglish.app.data.network.ApiError
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.feature.onboarding.OnboardingTestTags
import com.moonglish.app.testing.contractAppConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A S-28 no app de verdade (telas da loja 05, critério C2): a [MainActivity] aberta com a versão abaixo da mínima
 * mostra a S-28 por cima da primeira abertura, sem nada do app por baixo; o voltar do sistema leva o app para o
 * segundo plano; na volta, a S-28 continua enquanto o servidor disser que a versão está abaixo; e sai quando ele
 * disser que está em dia.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
class ForceUpdateFlowTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val application = ApplicationProvider.getApplicationContext<Context>() as MoonglishApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val answers = ArrayDeque<ApiResult<AppConfig>>()

    private fun minimum(android: Int): ApiResult<AppConfig> = ApiResult.Success(contractAppConfig().copy(minAndroidVersionCode = android))

    private fun launch(): ActivityScenario<MainActivity> {
        application.minAppVersion =
            MinAppVersionGate(BuildConfig.VERSION_CODE, scope) { answers.removeFirstOrNull() ?: ApiResult.Failure(ApiError.Network) }
        return ActivityScenario.launch(MainActivity::class.java)
    }

    /** Uma tela da primeira abertura (abertura, Boas-vindas) na árvore. */
    private val onboarding = hasTestTag(OnboardingTestTags.OPENING) or hasTestTag(OnboardingTestTags.WELCOME)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun belowTheMinimumTheScreenCoversTheFirstOpeningWithNothingOfTheAppBehind() {
        answers += minimum(BuildConfig.VERSION_CODE + 1)
        launch().use {
            composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertIsDisplayed()
            composeRule.onNodeWithTag(ForceUpdateTestTags.BUTTON).assertIsDisplayed()
            assertTrue(composeRule.onAllNodes(onboarding).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun atTheMinimumTheAppOpensNormally() {
        answers += minimum(BuildConfig.VERSION_CODE)
        launch().use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertDoesNotExist()
            assertFalse(composeRule.onAllNodes(onboarding).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun withoutNetworkTheAppOpensNormally() {
        answers += ApiResult.Failure(ApiError.Network)
        launch().use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertDoesNotExist()
            assertFalse(composeRule.onAllNodes(onboarding).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun theSystemBackSendsTheAppToTheBackgroundAndTheScreenIsStillThereOnReturn() {
        answers += minimum(BuildConfig.VERSION_CODE + 1)
        launch().use { scenario ->
            composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertIsDisplayed()

            scenario.onActivity { activity ->
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
                assertTrue("o app foi para o segundo plano", shadowOf(activity).isTaskMovedToBack)
                assertFalse("a Activity não fecha", activity.isFinishing)
            }

            // A volta (ou o fechar da tela da Play): o servidor ainda diz que a versão está abaixo.
            answers += minimum(BuildConfig.VERSION_CODE + 1)
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertIsDisplayed()
            assertTrue(composeRule.onAllNodes(onboarding).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun whenTheServerLowersTheMinimumTheAppComesBackOnTheNextReturn() {
        answers += minimum(BuildConfig.VERSION_CODE + 1)
        launch().use { scenario ->
            composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertIsDisplayed()

            answers += minimum(BuildConfig.VERSION_CODE)
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)

            composeRule.waitForIdle()
            composeRule.onNodeWithTag(ForceUpdateTestTags.SCREEN).assertDoesNotExist()
            assertFalse(composeRule.onAllNodes(onboarding).fetchSemanticsNodes().isEmpty())
        }
    }
}
