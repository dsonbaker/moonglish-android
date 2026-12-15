package com.moonglish.buildlogic.licenses

import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.ApplicationVariant
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.artifacts.result.ResolvedVariantResult
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.register

/**
 * Plugin `moonglish.oss-licenses`: gera no build a lista das bibliotecas de código aberto do app (S-26, telas da
 * loja H4) e a põe nos assets de cada variante, em `oss_licenses.json`.
 *
 * As bibliotecas são as do classpath de execução da variante (o que vai no APK), sem BOMs e sem o módulo raiz dos
 * pacotes multiplataforma, que só aponta para o módulo `-android`/`-jvm` já listado. Nome e licenças vêm do POM de
 * cada uma, ou do POM pai quando ela não declara. Nada é baixado além do que a resolução do Gradle já baixa, e
 * nenhuma dependência nova entra no app.
 *
 * Biblioteca sem licença em nenhum POM faz o build falhar: a lista nunca sai incompleta sem ninguém ver.
 */
class OssLicensesPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.plugins.withId("com.android.application") {
            val components = project.extensions.getByType(ApplicationAndroidComponentsExtension::class.java)
            components.onVariants { variant -> register(project, variant) }
        }
    }

    private fun register(
        project: Project,
        variant: ApplicationVariant,
    ) {
        val runtime = variant.runtimeConfiguration
        val libraries = runtime.incoming.resolutionResult.rootComponent.map(::libraryCoordinates)
        val capitalized = variant.name.replaceFirstChar { it.uppercase() }

        // Os POMs das bibliotecas e, em até MAX_PARENT_DEPTH níveis, os POMs pais (licença herdada).
        val levels = mutableListOf<Configuration>()
        levels +=
            pomConfiguration(project, "${variant.name}OssLicensePoms") {
                libraries.get().mapNotNull(Coordinates::parse)
            }
        repeat(OssLicensesReport.MAX_PARENT_DEPTH) { level ->
            val previous = levels.last()
            levels +=
                pomConfiguration(project, "${variant.name}OssLicenseParentPoms$level") {
                    lenientFiles(previous).mapNotNull { PomReader.read(it)?.parent }.distinct()
                }
        }

        val task =
            project.tasks.register<GenerateOssLicensesTask>("generate${capitalized}OssLicenses") {
                group = "moonglish"
                description = "Gera assets/oss_licenses.json com as bibliotecas da variante ${variant.name}."
                this.libraries.set(libraries)
                levels.forEach { pomFiles.from(lenientFiles(it)) }
            }
        variant.sources.assets?.addGeneratedSourceDirectory(task, GenerateOssLicensesTask::outputDirectory)
    }

    /** Configuração só de POMs (`grupo:artefato:versão@pom`), sem dependências transitivas. */
    private fun pomConfiguration(
        project: Project,
        name: String,
        coordinates: () -> List<Coordinates>,
    ): Configuration =
        project.configurations.create(name) {
            isCanBeConsumed = false
            isCanBeResolved = true
            isTransitive = false
            isVisible = false
            withDependencies {
                coordinates().forEach { add(project.dependencies.create("$it@pom")) }
            }
        }

    private fun lenientFiles(configuration: Configuration): FileCollection =
        configuration.incoming.artifactView { lenient(true) }.files

    companion object {
        const val ASSET_NAME = "oss_licenses.json"

        /**
         * As bibliotecas do grafo de execução: módulos externos, sem plataformas (BOMs) e sem módulos que só apontam
         * para outro (raiz de pacote multiplataforma, `available-at`).
         */
        fun libraryCoordinates(root: ResolvedComponentResult): List<String> {
            val seen = mutableSetOf<ResolvedComponentResult>()
            val result = sortedSetOf<String>()
            val queue = ArrayDeque(listOf(root))
            while (queue.isNotEmpty()) {
                val component = queue.removeFirst()
                if (!seen.add(component)) continue
                val id = component.id
                if (id is ModuleComponentIdentifier && isLibrary(component.variants)) {
                    result += "${id.group}:${id.module}:${id.version}"
                }
                component.dependencies
                    .filterIsInstance<ResolvedDependencyResult>()
                    .forEach { queue += it.selected }
            }
            return result.toList()
        }

        private fun isLibrary(variants: List<ResolvedVariantResult>): Boolean {
            if (variants.isEmpty()) return false
            val platform =
                variants.any { variant ->
                    variant.attributes.keySet().any { key ->
                        key.name == "org.gradle.category" &&
                            variant.attributes.getAttribute(key).toString().let { it == "platform" || it == "enforced-platform" }
                    }
                }
            val onlyRedirects = variants.all { it.externalVariant.isPresent }
            return !platform && !onlyRedirects
        }
    }
}

/** Grava `oss_licenses.json` na pasta de assets gerados da variante. */
@CacheableTask
abstract class GenerateOssLicensesTask : DefaultTask() {
    /** `grupo:artefato:versão` de cada biblioteca da variante. */
    @get:Input
    abstract val libraries: ListProperty<String>

    /** POMs das bibliotecas e dos pais. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pomFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val poms = pomFiles.files.mapNotNull(PomReader::read)
        val report = OssLicensesReport.build(libraries.get().mapNotNull(Coordinates::parse), poms)
        if (report.missing.isNotEmpty()) {
            throw GradleException(
                "Bibliotecas sem licença no POM nem no POM pai: ${report.missing.joinToString()}. " +
                    "Confira a licença e trate o caso no LicenseCatalog antes de publicar.",
            )
        }
        val dir = outputDirectory.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()
        dir.resolve(OssLicensesPlugin.ASSET_NAME).writeText(OssLicensesReport.toJson(report))
        logger.info("${OssLicensesPlugin.ASSET_NAME}: ${report.libraries.size} bibliotecas, ${report.licenses.size} licenças.")
    }
}
