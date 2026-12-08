package buildlogic

import org.gradle.api.Project

/**
 * Tells whether the command line excludes the `test` task of a project, with `-x test` or with
 * `-x <project path>:test`.
 *
 * `./gradlew build -x test` builds without the tests. Gradle takes the excluded task out of the
 * build, but it still runs a task that depends on it, and it does not exclude a task of an
 * included build. So `check` depends on the tasks that need the tests only when this answers
 * `false`. See GitHub issue #3647.
 *
 * Gradle also accepts an abbreviation of a task name after `-x`. This function matches the full
 * name only.
 *
 * @param excludedTaskNames the names after `-x`, as `StartParameter.getExcludedTaskNames` holds
 *   them.
 * @param projectPath the path of the project, such as `:testng-core`.
 */
fun excludesTestTask(excludedTaskNames: Collection<String>, projectPath: String): Boolean {
    val qualified = if (projectPath == ":") ":test" else "$projectPath:test"
    return excludedTaskNames.any { it == "test" || it == qualified }
}

/** [excludesTestTask] for this project, with the names after `-x` in the command line of this build. */
val Project.testTaskExcluded: Boolean
    get() = excludesTestTask(gradle.startParameter.excludedTaskNames, path)
