// Lógica de build do Moonglish: o gerador de tema a partir dos tokens de design do hub (decisão T3).
plugins {
    `kotlin-dsl`
}

dependencies {
    testImplementation(libs.junit)
}

gradlePlugin {
    plugins {
        register("designTokens") {
            id = "moonglish.design-tokens"
            implementationClass = "com.moonglish.buildlogic.tokens.DesignTokensPlugin"
        }
    }
}

// Os checks do repositório (.moonglish/scripts/gradle-changed-modules.sh e o verify.sh do kit)
// rodam testDebugUnitTest e lintDebug em cada pasta com build.gradle.kts alterada. Este build não é
// Android, então os dois nomes apontam para as verificações equivalentes daqui: os testes do gerador
// e a validação do plugin Gradle.
tasks.register("testDebugUnitTest") {
    group = "verification"
    description = "Equivalente a test, para os checks do repositório."
    dependsOn(tasks.named("test"))
}
tasks.register("lintDebug") {
    group = "verification"
    description = "Equivalente a validatePlugins, para os checks do repositório."
    dependsOn(tasks.named("validatePlugins"))
}
