package com.moonglish.buildlogic.licenses

import groovy.json.JsonSlurper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OssLicensesReportTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun pomFile(xml: String) = folder.newFile().apply { writeText(xml.trimIndent()) }

    @Test
    fun readsNameLicensesAndParentFromThePom() {
        val pom =
            PomReader.read(
                pomFile(
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <project xmlns="http://maven.apache.org/POM/4.0.0">
                      <parent><groupId>com.example</groupId><artifactId>parent</artifactId><version>2</version></parent>
                      <artifactId>lib</artifactId>
                      <name>Example
                        Library</name>
                      <licenses>
                        <license><name>The Apache Software License, Version 2.0</name><url>http://www.apache.org/licenses/LICENSE-2.0.txt</url></license>
                      </licenses>
                    </project>
                    """,
                ),
            )!!

        assertEquals(Coordinates("com.example", "lib", "2"), pom.coordinates)
        assertEquals("Example Library", pom.name)
        assertEquals(Coordinates("com.example", "parent", "2"), pom.parent)
        assertEquals(1, pom.licenses.size)
    }

    @Test
    fun pomWithDoctypeIsIgnoredInsteadOfResolvingEntities() {
        val pom =
            PomReader.read(
                pomFile(
                    """
                    <?xml version="1.0"?>
                    <!DOCTYPE project [<!ENTITY x SYSTEM "file:///etc/passwd">]>
                    <project><groupId>a</groupId><artifactId>b</artifactId><version>1</version><name>&x;</name></project>
                    """,
                ),
            )

        assertNull(pom)
    }

    @Test
    fun normalizesTheCommonSpellingsOfTheSameLicense() {
        val apache =
            listOf(
                PomLicense("The Apache Software License, Version 2.0", "http://www.apache.org/licenses/LICENSE-2.0.txt"),
                PomLicense("Apache-2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
                PomLicense("Apache License 2.0", null),
            ).map(LicenseCatalog::normalize)
        apache.forEach {
            assertEquals("Apache-2.0", it.id)
            assertTrue(it.text!!.contains("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION"))
        }
        val mit = LicenseCatalog.normalize(PomLicense("MIT", "http://opensource.org/licenses/MIT"))
        assertEquals("MIT", mit.id)
        // MIT leva o copyright de cada projeto, que o POM não traz: sem texto embutido.
        assertNull(mit.text)
        assertEquals("BSD-3-Clause", LicenseCatalog.normalize(PomLicense("BSD-3-Clause", null)).id)
        val other = LicenseCatalog.normalize(PomLicense("Eclipse Public License 2.0", "https://www.eclipse.org/legal/epl-2.0/"))
        assertEquals("Eclipse Public License 2.0", other.name)
        assertEquals("https://www.eclipse.org/legal/epl-2.0/", other.url)
    }

    @Test
    fun licenseInheritedFromParentAlsoWhenGradleKeptAnotherParentVersion() {
        val parent =
            Pom(Coordinates("com.google.guava", "guava-parent", "33.3.1-android"), "Guava Maven Parent", listOf(PomLicense("Apache License, Version 2.0", null)), null)
        val child =
            Pom(
                Coordinates("com.google.guava", "failureaccess", "1.0.2"),
                "Guava InternalFutureFailureAccess",
                emptyList(),
                Coordinates("com.google.guava", "guava-parent", "26.0-android"),
            )

        val report = OssLicensesReport.build(listOf(child.coordinates), listOf(parent, child))

        assertEquals(listOf("Apache-2.0"), report.libraries.single().licenseIds)
        assertTrue(report.missing.isEmpty())
    }

    @Test
    fun libraryWithoutAnyLicenseIsReportedAsMissing() {
        val lonely = Pom(Coordinates("a", "b", "1"), null, emptyList(), null)

        val report = OssLicensesReport.build(listOf(lonely.coordinates, Coordinates("c", "d", "1")), listOf(lonely))

        assertEquals(listOf("a:b:1", "c:d:1"), report.missing)
        assertTrue(report.libraries.isEmpty())
    }

    @Test
    fun jsonListsLibrariesByNameWithTheirLicenseIds() {
        val mit = PomLicense("MIT", "http://opensource.org/licenses/MIT")
        val poms =
            listOf(
                Pom(Coordinates("z", "zeta", "1"), "Zeta", listOf(mit), null),
                Pom(Coordinates("a", "alpha", "1"), null, listOf(mit), null),
            )

        val report = OssLicensesReport.build(poms.map { it.coordinates }, poms)

        val json = JsonSlurper().parseText(OssLicensesReport.toJson(report)) as Map<*, *>
        val libraries = (json["libraries"] as List<*>).map { it as Map<*, *> }
        val licenses = (json["licenses"] as List<*>).map { it as Map<*, *> }
        assertEquals(listOf("alpha", "Zeta"), libraries.map { it["name"] })
        assertEquals(listOf("MIT"), libraries.first()["licenses"])
        assertEquals("MIT License", licenses.single()["name"])
    }
}
