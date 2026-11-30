package buildlogic

import java.io.File
import java.nio.file.Files
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/**
 * Runs the API compatibility gate in a real build, on two jars compiled from two versions of one
 * class, and checks that each kind of break fails it, with the change classified as binary and/or
 * source incompatible in the report.
 *
 * The fixture applies the japicmp plugin from the plugin-under-test classpath, which also makes
 * [configureApiCompatibilityGate] visible to its build script. It does not apply
 * `testng.api-compatibility`, which wires `:testng`.
 */
class ApiCompatibilityGateTest {
    @Test
    fun removedPublicMethodFailsTheGate() {
        val gate = runGate(
            v1 = "public class Api { public void kept() {} public void removed() {} }",
            v2 = "public class Api { public void kept() {} }",
        )
        gate.assertFailed(binary = 1, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method removed()", "METHOD_REMOVED", false, false),
        )
    }

    @Test
    fun publicMethodMadePackagePrivateFailsTheGate() {
        val gate = runGate(
            v1 = "public class Api { public void narrowed() {} }",
            v2 = "public class Api { void narrowed() {} }",
        )
        gate.assertFailed(binary = 1, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method narrowed()", "METHOD_LESS_ACCESSIBLE", false, false),
        )
    }

    @Test
    fun protectedMethodMadePackagePrivateFailsTheGate() {
        val gate = runGate(
            v1 = "public class Api { protected void narrowed() {} }",
            v2 = "public class Api { void narrowed() {} }",
        )
        gate.assertFailed(binary = 1, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method narrowed()", "METHOD_LESS_ACCESSIBLE", false, false),
        )
    }

    @Test
    fun changedParameterTypeFailsTheGate() {
        val gate = runGate(
            v1 = "public class Api { public void take(int value) {} }",
            v2 = "public class Api { public void take(long value) {} }",
        )
        // japicmp sees another overload: the old one is removed, the new one is a compatible addition.
        gate.assertFailed(binary = 1, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method take(int)", "METHOD_REMOVED", false, false),
        )
        assertTrue(gate.xml.contains("type=\"METHOD_ADDED_TO_PUBLIC_CLASS\""), gate.xml)
    }

    @Test
    fun changedReturnTypeFailsTheGate() {
        val gate = runGate(
            v1 = "public class Api { public int give() { return 0; } }",
            v2 = "public class Api { public long give() { return 0; } }",
        )
        gate.assertFailed(binary = 1, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method give()", "METHOD_RETURN_TYPE_CHANGED", false, false),
        )
    }

    @Test
    fun addedMethodPassesTheGateAndStaysInTheReport() {
        val gate = runGate(
            v1 = "public class Api { public void kept() {} }",
            v2 = "public class Api { public void kept() {} public void added() {} }",
            expectFailure = false,
        )
        assertEquals(gate.result.task(":japicmp")?.outcome, TaskOutcome.SUCCESS)
        gate.assertIncompatibilities()
        assertTrue(gate.markdown.contains("## Binary incompatibilities (0)"), gate.markdown)
        assertTrue(gate.markdown.contains("## Source incompatibilities (0)"), gate.markdown)
        assertTrue(gate.xml.contains("type=\"METHOD_ADDED_TO_PUBLIC_CLASS\""), gate.xml)
        // The plugin lowercases the modifier with the default locale: tr_TR writes "publıc".
        val addedRow = gate.markdown.lines().singleOrNull { it.contains("**`added`**()") }
        assertTrue(addedRow?.startsWith("| Added  |") == true, gate.markdown)
    }

    @Test
    fun checkedExceptionAddedIsASourceIncompatibilityOnly() {
        val gate = runGate(
            v1 = "public class Api { public void run() {} }",
            v2 = "public class Api { public void run() throws Exception {} }",
        )
        gate.assertFailed(binary = 0, source = 1)
        gate.assertIncompatibilities(
            ApiIncompatibility("fixture.Api", "method run()", "METHOD_NOW_THROWS_CHECKED_EXCEPTION", true, false),
        )
        val row = "| `fixture.Api` | `method run()` | METHOD_NOW_THROWS_CHECKED_EXCEPTION |"
        val binarySection = gate.markdown.substringAfter("## Binary incompatibilities (0)")
            .substringBefore("## Source incompatibilities")
        assertTrue(binarySection.contains("None."), gate.markdown)
        assertTrue(!binarySection.contains(row), gate.markdown)
        assertTrue(gate.markdown.substringAfter("## Source incompatibilities (1)").contains(row), gate.markdown)
    }

    @Test
    fun acceptedClassChangePassesTheGate() {
        val gate = runGate(
            v1 = "public class Api { public void kept() {} }",
            v2 = "public final class Api { public void kept() {} }",
            expectFailure = false,
        )
        assertEquals(gate.result.task(":japicmp")?.outcome, TaskOutcome.SUCCESS)
        // japicmp still reports the change; only the gate's summary leaves it out.
        assertEquals(gate.incompatibilities, listOf(NOT_EXTENDABLE), gate.xml)
        assertEquals(gate.summaryRows(NOT_EXTENDABLE), 0, gate.markdown)
        assertTrue(gate.markdown.contains("## Binary incompatibilities (0)"), gate.markdown)
        assertTrue(gate.markdown.contains("## Source incompatibilities (0)"), gate.markdown)
    }

    @Test
    fun removedMethodInAClassWithAnAcceptedChangeFailsTheGate() {
        val gate = runGate(
            v1 = "public class Api { public void kept() {} public void removed() {} }",
            v2 = "public final class Api { public void kept() {} }",
        )
        gate.assertFailed(binary = 1, source = 1)
        val removed = ApiIncompatibility("fixture.Api", "method removed()", "METHOD_REMOVED", false, false)
        assertEquals(gate.incompatibilities.toSet(), setOf(NOT_EXTENDABLE, removed), gate.xml)
        assertEquals(gate.summaryRows(NOT_EXTENDABLE), 0, gate.markdown)
        assertEquals(gate.summaryRows(removed), 2, gate.markdown)
    }

    @Test
    fun identicalApisPassTheGateWithEmptySections() {
        val api = "public class Api { public void kept() {} }"
        val gate = runGate(v1 = api, v2 = api, expectFailure = false)
        assertEquals(gate.result.task(":japicmp")?.outcome, TaskOutcome.SUCCESS)
        gate.assertIncompatibilities()
        assertTrue(gate.markdown.contains("## Binary incompatibilities (0)"), gate.markdown)
        assertTrue(gate.markdown.contains("## Source incompatibilities (0)"), gate.markdown)
        assertTrue(gate.html.contains("<h2>Binary incompatibilities (0)</h2>"), gate.html)
        assertTrue(gate.html.contains("<h2>Source incompatibilities (0)</h2>"), gate.html)
        // No results section to anchor on: the summary goes before the stock footer.
        assertTrue(gate.markdown.indexOf("## Source incompatibilities (0)") < gate.markdown.indexOf("*Generated on"), gate.markdown)
        assertTrue(gate.html.indexOf("</div>\n</body>") > gate.html.indexOf("Source incompatibilities (0)"), gate.html)
    }

    private class Gate(val result: BuildResult, reports: File) {
        val xmlFile = File(reports, "report.xml")
        val xml = xmlFile.readText()
        val incompatibilities = readApiIncompatibilities(xmlFile)
        val markdown = File(reports, "report.md").readText()
        val html = File(reports, "index.html").readText()

        fun assertFailed(binary: Int, source: Int) {
            assertEquals(result.task(":japicmp")?.outcome, TaskOutcome.FAILED, result.output)
            val message = "API compatibility check failed: $binary binary and $source source incompatibilities, see "
            assertTrue(result.output.contains(message), result.output)
            assertTrue(markdown.contains("## Binary incompatibilities ($binary)"), markdown)
            assertTrue(markdown.contains("## Source incompatibilities ($source)"), markdown)
        }

        /** The report's incompatible changes are exactly [expected], each also listed in report.md. */
        fun assertIncompatibilities(vararg expected: ApiIncompatibility) {
            assertEquals(incompatibilities, expected.toList(), xml)
            for (it in expected) {
                assertEquals(summaryRows(it), listOf(it.binaryCompatible, it.sourceCompatible).count { ok -> !ok }, markdown)
            }
        }

        /** How many times the summary sections of report.md list [incompatibility]. */
        fun summaryRows(incompatibility: ApiIncompatibility): Int {
            val row = "| `${incompatibility.className}` | `${incompatibility.element}` | ${incompatibility.change} |"
            return markdown.lines().count { line -> line == row }
        }
    }

    /**
     * Builds `fixture.Api` from [v1] and [v2] into two jars, then runs the blocking gate on them.
     * The fixture directory is deleted once its reports are read.
     */
    private fun runGate(v1: String, v2: String, expectFailure: Boolean = true): Gate {
        val project = Files.createTempDirectory("api-compatibility-gate").toFile()
        try {
            File(project, "settings.gradle.kts").writeText("rootProject.name = \"fixture\"\n")
            File(project, "build.gradle.kts").writeText(BUILD_SCRIPT)
            for ((version, source) in listOf("v1" to v1, "v2" to v2)) {
                File(project, "src/$version/java/fixture/Api.java").apply { parentFile.mkdirs() }
                    .writeText("package fixture;\n\n$source\n")
            }
            val runner = GradleRunner.create()
                .withProjectDir(project)
                .withPluginClasspath()
                .withArguments("--stacktrace", "japicmp")
            val result = if (expectFailure) runner.buildAndFail() else runner.build()
            val reports = File(project, "build/reports/japicmp")
            // A build that fails before japicmp writes no report. Show its output, not a missing file.
            check(File(reports, "report.xml").isFile) { "No japicmp report. Build output:\n${result.output}" }
            return Gate(result, reports)
        } finally {
            project.deleteRecursively()
        }
    }

    private companion object {
        // The fixture build accepts this change on fixture.Api.
        val NOT_EXTENDABLE = ApiIncompatibility("fixture.Api", "class", "CLASS_NOW_NOT_EXTENDABLE", false, false)

        val BUILD_SCRIPT =
            """
            import buildlogic.configureApiCompatibilityGate
            import me.champeau.gradle.japicmp.JapicmpTask

            plugins {
                java
                id("me.champeau.gradle.japicmp")
            }

            // The plugin resolves its JAXB runtime when the task runs, like :testng:japicmp does.
            repositories {
                mavenCentral()
            }

            val v1 = sourceSets.create("v1")
            val v2 = sourceSets.create("v2")
            val v1Jar by tasks.registering(Jar::class) {
                archiveClassifier.set("v1")
                from(v1.output)
            }
            val v2Jar by tasks.registering(Jar::class) {
                archiveClassifier.set("v2")
                from(v2.output)
            }

            tasks.register<JapicmpTask>("japicmp") {
                oldArchives.from(v1Jar)
                oldClasspath.from(v1Jar)
                newArchives.from(v2Jar)
                newClasspath.from(v2Jar)
                configureApiCompatibilityGate(
                    blocking = true,
                    packages = provider { emptyList() },
                    reportDirectory = layout.buildDirectory.dir("reports/japicmp"),
                    acceptedClassChanges = mapOf("fixture.Api" to "CLASS_NOW_NOT_EXTENDABLE"),
                )
            }
            """.trimIndent()
    }
}
