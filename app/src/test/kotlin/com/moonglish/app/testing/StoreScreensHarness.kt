package com.moonglish.app.testing

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.moonglish.app.data.account.AccountDeletionResult
import com.moonglish.app.data.config.AppConfig
import com.moonglish.app.data.consent.AnalyticsConsent
import com.moonglish.app.data.consent.ConsentPreferences
import com.moonglish.app.data.consent.ConsentPromptGate
import com.moonglish.app.data.network.ApiResult
import com.moonglish.app.designsystem.theme.MoonglishTheme
import com.moonglish.app.feature.about.AppConfigViewModel
import com.moonglish.app.feature.about.AppVersion
import com.moonglish.app.feature.account.DeleteAccountViewModel
import com.moonglish.app.feature.consent.ConsentViewModel
import com.moonglish.app.feature.progress.ProgressViewModel
import com.moonglish.app.feature.support.SupportViewModel
import com.moonglish.app.feature.today.TodayViewModel
import com.moonglish.app.links.EmailOpenResult
import com.moonglish.app.links.EmailOpener
import com.moonglish.app.links.LinkOpener
import com.moonglish.app.navigation.MoonglishApp

/** Endereço da Política do build nos testes das telas da loja. */
const val STORE_BUILD_PRIVACY_URL = "https://example.com/teste/privacidade"

/** Versão do app nos testes das telas da loja: "0.1.0 (1)". */
val STORE_TEST_VERSION = AppVersion(name = "0.1.0", code = 1)

/**
 * A casca com a S-40 já respondida, a configuração do app em [appConfig] e os links por [linkOpener]: para chegar à
 * Conta, a Sobre e às Licenças pelos toques do aluno. A Ajuda e a S-24 usam [supportViewModel] (envio e rascunho em
 * memória) e [emailOpener].
 */
fun ComposeContentTestRule.setStoreApp(
    linkOpener: LinkOpener,
    appConfig: FakeAppConfigSource = FakeAppConfigSource(contractAppConfig()),
    // A S-27 sem rede de verdade nem limpeza do celular: cada teste que exclui passa a dele.
    deleteAccountViewModel: DeleteAccountViewModel =
        DeleteAccountViewModel(
            deletion = { AccountDeletionResult.Failed(offline = false) },
            wipe = {},
            restarter = {},
        ),
    supportViewModel: SupportViewModel = SupportViewModel(sender = FakeSupportSender(), drafts = FakeSupportDrafts()),
    emailOpener: EmailOpener = EmailOpener { EmailOpenResult.OPENED },
) {
    val consent = FakeConsentRepository(ConsentPreferences(consent = AnalyticsConsent.DENIED))
    val todayViewModel = TodayViewModel(FakeLessonsRepository(ApiResult.Success(contractLessons())), FakeConnectivityMonitor())
    val consentViewModel = ConsentViewModel(consent, ConsentPromptGate(consent))
    val lessonViewModel = fakeLessonFeedViewModel()
    val progressViewModel = ProgressViewModel(FakeDailyProgressSource())
    val appConfigViewModel = AppConfigViewModel(appConfig)
    setContent {
        MoonglishTheme {
            MoonglishApp(
                privacyPolicyUrl = STORE_BUILD_PRIVACY_URL,
                linkOpener = linkOpener,
                todayViewModel = todayViewModel,
                consentViewModel = consentViewModel,
                lessonViewModel = lessonViewModel,
                progressViewModel = progressViewModel,
                appConfigViewModel = appConfigViewModel,
                deleteAccountViewModel = deleteAccountViewModel,
                supportViewModel = supportViewModel,
                emailOpener = emailOpener,
                appVersion = STORE_TEST_VERSION,
            )
        }
    }
}

/** Configuração com um campo mudado, para os casos de `null` (P-D2). */
fun storeConfig(change: AppConfig.() -> AppConfig = { this }): FakeAppConfigSource = FakeAppConfigSource(contractAppConfig().change())

/** O nó tem [label] entre os textos (juntados do título e do apoio da linha). */
fun hasTextLabel(label: String) =
    SemanticsMatcher("tem o texto \"$label\"") { node ->
        node.config
            .getOrNull(SemanticsProperties.Text)
            .orEmpty()
            .any { it.text == label }
    }
