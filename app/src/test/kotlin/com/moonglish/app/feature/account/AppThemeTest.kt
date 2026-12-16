package com.moonglish.app.feature.account

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.AppThemeRoot
import com.moonglish.app.R
import com.moonglish.app.data.account.AccountDeletionMarker
import com.moonglish.app.data.account.AndroidDeviceData
import com.moonglish.app.data.account.LocalDataWipe
import com.moonglish.app.data.theme.AppNightMode
import com.moonglish.app.data.theme.AppTheme
import com.moonglish.app.data.theme.DataStoreAppThemeStore
import com.moonglish.app.data.theme.SystemAppNightMode
import com.moonglish.app.data.theme.appliedTo
import com.moonglish.app.designsystem.component.SettingsRowTestTags
import com.moonglish.app.designsystem.generated.MoonglishDarkColorScheme
import com.moonglish.app.designsystem.generated.MoonglishLightColorScheme
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.widget.AddWidgetTestTags
import com.moonglish.app.testing.FlakyDataStore
import com.moonglish.app.testing.InMemoryAppThemeStore
import com.moonglish.app.testing.ViewModelsRule
import com.moonglish.app.testing.hasTextLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import kotlin.math.abs

/**
 * Tema do app 01a, C2 (spec tema-do-app, H1): o aluno escolhe o tema na Conta entre "Igual ao celular" (padrão),
 * "Claro" e "Escuro".
 * - No aparelho: o padrão segue o celular; a escolha fica num DataStore próprio, sobrevive a reabrir o app, volta ao
 *   padrão com o arquivo ilegível e sai na exclusão da conta.
 * - Na raiz: "Claro" e "Escuro" mudam o app inteiro na hora, sem recriar o que está na tela, e não acompanham mais o
 *   celular; "Igual ao celular" acompanha. Dentro de Hoje (sempre escuro), folhas e painéis voltam ao tema do app.
 * - Na abertura: o sistema fica sabendo de cada escolha (Android 12+), para a próxima abertura já sair no tema.
 * - Na Conta: o grupo "Aparência" antes de "Privacidade e dados", com "Tema" e a opção atual, lidos juntos; a folha
 *   "Tema do app" com as 3 opções como botões de opção, a atual selecionada; escolher aplica, fecha e devolve o foco;
 *   com fonte a 200%, nada corta.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class AppThemeTest {
    @get:Rule(order = 0)
    val viewModels = ViewModelsRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob())
    private val uiModes by lazy { shadowOf(context.getSystemService(UiModeManager::class.java)) }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun text(id: Int) = context.getString(id)

    private fun themeFile() = context.preferencesDataStoreFile(DataStoreAppThemeStore.FILE_NAME)

    /** O DataStore do tema como o do app: mesmo arquivo e mesmo tratamento de arquivo ilegível. */
    private fun dataStore(on: CoroutineScope = scope): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(corruptionHandler = DataStoreAppThemeStore.CORRUPTION_HANDLER, scope = on) { themeFile() }

    /**
     * Espera [condition] rodando a fila da thread principal: a gravação e a leitura do arquivo voltam para ela (o
     * `viewModelScope`), e o Robolectric só roda a fila quando o teste pede.
     */
    private fun awaitUntil(condition: () -> Boolean) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            ShadowLooper.idleMainLooper()
            condition()
        }
    }

    // No aparelho

    @Test
    fun aNewLearnerFollowsThePhone() =
        runBlocking {
            assertEquals(AppTheme.SYSTEM, AppTheme.DEFAULT)
            assertEquals(AppTheme.SYSTEM, DataStoreAppThemeStore(dataStore()).theme.first())
            // Um valor que o app não conhece (de uma versão futura) volta ao padrão.
            assertEquals(AppTheme.SYSTEM, AppTheme.fromStored("sepia"))
            assertTrue(AppTheme.SYSTEM.isDark(systemDark = true))
            assertFalse(AppTheme.SYSTEM.isDark(systemDark = false))
            // A Conta mostra o padrão antes de qualquer escolha.
            assertEquals(AppTheme.SYSTEM, viewModels.add { AppThemeViewModel(InMemoryAppThemeStore()) }.theme.value)
        }

    @Test
    fun lightAndDarkDoNotLookAtThePhone() {
        listOf(true, false).forEach { phoneDark ->
            assertFalse(AppTheme.LIGHT.isDark(systemDark = phoneDark))
            assertTrue(AppTheme.DARK.isDark(systemDark = phoneDark))
        }
    }

    @Test
    fun theChoiceIsSavedAndSurvivesReopeningTheApp() =
        runBlocking {
            val firstOpening = CoroutineScope(SupervisorJob())
            DataStoreAppThemeStore(dataStore(firstOpening)).select(AppTheme.DARK)
            // O processo acaba: o DataStore daquela abertura fecha.
            firstOpening.coroutineContext.job.cancelAndJoin()

            val reopened = DataStoreAppThemeStore(dataStore())

            assertEquals(AppTheme.DARK, reopened.theme.first())
            assertTrue(themeFile().exists())
            assertEquals("datastore", themeFile().parentFile?.name)
        }

    @Test
    fun anUnreadableFileFallsBackToFollowingThePhoneAndTheNextChoiceSaves() =
        runBlocking {
            themeFile().apply { parentFile?.mkdirs() }.writeBytes(byteArrayOf(0x0A, 0x7F, 0x13, 0x00, 0x42))
            val store = DataStoreAppThemeStore(dataStore())

            assertEquals(AppTheme.SYSTEM, store.theme.first())
            store.select(AppTheme.LIGHT)
            assertEquals(AppTheme.LIGHT, store.theme.first())
        }

    @Test
    fun aReadFailureShowsTheDefaultAndAWriteFailureKeepsTheThemeWithoutCrashing() {
        val disk = FlakyDataStore(dataStore()).apply { readsToFail = Int.MAX_VALUE }
        val viewModel = viewModels.add { AppThemeViewModel(DataStoreAppThemeStore(disk)) }
        awaitUntil { disk.readAttempts.get() >= 1 + DataStoreAppThemeStore.READ_RETRIES }
        ShadowLooper.idleMainLooper()
        assertEquals(AppTheme.SYSTEM, viewModel.theme.value)

        disk.readsToFail = 0
        disk.failWrites = true
        viewModel.select(AppTheme.DARK)
        awaitUntil { disk.writeAttempts.get() == 1 }
        ShadowLooper.idleMainLooper()
        assertEquals("o app fica no tema de antes", AppTheme.SYSTEM, viewModel.theme.value)

        disk.failWrites = false
        viewModel.select(AppTheme.DARK)
        awaitUntil { viewModel.theme.value == AppTheme.DARK }
    }

    @Test
    fun deletingTheAccountErasesTheChoiceAndTheAppFollowsThePhoneAgain() =
        runBlocking {
            val themeData = dataStore()
            val store = DataStoreAppThemeStore(themeData)
            store.select(AppTheme.DARK)
            SystemAppNightMode(context).apply(AppTheme.DARK)
            assertEquals(UiModeManager.MODE_NIGHT_YES, uiModes.applicationNightMode)

            LocalDataWipe(
                marker = AccountDeletionMarker.of(context),
                stopBackgroundWork = {},
                forgetSupportDraft = {},
                analytics = {},
                dataStores = listOf(themeData),
                device = AndroidDeviceData(context),
                redrawWidget = {},
                ioDispatcher = Dispatchers.Unconfined,
            ).wipe()

            assertEquals(AppTheme.SYSTEM, store.theme.first())
            assertFalse("o arquivo do tema sai com a pasta files/", themeFile().exists())
            assertEquals("a próxima abertura sai no tema do celular", UiModeManager.MODE_NIGHT_AUTO, uiModes.applicationNightMode)
        }

    // Abertura no tema escolhido

    @Test
    fun onAndroid12AndUpTheSystemKeepsTheChoiceForTheNextOpening() {
        val nightMode = SystemAppNightMode(context)

        nightMode.apply(AppTheme.DARK)
        assertEquals(UiModeManager.MODE_NIGHT_YES, uiModes.applicationNightMode)
        nightMode.apply(AppTheme.LIGHT)
        assertEquals(UiModeManager.MODE_NIGHT_NO, uiModes.applicationNightMode)
        nightMode.apply(AppTheme.SYSTEM)
        assertEquals(UiModeManager.MODE_NIGHT_AUTO, uiModes.applicationNightMode)
    }

    @Test
    fun belowAndroid12NothingIsAskedOfTheSystem() {
        SystemAppNightMode(context).apply(AppTheme.DARK)

        SystemAppNightMode(context, sdkInt = ANDROID_11).apply(AppTheme.LIGHT)

        assertEquals(UiModeManager.MODE_NIGHT_YES, uiModes.applicationNightMode)
    }

    @Test
    fun theRootWaitsForTheFileAndTellsTheSystemOnOpeningAndOnEveryChange() {
        val store = InMemoryAppThemeStore(AppTheme.LIGHT)
        val told = mutableListOf<AppTheme>()
        val reading = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val theme = store.appliedTo(AppNightMode { told += it }, reading)

            assertEquals(AppTheme.LIGHT, theme.value)
            runBlocking { store.select(AppTheme.DARK) }

            assertEquals(AppTheme.DARK, theme.value)
            assertEquals(listOf(AppTheme.LIGHT, AppTheme.DARK), told)
        } finally {
            reading.cancel()
        }
        // Antes de o arquivo ser lido, a raiz ainda não sabe (a splash fica na frente).
        val notRead = InMemoryAppThemeStore().appliedTo({}, CoroutineScope(SupervisorJob()).also { it.cancel() })
        assertNull(notRead.value)
    }

    // A raiz

    /** O celular escuro ou claro, como o sistema diria pela configuração. */
    @Composable
    private fun Phone(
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

    private val seen = mutableListOf<Boolean>()
    private var seenSurface: Color? = null
    private var seenInsideToday: Boolean? = null
    private val screens = mutableListOf<Any>()

    /** O que está na tela: o tema, o `surface` e o mesmo objeto lembrado enquanto nada é recriado. */
    @Composable
    private fun Screen() {
        val screen = remember { Any() }
        val dark = MoonglishTheme.isDark
        val surface = MaterialTheme.colorScheme.surface
        SideEffect {
            seen += dark
            seenSurface = surface
            screens += screen
        }
        // Hoje é sempre escuro; um painel dentro dele volta ao tema do app.
        MoonglishTheme(darkTheme = true) {
            MoonglishTheme(darkTheme = MoonglishTheme.isAppDark) {
                val inside = MoonglishTheme.isDark
                SideEffect { seenInsideToday = inside }
            }
        }
    }

    @Test
    fun followingThePhoneTheAppChangesWhenThePhoneChanges() {
        val phoneDark = mutableStateOf(false)
        composeRule.setContent { Phone(dark = phoneDark.value) { AppThemeRoot(theme = AppTheme.SYSTEM) { Screen() } } }
        composeRule.waitForIdle()
        assertEquals(false, seen.last())
        assertEquals(MoonglishLightColorScheme.surface, seenSurface)

        phoneDark.value = true
        composeRule.waitForIdle()

        assertEquals(true, seen.last())
        assertEquals(MoonglishDarkColorScheme.surface, seenSurface)
        assertEquals(true, seenInsideToday)
    }

    @Test
    fun choosingLightOrDarkChangesTheAppAtOnceWithoutRecreatingAndStopsFollowingThePhone() {
        val phoneDark = mutableStateOf(true)
        val theme = mutableStateOf(AppTheme.SYSTEM)
        composeRule.setContent { Phone(dark = phoneDark.value) { AppThemeRoot(theme = theme.value) { Screen() } } }
        composeRule.waitForIdle()
        assertEquals(true, seen.last())

        theme.value = AppTheme.LIGHT
        composeRule.waitForIdle()
        assertEquals(false, seen.last())
        assertEquals(MoonglishLightColorScheme.surface, seenSurface)
        assertEquals("dentro de Hoje, o painel segue o tema do app", false, seenInsideToday)

        // O celular troca de tema: o app fica no escolhido.
        phoneDark.value = false
        composeRule.waitForIdle()
        phoneDark.value = true
        composeRule.waitForIdle()
        assertEquals(false, seen.last())

        theme.value = AppTheme.DARK
        composeRule.waitForIdle()
        assertEquals(true, seen.last())
        phoneDark.value = false
        composeRule.waitForIdle()
        assertEquals(true, seen.last())
        assertEquals(MoonglishDarkColorScheme.surface, seenSurface)

        // A tela é a mesma do começo: nada foi recriado, nada do estado se perdeu.
        assertEquals(1, screens.distinct().size)
    }

    // A Conta

    private fun setAccount(
        theme: AppTheme = AppTheme.SYSTEM,
        fontScale: Float = 1f,
        keyboard: Boolean = false,
        onThemeSelect: (AppTheme) -> Unit = {},
    ) {
        composeRule.setContent {
            if (keyboard) LocalInputModeManager.current.requestInputMode(InputMode.Keyboard)
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MoonglishTheme {
                    AccountScreen(
                        dailyGoal = 3,
                        onDailyGoalChange = {},
                        analyticsEnabled = false,
                        onAnalyticsToggle = {},
                        onOpenPrivacyPolicy = {},
                        theme = theme,
                        onThemeSelect = onThemeSelect,
                    )
                }
            }
        }
    }

    private fun node(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private fun header(id: Int): SemanticsNodeInteraction = composeRule.onNode(hasText(text(id)) and isHeading(), useUnmergedTree = true)

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    private val isRadioButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    @Test
    fun theAccountShowsAppearanceBeforePrivacyWithThemeAndTheCurrentOption() {
        setAccount(theme = AppTheme.SYSTEM)

        val row =
            node(AccountThemeTestTags.ROW)
                .performScrollTo()
                .assert(isButton)
                .assert(hasTextLabel(text(R.string.account_theme_title)))
                .assert(hasTextLabel(text(R.string.account_theme_system)))
                .assertHeightIsAtLeast(MoonglishSize.touchMin)
        // TalkBack: um item só, "Tema, Igual ao celular", com o disco do ícone decorativo.
        assertEquals(
            listOf(text(R.string.account_theme_title), text(R.string.account_theme_system)),
            row.fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text },
        )
        val disc = hasTestTag(SettingsRowTestTags.LEADING_ICON) and hasAnyAncestor(hasTestTag(AccountThemeTestTags.ROW))
        composeRule.onNode(disc, useUnmergedTree = true).assertExists()

        // A ordem: o widget (fim de Prática diária), Aparência, Tema e Privacidade e dados.
        val widget = node(AddWidgetTestTags.ACCOUNT_ROW).getUnclippedBoundsInRoot()
        val appearance = header(R.string.account_appearance_section).getUnclippedBoundsInRoot()
        val theme = row.getUnclippedBoundsInRoot()
        val privacy = header(R.string.account_privacy_section).getUnclippedBoundsInRoot()
        assertTrue(widget.bottom <= appearance.top)
        assertTrue(appearance.bottom <= theme.top)
        assertTrue(theme.bottom <= privacy.top)
    }

    @Test
    fun theRowShowsTheSavedOption() {
        setAccount(theme = AppTheme.DARK)

        node(AccountThemeTestTags.ROW).assert(hasTextLabel(text(R.string.account_theme_dark)))
    }

    @Test
    fun theSheetHasTheThreeOptionsAsRadioButtonsWithTheCurrentSelected() {
        setAccount(theme = AppTheme.LIGHT)

        node(AccountThemeTestTags.ROW).performScrollTo().performClick()

        node(AccountThemeTestTags.SHEET).assertExists()
        composeRule.onNode(hasText(text(R.string.account_theme_sheet_title)) and isHeading(), useUnmergedTree = true).assertExists()
        composeRule.onNode(hasText(text(R.string.account_theme_help)), useUnmergedTree = true).assertExists()
        val names =
            listOf(
                AppTheme.SYSTEM to R.string.account_theme_system,
                AppTheme.LIGHT to R.string.account_theme_light,
                AppTheme.DARK to R.string.account_theme_dark,
            )
        val tops =
            names.map { (theme, name) ->
                val option =
                    node(AccountThemeTestTags.option(theme))
                        .assert(hasTextLabel(text(name)))
                        .assert(isRadioButton)
                        .assert(hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)))
                        .assertHeightIsAtLeast(MoonglishSize.touchMin)
                if (theme == AppTheme.LIGHT) option.assertIsSelected() else option.assertIsNotSelected()
                option.getUnclippedBoundsInRoot().top
            }
        // Na ordem da spec: Igual ao celular, Claro, Escuro.
        assertTrue(tops[0] < tops[1] && tops[1] < tops[2])
    }

    @Test
    fun choosingAnOptionSavesItClosesTheSheetAndTheFocusGoesBackToTheRow() {
        val store = InMemoryAppThemeStore()
        val viewModel = viewModels.add { AppThemeViewModel(store) }
        composeRule.setContent {
            LocalInputModeManager.current.requestInputMode(InputMode.Keyboard)
            MoonglishTheme {
                val theme by viewModel.theme.collectAsStateWithLifecycle()
                AccountScreen(
                    dailyGoal = 3,
                    onDailyGoalChange = {},
                    analyticsEnabled = false,
                    onAnalyticsToggle = {},
                    onOpenPrivacyPolicy = null,
                    theme = theme,
                    onThemeSelect = viewModel::select,
                )
            }
        }
        // Como o TalkBack: ação de clique, sem toque na tela.
        node(AccountThemeTestTags.ROW).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        node(AccountThemeTestTags.option(AppTheme.SYSTEM)).assertIsSelected()

        node(AccountThemeTestTags.option(AppTheme.DARK)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        node(AccountThemeTestTags.SHEET).assertDoesNotExist()
        assertEquals(AppTheme.DARK, store.current)
        node(AccountThemeTestTags.ROW)
            .assert(hasTextLabel(text(R.string.account_theme_dark)))
            .assertIsFocused()
    }

    @Test
    fun inTheAppChoosingDarkTurnsTheAccountDarkAtOnceAndLightStaysLightWithThePhoneDark() {
        val store = InMemoryAppThemeStore()
        val viewModel = viewModels.add { AppThemeViewModel(store) }
        val phoneDark = mutableStateOf(false)
        composeRule.setContent {
            Phone(dark = phoneDark.value) {
                val theme by viewModel.theme.collectAsStateWithLifecycle()
                AppThemeRoot(theme = theme) {
                    AccountScreen(
                        dailyGoal = 3,
                        onDailyGoalChange = {},
                        analyticsEnabled = false,
                        onAnalyticsToggle = {},
                        onOpenPrivacyPolicy = null,
                        theme = theme,
                        onThemeSelect = viewModel::select,
                    )
                }
            }
        }
        assertClose(MoonglishLightColorScheme.surface, screenBackground())

        choose(AppTheme.DARK)
        assertClose(MoonglishDarkColorScheme.surface, screenBackground())

        choose(AppTheme.LIGHT)
        phoneDark.value = true
        composeRule.waitForIdle()
        assertClose(MoonglishLightColorScheme.surface, screenBackground())
        assertEquals(AppTheme.LIGHT, store.current)
    }

    private fun choose(theme: AppTheme) {
        node(AccountThemeTestTags.ROW).performScrollTo().performClick()
        node(AccountThemeTestTags.option(theme)).performClick()
        composeRule.waitForIdle()
        node(AccountThemeTestTags.SHEET).assertDoesNotExist()
    }

    /** A cor do fundo da Conta, no canto de cima (a margem antes do título). */
    private fun screenBackground(): Color {
        val image = node(AccountScreenTestTags.SCREEN).captureToImage().toPixelMap()
        return image[EDGE_PX, EDGE_PX]
    }

    private fun assertClose(
        expected: Color,
        actual: Color,
    ) {
        val close =
            abs(expected.red - actual.red) < COLOR_TOLERANCE &&
                abs(expected.green - actual.green) < COLOR_TOLERANCE &&
                abs(expected.blue - actual.blue) < COLOR_TOLERANCE
        assertTrue("esperava $expected, veio $actual", close)
    }

    // Fonte a 200%

    /**
     * O texto [label] cabe inteiro dentro de [container]: nenhuma linha com reticências, nada passa da altura medida e o
     * texto fica dentro da linha ou da folha. (A largura do layout pode vir maior que a do texto numa peça de lista, sem
     * corte; por isso a prova da largura é pelos limites.)
     */
    private fun assertNotCut(
        label: String,
        container: Rect,
        within: SemanticsMatcher? = null,
    ) {
        val matcher = if (within == null) hasText(label) else hasText(label) and within
        val textNode = composeRule.onNode(matcher, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        textNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        val layout = layouts.single()
        assertFalse("$label cortado embaixo", layout.didOverflowHeight)
        assertFalse("$label com reticências", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
        val bounds = textNode.getUnclippedBoundsInRoot()
        assertTrue(
            "$label sai de $container: $bounds",
            bounds.top.value >= container.top &&
                bounds.bottom.value <= container.bottom &&
                bounds.left.value >= container.left &&
                bounds.right.value <= container.right,
        )
    }

    private fun SemanticsNodeInteraction.rect(): Rect =
        getUnclippedBoundsInRoot().let { Rect(it.left.value, it.top.value, it.right.value, it.bottom.value) }

    @Test
    fun at200PercentTheRowAndTheSheetDoNotCutText() {
        setAccount(theme = AppTheme.SYSTEM, fontScale = 2f)

        val row = node(AccountThemeTestTags.ROW).performScrollTo().assertHeightIsAtLeast(MoonglishSize.touchMin).rect()
        assertNotCut(text(R.string.account_theme_title), row)
        assertNotCut(text(R.string.account_theme_system), row)

        node(AccountThemeTestTags.ROW).performClick()
        node(AccountThemeTestTags.SHEET).assertExists()
        // O conteúdo da folha (a coluna com o título do painel), na janela dela.
        val sheet =
            composeRule
                .onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, text(R.string.account_theme_sheet_title)))
                .rect()
        assertNotCut(text(R.string.account_theme_sheet_title), sheet)
        assertNotCut(text(R.string.account_theme_help), sheet)
        listOf(
            AppTheme.SYSTEM to R.string.account_theme_system,
            AppTheme.LIGHT to R.string.account_theme_light,
            AppTheme.DARK to R.string.account_theme_dark,
        ).forEach { (theme, name) ->
            val option = node(AccountThemeTestTags.option(theme)).performScrollTo().assertHeightIsAtLeast(MoonglishSize.touchMin).rect()
            assertNotCut(text(name), option, within = hasAnyAncestor(hasTestTag(AccountThemeTestTags.option(theme))))
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
        const val ANDROID_11 = 30
        const val EDGE_PX = 4
        const val COLOR_TOLERANCE = 0.02f
    }
}
