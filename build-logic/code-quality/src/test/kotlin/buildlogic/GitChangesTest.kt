package buildlogic

import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import org.gradle.api.GradleException
import org.gradle.api.logging.Logging
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.SkipException
import org.testng.annotations.DataProvider
import org.testng.annotations.Test

/**
 * Checks which files and lines [GitChanges] reports, with real git in a throwaway repository
 * (GitHub issue #3477).
 */
class GitChangesTest {
    @Test
    fun onlyTheLinesThatTheBranchAddedCount() {
        Repo().use { repo ->
            repo.write("guide.md", "Old line one.", "Old line two.")
            repo.write("other.md", "Untouched.")
            repo.commit("base")
            repo.git("checkout", "-q", "-b", "topic")
            repo.write("guide.md", "Old line one.", "New line.", "Old line two.")
            repo.commit("change")

            val changed = repo.changes().changedFiles("", listOf("master"))!!

            val guide = repo.path("guide.md")
            assertEquals(changed.paths, setOf(guide))
            assertEquals(changed.addedLines[guide], setOf(2))
            assertFalse(changed.introduced("$guide:1:1:Rule:old"))
            assertTrue(changed.introduced("$guide:2:1:Rule:new"))
            assertFalse(changed.introduced("$guide:3:1:Rule:old"))
        }
    }

    @Test
    fun stagedUnstagedAndUntrackedFilesCount() {
        Repo().use { repo ->
            repo.write("staged.md", "One.")
            repo.write("unstaged.md", "One.")
            repo.write(".gitignore", "ignored.md")
            repo.commit("base")
            repo.write("staged.md", "One.", "Two.")
            repo.git("add", "staged.md")
            repo.write("new-staged.md", "One.", "Two.")
            repo.git("add", "new-staged.md")
            repo.write("unstaged.md", "One.", "Two.")
            repo.write("untracked.md", "One.", "Two.")
            repo.write("ignored.md", "One.")

            val changed = repo.changes().changedFiles("", listOf("master"))!!

            val staged = repo.path("staged.md")
            val newStaged = repo.path("new-staged.md")
            val unstaged = repo.path("unstaged.md")
            val untracked = repo.path("untracked.md")
            assertEquals(changed.paths, setOf(staged, newStaged, unstaged, untracked))
            assertEquals(changed.addedLines[staged], setOf(2))
            assertEquals(changed.addedLines[newStaged], setOf(1, 2))
            assertEquals(changed.addedLines[unstaged], setOf(2))
            assertEquals(changed.wholeFiles, setOf(untracked))
            assertFalse(changed.introduced("$unstaged:1:1:Rule:old"))
            assertTrue(changed.introduced("$untracked:1:1:Rule:new file"))
        }
    }

    @Test
    fun aFileRenamedAndEditedInTheSameChangeCountsUnderItsNewName() {
        Repo().use { repo ->
            repo.write("old-name.md", "Line one.", "Line two.", "Line three.", "Line four.", "Line five.")
            repo.commit("base")
            repo.git("checkout", "-q", "-b", "topic")
            repo.git("mv", "old-name.md", "new-name.md")
            repo.write("new-name.md", "Line one.", "Line two.", "Line 3.", "Line four.", "Line five.")
            repo.commit("rename and edit")

            val changed = repo.changes().changedFiles("", listOf("master"))!!

            val renamed = repo.path("new-name.md")
            assertEquals(changed.paths, setOf(renamed))
            assertEquals(changed.addedLines[renamed], setOf(3))
        }
    }

    /**
     * A branch that replaces a symlink with a regular file changes the type of the path, and git
     * reports it as `T`. Its lines count as in any other changed file, committed or not.
     */
    @Test
    fun aSymlinkThatBecomesARegularFileCounts() {
        Repo().use { repo ->
            repo.write("target.md", "One.", "Two.")
            val guide = File(repo.path("guide.md")).toPath()
            try {
                Files.createSymbolicLink(guide, Paths.get("target.md"))
            } catch (e: Exception) {
                throw SkipException("The file system of this JVM cannot hold a symlink: $e")
            }
            // Where core.symlinks is false, git add keeps the symlink mode of a path that has
            // become a regular file.
            repo.git("config", "core.symlinks", "true")
            repo.commit("base")
            repo.git("checkout", "-q", "-b", "topic")
            Files.delete(guide)
            repo.write("guide.md", "One.", "Two.")
            repo.commit("replace the symlink with a file")
            repo.write("guide.md", "One.", "Two.", "Uncommitted.")

            val changed = repo.changes().changedFiles("", listOf("master"))!!

            val path = repo.path("guide.md")
            assertEquals(changed.paths, setOf(path))
            assertEquals(changed.addedLines, mapOf(path to setOf(1, 2, 3)))
        }
    }

    @Test
    fun theClosestBaseWinsOverAStaleCopyOfTheUpstreamBranch() {
        Repo().use { repo ->
            repo.write("first.md", "One.")
            repo.commit("first")
            // A fork's origin/master often stays at an old commit of the real branch.
            repo.git("update-ref", "refs/remotes/origin/master", "HEAD")
            repo.write("second.md", "One.")
            repo.commit("second")
            repo.git("update-ref", "refs/remotes/upstream/master", "HEAD")
            repo.git("checkout", "-q", "-b", "topic")
            repo.write("topic.md", "One.")
            repo.commit("topic")

            val changes = repo.changes()

            assertEquals(changes.discoverBaseRef(listOf("origin/master", "upstream/master")), "upstream/master")
            assertEquals(changes.discoverBaseRef(listOf("upstream/master", "origin/master")), "upstream/master")
            assertEquals(
                changes.changedFiles("", listOf("origin/master", "upstream/master"))!!.paths,
                setOf(repo.path("topic.md")),
            )
        }
    }

    @Test
    fun baseRefsThatHaveDivergedFollowTheOrderOfTheList() {
        Repo().use { repo ->
            repo.write("base.md", "One.")
            repo.commit("base")
            repo.git("checkout", "-q", "-b", "one")
            repo.write("one.md", "One.")
            repo.commit("one")
            repo.git("checkout", "-q", "-b", "two", "master")
            repo.write("two.md", "One.")
            repo.commit("two")
            repo.git("checkout", "-q", "-b", "topic", "one")
            repo.git("merge", "-q", "--no-edit", "two")

            val changes = repo.changes()

            assertEquals(changes.discoverBaseRef(listOf("two", "one")), "two")
            assertEquals(changes.discoverBaseRef(listOf("one", "two")), "one")
        }
    }

    @Test
    fun withNoBaseRefOnlyTheWorkingTreeCounts() {
        Repo().use { repo ->
            repo.write("committed.md", "One.")
            repo.commit("base")
            repo.write("committed.md", "One.", "Two.")

            val changes = repo.changes()

            assertNull(changes.discoverBaseRef(listOf("upstream/master", "origin/master")))
            val changed = changes.changedFiles("", listOf("upstream/master", "origin/master"))!!
            assertEquals(changed.paths, setOf(repo.path("committed.md")))
            assertEquals(changed.addedLines[repo.path("committed.md")], setOf(2))
        }
    }

    @Test
    fun aRequestedBaseRefIsUsedInsteadOfTheBaseRefs() {
        Repo().use { repo ->
            repo.write("first.md", "One.")
            repo.commit("first")
            repo.write("second.md", "One.")
            repo.commit("second")
            repo.git("checkout", "-q", "-b", "topic")
            repo.write("topic.md", "One.")
            repo.commit("topic")

            val changed = repo.changes().changedFiles("master~1", listOf("master"))!!

            assertEquals(changed.paths, setOf(repo.path("second.md"), repo.path("topic.md")))
        }
    }

    @Test
    fun aRequestedBaseRefThatDoesNotResolveFails() {
        Repo().use { repo ->
            repo.write("first.md", "One.")
            repo.commit("first")

            val failure =
                expectThrows(GradleException::class.java) {
                    repo.changes().changedFiles("mastr", listOf("master"))
                }

            assertEquals(failure.message, "writingStyleCheckChanges: base ref 'mastr' does not resolve to a git ref.")
        }
    }

    @Test
    fun thePathsStartAtTheTopLevelWhenTheBuildIsInASubdirectory() {
        Repo().use { repo ->
            repo.write("project/guide.md", "One.")
            repo.commit("base")
            repo.write("project/guide.md", "One.", "Two.")
            repo.write("project/untracked.md", "One.")

            val changed = repo.changes(from = "project").changedFiles("", listOf("master"))!!

            assertEquals(changed.paths, setOf(repo.path("project/guide.md"), repo.path("project/untracked.md")))
            assertEquals(changed.addedLines[repo.path("project/guide.md")], setOf(2))
            assertEquals(changed.wholeFiles, setOf(repo.path("project/untracked.md")))
        }
    }

    @Test
    fun aPathWithACharacterOutsideAsciiNamesItsFile() {
        Repo().use { repo ->
            repo.write("café.md", "One.")
            if (!repo.holds("café.md")) {
                throw SkipException("The file system of this JVM cannot name a file café.md")
            }
            repo.commit("base")
            repo.write("café.md", "One.", "Two.")
            repo.write("ação.md", "One.")

            val changed = repo.changes().changedFiles("", listOf("master"))!!

            assertEquals(changed.paths, setOf(repo.path("café.md"), repo.path("ação.md")))
            assertEquals(changed.addedLines[repo.path("café.md")], setOf(2))
            assertEquals(changed.wholeFiles, setOf(repo.path("ação.md")))
        }
    }

    /**
     * Vale reads the working tree, so a committed line must count at its line in the working tree.
     * Here an uncommitted line above it moves it down by one.
     */
    @Test
    fun aCommittedLineCountsAtItsLineInTheWorkingTree() {
        Repo().use { repo ->
            repo.write("guide.md", "One.", "Two.", "Three.")
            repo.commit("base")
            repo.git("checkout", "-q", "-b", "topic")
            repo.write("guide.md", "One.", "Two.", "Three.", "Committed.")
            repo.commit("change")
            repo.write("guide.md", "Uncommitted.", "One.", "Two.", "Three.", "Committed.")

            val changed = repo.changes().changedFiles("", listOf("master"))!!

            val guide = repo.path("guide.md")
            assertEquals(changed.addedLines[guide], setOf(1, 5))
            assertFalse(changed.introduced("$guide:4:1:Rule:old"))
            assertTrue(changed.introduced("$guide:5:1:Rule:committed"))
        }
    }

    /** An added line `++ text` reads `+++ text` in the diff, and is still a line of the file. */
    @Test
    fun anAddedLineThatStartsWithPlusSignsIsNotAFileName() {
        Repo().use { repo ->
            repo.write("guide.md", "One.", "Two.", "Three.", "Four.")
            repo.commit("base")
            repo.git("checkout", "-q", "-b", "topic")
            repo.write("guide.md", "One.", "++ example", "Two.", "Three.", "Four.", "New.")
            repo.commit("change")

            val changed = repo.changes().changedFiles("", listOf("master"))!!

            assertEquals(changed.addedLines, mapOf(repo.path("guide.md") to setOf(2, 6)))
        }
    }

    /** The configuration of the user must not change which lines count, nor where they are. */
    @Test(dataProvider = "diffConfiguration")
    fun theGitConfigurationDoesNotChangeTheAnswer(key: String, value: String) {
        Repo().use { repo ->
            repo.write("project/guide.md", "One.", "Two.", "Three.")
            repo.commit("base")
            repo.write("project/guide.md", "One.", "New.", "Two.", "New too.", "Three.")
            repo.git("config", key, value)

            val changed = repo.changes(from = "project").changedFiles("", listOf("master"))!!

            val guide = repo.path("project/guide.md")
            assertEquals(changed.paths, setOf(guide))
            assertEquals(changed.addedLines, mapOf(guide to setOf(2, 4)))
        }
    }

    @DataProvider(name = "diffConfiguration")
    fun diffConfiguration(): Array<Array<Any>> =
        arrayOf(
            // Joins the two new lines, and the line between them, into one hunk.
            arrayOf("diff.interHunkContext", "1"),
            // Prints the paths relative to the directory git runs in.
            arrayOf("diff.relative", "true"),
            // Prints w/ instead of b/ in front of the path of the working tree.
            arrayOf("diff.mnemonicPrefix", "true"),
        )

    @Test
    fun aRequestedBaseRefWithNoHistoryInCommonFails() {
        Repo().use { repo ->
            repo.write("first.md", "One.")
            repo.commit("first")
            repo.git("checkout", "-q", "--orphan", "unrelated")
            repo.write("other.md", "One.")
            repo.commit("unrelated")
            repo.git("checkout", "-q", "master")

            val failure =
                expectThrows(GradleException::class.java) {
                    repo.changes().changedFiles("unrelated", listOf("master"))
                }

            assertEquals(
                failure.message,
                "writingStyleCheckChanges: base ref 'unrelated' has no history in common with HEAD.",
            )
        }
    }

    @Test
    fun outsideAGitRepositoryTheAnswerIsNull() {
        Repo(init = false).use { repo ->
            assertNull(repo.changes().changedFiles("", listOf("master")))
        }
    }

    /**
     * A throwaway git repository, on the default branch `master`. Git reads neither the global nor
     * the system configuration, so the user's own git configuration stays out of the answers.
     */
    private class Repo(init: Boolean = true) : AutoCloseable {
        private val dir: File = Files.createTempDirectory("git-changes").toFile().canonicalFile

        /** The home directory of git, with an empty global configuration. */
        private val home: File =
            Files.createTempDirectory("git-changes-home").toFile().canonicalFile.also {
                File(it, ".gitconfig").createNewFile()
            }

        init {
            if (init) {
                git("init", "-q")
                git("symbolic-ref", "HEAD", "refs/heads/master")
                git("config", "user.name", "Test")
                git("config", "user.email", "test@example.com")
                git("config", "commit.gpgsign", "false")
                git("config", "core.autocrlf", "false")
                git("config", "core.hooksPath", "no-hooks")
                git("config", "diff.renames", "true")
            }
        }

        /**
         * Runs [command] in [directory] the way [ValeCheck] does: its standard output when it exits
         * with 0, or null otherwise. Git looks for no repository above this one.
         *
         * A git hook sets `GIT_DIR` and `GIT_INDEX_FILE`, and with an absolute `GIT_DIR`, git
         * would work on the repository that runs the tests. So git gets none of the `GIT_`
         * variables of the build.
         */
        fun run(command: List<String>, directory: File = dir): String? {
            val process =
                ProcessBuilder(command)
                    .directory(directory)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .apply {
                        val environment = environment()
                        environment.keys.removeIf { it.startsWith("GIT_") }
                        environment["GIT_CEILING_DIRECTORIES"] = dir.parentFile.absolutePath
                        environment["GIT_CONFIG_NOSYSTEM"] = "1"
                        environment["GIT_CONFIG_GLOBAL"] = File(home, ".gitconfig").absolutePath
                        environment["HOME"] = home.absolutePath
                        environment["XDG_CONFIG_HOME"] = home.absolutePath
                    }
                    .start()
            val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
            return if (process.waitFor() == 0) output else null
        }

        fun git(vararg args: String): String =
            run(listOf("git") + args) ?: throw AssertionError("git ${args.joinToString(" ")} failed in $dir")

        /** Writes [lines] to [relativePath], each line ended with `\n`. */
        fun write(relativePath: String, vararg lines: String) {
            File(dir, relativePath).apply {
                parentFile.mkdirs()
                writeText(lines.joinToString("") { "$it\n" })
            }
        }

        fun commit(message: String) {
            git("add", "-A")
            git("commit", "-q", "--no-verify", "-m", message)
        }

        fun path(relativePath: String): String = File(dir, relativePath).absolutePath

        /** Tells whether the repository has a file with exactly the name [name]. */
        fun holds(name: String): Boolean = dir.list().orEmpty().contains(name)

        /** A [GitChanges] that runs git in [from], a directory of the repository. */
        fun changes(from: String = "."): GitChanges {
            val directory = File(dir, from)
            return GitChanges(
                { command -> run(command, directory) },
                "writingStyleCheckChanges",
                Logging.getLogger(GitChangesTest::class.java),
            )
        }

        override fun close() {
            dir.deleteRecursively()
            home.deleteRecursively()
        }
    }
}
