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
 * The build tests apply `testng.test-execution` to the projects `:`, `:a`, `:b` and `:b:nested` of
 * a fixture build. Each project also registers a `memoryTest` task and a `verifyMemoryTestExecution`
 * task that depends on it, as testng-core does. The fixture includes a build named `build-logic`
 * with a `:code-quality:test` task, because the plugin makes `check` depend on that task.
 */
class TestTaskExclusionTest {
    @Test
    fun theNameAloneExcludesTheTestTaskOfTheDefaultProjectAndOfTheProjectsBelowIt() {
        assertTrue(excludesTestTask(listOf("test"), ":", ":"))
        assertTrue(excludesTestTask(listOf("test"), ":", ":testng-core"))
        assertTrue(excludesTestTask(listOf("test"), ":b", ":b"))
        assertTrue(excludesTestTask(listOf("test"), ":b", ":b:nested"))
        assertFalse(excludesTestTask(listOf("test"), ":testng-yaml", ":testng-core"))
        assertFalse(excludesTestTask(listOf("test"), ":b", ":"))
        assertFalse(excludesTestTask(listOf("test"), ":b", ":bb"))
    }

    @Test
    fun anAbsolutePathExcludesTheTestTaskOfThatProjectOnly() {
        assertTrue(excludesTestTask(listOf(":testng-core:test"), ":", ":testng-core"))
        assertTrue(excludesTestTask(listOf(":testng-core:test"), ":testng-yaml", ":testng-core"))
        assertFalse(excludesTestTask(listOf(":testng-core:test"), ":", ":testng-yaml"))
        assertTrue(excludesTestTask(listOf(":test"), ":b", ":"))
        assertFalse(excludesTestTask(listOf(":test"), ":", ":testng-core"))
    }

    @Test
    fun aRelativePathExcludesTheTestTaskOfThatProjectFromTheDefaultProject() {
        assertTrue(excludesTestTask(listOf("testng-core:test"), ":", ":testng-core"))
        assertFalse(excludesTestTask(listOf("testng-core:test"), ":", ":testng-yaml"))
        assertFalse(excludesTestTask(listOf("testng-core:test"), ":testng-yaml", ":testng-core"))
        assertTrue(excludesTestTask(listOf("nested:test"), ":b", ":b:nested"))
        assertFalse(excludesTestTask(listOf("nested:test"), ":", ":b:nested"))
        assertTrue(excludesTestTask(listOf("b:nested:test"), ":", ":b:nested"))
    }

    @Test
    fun anotherTaskDoesNotExcludeTheTestTask() {
        assertFalse(excludesTestTask(emptyList(), ":", ":testng-core"))
        assertFalse(
            excludesTestTask(
                listOf("memoryTest", "javadoc", ":testng-core:testClasses", "testng-core:testClasses"),
                ":",
                ":testng-core",
            )
        )
    }

    @Test
    fun checkRunsTheTestsAndTheirVerification() {
        val plan = plannedTasks(arguments = listOf("check"))
        for (project in listOf(":", ":a", ":b", ":b:nested")) {
            assertRuns(plan, project, true)
        }
        assertTrue(":build-logic:code-quality:test" in plan, plan.toString())
    }

    @Test
    fun checkWithoutTheTestTaskRunsNothingThatNeedsTheTests() {
        val plan = plannedTasks(arguments = listOf("check", "-x", "test"))
        assertTrue(":check" in plan, plan.toString())
        for (project in listOf(":", ":a", ":b", ":b:nested")) {
            assertRuns(plan, project, false)
        }
        assertFalse(":build-logic:code-quality:test" in plan, plan.toString())
    }

    @Test
    fun anAbsolutePathLeavesOutTheTasksThatNeedTheTestsOfThatProjectOnly() {
        val plan = plannedTasks(arguments = listOf("check", "-x", ":b:test"))
        assertRuns(plan, ":b", false)
        assertRuns(plan, ":", true)
        assertRuns(plan, ":a", true)
        assertRuns(plan, ":b:nested", true)
        assertTrue(":build-logic:code-quality:test" in plan, plan.toString())
    }

    @Test
    fun aRelativePathLeavesOutTheTasksThatNeedTheTestsOfThatProjectOnly() {
        val plan = plannedTasks(arguments = listOf("check", "-x", "b:test"))
        assertRuns(plan, ":b", false)
        assertRuns(plan, ":", true)
        assertRuns(plan, ":a", true)
        assertRuns(plan, ":b:nested", true)
    }

    @Test
    fun withTheProjectDirectoryOptionTheNameAloneFollowsThatProject() {
        val plan = plannedTasks(arguments = listOf("-p", "b", "check", ":a:check", "-x", "test"))
        assertRuns(plan, ":b", false)
        assertRuns(plan, ":b:nested", false)
        assertRuns(plan, ":a", true)
    }

    @Test
    fun fromASubprojectTheNameAloneFollowsThatProject() {
        val plan = plannedTasks(directory = "b", arguments = listOf("check", ":a:check", "-x", "test"))
        assertRuns(plan, ":b", false)
        assertRuns(plan, ":b:nested", false)
        assertRuns(plan, ":a", true)
    }

    @Test
    fun fromASubprojectAPathFollowsThatProjectOrTheRootProject() {
        val plan = plannedTasks(
            directory = "b",
            arguments = listOf(":check", ":a:check", "check", "-x", "nested:test", "-x", ":a:test"),
        )
        assertRuns(plan, ":b:nested", false)
        assertRuns(plan, ":a", false)
        assertRuns(plan, ":b", true)
        assertRuns(plan, ":", true)
    }

    @Test
    fun aVerificationTaskThatTheCommandLineNamesStillRuns() {
        val plan = plannedTasks(
            arguments = listOf(
                ":b:verifyTestExecution",
                ":b:verifyMemoryTestExecution",
                ":build-logic:code-quality:test",
                "-x",
                "test",
            ),
        )
        assertTrue(":b:verifyTestExecution" in plan, plan.toString())
        assertTrue(":b:verifyMemoryTestExecution" in plan, plan.toString())
        assertTrue(":b:memoryTest" in plan, plan.toString())
        assertTrue(":build-logic:code-quality:test" in plan, plan.toString())
        assertFalse(":b:test" in plan, plan.toString())
    }

    /**
     * Asserts that [plan] runs the tasks that need the tests of [project], or none of them. A task
     * that the command line excludes is never in the plan, so the plan of `check` holds the test
     * task too when [expected] is `true`.
     */
    private fun assertRuns(plan: Set<String>, project: String, expected: Boolean) {
        val prefix = if (project == ":") ":" else "$project:"
        val tasks = listOf("compileTestJava", "test", "verifyTestExecution", "memoryTest", "verifyMemoryTestExecution")
        for (task in tasks) {
            assertTrue((prefix + task in plan) == expected, "$prefix$task in $plan should be $expected")
        }
    }

    /**
     * Runs [arguments] with `--dry-run` on the fixture build, from its [directory], and returns the
     * paths of the tasks it plans.
     */
    private fun plannedTasks(directory: String = ".", arguments: List<String>): Set<String> {
        val build = Files.createTempDirectory("test-task-exclusion").toFile()
        try {
            File(build, "settings.gradle.kts").writeText(
                """
                rootProject.name = "fixture"
                includeBuild("build-logic")
                include("a", "b", "b:nested")
                """.trimIndent()
            )
            for (project in listOf(".", "a", "b", "b/nested")) {
                File(build, project).mkdirs()
                File(build, "$project/build.gradle.kts").writeText(
                    """
                    plugins {
                        id("testng.test-execution")
                    }

                    val memoryTest by tasks.registering(Test::class)

                    tasks.register<buildlogic.VerifyTestExecution>("verifyMemoryTestExecution") {
                        dependsOn(memoryTest)
                    }
                    """.trimIndent()
                )
            }
            val includedBuild = File(build, "build-logic").apply { mkdirs() }
            File(includedBuild, "settings.gradle.kts").writeText("include(\"code-quality\")\n")
            File(includedBuild, "code-quality").mkdirs()
            File(includedBuild, "code-quality/build.gradle.kts").writeText("tasks.register(\"test\")\n")
            val output = GradleRunner.create()
                .withProjectDir(File(build, directory))
                .withPluginClasspath()
                .withArguments(listOf("--stacktrace", "--dry-run") + arguments)
                .build()
                .output
            return output.lines()
                .filter { it.endsWith(" SKIPPED") }
                .map { it.removeSuffix(" SKIPPED") }
                .toSet()
        } finally {
            build.deleteRecursively()
        }
    }
}
