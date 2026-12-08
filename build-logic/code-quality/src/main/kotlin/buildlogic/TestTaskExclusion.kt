package buildlogic

import org.gradle.api.Project

/**
 * Tells whether the command line excludes the `test` task of a project, with `-x test` or with the
 * path of that task.
 *
 * `./gradlew build -x test` builds without the tests. Gradle takes the excluded task out of the
 * build, but it still runs a task that depends on it, and it does not exclude a task of an
 * included build. So `check` depends on the tasks that need the tests only when this answers
 * `false`. See GitHub issue #3647.
 *
 * Gradle reads each name against the default project: the project of the directory that the build
 * starts in, which `-p` sets. So does this function:
 * - `test` excludes the `test` task of the default project and of the projects below it.
 * - A path that starts with `:`, such as `:testng-core:test`, names one task from the root project.
 * - Another path, such as `testng-core:test`, names one task from the default project.
 *
 * Gradle also accepts an abbreviation of a task or project name after `-x`. This function matches
 * full names only.
 *
 * @param excludedTaskNames the names after `-x`, as `StartParameter.getExcludedTaskNames` holds
 *   them.
 * @param defaultProjectPath the path of the default project, such as `:` or `:testng-yaml`.
 * @param projectPath the path of the project, such as `:testng-core`.
 */
fun excludesTestTask(
    excludedTaskNames: Collection<String>,
    defaultProjectPath: String,
    projectPath: String,
): Boolean {
    val testTask = childPath(projectPath, "test")
    return excludedTaskNames.any { name ->
        when {
            name == "test" -> isAtOrBelow(projectPath, defaultProjectPath)
            name.startsWith(":") -> name == testTask
            else -> childPath(defaultProjectPath, name) == testTask
        }
    }
}

private fun childPath(parentPath: String, name: String): String =
    if (parentPath == ":") ":$name" else "$parentPath:$name"

private fun isAtOrBelow(projectPath: String, ancestorPath: String): Boolean =
    ancestorPath == ":" || projectPath == ancestorPath || projectPath.startsWith("$ancestorPath:")

/** [excludesTestTask] for this project, with the names after `-x` in the command line of this build. */
val Project.testTaskExcluded: Boolean
    get() = excludesTestTask(gradle.startParameter.excludedTaskNames, defaultProjectPath, path)

/**
 * The path of the project whose directory is the directory that the build starts in, or of the
 * root project when no project has that directory, as Gradle chooses its default project.
 * `StartParameter.setProjectDir`, which `-p` calls, sets that directory too.
 */
private val Project.defaultProjectPath: String
    get() {
        val startDirectory = gradle.startParameter.currentDir.canonicalFile
        return rootProject.allprojects.firstOrNull { it.projectDir.canonicalFile == startDirectory }?.path ?: ":"
    }
