package com.moonglish.app.data.licenses

import android.content.res.AssetManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException

/** Uma licença da lista gerada no build: [text] só vem para as que têm texto único (Apache 2.0). */
@Serializable
data class OssLicense(
    val id: String,
    val name: String,
    val url: String? = null,
    val text: String? = null,
)

/** Uma biblioteca de código aberto do app, com as licenças dela. */
data class OssLibrary(
    val name: String,
    /** `grupo:artefato:versão`: único na lista, é a chave da tela da licença. */
    val coordinates: String,
    val licenses: List<OssLicense>,
)

/** `oss_licenses.json`, gravado nos assets pelo plugin `moonglish.oss-licenses` do build-logic. */
@Serializable
private data class OssLicensesFile(
    val libraries: List<LibraryEntry>,
    val licenses: List<OssLicense>,
) {
    @Serializable
    data class LibraryEntry(
        val name: String,
        val coordinates: String,
        val licenses: List<String>,
    )
}

/** A lista das bibliotecas, já em ordem de nome. */
fun interface OssLicensesSource {
    suspend fun load(): List<OssLibrary>
}

/** Lê a lista gerada no build, fora da thread principal. Arquivo ausente ou ilegível vale como lista vazia. */
class AssetOssLicensesSource(
    private val assets: AssetManager,
    private val ioDispatcher: CoroutineDispatcher,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : OssLicensesSource {
    override suspend fun load(): List<OssLibrary> =
        withContext(ioDispatcher) {
            val text =
                try {
                    assets.open(ASSET_NAME).use { it.readBytes().toString(Charsets.UTF_8) }
                } catch (missing: IOException) {
                    return@withContext emptyList()
                }
            parse(text, json)
        }

    companion object {
        const val ASSET_NAME = "oss_licenses.json"

        /** Junta cada biblioteca às licenças dela; id de licença que não está no arquivo fica de fora. */
        fun parse(
            text: String,
            json: Json = Json { ignoreUnknownKeys = true },
        ): List<OssLibrary> {
            val file =
                try {
                    json.decodeFromString<OssLicensesFile>(text)
                } catch (invalid: SerializationException) {
                    return emptyList()
                } catch (invalid: IllegalArgumentException) {
                    return emptyList()
                }
            val licenses = file.licenses.associateBy { it.id }
            return file.libraries.map { entry ->
                OssLibrary(
                    name = entry.name,
                    coordinates = entry.coordinates,
                    licenses = entry.licenses.mapNotNull(licenses::get),
                )
            }
        }
    }
}
