package buildlogic

import buildlogic.VerifyTestExecution.Outcome
import buildlogic.TestCaseResult
import buildlogic.parseTestCases
import buildlogic.readPlatformDependentExpectations
import org.testng.annotations.Test

/**
 * Tests the rules [problemsIn] applies.
 *
 * These rules decide whether a build passes, and a wrong answer is silent both ways. A real defect
 * is waved through, or a green branch turns red for nothing. The `knownSilent` list already proved
 * the first half: an entry only ever failed the build when the class it names RAN, so two entries
 * whose classes were renamed away sat in the file through a green merge and nobody saw them.
 *
 * So the cases that must be REJECTED come first in each block. An accepted case is the one anybody
 * would write anyway.
 */
class VerifyTestExecutionRulesTest {

    private fun problems(e: Evidence) = problemsIn(e)

    private fun assertNoProblem(e: Evidence) {
        val found = problems(e)
        assert(found.isEmpty()) { "expected no problem, got:\n${found.joinToString("\n")}" }
    }

    private fun assertProblem(e: Evidence, holds: String) {
        val found = problems(e)
        assert(found.any { it.contains(holds) }) {
            "expected a problem holding <$holds>, got:\n${found.joinToString("\n") { "  $it" }}"
        }
    }

    // --- the samples boundary, and the exemption that opens it ------------------------------------

    @Test(description = "a sample that ran with no exemption is a leak")
    fun aSampleThatRanIsReported() {
        assertProblem(
            Evidence(executed = setOf("org.testng.factory.samples.Leaked")),
            "Ran but lives under .samples.",
        )
    }

    @Test(description = "the exemption is what lets a factory-produced sample run")
    fun anExemptSampleMayRun() {
        assertNoProblem(
            Evidence(
                executed = setOf("org.testng.factory.samples.FactoryTest2"),
                byFactory = setOf("org.testng.factory.samples.FactoryTest2"),
            )
        )
    }

    @Test(description = "an exemption the suite also names is the leak it was meant to catch")
    fun anExemptSampleTheSuiteNamesIsReported() {
        assertProblem(
            Evidence(
                declared = setOf("org.testng.factory.samples.FactoryTest2"),
                executed = setOf("org.testng.factory.samples.FactoryTest2"),
                byFactory = setOf("org.testng.factory.samples.FactoryTest2"),
            ),
            "AND named in the suite",
        )
    }

    @Test(description = "a class outside samples needs no exemption, so listing one is a mistake")
    fun anExemptionOutsideSamplesIsReported() {
        assertProblem(
            Evidence(
                executed = setOf("org.testng.factory.FactoryTest"),
                byFactory = setOf("org.testng.factory.FactoryTest"),
            ),
            "but not under .samples.",
        )
    }

    @Test(description = "an exemption that stops running means the factory or the class has gone")
    fun anExemptionThatStoppedRunningIsReported() {
        assertProblem(
            Evidence(byFactory = setOf("org.testng.factory.samples.FactoryTest2")),
            "but no longer running",
        )
    }

    @Test(description = "the exemption covers the class it names, not its neighbours")
    fun anExemptionDoesNotCoverAnotherSample() {
        assertProblem(
            Evidence(
                executed = setOf(
                    "org.testng.factory.samples.FactoryTest2",
                    "org.testng.factory.samples.Leaked",
                ),
                byFactory = setOf("org.testng.factory.samples.FactoryTest2"),
            ),
            "org.testng.factory.samples.Leaked",
        )
    }

    @Test(description = "a name that only starts like an exemption is a different class")
    fun aLongerNameIsNotExempt() {
        assertProblem(
            Evidence(
                executed = setOf("org.testng.factory.samples.FactoryTest22"),
                byFactory = setOf("org.testng.factory.samples.FactoryTest2"),
            ),
            "org.testng.factory.samples.FactoryTest22",
        )
    }

    // --- the known-silent list ---------------------------------------------------------------------

    @Test(description = "a declared class that never ran is the GitHub issue #1362 failure mode")
    fun aDeclaredClassThatNeverRanIsReported() {
        assertProblem(
            Evidence(declared = setOf("test.Parked"), mentioned = setOf("test.Parked")),
            "Named in the suite but never ran",
        )
    }

    @Test(description = "an entry excuses a declared class that does not run")
    fun anEntryExcusesADeclaredClass() {
        assertNoProblem(
            Evidence(
                declared = setOf("test.Parked"),
                mentioned = setOf("test.Parked"),
                silent = setOf("test.Parked"),
            )
        )
    }

    @Test(description = "an entry whose class runs again is stale")
    fun anEntryThatRunsAgainIsReported() {
        assertProblem(
            Evidence(
                declared = setOf("test.Woken"),
                mentioned = setOf("test.Woken"),
                executed = setOf("test.Woken"),
                silent = setOf("test.Woken"),
            ),
            "but running now",
        )
    }

    @Test(description = "an entry no suite file mentions is dead text")
    fun anEntryNoSuiteMentionsIsReported() {
        assertProblem(
            Evidence(
                mentioned = setOf("test.dependent.SomeOtherTest"),
                silent = setOf("test.dependent.MissingGroupTest"),
            ),
            "but no suite file mentions it",
        )
    }

    @Test(description = "a task that cannot see every suite does not judge the shared list")
    fun aPartialViewDoesNotJudgeTheList() {
        // execution-known-silent.txt is shared by the task that verifies testng.xml and the one
        // that verifies testng-memory.xml. The memory task sees one suite, which names none of the
        // entries. Judging the list from that view reports every entry of the other suite as dead.
        assertNoProblem(Evidence(silent = setOf("test.jar.JarTest"), mentioned = null))
    }

    @Test(description = "a commented-out class is still a mention, so its entry stands")
    fun aCommentedOutClassKeepsItsEntry() {
        // declared strips comments; mentioned does not. A parked class appears only in mentioned.
        assertNoProblem(
            Evidence(mentioned = setOf("test.jar.JarTest"), silent = setOf("test.jar.JarTest"))
        )
    }

    // --- the inventory ------------------------------------------------------------------------------

    @Test(description = "a test that stops running fails, however it stopped")
    fun aTestThatStoppedRunningIsReported() {
        assertProblem(
            Evidence(expected = mapOf("test.A#one" to Outcome("PASS", 1))),
            "These tests no longer run",
        )
    }

    @Test(description = "a status change fails, even a change for the better")
    fun aStatusChangeIsReported() {
        assertProblem(
            Evidence(
                ranNow = mapOf("test.A#one" to Outcome("SKIP", 1)),
                expected = mapOf("test.A#one" to Outcome("PASS", 1)),
            ),
            "no longer match their recorded outcome",
        )
    }

    @Test(description = "a junction test must pass on Windows and skip elsewhere")
    fun platformDependentStatusMatchesItsOperatingSystem() {
        val expected = Outcome("PASS@Windows|SKIP@!Windows", 1)
        assert(expected.accepts("PASS", "Windows 11")) { "Windows pass was rejected" }
        assert(!expected.accepts("SKIP", "Windows 11")) { "Windows skip was accepted" }
        assert(expected.accepts("SKIP", "Linux")) { "Linux skip was rejected" }
        assert(!expected.accepts("PASS", "Linux")) { "Linux pass was accepted" }
        assert(expected.accepts("SKIP", "Mac OS X")) { "macOS skip was rejected" }
        assert(!expected.accepts("PASS", "Mac OS X")) { "macOS pass was accepted" }
        assert(!expected.accepts("FAIL", "Windows 11")) { "Windows failure was accepted" }
    }

    @Test(description = "inventory rules compare platform outcomes using the evidence operating system")
    fun inventoryRulesUseTheEvidenceOperatingSystem() {
        val name = "test.A#junction"
        val expected = mapOf(name to Outcome("PASS@Windows|SKIP@!Windows", 1))
        for ((osName, correct, incorrect) in listOf(
            Triple("Windows 11", "PASS", "SKIP"),
            Triple("Linux", "SKIP", "PASS"),
            Triple("Mac OS X", "SKIP", "PASS"),
        )) {
            assertNoProblem(Evidence(expected = expected, ranNow = mapOf(name to Outcome(correct, 1)), osName = osName))
            assertProblem(
                Evidence(expected = expected, ranNow = mapOf(name to Outcome(incorrect, 1)), osName = osName),
                name,
            )
        }
    }

    @Test(description = "inventory regeneration keeps platform-dependent outcomes")
    fun inventoryRegenerationPreservesPlatformExpectation() {
        val name = "test.A#junction"
        val previous = Outcome("PASS@Windows|SKIP@!Windows", 1)
        val regeneratedOnWindows = preservePlatformDependentExpectations(
            mapOf(name to Outcome("PASS", 2)),
            mapOf(name to previous),
            "Windows 11",
        )
        val regeneratedElsewhere = preservePlatformDependentExpectations(
            mapOf(name to Outcome("SKIP", 2)),
            mapOf(name to previous),
            "Linux",
        )
        assert(regeneratedOnWindows[name] == Outcome(previous.status, 2)) {
            "Windows regeneration lost the platform expectation: $regeneratedOnWindows"
        }
        assert(regeneratedElsewhere[name] == Outcome(previous.status, 2)) {
            "non-Windows regeneration lost the platform expectation: $regeneratedElsewhere"
        }
    }

    @Test(description = "regeneration retains platform expectations despite unrelated malformed lines")
    fun platformExpectationsCanBeReadFromAnInventoryBeingRepaired() {
        val name = "test.A#junction"
        val expected = readPlatformDependentExpectations(
            listOf(
                "malformed inventory line",
                "test.B#ordinary\tPASS 1",
                "$name\tPASS@Windows|SKIP@!Windows 1",
            )
        )
        assert(expected == mapOf(name to Outcome("PASS@Windows|SKIP@!Windows", 1))) {
            "read unexpected platform expectations: $expected"
        }
    }

    @Test(description = "regeneration coalesces identical platform expectations")
    fun duplicatePlatformExpectationsCanBeRepaired() {
        val line = "test.A#junction\tPASS@Windows|SKIP@!Windows 1"
        val expectations = readPlatformDependentExpectations(listOf(line, line))
        assert(expectations == mapOf("test.A#junction" to Outcome("PASS@Windows|SKIP@!Windows", 1)))
        assertProblem(
            Evidence(
                expected = expectations,
                ranNow = mapOf("test.A#junction" to Outcome("SKIP", 1)),
                osName = "Windows",
            ),
            "test.A#junction",
        )
    }

    @Test(description = "regeneration refuses conflicting platform expectations")
    fun conflictingPlatformExpectationsCannotBeRepairedSilently() {
        val name = "test.A#junction"
        for (lines in listOf(
            listOf("$name\tPASS@Windows|SKIP@!Windows 1", "$name\tPASS@Windows|SKIP@!Windows 2"),
            listOf("$name\tPASS 1", "$name\tPASS@Windows|SKIP@!Windows 1"),
            listOf("$name\tPASS@Windows|SKIP@!Windows 1", "$name\tSKIP 1"),
        )) {
            assert(runCatching { readPlatformDependentExpectations(lines) }.isFailure) {
                "conflicting expectations were accepted: $lines"
            }
        }
    }

    @Test(description = "regeneration refuses a malformed platform expectation")
    fun malformedPlatformCountCannotEraseTheExpectation() {
        for (count in listOf("0", "no-count", "")) {
            val line = "test.A#junction\tPASS@Windows|SKIP@!Windows $count"
            assert(runCatching { readPlatformDependentExpectations(listOf(line)) }.isFailure) {
                "malformed platform expectation was accepted: $line"
            }
        }
    }

    @Test(description = "inventory regeneration refuses a result contrary to its platform expectation")
    fun inventoryRegenerationRejectsUnexpectedPlatformResult() {
        val name = "test.A#junction"
        val result = runCatching {
            preservePlatformDependentExpectations(
                mapOf(name to Outcome("SKIP", 1)),
                mapOf(name to Outcome("PASS@Windows|SKIP@!Windows", 1)),
                "Windows 11",
            )
        }.exceptionOrNull()
        assert(result is IllegalStateException) {
            "Windows regeneration accepted an unexpected skip: $result"
        }
    }

    @Test(description = "regeneration does not erase a missing platform-dependent expectation")
    fun inventoryRegenerationRejectsMissingPlatformExpectation() {
        val name = "test.A#junction"
        var written = false
        val problems = updateOrFail(
            Evidence(
                expected = mapOf(name to Outcome("PASS@Windows|SKIP@!Windows", 1)),
                updatingInventory = true,
                osName = "Windows 11",
            )
        ) { written = true }
        assert(problems.any { it.contains(name) }) { "missing expectation was not reported: $problems" }
        assert(!written) { "the inventory was rewritten despite the missing expectation" }
    }

    @Test(description = "a lost invocation fails, which is how a dropped data provider row shows")
    fun aLostInvocationIsReported() {
        assertProblem(
            Evidence(
                ranNow = mapOf("test.A#one" to Outcome("PASS", 2)),
                expected = mapOf("test.A#one" to Outcome("PASS", 3)),
            ),
            "no longer match their recorded outcome",
        )
    }

    @Test(description = "a new test is not a defect: it arrives from master as often as a branch")
    fun aNewTestIsAccepted() {
        assertNoProblem(Evidence(ranNow = mapOf("test.New#one" to Outcome("PASS", 1))))
    }

    @Test(description = "an extra invocation is accepted, which the inventory rule states")
    fun anExtraInvocationIsAccepted() {
        assertNoProblem(
            Evidence(
                ranNow = mapOf("test.A#one" to Outcome("PASS", 4)),
                expected = mapOf("test.A#one" to Outcome("PASS", 3)),
            )
        )
    }

    @Test(description = "rewriting the inventory has nothing to compare, so those rules stand down")
    fun rewritingTheInventorySkipsTheComparison() {
        assertNoProblem(
            Evidence(
                expected = mapOf("test.Gone#one" to Outcome("PASS", 1)),
                updatingInventory = true,
            )
        )
    }

    @Test(description = "rewriting the inventory does not stand the samples rule down")
    fun rewritingTheInventoryKeepsTheSamplesRule() {
        assertProblem(
            Evidence(
                executed = setOf("org.testng.factory.samples.Leaked"),
                updatingInventory = true,
            ),
            "Ran but lives under .samples.",
        )
    }

    // --- reading the inventory ----------------------------------------------------------------------
    //
    // A line that does not parse used to be dropped in silence. The entry then looked like a test
    // that never existed, so the rule above could not report its loss. That is the one rule the
    // class doc calls "the one that survives a package migration", switched off by a bad merge or
    // by an editor that turned a tab into spaces.

    @Test(description = "self-closing results are parsed separately from following skipped results")
    fun selfClosingTestResultsKeepTheirOwnStatus() {
        val parsed = parseTestCases(
            """<testsuite>
                |<testcase name="passes" classname="test.A" time="0.1"/>
                |<testcase name="skips" classname="test.A" time="0.0"><skipped/></testcase>
                |</testsuite>""".trimMargin()
        )
        assert(
            parsed == listOf(
                TestCaseResult("passes", "test.A", "PASS"),
                TestCaseResult("skips", "test.A", "SKIP"),
            )
        ) { "parsed the wrong test results: $parsed" }
    }

    private fun refused(vararg lines: String): String {
        try {
            readInventory("execution-inventory.txt", lines.toList())
        } catch (e: Exception) {
            return e.message ?: ""
        }
        throw AssertionError("expected a refusal for ${lines.toList()}")
    }

    @Test(description = "a line with no tab is refused, and the message says which line")
    fun aLineWithNoTabIsRefused() {
        val message = refused("test.A#one\tPASS 1", "test.B#two PASS 1")
        assert(message.contains(":2")) { "expected the line number, got: $message" }
        assert(message.contains("test.B#two")) { "expected the line text, got: $message" }
    }

    @Test(description = "a tab with no count is refused")
    fun aStatusWithNoCountIsRefused() {
        refused("test.A#one\tPASS")
    }

    @Test(description = "a count that is not a number is refused")
    fun aCountThatIsNotANumberIsRefused() {
        refused("test.A#one\tPASS many")
    }

    @Test(description = "extra fields are refused, because the shape is not the one that was written")
    fun extraFieldsAreRefused() {
        refused("test.A#one\tPASS 1 2")
    }

    @Test(description = "an empty outcome is refused")
    fun anEmptyOutcomeIsRefused() {
        refused("test.A#one\t")
    }

    @Test(description = "a well-formed file is read, and blank lines are skipped")
    fun aWellFormedFileIsRead() {
        val read = readInventory(
            "execution-inventory.txt",
            listOf(
                "test.A#one\tPASS 1",
                "test.B#two\tPASS@Windows|SKIP@!Windows 1",
                "",
                "test.C#three\tSKIP 3",
                "   ",
            ),
        )
        assert(
            read ==
                mapOf(
                    "test.A#one" to Outcome("PASS", 1),
                    "test.B#two" to Outcome("PASS@Windows|SKIP@!Windows", 1),
                    "test.C#three" to Outcome("SKIP", 3),
                )
        ) {
            "read the wrong thing: $read"
        }
    }

    @Test(description = "an unqualified platform-dependent status is refused")
    fun anUnqualifiedPassOrSkipStatusIsRefused() {
        refused("test.A#one\tPASS|SKIP 1")
    }

    @Test(description = "a duplicate key is refused, and the message names both lines")
    fun aDuplicateKeyIsRefused() {
        // toMap() kept the last value. A second, lower count for the same test then became the
        // baseline, and a later loss down to that count went unreported.
        val message = refused("test.A#one\tPASS 3", "test.B#two\tPASS 1", "test.A#one\tPASS 1")
        assert(message.contains(":1") && message.contains(":3")) { "expected both lines, got: $message" }
        assert(message.contains("test.A#one")) { "expected the key, got: $message" }
    }

    // --- rewriting the inventory -------------------------------------------------------------------
    //
    // The write used to happen before the rules ran. A run that should fail on the suite, the
    // silent list or the factory list still replaced the baseline, and the next run compared
    // against a file written by a broken build.

    @Test(description = "a failing update leaves the baseline untouched")
    fun aFailingUpdateDoesNotWrite() {
        var written = false
        val problems = updateOrFail(
            Evidence(executed = setOf("org.testng.factory.samples.Leaked"), updatingInventory = true)
        ) { written = true }
        assert(problems.isNotEmpty()) { "expected the leak to be reported" }
        assert(!written) { "the baseline was written by a run that failed" }
    }

    @Test(description = "a clean update writes the baseline")
    fun aCleanUpdateWrites() {
        var written = false
        val problems = updateOrFail(Evidence(updatingInventory = true)) { written = true }
        assert(problems.isEmpty()) { "expected no problem, got: $problems" }
        assert(written) { "a clean update did not write the baseline" }
    }

    // --- what counts as a count ---------------------------------------------------------------------
    //
    // A generated count is always one or more. Each key is created with its first status, and the
    // fork count is the greatest common divisor of every raw size, which divides each of them. So
    // zero or less can only arrive by damage, and it is damage that switches a rule off: a baseline
    // of 0 makes "now.invocations < was.invocations" false for every real count.

    @Test(description = "a count of zero is refused, because it hides every later count")
    fun aZeroCountIsRefused() {
        assert(Outcome.parse("PASS 0") == null) { "PASS 0 was accepted" }
    }

    @Test(description = "a negative count is refused")
    fun aNegativeCountIsRefused() {
        assert(Outcome.parse("PASS -1") == null) { "PASS -1 was accepted" }
    }

    @Test(description = "one is a real count, so it is read")
    fun aCountOfOneIsRead() {
        assert(Outcome.parse("PASS 1") == Outcome("PASS", 1)) { "PASS 1 was not read" }
    }

    @Test(description = "an inventory line with a zero count fails the build")
    fun aZeroCountInTheFileIsRefused() {
        val message = refused("test.A#one\tPASS 0")
        assert(message.contains(":1")) { "expected the line number, got: $message" }
    }

    @Test(description = "the Outcome itself refuses a count below one, whoever builds it")
    fun theOutcomeRefusesACountBelowOne() {
        for (bad in listOf(0, -1)) {
            try {
                Outcome("PASS", bad)
                throw AssertionError("Outcome accepted a count of $bad")
            } catch (expected: IllegalArgumentException) {
                // the point of the test
            }
        }
    }

    // --- the whole set together ---------------------------------------------------------------------

    @Test(description = "the shape this repository is in today passes")
    fun aHealthyRepositoryPasses() {
        assertNoProblem(
            Evidence(
                declared = setOf("org.testng.factory.FactoryTest", "org.testng.factory.ObjectIdTest"),
                mentioned = setOf(
                    "org.testng.factory.FactoryTest",
                    "org.testng.factory.ObjectIdTest",
                    "test.jar.JarTest",
                ),
                executed = setOf("org.testng.factory.ObjectIdTest", "org.testng.factory.samples.FactoryTest2"),
                ranNow = mapOf("org.testng.factory.ObjectIdTest#testId" to Outcome("PASS", 1)),
                expected = mapOf("org.testng.factory.ObjectIdTest#testId" to Outcome("PASS", 1)),
                silent = setOf("org.testng.factory.FactoryTest", "test.jar.JarTest"),
                byFactory = setOf("org.testng.factory.samples.FactoryTest2"),
            )
        )
    }

    @Test(description = "every problem is reported, not just the first")
    fun everyProblemIsReported() {
        val found = problems(
            Evidence(
                declared = setOf("test.Parked"),
                mentioned = setOf("test.Parked"),
                executed = setOf("org.testng.factory.samples.Leaked"),
                silent = setOf("test.Renamed"),
                byFactory = setOf("org.testng.factory.Outside"),
            )
        )
        assert(found.size == 5) { "expected five problems, got ${found.size}:\n${found.joinToString("\n")}" }
    }
}
