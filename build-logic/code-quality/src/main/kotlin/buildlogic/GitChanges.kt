package buildlogic

import java.io.File
import org.gradle.api.GradleException
import org.gradle.api.logging.Logger

internal fun String.toLines() = lines().map(String::trim).filter(String::isNotEmpty)

private val HUNK = Regex("""^@@ -\S+ \+(\d+)(?:,(\d+))? @@""")

/** `<absolute path>:<line>:<col>:<Rule>:<message>`, as printed by `--output=line`. */
private val FINDING = Regex("""^(.*?):(\d+):\d+:""")

/** What a branch touched: which files, and which lines within them are new. */
internal data class ChangedFiles(
    val paths: Set<String>,
    val addedLines: Map<String, Set<Int>>,
    val wholeFiles: Set<String>,
) {
    /**
     * Matches CI's `filter_mode: added`. A finding counts only when it sits on a line this
     * change introduced.
     */
    fun introduced(finding: String): Boolean {
        val match = FINDING.find(finding) ?: return true
        val path = match.groupValues[1]
        if (path in wholeFiles) return true
        return match.groupValues[2].toInt() in (addedLines[path] ?: emptySet())
    }
}

/**
 * Which lines a diff added, keyed by absolute path.
 *
 * `git diff -U0` prints `@@ -a,b +c,d @@` before each hunk. Everything from c to c+d-1 is new.
 */
internal fun collectAddedLines(
    top: String,
    diff: String,
    into: MutableMap<String, MutableSet<Int>>,
) {
    var current: MutableSet<Int>? = null
    for (line in diff.lines()) {
        when {
            line.startsWith("+++ ") -> {
                val path = line.removePrefix("+++ ").removePrefix("b/").trim()
                current =
                    if (path == "/dev/null") null
                    else into.getOrPut(File(top, path).absolutePath) { mutableSetOf() }
            }
            line.startsWith("@@") -> {
                val spec = HUNK.find(line)?.groupValues ?: continue
                val start = spec[1].toInt()
                val count = spec[2].takeIf { it.isNotEmpty() }?.toInt() ?: 1
                if (count > 0) current?.addAll(start until start + count)
            }
        }
    }
}

/**
 * Asks git what a branch changed, for [ValeCheck].
 *
 * It runs git through [run], so a test can hand it git in a throwaway repository, or canned
 * output.
 *
 * @param run runs a command in the working directory, and returns its standard output when it
 *   exits with 0, or null otherwise.
 * @param taskName the name of the task, at the start of each message.
 * @param logger where the messages go.
 */
internal class GitChanges(
    private val run: (List<String>) -> String?,
    private val taskName: String,
    private val logger: Logger,
) {
    // core.quotePath=false: by default git prints a path with a character outside ASCII in quotes,
    // with that character as octal escapes, and such a path names no file.
    private fun git(vararg args: String) = run(listOf("git", "-c", "core.quotePath=false") + args)

    private fun exists(ref: String) = git("rev-parse", "--verify", "--quiet", ref) != null

    /**
     * The base to compare against, picked from [baseRefs].
     *
     * Taking the first ref that exists is wrong. On a fork, the copy of the upstream branch is
     * often far behind the real one. Measured on one branch: the stale ref widened the diff from
     * 20 files to 483.
     *
     * Ancestry decides it, not commit dates. A merge base that has every other merge base as an
     * ancestor is the closest one to HEAD, and unlike a timestamp that survives rebases, grafted
     * history and a rewritten committer date.
     */
    fun discoverBaseRef(baseRefs: List<String>): String? {
        val bases =
            baseRefs.filter(::exists).mapNotNull { ref ->
                git("merge-base", "HEAD", ref)?.trim()?.let { ref to it }
            }
        if (bases.isEmpty()) return null
        val closest =
            bases.firstOrNull { (_, candidate) ->
                bases.all { (_, other) ->
                    other == candidate || git("merge-base", "--is-ancestor", other, candidate) != null
                }
            }
        // No candidate dominates, so the refs have diverged. Fall back to declaration order.
        return (closest ?: bases.first()).first
    }

    /**
     * Paths this branch touched: committed against the base, plus anything not committed yet.
     *
     * @param requested the base ref to compare against, or an empty string to pick one from
     *   [baseRefs].
     * @param baseRefs the candidate base refs, as [discoverBaseRef] reads them.
     * @return the changed files, or null when the working directory is not in a git repository.
     */
    fun changedFiles(requested: String, baseRefs: List<String>): ChangedFiles? {
        // git prints paths relative to the top level, which is not always the Gradle root.
        val top = git("rev-parse", "--show-toplevel")?.trim()
        if (top == null) {
            logger.warn("$taskName: not a git repository, checking the whole tree instead")
            return null
        }
        val base =
            if (requested.isNotBlank()) {
                // An explicitly requested ref that does not resolve must fail. Falling back would
                // silently shrink the check, and this task is documented as a pre-commit gate.
                requested.takeIf(::exists)
                    ?: throw GradleException(
                        "$taskName: base ref '$requested' does not resolve to a git ref."
                    )
            } else {
                discoverBaseRef(baseRefs)
            }
        val paths = linkedSetOf<String>()
        if (base != null) {
            git("diff", "--name-only", "--diff-filter=ACMR", "$base...HEAD")?.let {
                paths.addAll(it.toLines())
            }
        } else {
            logger.lifecycle("$taskName: no base branch found, comparing against the working tree only")
        }
        git("diff", "--name-only", "--diff-filter=ACMR", "HEAD")?.let { paths.addAll(it.toLines()) }

        // An untracked file is new in its entirety, so every line of it counts as added. Unlike git
        // diff, ls-files prints paths relative to the working directory unless asked otherwise.
        val whole = mutableSetOf<String>()
        git("ls-files", "--others", "--exclude-standard", "--full-name")?.toLines()?.forEach {
            paths.add(it)
            whole.add(File(top, it).absolutePath)
        }

        // The same two diffs again with -U0, this time for the line numbers.
        val added = mutableMapOf<String, MutableSet<Int>>()
        if (base != null) {
            git("diff", "-U0", "--diff-filter=ACMR", "$base...HEAD")?.let {
                collectAddedLines(top, it, added)
            }
        }
        git("diff", "-U0", "--diff-filter=ACMR", "HEAD")?.let { collectAddedLines(top, it, added) }

        return ChangedFiles(
            paths = paths.map { File(top, it).absolutePath }.toSet(),
            addedLines = added,
            wholeFiles = whole,
        )
    }
}
