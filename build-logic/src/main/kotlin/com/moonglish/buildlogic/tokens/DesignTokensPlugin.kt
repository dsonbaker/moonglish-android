package com.moonglish.buildlogic.tokens

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.kotlin.dsl.register
import java.io.File

/**
 * Plugin `moonglish.design-tokens`: gera o tema Compose e as cores XML a partir de `design/tokens/`
 * do hub. A saída fica versionada no repositório do app (decisão T3), então o build e o CI não
 * dependem do hub; só quem regenera precisa dele.
 *
 * Tarefas:
 * - `generateDesignTokens`: lê os JSON e grava os arquivos gerados.
 * - `checkDesignTokens`: falha se os arquivos versionados estiverem diferentes do que os tokens
 *   atuais geram. Sem o hub no caminho configurado, só avisa e não falha.
 *
 * Caminho dos tokens: propriedade Gradle `moonglish.designTokensDir` (relativa à raiz do projeto),
 * padrão `../moonglish-development/design/tokens`.
 */
class DesignTokensPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("designTokens", DesignTokensExtension::class.java)
        val rootDir = project.rootDir
        val projectDirectory = project.layout.projectDirectory
        val configuredDir =
            project.providers
                .gradleProperty(TOKENS_DIR_PROPERTY)
                .orElse(DEFAULT_TOKENS_DIR)
                .map { path -> projectDirectory.dir(File(rootDir, path).canonicalPath) }
        extension.tokensDir.convention(configuredDir)
        extension.kotlinSourceDir.convention(project.layout.projectDirectory.dir("src/main/kotlin"))
        extension.resDir.convention(project.layout.projectDirectory.dir("src/main/res"))

        project.tasks.register<GenerateDesignTokensTask>("generateDesignTokens") {
            group = "moonglish"
            description = "Gera o tema Compose e as cores XML a partir de design/tokens do hub."
            wire(extension)
        }
        project.tasks.register<CheckDesignTokensTask>("checkDesignTokens") {
            group = "verification"
            description = "Confere se o tema gerado está igual ao que os tokens do hub geram hoje."
            wire(extension)
        }
    }

    companion object {
        const val TOKENS_DIR_PROPERTY = "moonglish.designTokensDir"
        const val DEFAULT_TOKENS_DIR = "../moonglish-development/design/tokens"
    }
}

abstract class DesignTokensExtension {
    /** Pasta com `core.tokens.json`, `semantic.light.tokens.json` e `semantic.dark.tokens.json`. */
    abstract val tokensDir: DirectoryProperty

    /** Pacote Kotlin do código gerado. */
    abstract val packageName: Property<String>

    /** Raiz das fontes Kotlin onde o pacote gerado é gravado. */
    abstract val kotlinSourceDir: DirectoryProperty

    /** Pasta `res` onde ficam `values/` e `values-night/`. */
    abstract val resDir: DirectoryProperty

    /** Papéis de cor de tema que viram recurso XML (claro em `values`, escuro em `values-night`). */
    abstract val xmlThemedColorRoles: ListProperty<String>

    /** Cores do núcleo (sem tema) que viram recurso XML, pelo caminho do token. */
    abstract val xmlCoreColors: ListProperty<String>
}

/** Base das duas tarefas: renderiza todos os arquivos em memória a partir dos tokens. */
abstract class DesignTokensBaseTask : DefaultTask() {
    @get:Internal
    abstract val tokensDir: DirectoryProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:Internal
    abstract val kotlinSourceDir: DirectoryProperty

    @get:Internal
    abstract val resDir: DirectoryProperty

    @get:Input
    abstract val xmlThemedColorRoles: ListProperty<String>

    @get:Input
    abstract val xmlCoreColors: ListProperty<String>

    fun wire(extension: DesignTokensExtension) {
        tokensDir.set(extension.tokensDir)
        packageName.set(extension.packageName)
        kotlinSourceDir.set(extension.kotlinSourceDir)
        resDir.set(extension.resDir)
        xmlThemedColorRoles.set(extension.xmlThemedColorRoles)
        xmlCoreColors.set(extension.xmlCoreColors)
    }

    protected fun tokensDirFile(): File = tokensDir.get().asFile

    /** Arquivo de destino para o conteúdo gerado. */
    protected fun render(): Map<File, String> {
        val tokens =
            try {
                DesignTokensReader.read(tokensDirFile())
            } catch (e: DesignTokenException) {
                throw GradleException(e.message ?: "Tokens inválidos", e)
            }
        val pkg = packageName.get()
        val kotlinDir = kotlinSourceDir.get().asFile.resolve(pkg.replace('.', '/'))
        val res = resDir.get().asFile
        val themed = xmlThemedColorRoles.get()
        val core = xmlCoreColors.get()
        return linkedMapOf(
            kotlinDir.resolve("MoonglishColorSchemes.kt") to AndroidThemeWriter.colorSchemesKotlin(pkg, tokens),
            kotlinDir.resolve("MoonglishDimensions.kt") to AndroidThemeWriter.dimensionsKotlin(pkg, tokens),
            kotlinDir.resolve("MoonglishTypography.kt") to AndroidThemeWriter.typographyKotlin(pkg, tokens),
            res.resolve("values/tokens_colors.xml") to
                AndroidThemeWriter.colorResourcesXml(tokens, dark = false, themedRoles = themed, coreColors = core),
            res.resolve("values-night/tokens_colors.xml") to
                AndroidThemeWriter.colorResourcesXml(tokens, dark = true, themedRoles = themed, coreColors = core),
        )
    }
}

@UntrackedTask(because = "Grava arquivos versionados dentro de src/; roda só quando pedida.")
abstract class GenerateDesignTokensTask : DesignTokensBaseTask() {
    @TaskAction
    fun generate() {
        val files = render()
        files.forEach { (file, content) ->
            file.parentFile.mkdirs()
            file.writeText(content)
        }
        logger.lifecycle("Tokens lidos de ${tokensDirFile()}; ${files.size} arquivos gerados.")
    }
}

@UntrackedTask(because = "Compara arquivos versionados com os tokens do hub, que ficam fora do projeto.")
abstract class CheckDesignTokensTask : DesignTokensBaseTask() {
    @TaskAction
    fun check() {
        if (!tokensDirFile().resolve(DesignTokensReader.CORE_FILE).isFile) {
            logger.warn(
                "checkDesignTokens: tokens não encontrados em ${tokensDirFile()}; conferência pulada. " +
                    "Defina -P${DesignTokensPlugin.TOKENS_DIR_PROPERTY}=<pasta> para conferir.",
            )
            return
        }
        val stale = render().filter { (file, content) -> !file.isFile || file.readText() != content }.keys
        if (stale.isNotEmpty()) {
            throw GradleException(
                "Tema gerado desatualizado em relação aos tokens: ${stale.joinToString { it.name }}. " +
                    "Rode ./gradlew :app:generateDesignTokens e versione o resultado.",
            )
        }
        logger.lifecycle("checkDesignTokens: tema gerado em dia com ${tokensDirFile()}.")
    }
}
