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
import com.moonglish.app.testing.FlakyDataStore
import com.moonglish.app.testing.InMemoryAvatarStore
import com.moonglish.app.testing.ViewModelsRule
import com.moonglish.app.testing.hasTextLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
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
import org.robolectric.shadows.ShadowLooper

/**
 * Componentes 04d, C2: o avatar de fase da lua da Conta (spec H3, P2, P3 e P6; conta/estados.md, seção 5.5). Começa em
 * Lua cheia, troca numa folha de baixo com as 6 fases (a atual marcada), fica só no aparelho (DataStore próprio),
 * sobrevive a reabrir o app e sai na exclusão da conta. A escolha não vai para o servidor. Que o arquivo do avatar está
 * entre os DataStores que a exclusão esvazia, o [com.moonglish.app.data.account.LocalDataWipeTest] confere (14 arquivos).
 *
 * Componentes 05: o arquivo corrompido volta a Lua cheia e a troca seguinte grava; uma falha de gravação não trava a
 * Conta; uma falha de leitura não para o topo, que volta a acompanhar a troca seguinte.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w360dp-h780dp")
class AvatarTest {
    @get:Rule(order = 0)
    val viewModels = ViewModelsRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob())

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun avatarFile() = context.preferencesDataStoreFile(DataStoreAvatarStore.FILE_NAME)

    /** O DataStore do avatar como o do app: mesmo arquivo e mesmo tratamento de arquivo corrompido. */
    private fun dataStore(on: CoroutineScope = scope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(corruptionHandler = DataStoreAvatarStore.CORRUPTION_HANDLER, scope = on) { avatarFile() }

    private fun accountViewModel(
        avatars: AvatarStore,
        progress: FakeDailyProgressSource = FakeDailyProgressSource(),
    ): AccountViewModel = viewModels.add { AccountViewModel(progress, avatars) }

    /** Espera o topo da Conta mostrar [phase] (a gravação e a leitura do arquivo correm fora da thread principal). */
    private fun awaitAvatar(
        viewModel: AccountViewModel,
        phase: AvatarPhase,
    ) {
        awaitUntil { viewModel.uiState.value.avatar == phase }
    }

    /**
     * Espera [condition] rodando a fila da thread principal: a gravação e a leitura do arquivo voltam para ela (o
     * `viewModelScope`), e o Robolectric só roda a fila quando o teste pede.
     */
    private fun awaitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "a condição não chegou em $TIMEOUT_MILLIS ms" }
            Thread.sleep(POLL_MILLIS)
            ShadowLooper.idleMainLooper()
        }
    }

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
            assertEquals(AvatarPhase.CHEIA, accountViewModel(InMemoryAvatarStore()).uiState.value.avatar)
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
            accountViewModel(
                progress = progress,
                avatars =
                    object : AvatarStore {
                        override val phase: Flow<AvatarPhase> = flowOf(AvatarPhase.DEFAULT)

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

    // Arquivo corrompido e falhas do aparelho

    @Test
    fun aCorruptedFileShowsTheFullMoonAndTheNextChoiceSaves() {
        avatarFile().apply { parentFile?.mkdirs() }.writeBytes(byteArrayOf(0x0A, 0x7F, 0x13, 0x00, 0x42))
        val viewModel = accountViewModel(DataStoreAvatarStore(dataStore()))

        awaitAvatar(viewModel, AvatarPhase.CHEIA)
        viewModel.selectAvatar(AvatarPhase.NOVA)

        // A fase nova vem do arquivo: a gravação deu certo no arquivo que substituiu o corrompido.
        awaitAvatar(viewModel, AvatarPhase.NOVA)
    }

    @Test
    fun aWriteFailureKeepsThePhaseWithoutCrashingAndTheNextChoiceSaves() {
        val disk = FlakyDataStore(dataStore()).apply { failWrites = true }
        val viewModel = accountViewModel(DataStoreAvatarStore(disk))
        awaitAvatar(viewModel, AvatarPhase.CHEIA)

        viewModel.selectAvatar(AvatarPhase.NOVA)
        awaitUntil { disk.writeAttempts.get() == 1 }
        ShadowLooper.idleMainLooper()
        assertEquals("o topo fica com a de antes", AvatarPhase.CHEIA, viewModel.uiState.value.avatar)

        disk.failWrites = false
        viewModel.selectAvatar(AvatarPhase.GIBOSA)
        awaitAvatar(viewModel, AvatarPhase.GIBOSA)
    }

    @Test
    fun aPassingReadFailureIsRetriedAndShowsTheSavedPhase() =
        runBlocking {
            val file = dataStore()
            DataStoreAvatarStore(file).select(AvatarPhase.MINGUANTE)
            val disk = FlakyDataStore(file).apply { readsToFail = 1 }

            assertEquals(AvatarPhase.MINGUANTE, DataStoreAvatarStore(disk).phase.first())
            assertEquals("uma nova tentativa", 2, disk.readAttempts.get())
        }

    @Test
    fun aReadFailureDoesNotStopTheTopAndTheNextChoiceShows() {
        val disk = FlakyDataStore(dataStore()).apply { readsToFail = Int.MAX_VALUE }
        val viewModel = accountViewModel(DataStoreAvatarStore(disk))
        // Todas as tentativas falham: o topo mostra a Lua cheia, sem travar.
        awaitUntil { disk.readAttempts.get() >= 1 + DataStoreAvatarStore.READ_RETRIES }
        ShadowLooper.idleMainLooper()
        assertEquals(AvatarPhase.CHEIA, viewModel.uiState.value.avatar)

        // A leitura volta: a troca seguinte aparece no topo.
        disk.readsToFail = 0
        viewModel.selectAvatar(AvatarPhase.QUARTO_CRESCENTE)
        awaitAvatar(viewModel, AvatarPhase.QUARTO_CRESCENTE)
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
        val store = InMemoryAvatarStore()
        val viewModel = accountViewModel(store)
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

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
        const val POLL_MILLIS = 10L
    }
}
