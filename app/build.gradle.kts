import java.io.StringReader
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.moonglish.design.tokens)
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
        // Nuvem da UE, como pede o ADR-0001.
        buildConfigField(
            "String",
            "POSTHOG_HOST",
            localConfig("moonglish.posthog.host", "MOONGLISH_POSTHOG_HOST", "https://eu.i.posthog.com")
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
        release {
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

designTokens {
    packageName.set("com.moonglish.app.designsystem.generated")
    // Cores que o XML precisa (splash do sistema, fundo da janela, ícone).
    xmlThemedColorRoles.set(listOf("surface"))
    xmlCoreColors.set(listOf("color.brand.indigo", "color.palette.neutral.100"))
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

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.navigation.suite)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.serialization.core)

    implementation(libs.posthog.android)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}
