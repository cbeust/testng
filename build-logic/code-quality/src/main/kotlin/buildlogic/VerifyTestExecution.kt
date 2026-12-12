package buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Proves that the tests the suite claims to run actually ran.
 *
 * A test in `testng-core` runs only when `testng.xml` names it, so a class nobody registered is
 * compiled, reviewed, and skipped in silence. GitHub issue #1362 sat like that from 2017 until a
 * package move happened to disturb it. Knowing about the failure mode has not been enough to stop
 * it recurring, so the build checks three things instead:
 *
 *  1. every class the suite names produced results;
 *  2. nothing under `.samples.` ran, unless [factoryProduced] says a registered `@Factory` makes
 *     it -- those classes are TestNG input, and several are written to fail, so one running is
 *     both a false failure and a sign the boundary leaked;
 *  3. the set of tests that ran still matches [inventory].
 *
 * The third is the one that survives a package migration. The first two both read the suite file,
 * so neither can see a class that disappeared from the suite *and* the code in the same edit --
 * which is exactly what a mishandled move looks like.
 *
 * Both list files are guarded from rotting as well. An entry of [knownSilent] that no suite file
 * mentions is dead text, and an entry of [factoryProduced] must sit under `.samples.`, must not be
 * named in the suite, and must keep running.
 *
 * The rules themselves are [problemsIn], a pure function over [Evidence]. This class only gathers
 * the evidence, so `VerifyTestExecutionRulesTest` can put each case to the rules directly.
 */
abstract class VerifyTestExecution : DefaultTask() {

    /** The suite that decides what runs. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val suite: RegularFileProperty

    /** `class#method` for every test that ran, one per line. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val inventory: RegularFileProperty

    /** Classes the suite names that are known not to run, with a reason each. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val knownSilent: RegularFileProperty

    /**
     * Classes under `.samples.` that run because a registered `@Factory` creates them.
     *
     * Optional, and absent means no class is exempt. A second task of this type verifies the memory
     * suite, which no factory feeds, and pointing it at the main suite's list would report all three
     * of those classes as having stopped running. Leaving it out is the stricter reading, not the
     * looser one: with no list, every `.samples.` class that runs is reported.
     */
    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val factoryProduced: RegularFileProperty

    /**
     * Every suite file that could name a [knownSilent] entry.
     *
     * Optional, and empty means this task does not police that list. `execution-known-silent.txt` is
     * shared: one task verifies `testng.xml` and another verifies `testng-memory.xml`. An entry is a
     * dead name only when NO suite names it, so a task that sees one suite cannot judge the list --
     * it would report every entry of the other suite as dead. Only the task given the whole view
     * judges it.
     */
    @get:InputFiles
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mentionedIn: ConfigurableFileCollection

    /** Where the test task wrote its JUnit XML. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val results: DirectoryProperty

    /**
     * The root of the Java test source tree.
     *
     * Optional. When present, the task scans source files to find classes whose every {@code @Test}
     * method is excluded by the group filter of the {@code <test>} block that names them. Those
     * classes are classified as filtered, not silent, and the guard says nothing about them.
     */
    @get:InputDirectory
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val testSources: DirectoryProperty

    /** When true, rewrite [inventory] from this run instead of comparing against it. */
    @get:Internal
    abstract val update: Property<Boolean>

    @TaskAction
    fun verify() {
        val (executedClasses, ranNow) = actualExecution()
        val baseline = inventory.get().asFile
        val updating = update.getOrElse(false)

        val evidence = Evidence(
            declared = declaredClasses(),
            mentioned = if (mentionedIn.isEmpty) null else mentionedClasses(),
            executed = executedClasses,
            ranNow = ranNow,
            expected = if (updating) emptyMap() else readInventory(baseline.name, baseline.readLines()),
            silent = knownSilent.entries(),
            byFactory = if (factoryProduced.isPresent) factoryProduced.entries() else emptySet(),
            groupFiltered = groupFilteredClasses(),
            silentFile = knownSilent.get().asFile.name,
            factoryFile = factoryProduced.orNull?.asFile?.name ?: "execution-factory-produced.txt",
            updatingInventory = updating,
        )

        val problems = if (!updating) problemsIn(evidence) else updateOrFail(evidence) {
            // Sorted, so the file has a stable order and its diff is readable. Without this the
            // order follows the filesystem listing and can change between runs on its own.
            baseline.writeText(
                ranNow.entries.sortedBy { it.key }.joinToString("\n", postfix = "\n") { "${it.key}\t${it.value}" }
            )
            logger.lifecycle("Wrote ${ranNow.size} entries to ${baseline.name}. Read the diff before committing it.")
        }
        if (problems.isNotEmpty()) throw GradleException(problems.joinToString("\n\n"))
    }

    /** One entry per line, `#` starts a comment, blank lines are skipped. */
    private fun RegularFileProperty.entries(): Set<String> =
        get().asFile.readLines()
            .map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toSortedSet()

    /**
     * Every class name [mentionedIn] holds, comments included. Used only to tell a live entry from a
     * dead one: a commented-out `<class>` still names a class somebody parked on purpose, while a
     * name no suite file holds at all belongs to nothing.
     */
    private fun mentionedClasses(): Set<String> {
        val found = sortedSetOf<String>()
        mentionedIn.files.filter { it.isFile }.forEach { file ->
            found += CLASS_ENTRY.findAll(file.readText()).map { it.groupValues[1] }
        }
        return found
    }

    /**
     * The suite declares a DOCTYPE on testng.org, so it is read as text rather than letting a
     * parser reach for the network. Comments are stripped first: a commented-out `<class>` is not
     * registered, and matching inside one reports a parked class as silently missing.
     */
    private fun declaredClasses(): Set<String> {
        val found = sortedSetOf<String>()
        val seen = mutableSetOf<java.io.File>()
        fun visit(file: java.io.File) {
            val canonical = file.canonicalFile
            if (!seen.add(canonical) || !canonical.isFile) return
            val text = canonical.readText()
                .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            found += CLASS_ENTRY.findAll(text).map { it.groupValues[1] }
            // A suite pulls in others with <suite-file>. Classes named only in one of those are
            // still part of the run, so they belong under the same check.
            SUITE_FILE.findAll(text).forEach { visit(canonical.parentFile.resolve(it.groupValues[1])) }
        }
        visit(suite.get().asFile)
        return found
    }

    /**
     * Returns every class whose every {@code @Test} method is excluded by the group filter of the
     * {@code <test>} block that declares it.
     *
     * Requires [testSources] to be set. Returns an empty set when the property is absent.
     */
    private fun groupFilteredClasses(): Set<String> {
        val sourcesDir = testSources.orNull?.asFile ?: return emptySet()
        val rootSuite = suite.get().asFile
        if (!rootSuite.isFile) return emptySet()
        return findGroupFilteredClasses(rootSuite, sourcesDir)
    }

    /** Returns the classes that ran, and `class#method` -> [Outcome] for the inventory. */
    private fun actualExecution(): Pair<Set<String>, Map<String, Outcome>> {
        val files = results.get().asFile
            .listFiles { f -> f.name.startsWith("TEST-") && f.extension == "xml" }
            ?: emptyArray()
        if (files.isEmpty()) {
            throw GradleException("No test results in ${results.get()}. Run the whole suite, not a --tests subset.")
        }
        val classes = sortedSetOf<String>()
        val runs = mutableMapOf<String, MutableList<String>>()
        files.forEach { file ->
            TEST_CASE.findAll(file.readText()).forEach { m ->
                // "m[3](arg)" is invocation 3 of method m. The index and the data-provider
                // arguments vary with ordering, so they are folded away -- but the number of
                // invocations is kept, because losing one is a regression worth catching.
                val method = m.groupValues[1].substringBefore('[')
                val cls = m.groupValues[2]
                val body = m.groupValues[4]
                classes += cls
                runs.getOrPut("$cls#$method") { mutableListOf() } += when {
                    body.contains("<failure") || body.contains("<error") -> "FAIL"
                    body.contains("<skipped") -> "SKIP"
                    else -> "PASS"
                }
            }
        }
        // Gradle starts one test fork per two CPUs, and each fork runs the whole suite. So every
        // test runs once per fork, and every raw count is the real count times the fork count.
        // That number changes with the machine: 6 on a 12 CPU laptop, 2 on a CI runner.
        //
        // The fork count is the GCD of all the raw counts, so dividing by it gives the real count
        // on any machine. If the build is ever changed to split classes across forks instead of
        // repeating them, the GCD becomes 1 and this does nothing.
        val forks = runs.values.map { it.size }.reduceOrNull(::gcd) ?: 1
        val inventory = runs.mapValues { (_, statuses) ->
            // Worst status wins: one failure among many invocations is still a failing test.
            val status = when {
                statuses.contains("FAIL") -> "FAIL"
                statuses.all { it == "SKIP" } -> "SKIP"
                else -> "PASS"
            }
            Outcome(status, statuses.size / forks)
        }
        return classes to inventory
    }

    /** What happened to one test method across all of its invocations. */
    data class Outcome(val status: String, val invocations: Int) {
        init {
            // A generated count is always one or more. Each key is created with its first status,
            // and the fork count is the greatest common divisor of every raw size, which divides
            // each of them. So zero or less can only arrive by damage, and this damage switches a
            // rule off rather than tripping it: with a baseline of 0, the invocation comparison
            // `now.invocations < was.invocations` is false for every real count, so a lost
            // data-provider row would go unreported for that test forever.
            require(invocations > 0) { "an outcome runs at least once, got $invocations" }
        }

        override fun toString() = "$status $invocations"

        companion object {
            fun parse(text: String): Outcome? {
                val parts = text.trim().split(Regex("\\s+"))
                if (parts.size != 2) return null
                val invocations = parts[1].toIntOrNull() ?: return null
                return if (invocations > 0) Outcome(parts[0], invocations) else null
            }
        }
    }

    private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

    private companion object {
        val CLASS_ENTRY = Regex("""<class\s+name="([^"]+)"""")
        val SUITE_FILE = Regex("""<suite-file\s+path="([^"]+)"""")
        // Captures the body too, so a <skipped/> or <failure> inside can be seen.
        val TEST_CASE = Regex(
            """<testcase\s+name="([^"]*)"\s+classname="([^"]*)"[^>]*(/>|>(.*?)</testcase>)""",
            RegexOption.DOT_MATCHES_ALL,
        )
        // Matches a full <test> block, after comments are stripped.
        val TEST_BLOCK = Regex("""<test\b[^>]*>.*?</test>""", RegexOption.DOT_MATCHES_ALL)
        // Captures the content of the <groups>...<\/groups> element inside a <test> block.
        val GROUPS_BLOCK = Regex("""<groups\b[^>]*>(.*?)</groups>""", RegexOption.DOT_MATCHES_ALL)
        // Matches <exclude name="groupName"/> inside a <groups><run> block.
        val EXCLUDE_NAME = Regex("""<exclude\s+name="([^"]+)"""")
        // Captures the full body of one @Test annotation (up to the closing parenthesis).
        // Groups are not nested inside @Test(...), so a single [^)]* suffices.
        val TEST_ANNOTATION = Regex("""@Test\b\s*(?:\(([^)]*)\))?""", RegexOption.DOT_MATCHES_ALL)
        // Captures the value of the groups attribute: groups = "g" or groups = {"g1", "g2"}.
        val GROUPS_VALUE = Regex("""groups\s*=\s*(\{[^}]*\}|"[^"]*")""", RegexOption.DOT_MATCHES_ALL)
    }
}

internal fun findGroupFilteredClasses(rootSuiteFile: java.io.File, sourcesDir: java.io.File): Set<String> {
    val blockResults = mutableMapOf<String, MutableList<Boolean>>()
    val seenSuites = mutableSetOf<java.io.File>()

    fun visitSuite(file: java.io.File) {
        val canonical = file.canonicalFile
        if (!seenSuites.add(canonical) || !canonical.isFile) return
        val suiteText = canonical.readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")

        SUITE_FILE.findAll(suiteText).forEach { match ->
            val childPath = match.groupValues[1]
            visitSuite(canonical.parentFile.resolve(childPath))
        }

        val suiteHeaderAndFooter = TEST_BLOCK.replace(suiteText, "")
        val suiteDefines = parseGroupDefinitions(suiteHeaderAndFooter)
        val suiteGroupFilter = parseGroupFilter(suiteHeaderAndFooter, suiteDefines)
        val suiteHasAmbiguity = DEPENDENCIES_TAG.containsMatchIn(suiteHeaderAndFooter) ||
            LISTENERS_TAG.containsMatchIn(suiteHeaderAndFooter)
        val resolveSource: (String) -> String? = { fqcn ->
            val outerName = fqcn.substringBefore('$')
            val file = sourcesDir.resolve(outerName.replace('.', '/') + ".java")
            if (file.isFile) file.readText() else null
        }

        TEST_BLOCK.findAll(suiteText).forEach { testMatch ->
            val blockText = testMatch.value
            val testDefines = suiteDefines + parseGroupDefinitions(blockText)
            val testGroupFilter = parseGroupFilter(blockText, testDefines)
            val combinedFilter = suiteGroupFilter + testGroupFilter
            val blockHasAmbiguity = suiteHasAmbiguity ||
                DEPENDENCIES_TAG.containsMatchIn(blockText) ||
                LISTENERS_TAG.containsMatchIn(blockText) ||
                PACKAGES_TAG.containsMatchIn(blockText)

            val classBlocks = CLASS_BLOCK.findAll(blockText).toList()
            val classesInBlock = classBlocks.map { it.groupValues[1] }.toSet()
            val hierarchySources = if (!combinedFilter.isEmpty && !blockHasAmbiguity) {
                collectBlockHierarchySources(classesInBlock, resolveSource)
            } else {
                null
            }
            val blockIsProvable = hierarchySources != null &&
                !hasAmbiguousSourceAnnotations(hierarchySources.values.flatten())
            val blockDeps = if (blockIsProvable) {
                collectBlockDependencies(hierarchySources!!.values.flatten())
            } else {
                null
            }

            classBlocks.forEach { classMatch ->
                val className = classMatch.groupValues[1]
                val classBodyXml = classMatch.groupValues[2]
                val hasExplicitInclude = INCLUDE_TAG.containsMatchIn(classBodyXml)
                val isFiltered = if (blockDeps != null && !hasExplicitInclude) {
                    val classSources = hierarchySources!![className]!!
                    !hasDependencyClosureRisk(className, classSources, blockDeps) &&
                        isClassGroupFiltered(className, classSources.first(), combinedFilter, resolveSource)
                } else {
                    false
                }
                blockResults.getOrPut(className) { mutableListOf() }.add(isFiltered)
            }
        }
    }

    visitSuite(rootSuiteFile)

    return blockResults.filter { (_, results) -> results.isNotEmpty() && results.all { it } }.keys.toSortedSet()
}

internal data class GroupFilter(
    val includePatterns: List<Regex> = emptyList(),
    val excludePatterns: List<Regex> = emptyList()
) {
    val isEmpty: Boolean get() = includePatterns.isEmpty() && excludePatterns.isEmpty()

    fun isMethodExcluded(effectiveGroups: Set<String>): Boolean {
        if (effectiveGroups.isEmpty()) {
            return includePatterns.isNotEmpty()
        }
        if (excludePatterns.any { pattern -> effectiveGroups.any { pattern.matches(it) } }) {
            return true
        }
        if (includePatterns.isNotEmpty() && !includePatterns.any { pattern -> effectiveGroups.any { pattern.matches(it) } }) {
            return true
        }
        return false
    }

    operator fun plus(other: GroupFilter): GroupFilter =
        GroupFilter(
            includePatterns = this.includePatterns + other.includePatterns,
            excludePatterns = this.excludePatterns + other.excludePatterns
        )
}

internal data class GroupDefinition(
    val includes: List<String> = emptyList(),
    val excludes: List<String> = emptyList(),
)

internal fun parseGroupDefinitions(xmlText: String): Map<String, GroupDefinition> {
    val groupsBlock = GROUPS_BLOCK.find(xmlText)?.groupValues?.get(1) ?: return emptyMap()
    val defines = mutableMapOf<String, GroupDefinition>()
    DEFINE_BLOCK.findAll(groupsBlock).forEach { match ->
        val name = match.groupValues[1]
        val body = match.groupValues[2]
        val includes = INCLUDE_NAME.findAll(body).map { it.groupValues[1] }.toList()
        val excludes = EXCLUDE_NAME.findAll(body).map { it.groupValues[1] }.toList()
        defines[name] = GroupDefinition(includes, excludes)
    }
    return defines
}

internal fun parseGroupFilter(
    xmlText: String,
    inheritedDefines: Map<String, GroupDefinition> = emptyMap(),
): GroupFilter {
    val groupsBlock = GROUPS_BLOCK.find(xmlText)?.groupValues?.get(1) ?: return GroupFilter()
    // Only <run> children are execution filters. <define> blocks name meta-groups, not filters.
    val runBlock = RUN_BLOCK.find(groupsBlock)?.groupValues?.get(1) ?: return GroupFilter()
    val defines = inheritedDefines + parseGroupDefinitions(xmlText)
    val includes = mutableListOf<Regex>()
    val excludes = mutableListOf<Regex>()

    fun expandInclude(name: String, visited: MutableSet<String>) {
        if (!visited.add(name)) return
        // Match GroupsHelper.createGroups(): retain the original group name as well as its members.
        includes += Regex(asRegexp(name))
        val definition = defines[name] ?: return
        definition.includes.forEach { expandInclude(it, visited) }
        definition.excludes.forEach { excludes += Regex(asRegexp(it)) }
    }

    fun expandExclude(name: String, visited: MutableSet<String>) {
        if (!visited.add(name)) return
        excludes += Regex(asRegexp(name))
        val definition = defines[name] ?: return
        definition.includes.forEach { expandExclude(it, visited) }
    }

    INCLUDE_NAME.findAll(runBlock).forEach { expandInclude(it.groupValues[1], mutableSetOf()) }
    EXCLUDE_NAME.findAll(runBlock).forEach { expandExclude(it.groupValues[1], mutableSetOf()) }
    return GroupFilter(includes, excludes)
}

internal fun asRegexp(xmlName: String): String {
    if (xmlName.contains("\\$")) {
        return xmlName
    }
    return xmlName.replace("$", "\\$")
}

internal fun isClassGroupFiltered(
    className: String,
    sourceText: String,
    filter: GroupFilter,
    resolveSource: ((String) -> String?)? = null,
): Boolean {
    val collected = collectMethodEffectiveGroups(className, sourceText, resolveSource, mutableSetOf())
        ?: return false
    val (methodGroupsList, ownClassGroups) = collected
    if (methodGroupsList.isEmpty()) {
        if (ownClassGroups.isNotEmpty()) {
            return filter.isMethodExcluded(ownClassGroups)
        }
        return false
    }
    return methodGroupsList.all { filter.isMethodExcluded(it) }
}

private data class CollectedClassMethods(
    val methodEffectiveGroups: List<Set<String>>,
    val ownClassGroups: Set<String>,
    val hasClassLevelTest: Boolean,
)

private fun collectMethodEffectiveGroups(
    className: String,
    sourceText: String,
    resolveSource: ((String) -> String?)?,
    visited: MutableSet<String>,
): CollectedClassMethods? {
    if (!visited.add(className)) return null
    val cleanSource: String = sourceText
        .replace(Regex("""//.*$""", RegexOption.MULTILINE), "")
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")

    val simpleName = className.substringAfterLast('.').substringAfterLast('$')

    val classHeaderMatch = Regex("""(?s)(@Test\b(?:\([^)]*\))?)\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:public|protected|private|abstract|static|final|\s)*\bclass\s+$simpleName\b""").find(cleanSource)
    val hasClassLevelTest = classHeaderMatch != null
    val classGroups = if (classHeaderMatch != null) extractGroups(classHeaderMatch.groupValues[1]) else emptySet()

    val classIndex = cleanSource.indexOf("class $simpleName")
    if (classIndex == -1) return null
    val openBrace = cleanSource.indexOf('{', classIndex)
    if (openBrace == -1) return null

    val classDeclHeader = cleanSource.substring(classIndex, openBrace)
    val superRaw = EXTENDS_CLAUSE.find(classDeclHeader)?.groupValues?.get(1)
    val inheritedMethods = if (superRaw != null && superRaw != "Object" && superRaw != "java.lang.Object") {
        val resolver = resolveSource ?: return null
        val (superFqcn, superSource) = resolveSuperclassSource(superRaw, className, cleanSource, sourceText, resolver)
            ?: return null
        val superCollected = collectMethodEffectiveGroups(superFqcn, superSource, resolver, visited)
            ?: return null
        // Conservatively refuse to exempt if any superclass has class-level @Test, since
        // unannotated public methods on that superclass become test methods in TestNG.
        if (superCollected.hasClassLevelTest) return null
        superCollected.methodEffectiveGroups
    } else {
        emptyList()
    }

    var braceCount = 1
    var curr = openBrace + 1
    val len = cleanSource.length
    while (curr < len && braceCount > 0) {
        val c = cleanSource[curr]
        if (c == '{') braceCount++
        else if (c == '}') braceCount--
        curr++
    }
    val classBody = cleanSource.substring(openBrace + 1, if (braceCount == 0) curr - 1 else len)
    val directBody = stripNestedClasses(classBody)

    val ownMethods = TEST_ANNOTATION.findAll(directBody).toList().map { match ->
        if (NON_LITERAL_GROUP_ATTR.containsMatchIn(match.value)) return null
        val inheritGroups = !INHERIT_GROUPS_FALSE.containsMatchIn(match.value)
        val methodGroups = extractGroups(match.value)
        if (inheritGroups) classGroups + methodGroups else methodGroups
    }
    if (classHeaderMatch != null && NON_LITERAL_GROUP_ATTR.containsMatchIn(classHeaderMatch.groupValues[1])) {
        return null
    }

    return CollectedClassMethods(ownMethods + inheritedMethods, classGroups, hasClassLevelTest)
}

private fun resolveSuperclassSource(
    superRaw: String,
    currentClassName: String,
    cleanSource: String,
    rawSource: String,
    resolveSource: (String) -> String?,
): Pair<String, String>? {
    if (superRaw.contains('.')) {
        resolveSource(superRaw)?.let { return superRaw to it }
    }
    val pkg = PACKAGE_DECL.find(cleanSource)?.groupValues?.get(1)
        ?: currentClassName.substringBeforeLast('.', "")
    // Explicit import match
    IMPORT_DECL.findAll(cleanSource).forEach { match ->
        val imported = match.groupValues[1]
        if (!imported.endsWith(".*") && imported.substringAfterLast('.') == superRaw) {
            resolveSource(imported)?.let { return imported to it }
        }
    }
    // Nested class in the same outer source file
    if (Regex("""\bclass\s+$superRaw\b""").containsMatchIn(cleanSource)) {
        val outer = currentClassName.substringBefore('$')
        return "$outer$$superRaw" to rawSource
    }
    // Same package
    if (pkg.isNotEmpty()) {
        val samePkg = "$pkg.$superRaw"
        resolveSource(samePkg)?.let { return samePkg to it }
    }
    // Wildcard imports
    IMPORT_DECL.findAll(cleanSource).forEach { match ->
        val imported = match.groupValues[1]
        if (imported.endsWith(".*")) {
            val candidate = imported.removeSuffix("*") + superRaw
            resolveSource(candidate)?.let { return candidate to it }
        }
    }
    return null
}

private fun stripNestedClasses(body: String): String {
    val result = StringBuilder()
    var i = 0
    val len = body.length
    // Match only class/enum/interface that appear as direct members, i.e. not inside a method body.
    // The regex anchors on the keyword; preceding annotations are trimmed from the result buffer.
    val classDeclRegex = Regex("""\b(?:class|enum|interface)\s+\w+""")
    // Pattern that matches a single annotation or Java access modifier token from the right end of
    // a string.  Used to walk backwards and drop the full nested-class prefix from the outer body.
    val prefixRegex = Regex("""(?:@\w+(?:\s*\([^)]*\))?\s*|(?:public|protected|private|static|abstract|final|strictfp)\s+)+$""")

    while (i < len) {
        val match = classDeclRegex.find(body, i)
        if (match == null) {
            result.append(body.substring(i))
            break
        }
        // Append everything from i to the class keyword start, then strip any trailing annotations
        // or modifiers that belong to the nested declaration rather than the outer class body.
        val textBefore = body.substring(i, match.range.first)
        val stripped = textBefore.replace(prefixRegex, "")
        result.append(stripped)

        val openBrace = body.indexOf('{', match.range.last)
        if (openBrace == -1) {
            result.append(body.substring(match.range.first))
            break
        }
        var braceCount = 1
        var curr = openBrace + 1
        while (curr < len && braceCount > 0) {
            val c = body[curr]
            if (c == '{') braceCount++
            else if (c == '}') braceCount--
            curr++
        }
        i = curr
    }
    return result.toString()
}

private fun extractGroups(annotationStr: String?): Set<String> {
    if (annotationStr == null) return emptySet()
    val groupsValue = GROUPS_VALUE.find(annotationStr)?.groupValues?.get(1) ?: return emptySet()
    return QUOTED_STRING.findAll(groupsValue).map { it.groupValues[1] }.toSet()
}

private data class BlockDependencies(
    val dependedGroupPatterns: List<Regex>,
    val dependedMethods: Set<String>,
)

private fun stripJavaComments(source: String): String =
    source
        .replace(Regex("""//.*$""", RegexOption.MULTILINE), "")
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")

/**
 * Resolves the source and complete superclass chain for every class declared in a `<test>` block.
 * Returns null if any class or superclass source cannot be resolved, so the block is not exempted.
 */
private fun collectBlockHierarchySources(
    classesInBlock: Set<String>,
    resolveSource: (String) -> String?,
): Map<String, List<String>>? {
    val result = mutableMapOf<String, List<String>>()
    for (className in classesInBlock) {
        val chain = mutableListOf<String>()
        val visited = mutableSetOf<String>()
        var currentName = className
        var currentSource = resolveSource(currentName) ?: return null
        while (true) {
            if (!visited.add(currentName)) return null
            chain += currentSource
            val clean = stripJavaComments(currentSource)
            val simpleName = currentName.substringAfterLast('.').substringAfterLast('$')
            val classIndex = clean.indexOf("class $simpleName")
            if (classIndex == -1) return null
            val openBrace = clean.indexOf('{', classIndex)
            if (openBrace == -1) return null
            val header = clean.substring(classIndex, openBrace)
            val superRaw = EXTENDS_CLAUSE.find(header)?.groupValues?.get(1) ?: break
            if (superRaw == "Object" || superRaw == "java.lang.Object") break
            val (superFqcn, superSource) = resolveSuperclassSource(superRaw, currentName, clean, currentSource, resolveSource)
                ?: return null
            currentName = superFqcn
            currentSource = superSource
        }
        result[className] = chain
    }
    return result
}

private fun hasAmbiguousSourceAnnotations(sources: Collection<String>): Boolean {
    return sources.any { raw ->
        val clean = stripJavaComments(raw)
        if (LISTENERS_ANNOTATION.containsMatchIn(clean)) return@any true
        TEST_ANNOTATION.findAll(clean).any { NON_LITERAL_GROUP_ATTR.containsMatchIn(it.value) }
    }
}

private fun collectBlockDependencies(sources: Collection<String>): BlockDependencies {
    val groupPatterns = mutableListOf<Regex>()
    val methods = mutableSetOf<String>()
    sources.forEach { raw ->
        val clean = stripJavaComments(raw)
        DEPENDS_ON_GROUPS.findAll(clean).forEach { m ->
            QUOTED_STRING.findAll(m.groupValues[1]).forEach { q ->
                groupPatterns += Regex(asRegexp(q.groupValues[1]))
            }
        }
        DEPENDS_ON_METHODS.findAll(clean).forEach { m ->
            QUOTED_STRING.findAll(m.groupValues[1]).forEach { q ->
                methods += q.groupValues[1]
            }
        }
    }
    return BlockDependencies(groupPatterns, methods)
}

private fun hasDependencyClosureRisk(
    className: String,
    classHierarchySources: List<String>,
    blockDeps: BlockDependencies,
): Boolean {
    val cleanHierarchy = classHierarchySources.map(::stripJavaComments)
    // If this class or any superclass declares dependencies, conservatively decline exemption.
    if (cleanHierarchy.any { DEPENDS_ON_GROUPS.containsMatchIn(it) || DEPENDS_ON_METHODS.containsMatchIn(it) }) {
        return true
    }
    val outerName = className.substringBefore('$')
    val methodTargetsThisClass = blockDeps.dependedMethods.any { dep ->
        dep.contains('.') && (dep.startsWith("$className.") || dep.startsWith("$outerName.") || dep.contains('*'))
    }
    if (methodTargetsThisClass) return true

    if (blockDeps.dependedGroupPatterns.isNotEmpty()) {
        val ownGroups = cleanHierarchy.flatMap { clean ->
            TEST_ANNOTATION.findAll(clean).flatMap { extractGroups(it.value) }
        }.toSet()
        if (blockDeps.dependedGroupPatterns.any { pattern -> ownGroups.any { pattern.matches(it) } }) {
            return true
        }
    }
    return false
}

private val SUITE_FILE = Regex("""<suite-file\s+path="([^"]+)"""")
private val CLASS_ENTRY = Regex("""<class\s+name="([^"]+)"""")
private val CLASS_BLOCK = Regex("""<class\s+name="([^"]+)"(?:\s*/>|\s*>(.*?)</class>)""", RegexOption.DOT_MATCHES_ALL)
private val DEPENDENCIES_TAG = Regex("""<dependencies\b""")
private val LISTENERS_TAG = Regex("""<listeners\b""")
private val PACKAGES_TAG = Regex("""<packages\b""")
private val INCLUDE_TAG = Regex("""<include\b""")
private val LISTENERS_ANNOTATION = Regex("""@Listeners\b""")
private val NON_LITERAL_GROUP_ATTR = Regex(
    """\b(?:groups|dependsOnGroups|dependsOnMethods)\s*=\s*(?!\s*(?:"[^"]*"|\{\s*(?:"[^"]*"(?:\s*,\s*"[^"]*")*\s*,?\s*)?\}))""",
    RegexOption.DOT_MATCHES_ALL,
)
private val DEPENDS_ON_GROUPS = Regex("""dependsOnGroups\s*=\s*(\{[^}]*\}|"[^"]*")""", RegexOption.DOT_MATCHES_ALL)
private val DEPENDS_ON_METHODS = Regex("""dependsOnMethods\s*=\s*(\{[^}]*\}|"[^"]*")""", RegexOption.DOT_MATCHES_ALL)
private val TEST_BLOCK = Regex("""<test\b[^>]*>.*?</test>""", RegexOption.DOT_MATCHES_ALL)
private val GROUPS_BLOCK = Regex("""<groups\b[^>]*>(.*?)</groups>""", RegexOption.DOT_MATCHES_ALL)
// Captures content inside <run>...</run>, so <define> meta-group members are excluded.
private val RUN_BLOCK = Regex("""<run\b[^>]*>(.*?)</run>""", RegexOption.DOT_MATCHES_ALL)
private val DEFINE_BLOCK = Regex("""<define\s+name="([^"]+)"\s*>(.*?)</define>""", RegexOption.DOT_MATCHES_ALL)
private val INCLUDE_NAME = Regex("""<include\s+name="([^"]+)"""")
private val EXCLUDE_NAME = Regex("""<exclude\s+name="([^"]+)"""")
private val TEST_ANNOTATION = Regex("""@Test\b\s*(?:\(([^)]*)\))?""", RegexOption.DOT_MATCHES_ALL)
private val GROUPS_VALUE = Regex("""groups\s*=\s*(\{[^}]*\}|"[^"]*")""", RegexOption.DOT_MATCHES_ALL)
private val QUOTED_STRING = Regex(""""([^"]+)"""")
private val INHERIT_GROUPS_FALSE = Regex("""inheritGroups\s*=\s*false""")
private val EXTENDS_CLAUSE = Regex("""\bextends\s+([\w.$]+)""")
private val PACKAGE_DECL = Regex("""^\s*package\s+([\w.]+)\s*;""", RegexOption.MULTILINE)
private val IMPORT_DECL = Regex("""^\s*import\s+(?!static\s)([\w.*]+)\s*;""", RegexOption.MULTILINE)


/**
 * Everything the rules read, with no Gradle types in it.
 *
 * The rules decide whether a build passes, and a wrong answer is silent either way: a real defect
 * waved through, or a green branch turned red for nothing. So they live here, apart from the task,
 * where `VerifyTestExecutionRulesTest` can put each case to them directly.
 */
internal data class Evidence(
    /** Classes `testng.xml` names outside a comment. These must run. */
    val declared: Set<String> = emptySet(),
    /**
     * Classes any suite file names, comments included, or null when this task cannot see every
     * suite. Null means it does not judge the known-silent list.
     */
    val mentioned: Set<String>? = null,
    /** Classes that produced results in this run. */
    val executed: Set<String> = emptySet(),
    /** `class#method` to what happened, from this run. */
    val ranNow: Map<String, VerifyTestExecution.Outcome> = emptyMap(),
    /** `class#method` to what the inventory records. Empty while the inventory is being rewritten. */
    val expected: Map<String, VerifyTestExecution.Outcome> = emptyMap(),
    /** Entries of the known-silent list. */
    val silent: Set<String> = emptySet(),
    /** Entries of the factory-produced list. */
    val byFactory: Set<String> = emptySet(),
    /**
     * Classes whose every {@code @Test} method is excluded by the group filter of the
     * {@code <test>} block that names them.
     *
     * These classes are silent by design. The guard does not report them as missing, because the
     * suite excludes their tests on purpose rather than ignoring them by accident.
     */
    val groupFiltered: Set<String> = emptySet(),
    val silentFile: String = "execution-known-silent.txt",
    val factoryFile: String = "execution-factory-produced.txt",
    /** True while the inventory is being rewritten, so the inventory rules have nothing to compare. */
    val updatingInventory: Boolean = false,
)

/**
 * Reads the inventory. Every non-blank line must be `class#method`, a tab, then a status and a count.
 *
 * A line that does not parse is refused, not skipped. Skipping one made the entry look like a test
 * that had never existed, so the rule that reports a lost test could not report it -- and that rule
 * is the only one that survives a package move. A bad merge, or an editor that turns a tab into
 * spaces, would have switched it off in silence.
 */
internal fun readInventory(name: String, lines: List<String>): Map<String, VerifyTestExecution.Outcome> =
    lines.mapIndexedNotNull { index, line ->
        if (line.isBlank()) return@mapIndexedNotNull null
        val outcome = VerifyTestExecution.Outcome.parse(line.substringAfter('\t', ""))
            ?: throw GradleException(
                "Malformed entry at $name:${index + 1}: <$line>\n" +
                    "  Each line is class#method, a tab, then a status and a count, as in\n" +
                    "  org.testng.memory.MemoryLeakTestNg#testMemoryLeak\tPASS 1\n" +
                    "  Rebuild the file with -PupdateExecutionInventory if it was damaged."
            )
        line.substringBefore('\t') to (index + 1 to outcome)
    }.let { entries ->
        // A duplicate key is refused, not resolved. toMap() kept the last value, so a second,
        // lower count for one test quietly became its baseline and hid a later loss to that count.
        val firstLine = mutableMapOf<String, Int>()
        entries.associate { (key, numbered) ->
            val (lineNumber, outcome) = numbered
            firstLine.putIfAbsent(key, lineNumber)?.let { earlier ->
                throw GradleException(
                    "Duplicate entry for $key at $name:$earlier and $name:$lineNumber.\n" +
                        "  Each test appears once. Rebuild the file with -PupdateExecutionInventory."
                )
            }
            key to outcome
        }
    }

/**
 * Rewrites the inventory only when nothing else is wrong.
 *
 * The rules run first and [write] runs only if they find nothing. A run that fails on the suite,
 * the silent list or the factory list must not replace the baseline, or the next run would compare
 * against a file that a broken build wrote. Returns the problems, so the caller still fails on them.
 */
internal fun updateOrFail(e: Evidence, write: () -> Unit): List<String> {
    val problems = problemsIn(e)
    if (problems.isEmpty()) write()
    return problems
}

/** Every problem the evidence holds, one message each. Empty means the build passes. */
internal fun problemsIn(e: Evidence): List<String> {
    val problems = mutableListOf<String>()

    // A class is allowed to produce no results when it is in the known-silent list, or when every
    // one of its @Test methods belongs to a group the owning <test> block excludes on purpose.
    val neverRan = e.declared - e.executed - e.silent - e.groupFiltered
    if (neverRan.isNotEmpty()) {
        problems += "Named in the suite but never ran -- compiled, and invisible:\n  " +
            neverRan.joinToString("\n  ") +
            "\n  Register it so it runs, or add it to ${e.silentFile} with a reason."
    }

    val staleEntries = e.silent intersect e.executed
    if (staleEntries.isNotEmpty()) {
        problems += "Listed in ${e.silentFile} but running now. Delete these entries:\n  " +
            staleEntries.joinToString("\n  ")
    }

    // An entry only ever failed the build when the class it names RAN. So an entry whose class was
    // renamed away matched nothing and was invisible. Two survived a package move and a green
    // merge that way. Comments count as a mention: a commented-out <class> is a decision somebody
    // made, not a dead name.
    if (e.mentioned != null) {
        val forgotten = e.silent - e.mentioned
        if (forgotten.isNotEmpty()) {
            problems += "Listed in ${e.silentFile} but no suite file mentions it:\n  " +
                forgotten.joinToString("\n  ") +
                "\n  The class was renamed or deleted, so the entry guards nothing. Delete it."
        }
    }

    // An entry in the factory list says "a registered @Factory creates this sample". Two halves of
    // that are free to check, and without them one line in the file turns the samples rule off.
    val notASample = e.byFactory.filterNot { it.contains(".samples.") }
    if (notASample.isNotEmpty()) {
        problems += "Listed in ${e.factoryFile} but not under .samples.:\n  " +
            notASample.joinToString("\n  ") +
            "\n  This list exempts samples. A class outside .samples. needs no exemption."
    }
    // A sample a factory produces is never named in the suite. One that is named is a root test
    // under .samples. -- the leak the samples rule exists to catch, endorsed by the exemption.
    val exemptAndDeclared = e.byFactory intersect e.declared
    if (exemptAndDeclared.isNotEmpty()) {
        problems += "Listed in ${e.factoryFile} AND named in the suite:\n  " +
            exemptAndDeclared.joinToString("\n  ") +
            "\n  The suite runs it as a root test, so no @Factory is what makes it run."
    }

    val samplesThatRan = e.executed.filter { it.contains(".samples.") } - e.byFactory
    if (samplesThatRan.isNotEmpty()) {
        problems += "Ran but lives under .samples. -- these are TestNG input:\n  " +
            samplesThatRan.joinToString("\n  ") +
            "\n  Move it out of .samples., or add it to ${e.factoryFile} " +
            "if a registered @Factory creates it."
    }

    // An entry that stops running is as wrong as one that should not run. The factory that fed it
    // has gone, or the class has, and the list would go on claiming otherwise.
    val silentFactoryEntries = e.byFactory - e.executed
    if (silentFactoryEntries.isNotEmpty()) {
        problems += "Listed in ${e.factoryFile} but no longer running:\n  " +
            silentFactoryEntries.joinToString("\n  ") +
            "\n  The @Factory that created it is gone, or the class is."
    }

    if (e.updatingInventory) return problems

    // Only losses and regressions fail. A test that is new here is not a defect: it arrives from
    // master as often as from a branch, it is visible in the diff either way, and failing on it
    // would make every pull request red the moment master gained a test.
    val gone = e.expected.keys - e.ranNow.keys
    // Any status change is flagged, not only a worsening one: a skip that starts passing is good
    // news, but it still means the recorded outcome is stale.
    val changed = e.expected.filter { (name, was) ->
        val now = e.ranNow[name] ?: return@filter false
        now.status != was.status || now.invocations < was.invocations
    }

    if (gone.isNotEmpty()) {
        problems += "These tests no longer run:\n  " + gone.sorted().joinToString("\n  ") +
            "\n  A move that drops a class from both the suite and the code looks exactly like this."
    }
    if (changed.isNotEmpty()) {
        problems += "These tests no longer match their recorded outcome:\n" +
            changed.entries.sortedBy { it.key }.joinToString("\n") { (name, was) ->
                "  $name: was ${was}, now ${e.ranNow[name]}"
            } +
            "\n  If that is intended, rerun with -PupdateExecutionInventory and commit the diff."
    }
    return problems
}
