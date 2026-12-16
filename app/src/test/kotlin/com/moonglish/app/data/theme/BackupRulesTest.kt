package com.moonglish.app.data.theme

import android.content.Context
import android.content.res.XmlResourceParser
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moonglish.app.MoonglishApplication
import com.moonglish.app.R
import com.moonglish.app.di.appThemeDataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser
import java.io.File

/**
 * Tema do app 01a, C3 (spec tema-do-app, R1.4 e seção 6b): a escolha do tema fica só no aparelho. O arquivo
 * (`files/datastore/app_theme.preferences_pb`) está fora do backup na nuvem e da transferência entre aparelhos (Android
 * 12+, `data_extraction_rules.xml`) e do backup automático (Android 11 e anteriores, `backup_rules.xml`), como os outros
 * arquivos locais (F6 da spec telas-da-loja), e entra nos DataStores que a exclusão da conta esvazia.
 */
@RunWith(AndroidJUnit4::class)
class BackupRulesTest {
    private val app: MoonglishApplication = ApplicationProvider.getApplicationContext()
    private val context: Context = app

    /** Uma regra das listas de backup: a seção (`cloud-backup`, `device-transfer` ou a raiz), o tipo e o caminho. */
    private data class Rule(
        val section: String,
        val kind: String,
        val domain: String,
        val path: String,
    )

    private fun rules(xml: Int): List<Rule> {
        val parser: XmlResourceParser = context.resources.getXml(xml)
        val rules = mutableListOf<Rule>()
        val sections = ArrayDeque<String>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG ->
                    when (parser.name) {
                        "include", "exclude" ->
                            rules +=
                                Rule(
                                    section = sections.lastOrNull().orEmpty(),
                                    kind = parser.name,
                                    domain = parser.getAttributeValue(null, "domain").orEmpty(),
                                    path = parser.getAttributeValue(null, "path").orEmpty(),
                                )
                        else -> sections.addLast(parser.name)
                    }
                XmlPullParser.END_TAG -> if (parser.name != "include" && parser.name != "exclude") sections.removeLast()
            }
        }
        parser.close()
        return rules
    }

    /** O caminho do arquivo do tema dentro do domínio `file` (a pasta `files/` do app). */
    private val themePath: String =
        context
            .preferencesDataStoreFile(DataStoreAppThemeStore.FILE_NAME)
            .relativeTo(context.filesDir)
            .invariantSeparatorsPath

    /** Uma exclusão no domínio `file` cobre o arquivo do tema: ele mesmo, a pasta dele ou `files/` inteira. */
    private fun List<Rule>.excludesTheTheme(section: String): Boolean =
        any { rule ->
            rule.section == section &&
                rule.kind == "exclude" &&
                rule.domain == "file" &&
                (rule.path == "." || rule.path == themePath || themePath.startsWith(rule.path.trimEnd('/') + "/"))
        }

    @Test
    fun theThemeFileLivesInTheDataStoreFolder() {
        assertEquals("datastore/app_theme.preferences_pb", themePath)
    }

    @Test
    fun android12AndUpKeepTheThemeOutOfTheCloudBackupAndTheDeviceTransfer() {
        val rules = rules(R.xml.data_extraction_rules)

        assertTrue("backup na nuvem", rules.excludesTheTheme("cloud-backup"))
        assertTrue("transferência entre aparelhos", rules.excludesTheTheme("device-transfer"))
        // Sem `include`: nada além do que as regras deixam entra de volta.
        assertEquals(emptyList<Rule>(), rules.filter { it.kind == "include" })
    }

    @Test
    fun android11AndBelowKeepTheThemeOutOfTheAutoBackup() {
        val rules = rules(R.xml.backup_rules)

        assertTrue(rules.excludesTheTheme("full-backup-content"))
        assertEquals(emptyList<Rule>(), rules.filter { it.kind == "include" })
    }

    @Test
    fun theManifestUsesTheseRules() {
        val manifest = File("src/main/AndroidManifest.xml").readText()

        assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
        assertTrue(manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""))
    }

    @Test
    fun deletingTheAccountEmptiesTheThemeFileWithTheOtherLocalFiles() {
        assertTrue(app.container.localDataStores.any { it === context.appThemeDataStore })
    }
}
