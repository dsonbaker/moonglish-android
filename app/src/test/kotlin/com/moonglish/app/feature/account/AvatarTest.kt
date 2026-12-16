package com.moonglish.app.feature.account

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.data.account.AccountDeletionMarker
import com.moonglish.app.data.account.AndroidDeviceData
import com.moonglish.app.data.account.AvatarPhase
import com.moonglish.app.data.account.AvatarStore
import com.moonglish.app.data.account.DataStoreAvatarStore
import com.moonglish.app.data.account.LocalDataWipe
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.testing.FakeDailyProgressSource
import com.moonglish.app.testing.hasTextLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Componentes 04d, C2: o avatar de fase da lua da Conta (spec H3, P2, P3 e P6; conta/estados.md, seção 5.5). Começa em
 * Lua cheia, troca numa folha de baixo com as 6 fases (a atual marcada), fica só no aparelho (DataStore próprio),
 * sobrevive a reabrir o app e sai na exclusão da conta. A escolha não vai para o servidor. Que o arquivo do avatar está
 * entre os DataStores que a exclusão esvazia, o [com.moonglish.app.data.account.LocalDataWipeTest] confere (14 arquivos).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
class AvatarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob())

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun avatarFile() = context.preferencesDataStoreFile(DataStoreAvatarStore.FILE_NAME)

    private fun dataStore(on: CoroutineScope = scope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = on) { avatarFile() }

    private val phaseNames =
        listOf(
            AvatarPhase.NOVA to "Lua nova",
            AvatarPhase.CRESCENTE to "Lua crescente",
            AvatarPhase.QUARTO_CRESCENTE to "Quarto crescente",
            AvatarPhase.GIBOSA to "Quase cheia",
            AvatarPhase.CHEIA to "Lua cheia",
            AvatarPhase.MINGUANTE to "Lua minguante",
        )

    // No aparelho

    @Test
    fun aNewLearnerStartsWithTheFullMoon() =
        runBlocking {
            assertEquals(AvatarPhase.CHEIA, AvatarPhase.DEFAULT)
            assertEquals(AvatarPhase.CHEIA, DataStoreAvatarStore(dataStore()).phase.first())
            // Um valor que o app não conhece (de uma versão futura) volta ao padrão.
            assertEquals(AvatarPhase.CHEIA, AvatarPhase.fromStored("lua-azul"))
            assertEquals(AvatarPhase.CHEIA, AccountViewModel(FakeDailyProgressSource(), AvatarStore.inMemory()).uiState.value.avatar)
        }

    @Test
    fun theChoiceSurvivesReopeningTheApp() =
        runBlocking {
            val firstOpening = CoroutineScope(SupervisorJob())
            DataStoreAvatarStore(dataStore(firstOpening)).select(AvatarPhase.NOVA)
            // O processo acaba: o DataStore daquela abertura fecha.
            firstOpening.coroutineContext.job.cancelAndJoin()

            val reopened = DataStoreAvatarStore(dataStore())

            assertEquals(AvatarPhase.NOVA, reopened.phase.first())
            assertTrue(avatarFile().exists())
        }

    @Test
    fun deletingTheAccountErasesTheChoiceAndTheFullMoonComesBack() =
        runBlocking {
            val avatarData = dataStore()
            val store = DataStoreAvatarStore(avatarData)
            store.select(AvatarPhase.MINGUANTE)
            assertEquals(AvatarPhase.MINGUANTE, store.phase.first())

            LocalDataWipe(
                marker = AccountDeletionMarker.of(context),
                stopBackgroundWork = {},
                forgetSupportDraft = {},
                analytics = {},
                dataStores = listOf(avatarData),
                device = AndroidDeviceData(context),
                redrawWidget = {},
                ioDispatcher = Dispatchers.Unconfined,
            ).wipe()

            assertEquals(AvatarPhase.CHEIA, store.phase.first())
            assertFalse("o arquivo do avatar sai com a pasta files/", avatarFile().exists())
        }

    @Test
    fun choosingTalksOnlyToTheDevice() {
        val progress = FakeDailyProgressSource()
        val choices = mutableListOf<AvatarPhase>()
        val viewModel =
            AccountViewModel(
                progress,
                object : AvatarStore {
                    override val phase: Flow<AvatarPhase> = kotlinx.coroutines.flow.flowOf(AvatarPhase.DEFAULT)

                    override suspend fun select(phase: AvatarPhase) {
                        choices += phase
                    }
                },
            )

        viewModel.selectAvatar(AvatarPhase.GIBOSA)
        composeRule.waitForIdle()

        assertEquals(listOf(AvatarPhase.GIBOSA), choices)
        assertEquals("nada vai ao servidor", 0, progress.refreshes)
    }

    // A folha

    private fun setSheet(
        selected: AvatarPhase,
        fontScale: Float = 1f,
        onSelect: (AvatarPhase) -> Unit = {},
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme { AvatarSheetContent(selected = selected, onSelect = onSelect) }
            }
        }
    }

    @Test
    fun theSheetHasTheSixPhasesInMoonOrderInThreeColumnsWithTheCurrentMarked() {
        setSheet(selected = AvatarPhase.CHEIA)

        val bounds =
            phaseNames.map { (phase, name) ->
                val option =
                    composeRule
                        .onNodeWithTag(AccountFaceTestTags.avatarOption(phase))
                        .assert(hasTextLabel(name))
                        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
                        .assert(hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)))
                if (phase == AvatarPhase.CHEIA) option.assertIsSelected() else option.assertIsNotSelected()
                option.getUnclippedBoundsInRoot()
            }
        // Ciclo da lua da esquerda para a direita e de cima para baixo: 3 por linha.
        assertEquals(bounds[0].top, bounds[2].top)
        assertTrue(bounds[0].left < bounds[1].left && bounds[1].left < bounds[2].left)
        assertTrue(bounds[3].top > bounds[0].top)
        assertEquals(bounds[0].left, bounds[3].left)
        bounds.forEach { assertTrue(it.bottom - it.top >= MoonglishSize.touchMin) }
    }

    @Test
    fun at200PercentTheGridHasTwoColumns() {
        setSheet(selected = AvatarPhase.CHEIA, fontScale = 2f)

        val bounds =
            phaseNames.map { (phase, _) ->
                composeRule
                    .onNodeWithTag(
                        AccountFaceTestTags.avatarOption(phase),
                    ).getUnclippedBoundsInRoot()
            }
        assertEquals(bounds[0].top, bounds[1].top)
        assertTrue(bounds[2].top > bounds[1].top)
        assertEquals(bounds[0].left, bounds[2].left)
    }

    @Test
    fun choosingAPhaseAppliesItAtOnceClosesTheSheetAndTheTopReadsIt() {
        val store = AvatarStore.inMemory()
        val viewModel = AccountViewModel(FakeDailyProgressSource(), store)
        composeRule.setContent {
            MoonglishTheme {
                val face by viewModel.uiState.collectAsStateWithLifecycle()
                AccountScreen(
                    dailyGoal = 3,
                    onDailyGoalChange = {},
                    analyticsEnabled = false,
                    onAnalyticsToggle = {},
                    onOpenPrivacyPolicy = null,
                    face = face,
                    onAvatarSelect = viewModel::selectAvatar,
                )
            }
        }
        val avatar = composeRule.onNodeWithTag(AccountFaceTestTags.AVATAR)
        avatar.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Lua cheia"))

        avatar.performClick()
        composeRule.onNodeWithTag(AccountFaceTestTags.avatarOption(AvatarPhase.CHEIA)).assertIsSelected()
        composeRule.onNodeWithTag(AccountFaceTestTags.avatarOption(AvatarPhase.NOVA)).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AccountFaceTestTags.AVATAR_SHEET).assertDoesNotExist()
        avatar.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Lua nova"))
        assertEquals(AvatarPhase.NOVA, runBlocking { store.phase.first() })
    }

    @Test
    fun tappingTheCurrentPhaseOnlyClosesTheSheet() {
        val chosen = mutableListOf<AvatarPhase>()
        composeRule.setContent {
            MoonglishTheme {
                AccountScreen(
                    dailyGoal = 3,
                    onDailyGoalChange = {},
                    analyticsEnabled = false,
                    onAnalyticsToggle = {},
                    onOpenPrivacyPolicy = null,
                    face = AccountUiState(avatar = AvatarPhase.GIBOSA),
                    onAvatarSelect = { chosen += it },
                )
            }
        }

        composeRule.onNodeWithTag(AccountFaceTestTags.AVATAR).performClick()
        composeRule
            .onNode(hasTestTag(AccountFaceTestTags.avatarOption(AvatarPhase.GIBOSA)))
            .assert(hasTextLabel("Quase cheia"))
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(AccountFaceTestTags.AVATAR_SHEET).assertDoesNotExist()
        assertEquals(emptyList<AvatarPhase>(), chosen)
    }
}
