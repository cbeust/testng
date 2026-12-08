package buildlogic

import java.io.File
import java.nio.file.Files
import org.gradle.testkit.runner.GradleRunner
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/**
 * Checks what `check` runs when the command line excludes the `test` task (GitHub issue #3647).
 *
 * The two build tests apply `testng.test-execution` to a fixture build. The fixture includes a build
 * named `build-logic` with a `:code-quality:test` task, because the plugin makes `check` depend on
 * that task.
 */
class TestTaskExclusionTest {
    @Test
    fun theNameAloneExcludesTheTestTaskOfEachProject() {
        assertTrue(excludesTestTask(listOf("test"), ":testng-core"))
        assertTrue(excludesTestTask(listOf("test"), ":"))
    }

    @Test
    fun aPathExcludesTheTestTaskOfThatProjectOnly() {
        assertTrue(excludesTestTask(listOf(":testng-core:test"), ":testng-core"))
        assertFalse(excludesTestTask(listOf(":testng-core:test"), ":testng-yaml"))
        assertTrue(excludesTestTask(listOf(":test"), ":"))
        assertFalse(excludesTestTask(listOf(":test"), ":testng-core"))
    }

    @Test
    fun anotherTaskDoesNotExcludeTheTestTask() {
        assertFalse(excludesTestTask(emptyList(), ":testng-core"))
        assertFalse(
            excludesTestTask(listOf("memoryTest", "javadoc", ":testng-core:testClasses"), ":testng-core")
        )
    }

    @Test
    fun checkRunsTheTestsAndTheirVerification() {
        val plan = plannedTasks("check")
        assertTrue(":compileTestJava" in plan, plan.toString())
        assertTrue(":test" in plan, plan.toString())
        assertTrue(":verifyTestExecution" in plan, plan.toString())
        assertTrue(":build-logic:code-quality:test" in plan, plan.toString())
    }

    @Test
    fun checkWithoutTheTestTaskRunsNothingThatNeedsTheTests() {
        val plan = plannedTasks("check", "-x", "test")
        assertTrue(":check" in plan, plan.toString())
        assertFalse(":compileTestJava" in plan, plan.toString())
        assertFalse(":test" in plan, plan.toString())
        assertFalse(":verifyTestExecution" in plan, plan.toString())
        assertFalse(":build-logic:code-quality:test" in plan, plan.toString())
    }

    /** Runs [arguments] with `--dry-run` on the fixture build, and returns the paths of the tasks it plans. */
    private fun plannedTasks(vararg arguments: String): Set<String> {
        val project = Files.createTempDirectory("test-task-exclusion").toFile()
        try {
            File(project, "settings.gradle.kts")
                .writeText("rootProject.name = \"fixture\"\nincludeBuild(\"build-logic\")\n")
            File(project, "build.gradle.kts").writeText("plugins {\n    id(\"testng.test-execution\")\n}\n")
            val includedBuild = File(project, "build-logic").apply { mkdirs() }
            File(includedBuild, "settings.gradle.kts").writeText("include(\"code-quality\")\n")
            File(includedBuild, "code-quality").mkdirs()
            File(includedBuild, "code-quality/build.gradle.kts").writeText("tasks.register(\"test\")\n")
            val output = GradleRunner.create()
                .withProjectDir(project)
                .withPluginClasspath()
                .withArguments("--stacktrace", "--dry-run", *arguments)
                .build()
                .output
            return output.lines()
                .filter { it.endsWith(" SKIPPED") }
                .map { it.removeSuffix(" SKIPPED") }
                .toSet()
        } finally {
            project.deleteRecursively()
        }
    }
}
