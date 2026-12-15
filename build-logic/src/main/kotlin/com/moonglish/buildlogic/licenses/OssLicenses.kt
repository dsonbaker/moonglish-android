package com.moonglish.buildlogic.licenses

import groovy.json.JsonOutput
import org.w3c.dom.Element
import java.io.File
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/** Coordenadas Maven `grupo:artefato:versão`. */
data class Coordinates(
    val group: String,
    val artifact: String,
    val version: String,
) {
    override fun toString(): String = "$group:$artifact:$version"

    companion object {
        fun parse(text: String): Coordinates? {
            val parts = text.split(':')
            if (parts.size != 3 || parts.any { it.isBlank() }) return null
            return Coordinates(parts[0], parts[1], parts[2])
        }
    }
}

/** Uma licença como o POM declara: nome e endereço, os dois opcionais. */
data class PomLicense(
    val name: String?,
    val url: String?,
)

/** O que o gerador usa de um POM: as coordenadas, o nome do projeto, as licenças e o POM pai. */
data class Pom(
    val coordinates: Coordinates,
    val name: String?,
    val licenses: List<PomLicense>,
    val parent: Coordinates?,
)

/** Lê POMs sem baixar nada: o arquivo já veio da resolução do Gradle. */
object PomReader {
    fun read(file: File): Pom? = runCatching { parse(file) }.getOrNull()

    private fun parse(file: File): Pom? {
        val factory =
            DocumentBuilderFactory.newInstance().apply {
                // POM é dado de fora: sem DTD nem entidades externas.
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                isExpandEntityReferences = false
                isNamespaceAware = false
            }
        val project = factory.newDocumentBuilder().parse(file).documentElement
        if (project.tagName != "project") return null
        val parentElement = project.child("parent")
        val parent =
            parentElement?.let {
                val group = it.childText("groupId")
                val artifact = it.childText("artifactId")
                val version = it.childText("version")
                if (group != null && artifact != null && version != null) Coordinates(group, artifact, version) else null
            }
        val group = project.childText("groupId") ?: parent?.group ?: return null
        val artifact = project.childText("artifactId") ?: return null
        val version = project.childText("version") ?: parent?.version ?: return null
        val licenses =
            project
                .child("licenses")
                ?.children("license")
                .orEmpty()
                .map { PomLicense(name = it.childText("name"), url = it.childText("url")) }
                .filter { it.name != null || it.url != null }
        return Pom(
            coordinates = Coordinates(group, artifact, version),
            name = project.childText("name")?.takeUnless { it.contains("\${") },
            licenses = licenses,
            parent = parent,
        )
    }

    private fun Element.children(tag: String): List<Element> {
        val nodes = childNodes
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }.filter { it.tagName == tag }
    }

    private fun Element.child(tag: String): Element? = children(tag).firstOrNull()

    private fun Element.childText(tag: String): String? =
        child(tag)
            ?.textContent
            ?.trim()
            ?.replace(Regex("\\s+"), " ")
            ?.takeIf { it.isNotEmpty() }
}

/** Licença já normalizada: [id] é o SPDX quando conhecido; [text] só existe para as licenças com texto embutido. */
data class LicenseInfo(
    val id: String,
    val name: String,
    val url: String?,
    val text: String?,
)

/** Uma biblioteca da lista: nome para ler, coordenadas e os ids das licenças. */
data class LibraryInfo(
    val name: String,
    val coordinates: String,
    val licenseIds: List<String>,
)

/**
 * Junta os nomes de licença que os POMs escrevem de jeitos diferentes ("The Apache Software License, Version 2.0",
 * "Apache-2.0", "Apache License 2.0") num id SPDX, com nome e endereço oficiais. Só a Apache 2.0 tem texto embutido:
 * o texto dela é o mesmo para todo projeto. MIT e BSD levam o aviso de copyright de cada projeto, que o POM não traz;
 * para elas a tela mostra o endereço da licença.
 */
object LicenseCatalog {
    private data class Known(
        val id: String,
        val name: String,
        val url: String,
        val matches: (name: String, url: String) -> Boolean,
    )

    private val known =
        listOf(
            Known("Apache-2.0", "Apache License 2.0", "https://www.apache.org/licenses/LICENSE-2.0") { name, url ->
                url.contains("apache.org/licenses/license-2.0") ||
                    url.contains("opensource.org/licenses/apache-2.0") ||
                    (name.contains("apache") && name.contains("2"))
            },
            Known("MIT", "MIT License", "https://opensource.org/licenses/MIT") { name, url ->
                url.contains("opensource.org/licenses/mit") || name == "mit" || name.startsWith("mit ") || name.contains("the mit license")
            },
            Known("BSD-3-Clause", "BSD 3-Clause License", "https://opensource.org/licenses/BSD-3-Clause") { name, url ->
                url.contains("bsd-3-clause") || name.contains("bsd 3") || name.contains("bsd-3") || name.contains("new bsd")
            },
            Known("BSD-2-Clause", "BSD 2-Clause License", "https://opensource.org/licenses/BSD-2-Clause") { name, url ->
                url.contains("bsd-2-clause") || name.contains("bsd 2") || name.contains("bsd-2") || name.contains("simplified bsd")
            },
        )

    private val apacheText: String by lazy {
        val stream =
            LicenseCatalog::class.java.getResourceAsStream("apache-2.0.txt")
                ?: error("Texto da Apache 2.0 ausente dos recursos do build-logic")
        stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    fun normalize(license: PomLicense): LicenseInfo {
        val name = license.name.orEmpty().lowercase()
        val url = license.url.orEmpty().lowercase()
        val match = known.firstOrNull { it.matches(name, url) }
        if (match != null) {
            return LicenseInfo(
                id = match.id,
                name = match.name,
                url = match.url,
                text = if (match.id == "Apache-2.0") apacheText else null,
            )
        }
        val rawName = license.name ?: license.url ?: "?"
        return LicenseInfo(id = license.url ?: rawName, name = rawName, url = license.url?.takeIf { it.startsWith("http") }, text = null)
    }
}

/** Monta a lista a partir das coordenadas das bibliotecas e dos POMs (delas e dos pais). */
object OssLicensesReport {
    data class Report(
        val libraries: List<LibraryInfo>,
        val licenses: Map<String, LicenseInfo>,
        /** Bibliotecas sem licença no POM nem nos pais: o build falha com elas. */
        val missing: List<String>,
    )

    fun build(
        libraries: List<Coordinates>,
        poms: Collection<Pom>,
    ): Report {
        val byCoordinates = poms.associateBy { it.coordinates }
        val byModule = poms.groupBy { it.coordinates.group to it.coordinates.artifact }
        val licenses = linkedMapOf<String, LicenseInfo>()
        val missing = mutableListOf<String>()
        val entries =
            libraries.distinct().mapNotNull { coordinates ->
                val pom = byCoordinates[coordinates]
                val declared = pom?.let { licensesWithParents(it, byCoordinates, byModule) }.orEmpty()
                if (declared.isEmpty()) {
                    missing += coordinates.toString()
                    return@mapNotNull null
                }
                val infos = declared.map(LicenseCatalog::normalize).distinctBy { it.id }
                infos.forEach { licenses.putIfAbsent(it.id, it) }
                LibraryInfo(
                    name = pom?.name ?: coordinates.artifact,
                    coordinates = coordinates.toString(),
                    licenseIds = infos.map { it.id },
                )
            }
        val sorted = entries.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, LibraryInfo::name).thenBy { it.coordinates })
        return Report(libraries = sorted, licenses = licenses.toSortedMap(), missing = missing.sorted())
    }

    /**
     * As licenças do POM ou, se ele não declara, as do pai mais próximo que declara. O Gradle resolve os pais de
     * várias bibliotecas numa configuração só e fica com uma versão por módulo (guava-parent 26.0 e 33.3.1 viram
     * 33.3.1); sem a versão exata, vale o mesmo POM pai em outra versão, que é o mesmo projeto.
     */
    private fun licensesWithParents(
        pom: Pom,
        byCoordinates: Map<Coordinates, Pom>,
        byModule: Map<Pair<String, String>, List<Pom>>,
    ): List<PomLicense> {
        var current: Pom? = pom
        var depth = 0
        while (current != null && depth <= MAX_PARENT_DEPTH) {
            if (current.licenses.isNotEmpty()) return current.licenses
            current =
                current.parent?.let { parent ->
                    byCoordinates[parent] ?: byModule[parent.group to parent.artifact]?.firstOrNull()
                }
            depth++
        }
        return emptyList()
    }

    fun toJson(report: Report): String {
        val licenses =
            report.licenses.values.map { info ->
                linkedMapOf("id" to info.id, "name" to info.name, "url" to info.url, "text" to info.text)
            }
        val libraries =
            report.libraries.map { library ->
                linkedMapOf("name" to library.name, "coordinates" to library.coordinates, "licenses" to library.licenseIds)
            }
        return JsonOutput.prettyPrint(JsonOutput.toJson(linkedMapOf("libraries" to libraries, "licenses" to licenses))) + "\n"
    }

    const val MAX_PARENT_DEPTH = 4
}
