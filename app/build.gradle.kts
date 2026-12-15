import java.io.StringReader
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.moonglish.design.tokens)
    // Lista de licenças de código aberto (S-26) gerada no build, nos assets de cada variante.
    alias(libs.plugins.moonglish.oss.licenses)
}

// Configuração local não versionada: local.properties (ou -P na linha de comando, ou variável de
// ambiente no CI). Nada de chave ou segredo neste arquivo.
val localProperties =
    Properties().apply {
        providers
            .fileContents(rootProject.layout.projectDirectory.file("local.properties"))
            .asText
            .orNull
            ?.let { load(StringReader(it)) }
    }

fun localConfig(
    key: String,
    env: String,
    default: String = "",
): String =
    providers.gradleProperty(key).orNull
        ?: localProperties.getProperty(key)
        ?: providers.environmentVariable(env).orNull
        ?: default

fun String.asBuildConfigString(): String = "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.moonglish.app"
    // A pilha atual do Compose (BOM 2026.11.01) exige compilar contra a API 37.1 ou mais nova.
    // O comportamento em execução segue o targetSdk 36.
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        applicationId = "com.moonglish.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // PostHog (ADR-0001): sem chave, o SDK não inicia. A chave pública do projeto vem de
        // moonglish.posthog.apiKey no local.properties ou de MOONGLISH_POSTHOG_API_KEY no CI.
        buildConfigField(
            "String",
            "POSTHOG_API_KEY",
            localConfig("moonglish.posthog.apiKey", "MOONGLISH_POSTHOG_API_KEY").asBuildConfigString(),
        )
        // Nuvem dos EUA, como pede o ADR-0001 (decisão P20).
        buildConfigField(
            "String",
            "POSTHOG_HOST",
            localConfig("moonglish.posthog.host", "MOONGLISH_POSTHOG_HOST", "https://us.i.posthog.com")
                .asBuildConfigString(),
        )
        // Política de privacidade (D6). Endereço provisório até a página existir.
        buildConfigField(
            "String",
            "PRIVACY_POLICY_URL",
            localConfig(
                "moonglish.privacyPolicyUrl",
                "MOONGLISH_PRIVACY_POLICY_URL",
                "https://example.com/moonglish/politica-de-privacidade",
            ).asBuildConfigString(),
        )
    }

    buildTypes {
        debug {
            // API do Moonglish no debug: o mock do contrato (`go run ./cmd/mock` no repo api) pelo
            // `adb reverse tcp:4010 tcp:4010`. Outro endereço: moonglish.api.baseUrl no local.properties.
            buildConfigField(
                "String",
                "API_BASE_URL",
                localConfig("moonglish.api.baseUrl", "MOONGLISH_API_BASE_URL_DEBUG", "http://127.0.0.1:4010/")
                    .asBuildConfigString(),
            )
            // Só debug e só contra o mock: escolhe um exemplo do contrato pelo cabeçalho Prefer
            // (ex.: "code=500", "example=lista-vazia"), para ver os estados de Hoje no aparelho.
            buildConfigField(
                "String",
                "API_MOCK_PREFER",
                localConfig("moonglish.api.mockPrefer", "MOONGLISH_API_MOCK_PREFER").asBuildConfigString(),
            )
        }
        release {
            // Endereço do backend de produção, ainda sem domínio: `.invalid` falha de forma clara
            // até MOONGLISH_API_BASE_URL (CI) ou moonglish.api.releaseBaseUrl ser configurado.
            buildConfigField(
                "String",
                "API_BASE_URL",
                localConfig("moonglish.api.releaseBaseUrl", "MOONGLISH_API_BASE_URL", "https://api.moonglish.invalid/")
                    .asBuildConfigString(),
            )
            buildConfigField("String", "API_MOCK_PREFER", "\"\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // Robolectric e os testes de UI Compose na JVM precisam dos recursos (strings, temas).
            isIncludeAndroidResources = true
        }
    }
}

// A JVM dos testes unitários é outro processo: o -Xmx4g do gradle.properties vale só para o daemon, e sem isto ela
// fica com o padrão do Gradle (512 MiB). Os testes Robolectric que sobem a MainActivity inteira estouraram esse
// limite (revisão de padrões Android, achado 2).
tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
}

designTokens {
    packageName.set("com.moonglish.app.designsystem.generated")
    // Cores que o XML precisa: fundo da janela (surface), destaque da notificação do lembrete (primary,
    // via setColor), fundo do ícone e da abertura (brand.red) e a camada monocromática do ícone (neutral.100).
    // Widget da tela inicial (S-41, RemoteViews): textos em on-surface e on-surface-variant, bolinha que falta
    // em outline, texto do botão "Fazer lição" do médio em on-primary. O launcher resolve as cores com o tema do
    // celular (values-night no escuro).
    xmlThemedColorRoles.set(listOf("surface", "primary", "on-surface", "on-surface-variant", "outline", "on-primary"))
    xmlCoreColors.set(listOf("color.brand.red", "color.palette.neutral.100"))
}

ktlint {
    android.set(true)
    filter {
        // Código gerado pelo designTokens: o formato vem do gerador, não de edição à mão.
        exclude { it.file.path.contains("/generated/") }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    // Navegador no app (S-29): Custom Tabs para a Política de privacidade e os próximos links.
    implementation(libs.androidx.browser)
    // Atualização obrigatória (S-28): fluxo imediato do In-App Updates da Play; sem ele, a página do app na Play.
    implementation(libs.play.app.update.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.navigation.suite)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // Aluno anônimo e escolha de análise guardados no aparelho (token cifrado com o Keystore).
    implementation(libs.androidx.datastore.preferences)

    // API do Moonglish (api/openapi.yaml do repo api).
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)

    implementation(libs.posthog.android)

    // Trecho da lição (P25): ExoPlayer com DefaultPreloadManager, HLS assinado do Stream e a
    // superfície do player em Compose. Sem download: a pré-carga fica na memória do player.
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui.compose)

    // Lumi (05f): reações do mascote e comemoração da S-11 em Lottie, com os .json em res/raw.
    implementation(libs.lottie.compose)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver3)
}
