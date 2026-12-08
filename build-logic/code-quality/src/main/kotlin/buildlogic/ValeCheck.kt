package buildlogic

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

private val isWindows = System.getProperty("os.name").startsWith("Windows")

/**
 * Windows caps a command line at 32767 characters, and the whole tree is roughly 278 KB of paths.
 * Chunk well under the cap so one run becomes several, on every platform rather than only the one
 * that would otherwise break.
 */
private const val MAX_ARGUMENT_CHARS = 8000

/**
 * Runs Vale over javadoc, code comments and Markdown.
 *
 * Named for the tool because that is what it wraps. Name the tasks built from it for the question
 * they answer instead.
 *
 * Vale is not a JVM tool and has no Gradle plugin, so this shells out to it. Everything a project
 * decides for itself is an input: which files, which rules, which base branches, and what to say
 * in the summary. Nothing here knows about the project that uses it.
 */
abstract class ValeCheck : DefaultTask() {
    @get:Inject abstract val execOperations: ExecOperations

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    /** `.vale.ini` and everything under `.vale/`, so editing a rule re-runs the task. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val configuration: ConfigurableFileCollection

    /** The Vale version this build expects. Reported, and warned about when it differs. */
    @get:Input abstract val valeVersion: Property<String>

    /**
     * The version of the npm wrapper used when Vale is not on `PATH`.
     *
     * Kept apart from [valeVersion] on purpose. `@vvago/vale` is versioned on its own and does not
     * publish every Vale release: 3.18.0 and 3.19.0 exist as Vale but not on npm. Deriving this
     * from [valeVersion] would break the fallback the moment someone moves to such a release.
     */
    @get:Input abstract val valeNpmVersion: Property<String>

    @get:Input abstract val failOnFindings: Property<Boolean>

    /**
     * When set, narrows the check to files this branch touched. The value is the base ref to
     * compare against, or an empty string to let the task find one. Unset means the whole tree.
     */
    @get:Input @get:Optional abstract val changedSince: Property<String>

    /**
     * Candidate base branches, tried in order when [changedSince] is blank. Which names a project
     * uses is project policy, so it is set by the caller rather than assumed here.
     */
    @get:Input abstract val baseRefs: ListProperty<String>

    /** Appended to the summary line, for example a pointer to the project's writing rules. */
    @get:Input @get:Optional abstract val helpText: Property<String>

    /**
     * An exact Vale binary to run. When set, `PATH` is not searched and npx is not used, so an
     * offline or locked-down build can name the binary it installed.
     */
    @get:Input @get:Optional abstract val valeExecutable: Property<String>

    @get:OutputFile abstract val report: RegularFileProperty

    @get:Internal abstract val workingDirectory: DirectoryProperty

    /** Runs a process, returning stdout on success and null on any failure. */
    private fun run(command: List<String>): String? {
        val out = ByteArrayOutputStream()
        val result = runCatching {
            execOperations.exec {
                workingDir = workingDirectory.get().asFile
                commandLine(command)
                standardOutput = out
                errorOutput = ByteArrayOutputStream()
                isIgnoreExitValue = true
            }
        }
        return if (result.getOrNull()?.exitValue == 0) out.toString(Charsets.UTF_8.name()) else null
    }

    /**
     * A local install is faster and works offline. npx is the fallback, so nothing is required.
     * Windows npm ships `npx.cmd`, and `CreateProcess` only appends `.exe`, so name it in full.
     */
    private fun launcher(): List<String> {
        valeExecutable.orNull?.takeIf(String::isNotBlank)?.let { configured ->
            val file = File(configured)
            if (!file.isFile || !file.canExecute()) {
                throw GradleException("$name: '$configured' is not an executable file.")
            }
            return listOf(file.absolutePath)
        }
        val names = if (isWindows) listOf("vale.exe", "vale.bat") else listOf("vale")
        val onPath =
            System.getenv("PATH")
                ?.split(File.pathSeparator)
                ?.asSequence()
                ?.flatMap { dir -> names.asSequence().map { File(dir, it) } }
                ?.firstOrNull { it.isFile && it.canExecute() }
                ?.absolutePath
        if (onPath != null) return listOf(onPath)
        val npx = if (isWindows) "npx.cmd" else "npx"
        return listOf(npx, "--yes", "@vvago/vale@${valeNpmVersion.get()}")
    }

    /** Splits the paths so no single command line approaches the platform limit. */
    internal fun batches(files: List<File>): List<List<File>> {
        val result = mutableListOf<List<File>>()
        var current = mutableListOf<File>()
        var length = 0
        for (file in files) {
            val cost = file.absolutePath.length + 1
            if (current.isNotEmpty() && length + cost > MAX_ARGUMENT_CHARS) {
                result += current
                current = mutableListOf()
                length = 0
            }
            current += file
            length += cost
        }
        if (current.isNotEmpty()) result += current
        return result
    }

    private fun writeReport(findings: List<String>) {
        report.get().asFile.let { file ->
            file.parentFile.mkdirs()
            file.writeText(findings.joinToString("\n"))
        }
    }

    /** Runs Vale once. Returns its findings, and fails the build if Vale itself broke. */
    private fun runVale(launcher: List<String>, paths: List<String>): List<String> {
        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        // --no-exit keeps the exit code meaning "Vale itself failed" rather than "Vale found
        // something", which tells a broken rule file apart from a style finding.
        val result =
            execOperations.exec {
                workingDir = workingDirectory.get().asFile
                commandLine(launcher + listOf("--no-exit", "--output=line") + paths)
                standardOutput = stdout
                // Kept out of the findings stream. npx writes update notices to stderr while
                // still exiting 0, and those would otherwise be counted as findings.
                errorOutput = stderr
                isIgnoreExitValue = true
            }
        if (result.exitValue != 0) {
            val hint =
                if (launcher.first().endsWith("npx") || launcher.first().endsWith("npx.cmd")) {
                    "\nInstall Vale, or ask for an npm wrapper version that npm publishes. " +
                        "@vvago/vale does not carry every Vale release."
                } else {
                    ""
                }
            throw GradleException(
                "Vale failed to run (exit ${result.exitValue}):$hint\n" +
                    stdout.toString(Charsets.UTF_8.name()) +
                    stderr.toString(Charsets.UTF_8.name())
            )
        }
        return stdout.toString(Charsets.UTF_8.name()).toLines()
    }

    /**
     * The npm wrapper is versioned separately from Vale and does not publish every Vale release,
     * so the requested version is a request, not a guarantee. Report what actually ran, and say so
     * when it differs, because a different Vale is the usual reason local and CI results diverge.
     */
    private fun reportVersion(launcher: List<String>) {
        val actual =
            run(launcher + "--version")?.trim()?.substringAfterLast(' ') ?: return
        val wanted = valeVersion.get()
        if (actual != wanted) {
            logger.warn(
                "$name: running Vale $actual, not the $wanted this build asks for. " +
                    "Results may differ from CI."
            )
        }
    }

    /**
     * Proves the rules still load when there is nothing else to lint.
     *
     * A change that only touches `.vale.ini`, or a rule file under `.vale`, leaves no `.java` or
     * `.md` file to check, and a broken rule would otherwise sail through. `vale ls-config` does
     * not notice one, so lint a throwaway file instead and keep only the exit code.
     */
    private fun verifyConfigurationLoads(launcher: List<String>) {
        val probe = File.createTempFile("writing-style-probe", ".md")
        try {
            probe.writeText("A short line of text.\n")
            runVale(launcher, listOf(probe.absolutePath))
            logger.lifecycle("$name: nothing to check; the rules still load")
        } finally {
            probe.delete()
        }
    }

    @TaskAction
    fun check() {
        // A symlink points at a file that is very likely in the list already. Linting both would
        // report every finding in the target twice.
        var files = sources.files.filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }

        // Narrow to what this branch touched, intersecting so the exclusions above still hold.
        var changed: ChangedFiles? = null
        if (changedSince.isPresent) {
            changed = GitChanges(::run, name, logger).changedFiles(changedSince.get(), baseRefs.get())
            changed?.let { c -> files = files.filter { it.absolutePath in c.paths } }
        }

        val launcher = launcher()
        reportVersion(launcher)

        if (files.isEmpty()) {
            // Truncate, so the report never disagrees with the console.
            writeReport(emptyList())
            verifyConfigurationLoads(launcher)
            return
        }

        var findings = batches(files).flatMap { batch ->
            runVale(launcher, batch.map { it.absolutePath })
        }

        // Match CI, which runs with filter_mode: added. Without this the task reports every
        // finding in a file the change happened to touch, including prose written years ago.
        val total = findings.size
        changed?.let { c -> findings = findings.filter(c::introduced) }
        val preexisting = total - findings.size

        writeReport(findings)

        if (findings.isEmpty()) {
            val note =
                if (preexisting > 0) {
                    ", and $preexisting on lines it did not touch"
                } else {
                    ""
                }
            logger.lifecycle("$name: no findings in ${files.size} files$note")
            return
        }
        findings.forEach { logger.lifecycle(it) }
        val note =
            if (preexisting > 0) {
                " $preexisting more sit on lines this change did not touch."
            } else {
                ""
            }
        val help = helpText.getOrElse("").let { if (it.isBlank()) "" else " $it" }
        val summary = "$name: ${findings.size} findings in ${files.size} files.$help$note"
        if (failOnFindings.get()) {
            throw GradleException(summary)
        }
        logger.lifecycle("$summary Pass -PfailOnWritingStyle=true to make this fail the build.")
    }
}
