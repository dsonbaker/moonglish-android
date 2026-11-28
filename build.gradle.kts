// Arquivo de build da raiz: só declara os plugins usados pelos módulos.
plugins {
    alias(libs.plugins.android.application) apply false
    // Declarar o plugin do compilador do Compose aqui alinha o Kotlin embutido do AGP a esta versão.
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ktlint) apply false
}
