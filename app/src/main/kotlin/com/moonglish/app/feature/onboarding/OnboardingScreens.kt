package com.moonglish.app.feature.onboarding

import android.content.res.Configuration
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.view.WindowCompat
import androidx.media3.common.Player
import com.moonglish.app.R
import com.moonglish.app.data.onboarding.LearningGoal
import com.moonglish.app.data.onboarding.PlacementLevel
import com.moonglish.app.data.onboarding.PracticePeriod
import com.moonglish.app.designsystem.component.MoonglishCardShape
import com.moonglish.app.designsystem.component.MoonglishPrimaryButton
import com.moonglish.app.designsystem.generated.MoonglishMotion
import com.moonglish.app.designsystem.generated.MoonglishRadius
import com.moonglish.app.designsystem.generated.MoonglishSize
import com.moonglish.app.designsystem.generated.MoonglishSpacing
import com.moonglish.app.designsystem.generated.MoonglishTypography
import com.moonglish.app.designsystem.theme.LARGE_FONT_SCALE
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.designsystem.theme.rememberReducedMotion
import com.moonglish.app.feature.consent.ConsentSheet
import com.moonglish.app.links.LinkOpenResult
import com.moonglish.app.links.LinkOpener
import com.moonglish.app.links.rememberLinkOpener
import kotlinx.coroutines.launch

/** Tags estáveis da primeira abertura. Com `testTagsAsResourceId`, viram resource-id para o Maestro. */
object OnboardingTestTags {
    const val OPENING = "onboarding_opening"
    const val WELCOME = "welcome_screen"
    const val WELCOME_PROBLEM = "welcome_problem"
    const val WELCOME_START = "welcome_start"
    const val WELCOME_NOTICE = "welcome_notice"

    /** S-04: o selo com a sigla do nível, que entra com quique. */
    const val RESULT_BADGE = "level_result_badge"
    const val PLACEMENT = "placement_screen"
    const val PLACEMENT_BACK = "placement_back"
    const val PLACEMENT_BEGINNER = "placement_beginner"
    const val PLACEMENT_NOTICE = "placement_notice"
    const val PLACEMENT_RETRY = "placement_retry"
    const val PLACEMENT_PROGRESS = "placement_progress"
    const val PLACEMENT_MORE = "placement_more"
    const val PLACEMENT_MENU_CREDITS = "placement_menu_credits"
    const val PLACEMENT_CLIP = "placement_clip"
    const val PLACEMENT_NO_SUBTITLE = "placement_no_subtitle"
    const val PLACEMENT_PLAY = "placement_play"
    const val PLACEMENT_REPLAY = "placement_replay"
    const val PLACEMENT_SOURCE = "placement_source"
    const val PLACEMENT_LOADING = "placement_loading"
    const val PLACEMENT_CLIP_ERROR = "placement_clip_error"
    const val PLACEMENT_START_ERROR = "placement_start_error"
    const val PLACEMENT_CLIP_RETRY = "placement_clip_retry"
    const val PLACEMENT_VIDEO = "placement_video"

    /** A superfície do player (a `TextureView` do trecho), dentro de [PLACEMENT_VIDEO]. */
    const val PLACEMENT_VIDEO_SURFACE = "placement_video_surface"

    /** O último quadro do trecho como imagem parada, na página do item respondido. */
    const val PLACEMENT_FROZEN_FRAME = "placement_frozen_frame"

    /** O primeiro quadro do trecho como imagem parada, na página que entra, até a superfície dela desenhar. */
    const val PLACEMENT_INCOMING_FRAME = "placement_incoming_frame"
    const val PLACEMENT_PAGE = "placement_page"
    const val PLACEMENT_PANEL = "placement_panel"
    const val PLACEMENT_PANEL_SCROLL = "placement_panel_scroll"
    const val PLACEMENT_HINT_LISTEN = "placement_hint_listen"
    const val PLACEMENT_QUESTION = "placement_question"
    const val PLACEMENT_HINT = "placement_hint"
    const val PLACEMENT_OPTIONS = "placement_options"
    const val PLACEMENT_ANSWER = "placement_answer"

    /** "Resposta enviada" no lugar de "Responder", na pausa depois da resposta (R4.2). */
    const val PLACEMENT_ANSWER_SENT = "placement_answer_sent"
    const val PLACEMENT_SEND_NOTICE = "placement_send_notice"
    const val CONFIRM_ACCEPT = "placement_beginner_confirm_accept"
    const val CONFIRM_CANCEL = "placement_beginner_confirm_cancel"
    const val RESULT = "level_result_screen"
    const val RESULT_LEVEL = "level_result_level"
    const val RESULT_SCALE = "level_result_scale"
    const val RESULT_BEGINNER = "level_result_beginner"
    const val RESULT_NOTICE = "level_result_notice"
    const val RESULT_START = "level_result_start"

    fun goalOption(goal: Int): String = "level_result_goal_$goal"

    /** Alternativa [index] (0, 1 ou 2) do item da S-03, na ordem da API. */
    fun placementOption(index: Int): String = "placement_option_$index"
}

/** O que a primeira abertura faz com cada toque. O [OnboardingViewModel] é a implementação do app. */
interface OnboardingActions {
    fun onStart()

    fun onConsentAccept()

    fun onConsentDecline()

    fun onConsentDismiss()

    fun onPlacementBack()

    /** Escolher (ou trocar) a alternativa do item. */
    fun onPlacementSelect(optionId: String)

    /** "Responder"; depois de uma falha ao enviar, o "Tentar de novo" no lugar dele reenvia a mesma resposta. */
    fun onPlacementAnswer()

    /** "Tentar de novo" do teste que não começou ou do trecho que não carregou. */
    fun onPlacementRetry()

    /** Tocar e pausar, e o toque no trecho. */
    fun onPlacementTogglePlay()

    /** "Ouvir de novo". */
    fun onPlacementReplay()

    /** "Mais opções" ou "Créditos do trecho" abertos: o trecho para. */
    fun onPlacementOptionsVisible(visible: Boolean)

    /** A S-03 em primeiro plano ou não (o trecho para em segundo plano e não volta sozinho). */
    fun onPlacementForeground(foreground: Boolean)

    /** Leitor de tela ligado: o trecho toca depois do anúncio do item. */
    fun onPlacementScreenReader(enabled: Boolean)

    /** A troca de baixo para cima (ou o esmaecimento) que mostra o item [itemId] terminou na tela. */
    fun onPlacementItemSettled(itemId: String)

    fun onBeginner()

    fun onBeginnerCancel()

    fun onBeginnerConfirm()

    fun onBeginnerRetry()

    fun onGoalSelected(goal: Int)

    fun onStartLesson()

    /** O carrossel da S-02 encaixou na página [page] (0 a 2): o trecho do cartão para fora da página 1. */
    fun onWelcomePageSettled(page: Int) {}

    /** "Ouvir", "Parar" ou "Ouvir de novo" do cartão da amostra (S-02, página 1). */
    fun onSampleListen() {}

    /** Marcar ou desmarcar um objetivo (S-44, pergunta 1). */
    fun onAboutYouToggleGoal(goal: LearningGoal) {}

    /** Escolher o horário (S-44, pergunta 2). */
    fun onAboutYouSelectPeriod(period: PracticePeriod) {}

    /** "Continuar" da S-44. */
    fun onAboutYouContinue() {}

    /** "Pular" da S-44: segue sem resposta para a pergunta da tela. */
    fun onAboutYouSkip() {}

    /** O voltar do sistema na S-44. */
    fun onAboutYouBack() {}

    /** "Adicionar widget" na S-43, com [hadWidget]: se o app já via um widget na tela. A S-42 abre por cima. */
    fun onHabitAddWidget(hadWidget: Boolean) {}

    /** O sistema confirmou o widget pedido pela S-42 aberta na S-43. */
    fun onHabitWidgetPinned() {}

    /** O app leu de novo os widgets na tela durante a S-43. */
    fun onHabitWidgetsOnScreen(hasWidget: Boolean) {}

    /** "Ativar lembrete" na S-43. A S-21 abre por cima, com o horário sugerido. */
    fun onHabitEnableReminder() {}

    /** A S-21 aberta pela S-43 ligou o lembrete. */
    fun onHabitReminderEnabled() {}

    /** "Agora não" ou "Continuar" na S-43: a S-45. */
    fun onHabitNext() {}

    /** O gesto para cima ([byGesture]) ou "Entendi" no passo 4 da S-45: a primeira lição. */
    fun onHowItWorksDone(byGesture: Boolean) {}

    /** "Pular" no passo [step] (1 a 3) da S-45: a primeira lição. */
    fun onHowItWorksSkipped(step: Int) {}
}

/**
 * A primeira abertura em tela cheia, sem as abas (estados.md, seção 4): S-02, a S-40 por cima dela, S-44, S-03 e S-04.
 * A troca de tela é um esmaecimento curto (`motion.duration.short`), também com "Remover animações". S-02 e S-04
 * seguem o tema do app; a parte de cima da S-03 é sempre escura (P3 da Lição). O voltar do sistema na S-02
 * e na S-04 fecha o app: não há tela antes delas (spec H1 e L2). [placementTest] é o teste de escuta da S-03 e
 * [placementPlayer] o player do trecho dele (nulo nos testes). Na troca de tela, a S-03 que sai continua com o
 * último [placementTest] que mostrou ("Teste concluído" até a S-04 aparecer). Com [accountDeletedNotice], a S-02 mostra
 * "Conta e dados excluídos." num snackbar (S-27, P6). [welcomeSample] é o cartão da amostra da página 1 da S-02. Depois
 * da S-40, a S-44 (Sobre você), uma vez por aparelho, e então a S-03. Depois da S-04, a S-43 (Seu treino à vista), com
 * a S-42 e a S-21 abertas por [habitSheets], e a S-45 (Como funciona), sobre o quadro de exemplo, de borda a borda.
 * [snackbarHostState] é o das mensagens curtas da primeira abertura (o app passa o mesmo às folhas da S-43).
 */
@Composable
fun OnboardingFlow(
    state: OnboardingUiState,
    placementTest: PlacementTestUiState,
    actions: OnboardingActions,
    privacyPolicyUrl: String,
    modifier: Modifier = Modifier,
    placementPlayer: Player? = null,
    linkOpener: LinkOpener = rememberLinkOpener(),
    accountDeletedNotice: Boolean = false,
    onAccountDeletedNoticeShown: () -> Unit = {},
    welcomeSample: WelcomeSampleUiState = WelcomeSampleUiState.Missing,
    habitSheets: OnboardingHabitSheets = OnboardingHabitSheets.from(actions),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val scope = rememberCoroutineScope()
    val noBrowserMessage = stringResource(R.string.account_privacy_no_browser)
    // Conta excluída (S-27, P6): "Conta e dados excluídos." uma vez, quando a S-02 aparece. No escopo da tela: avisar
    // que foi mostrado muda a chave deste efeito, e o snackbar não pode ser cancelado junto.
    val accountDeletedMessage = stringResource(R.string.delete_done)
    val onWelcome = state is OnboardingUiState.Welcome
    LaunchedEffect(accountDeletedNotice, onWelcome) {
        if (accountDeletedNotice && onWelcome) {
            scope.launch { snackbarHostState.showSnackbar(accountDeletedMessage) }
            onAccountDeletedNoticeShown()
        }
    }
    val openPrivacyPolicy: () -> Unit = {
        if (linkOpener.open(privacyPolicyUrl) == LinkOpenResult.NO_APP && snackbarHostState.currentSnackbarData == null) {
            scope.launch { snackbarHostState.showSnackbar(noBrowserMessage) }
        }
    }
    // A S-03 que sai (para a S-04, a S-02 ou Hoje) fica com o último teste que mostrou. O controlador esquece o
    // teste ao sair dela e volta ao começo; sem isso, a S-03 esmaecendo mostraria "Trecho 1 de até 8" e o
    // carregando do começo depois de "Teste concluído".
    val shownPlacementTest = remember { mutableStateOf(placementTest) }
    SideEffect { if (state is OnboardingUiState.Placement) shownPlacementTest.value = placementTest }
    val dark = MoonglishTheme.isAppDark
    // Na S-03 a barra de status fica sempre sobre o vídeo; a de navegação, sobre o pé escuro até a pergunta subir e
    // sobre o painel (tema do app) depois (estados.md, seção 9, plataforma).
    val placementOnMedia =
        state is OnboardingUiState.Placement &&
            when (placementTest) {
                is PlacementTestUiState.Item -> !placementTest.questionShown && !placementTest.waitingToEnter
                is PlacementTestUiState.Done -> false
                else -> true
            }
    // A S-45 fica toda sobre o quadro e o painel em `media-scrim`: ícones claros nas duas barras.
    val howItWorks = state == OnboardingUiState.HowItWorks
    OnboardingSystemBars(
        darkStatusBarIcons = !dark && state !is OnboardingUiState.Placement && !howItWorks,
        darkNavigationBarIcons = !dark && !placementOnMedia && !howItWorks,
    )
    Surface(
        // Raiz da UI da primeira abertura: as testTags viram resource-id para o Maestro.
        modifier = modifier.fillMaxSize().semantics { testTagsAsResourceId = true },
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = state,
                contentKey = { it::class },
                transitionSpec = {
                    fadeIn(tween(MoonglishMotion.SHORT_MILLIS)) togetherWith fadeOut(tween(MoonglishMotion.SHORT_MILLIS))
                },
                label = "primeira abertura",
            ) { screen ->
                when (screen) {
                    is OnboardingUiState.Welcome ->
                        WelcomeScreen(
                            state = screen,
                            onStart = actions::onStart,
                            sample = welcomeSample,
                            onSampleListen = actions::onSampleListen,
                            onPageSettled = actions::onWelcomePageSettled,
                        )
                    is OnboardingUiState.AboutYou ->
                        AboutYouScreen(
                            state = screen,
                            onToggleGoal = actions::onAboutYouToggleGoal,
                            onSelectPeriod = actions::onAboutYouSelectPeriod,
                            onContinue = actions::onAboutYouContinue,
                            onSkip = actions::onAboutYouSkip,
                            onBack = actions::onAboutYouBack,
                        )
                    is OnboardingUiState.Placement ->
                        PlacementScreen(
                            state = screen,
                            test = if (state is OnboardingUiState.Placement) placementTest else shownPlacementTest.value,
                            actions = actions,
                            player = placementPlayer,
                        )
                    is OnboardingUiState.LevelResult ->
                        LevelResultScreen(
                            state = screen,
                            onGoalSelected = actions::onGoalSelected,
                            onStartLesson = actions::onStartLesson,
                        )
                    is OnboardingUiState.Habit ->
                        OnboardingHabitScreen(
                            state = screen,
                            openSheet = habitSheets.open,
                            onAddWidget = habitSheets.onAddWidget,
                            onEnableReminder = habitSheets.onEnableReminder,
                            onNext = actions::onHabitNext,
                        )
                    OnboardingUiState.HowItWorks ->
                        HowItWorksScreen(onDone = actions::onHowItWorksDone, onSkip = actions::onHowItWorksSkipped)
                    // A tela de abertura do sistema fica na frente enquanto isso (MainActivity).
                    OnboardingUiState.Opening, OnboardingUiState.Today -> Box(Modifier.fillMaxSize().testTag(OnboardingTestTags.OPENING))
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }
    }
    // A S-40 sobre a S-02, no tema do app, antes de qualquer trecho (R1.7, estados.md seção 8).
    if ((state as? OnboardingUiState.Welcome)?.consentSheet == true) {
        ConsentSheet(
            onAccept = actions::onConsentAccept,
            onDecline = actions::onConsentDecline,
            onDismiss = actions::onConsentDismiss,
            onOpenPrivacyPolicy = openPrivacyPolicy,
        )
    }
}

/**
 * S-04 Resultado do nível (hub docs/design/onboarding/estados.md, seção 5): o bloco do nível como cabeçalho e primeiro
 * foco (o selo entra com quique, [LevelBadgeEntrance]; com "Remover animações", só esmaece), a frase, a escala dos 4
 * níveis e, entre a escala e a meta, o Lumi feliz ([ResultLumi]: `lumi-feliz` uma vez ao abrir) com o balão ao lado.
 * O balão abre com o texto do objetivo da S-44 ([PlacementResultBubble]) e, a cada meta tocada, vira a reação
 * "Combinado: N lições por dia" com o `lumi-combinado`, igual para 1, 2 e 3; é região viva educada. Depois, a meta 1,
 * 2 ou 3 (3 marcada ao abrir) e "Continuar" fixo no rodapé. O mesmo Lumi e o mesmo desenho para A1 e B2. Sem XP,
 * meta do dia ou sequência: o teste não conta para nada disso. Sem voltar: o voltar do sistema fecha o app (L2).
 */
@Composable
fun LevelResultScreen(
    state: OnboardingUiState.LevelResult,
    onGoalSelected: (Int) -> Unit,
    onStartLesson: () -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    // A reação toca uma vez, ao abrir; a tela recriada mostra o Lumi parado.
    var mascotPlayed by rememberSaveable { mutableStateOf(false) }
    val playMascot = remember { !mascotPlayed }
    LaunchedEffect(Unit) { mascotPlayed = true }
    OnboardingPage(
        modifier = modifier.testTag(OnboardingTestTags.RESULT),
        footer = {
            state.notice?.let { notice ->
                key(state.noticeCount) {
                    val offline = notice == FailureNotice.OFFLINE
                    NoticeBanner(
                        title = stringResource(if (offline) R.string.placement_goal_offline_title else R.string.placement_goal_error_title),
                        body = stringResource(if (offline) R.string.placement_goal_offline_body else R.string.placement_goal_error_body),
                        offline = offline,
                        modifier = Modifier.testTag(OnboardingTestTags.RESULT_NOTICE),
                    )
                }
            }
            StartLessonButton(saving = state.saving, retry = state.notice != null, onClick = onStartLesson)
        },
    ) {
        // O selo do nível entra com quique junto com o Lumi feliz, uma vez (07b).
        val entrance = remember { LevelBadgeEntrance(play = playMascot, reducedMotion = reducedMotion) }
        LaunchedEffect(entrance) { entrance.run() }
        LevelBlock(
            level = state.level,
            badgeModifier = with(entrance) { Modifier.badgeEntrance() },
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Text(
            text = stringResource(state.level.phraseRes()),
            style = MoonglishTypography.body,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.beginnerChosen) {
            Text(
                text = stringResource(R.string.placement_result_beginner),
                style = MoonglishTypography.supporting,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().testTag(OnboardingTestTags.RESULT_BEGINNER),
            )
        }
        LevelScale(level = state.level, largeFont = largeFont, modifier = Modifier.align(Alignment.CenterHorizontally))
        ResultLumiRow(state = state, play = playMascot, largeFont = largeFont, reducedMotion = reducedMotion)
        HorizontalDivider(modifier = Modifier.padding(vertical = MoonglishSpacing.sm), color = MaterialTheme.colorScheme.outline)
        Text(
            text = stringResource(R.string.placement_goal_title),
            style = MoonglishTypography.sectionTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        Text(
            text = stringResource(R.string.placement_goal_body),
            style = MoonglishTypography.supporting,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
        GoalPicker(goal = state.goal, enabled = !state.saving, asList = largeFont, onSelect = onGoalSelected)
    }
}

/**
 * O Lumi feliz da S-04 e o balão ao lado: entra com a tela (o balão quando o `lumi-feliz` termina) e troca de texto
 * com esmaecimento (sai em 150 ms, entra em 200 ms; com "Remover animações", direto).
 */
@Composable
private fun ResultLumiRow(
    state: OnboardingUiState.LevelResult,
    play: Boolean,
    largeFont: Boolean,
    reducedMotion: Boolean,
) {
    val lumiSize = onboardingLumiSize(largeFont)
    var balloonIn by remember { mutableStateOf(!play || reducedMotion) }
    AdaptiveLumiRow(
        lumiSize = lumiSize,
        lumi = {
            ResultLumi(
                size = lumiSize,
                play = play,
                reactionCount = state.reactionCount,
                reducedMotion = reducedMotion,
                onEntered = { balloonIn = true },
            )
        },
    ) { stacked ->
        SpeechBalloon(
            text = stringResource(PlacementResultBubble.current(state.learningGoals, state.reactedGoal)),
            lumiSize = lumiSize,
            tag = OnboardingLumiTestTags.RESULT_BALLOON,
            stacked = stacked,
            shown = balloonIn,
            animate = play && !reducedMotion,
            animateTextChange = !reducedMotion,
            textModifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** "Seu nível", o selo com a sigla e o nome do nível: um elemento só para o leitor, cabeçalho e primeiro foco. */
@Composable
private fun LevelBlock(
    level: PlacementLevel,
    modifier: Modifier = Modifier,
    badgeModifier: Modifier = Modifier,
) {
    val name = stringResource(level.nameRes())
    val description = stringResource(R.string.placement_result_a11y, level.name, name)
    Column(
        modifier =
            modifier
                .testTag(OnboardingTestTags.RESULT_LEVEL)
                .clearAndSetSemantics {
                    contentDescription = description
                    heading()
                },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        Text(
            text = stringResource(R.string.placement_result_label),
            style = MoonglishTypography.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(MoonglishRadius.lg),
            modifier = badgeModifier.testTag(OnboardingTestTags.RESULT_BADGE),
        ) {
            Text(
                text = level.name,
                style = MoonglishTypography.screenTitle,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.md),
            )
        }
        Text(
            text = name,
            style = MoonglishTypography.itemTitle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * A escala dos 4 níveis do app, com o do aluno preenchido (versão A da Q4): sem "acima" ou "abaixo" e sem seta
 * para o próximo degrau. Os degraus não são tocáveis; o leitor lê a escala inteira numa frase. Com fonte grande,
 * 2 linhas de 2 degraus.
 */
@Composable
private fun LevelScale(
    level: PlacementLevel,
    largeFont: Boolean,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.placement_scale_a11y, level.name)
    val rows = if (largeFont) PlacementLevel.entries.chunked(2) else listOf(PlacementLevel.entries)
    Column(
        modifier =
            modifier
                .testTag(OnboardingTestTags.RESULT_SCALE)
                .clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
    ) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm)) {
                row.forEach { step -> LevelStep(step = step, current = step == level) }
            }
        }
    }
}

@Composable
private fun LevelStep(
    step: PlacementLevel,
    current: Boolean,
) {
    val shape = MoonglishRadius.full
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .heightIn(min = MoonglishSpacing.xl)
                .widthIn(min = MoonglishSize.touchMin)
                .then(
                    if (current) {
                        Modifier.background(colors.primary, shape)
                    } else {
                        Modifier.border(BorderStroke(MoonglishSpacing.xs / 4, colors.outline), shape)
                    },
                ).padding(horizontal = MoonglishSpacing.md, vertical = MoonglishSpacing.xs),
    ) {
        Text(
            text = step.name,
            style = MoonglishTypography.label,
            color = if (current) colors.onPrimary else colors.onSurfaceVariant,
        )
    }
}

/**
 * Meta diária 1, 2 ou 3 lições (M3): botões segmentados do Material 3, com 48 dp de altura; com fonte grande, 3
 * linhas com botão de opção (estados.md, seção 4). Escolha única, cada opção com "selecionado".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalPicker(
    goal: Int,
    enabled: Boolean,
    asList: Boolean,
    onSelect: (Int) -> Unit,
) {
    val options = listOf(1, 2, 3)
    if (asList) {
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            options.forEach { option ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = MoonglishSize.touchMin)
                            .selectable(
                                selected = option == goal,
                                enabled = enabled,
                                role = Role.RadioButton,
                                onClick = { onSelect(option) },
                            ).testTag(OnboardingTestTags.goalOption(option)),
                ) {
                    RadioButton(selected = option == goal, onClick = null, enabled = enabled)
                    Text(
                        text = pluralStringResource(R.plurals.placement_goal_option, option, option),
                        style = MoonglishTypography.body,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    } else {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == goal,
                    onClick = { onSelect(option) },
                    enabled = enabled,
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    modifier = Modifier.heightIn(min = MoonglishSize.touchMin).testTag(OnboardingTestTags.goalOption(option)),
                ) {
                    Text(text = pluralStringResource(R.plurals.placement_goal_option, option, option), style = MoonglishTypography.label)
                }
            }
        }
    }
}

/** "Continuar"; depois de uma falha, "Tentar de novo"; gravando, o indicador e "Salvando a meta". */
@Composable
private fun StartLessonButton(
    saving: Boolean,
    retry: Boolean,
    onClick: () -> Unit,
) {
    MoonglishPrimaryButton(
        text = stringResource(if (retry) R.string.common_retry else R.string.placement_result_continue),
        onClick = onClick,
        loading = saving,
        loadingText = stringResource(R.string.placement_goal_saving),
        modifier = Modifier.fillMaxWidth().testTag(OnboardingTestTags.RESULT_START),
    )
}

/**
 * Página da S-04: o conteúdo rola por cima e o [footer] (faixa e botão) fica fixo no rodapé, acima do
 * inset de navegação, para o botão nunca sumir com fonte grande.
 */
@Composable
private fun OnboardingPage(
    modifier: Modifier = Modifier,
    footer: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.md),
            content = content,
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = MoonglishSpacing.lg, vertical = MoonglishSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
            content = footer,
        )
    }
}

/**
 * Faixa de "Sem internet" (`surface-container`, nuvem cortada) ou de erro (`error-container`, alerta), com ícone e
 * texto: a cor nunca é o único sinal. Entra como região viva educada e é anunciada ao aparecer, com
 * [announcement] quando a tela tem um texto próprio para o leitor. [action] é o "Tentar de novo" da própria faixa.
 */
@Composable
internal fun NoticeBanner(
    title: String,
    body: String,
    offline: Boolean,
    modifier: Modifier = Modifier,
    announcement: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val container = if (offline) colors.surfaceContainer else colors.errorContainer
    val titleColor = if (offline) colors.onSurface else colors.onErrorContainer
    val bodyColor = if (offline) colors.onSurfaceVariant else colors.onErrorContainer
    Surface(color = container, shape = MoonglishCardShape, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(MoonglishSpacing.md), verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(MoonglishSpacing.sm),
                modifier =
                    Modifier.fillMaxWidth().then(
                        if (announcement != null) {
                            Modifier.clearAndSetSemantics {
                                contentDescription = announcement
                                liveRegion = LiveRegionMode.Polite
                            }
                        } else {
                            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                        },
                    ),
            ) {
                Icon(
                    painter = painterResource(if (offline) R.drawable.ic_sym_sem_internet else R.drawable.ic_sym_aviso),
                    contentDescription = null,
                    tint = bodyColor,
                )
                Column(verticalArrangement = Arrangement.spacedBy(MoonglishSpacing.xs)) {
                    Text(text = title, style = MoonglishTypography.itemTitle, color = titleColor)
                    Text(text = body, style = MoonglishTypography.supporting, color = bodyColor)
                }
            }
            action?.let { Box(Modifier.align(Alignment.End)) { it() } }
        }
    }
}

/**
 * Ícones das barras do sistema na primeira abertura: escuros sobre o fundo claro do tema claro, claros sobre a
 * barra escura do topo da S-03 e no tema escuro.
 */
@Composable
private fun OnboardingSystemBars(
    darkStatusBarIcons: Boolean,
    darkNavigationBarIcons: Boolean,
) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = darkStatusBarIcons
            isAppearanceLightNavigationBars = darkNavigationBarIcons
        }
    }
}

@StringRes
internal fun PlacementLevel.nameRes(): Int =
    when (this) {
        PlacementLevel.A1 -> R.string.placement_level_name_a1
        PlacementLevel.A2 -> R.string.placement_level_name_a2
        PlacementLevel.B1 -> R.string.placement_level_name_b1
        PlacementLevel.B2 -> R.string.placement_level_name_b2
    }

@StringRes
internal fun PlacementLevel.phraseRes(): Int =
    when (this) {
        PlacementLevel.A1 -> R.string.placement_level_phrase_a1
        PlacementLevel.A2 -> R.string.placement_level_phrase_a2
        PlacementLevel.B1 -> R.string.placement_level_phrase_b1
        PlacementLevel.B2 -> R.string.placement_level_phrase_b2
    }

@Preview(name = "S-04 claro")
@Preview(name = "S-04 escuro", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "S-04 fonte grande", fontScale = 2f)
@Composable
private fun LevelResultPreview() {
    MoonglishTheme {
        LevelResultScreen(
            state = OnboardingUiState.LevelResult(PlacementLevel.A1, beginnerChosen = true),
            onGoalSelected = {},
            onStartLesson = {},
            reducedMotion = true,
        )
    }
}
