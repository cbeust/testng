package buildlogic

import java.io.File
import java.util.jar.JarFile
import javax.xml.parsers.DocumentBuilderFactory
import me.champeau.gradle.japicmp.JapicmpTask
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Task
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Configures what the API compatibility gate compares and when it fails, independently of which
 * jars it compares: the caller wires `oldArchives`/`oldClasspath` and `newArchives`/`newClasspath`.
 *
 * Kept apart from the `:testng` wiring (merged jar, baseline resolution, build parameters) so a
 * fixture build can apply the exact same gate to two jars of its own.
 *
 * - `protected` members count: TestNG's base classes and listeners are meant to be subclassed.
 * - Missing classes are never ignored, so an incomplete classpath fails instead of passing.
 * - `onlyModified` drops unchanged classes and members only; new, removed and modified ones all
 *   stay in the report, so additions to the API remain visible. (`onlyBinaryIncompatibleModified`
 *   would drop the additions and every source-only break.)
 * - The stock reports flag binary and source compatibility per class, but list neither kind on
 *   its own, so a summary listing each is added to `report.md` and `index.html`.
 * - When [blocking], a binary or a source incompatibility fails the task. The gate fails after the
 *   summary is written, not inside the plugin's worker, so a red build still has the full report.
 *
 * @param blocking whether an incompatibility fails the task (false: report only).
 * @param packages packages to compare, each matched exactly (the plugin does not descend into
 *   sub-packages); empty compares every class. Classes outside them must still be on the
 *   classpaths, since japicmp loads them when an included class extends or uses them.
 * @param reportDirectory where `index.html`, `report.md` and `report.xml` are written.
 * @param osgiExportedPackages packages exported through OSGi `Export-Package`; when given, each
 *   summary row says whether its class's package is one of them. Null leaves the column out.
 * @param acceptedClassChanges class-level changes that the gate accepts, as the class name mapped
 *   to the japicmp change type, for example `CLASS_NOW_NOT_EXTENDABLE`. The gate still checks the
 *   members of these classes, and every other change on the class itself. A `classExcludes` entry
 *   would take the whole class out of the comparison.
 */
fun JapicmpTask.configureApiCompatibilityGate(
    blocking: Boolean,
    packages: Provider<List<String>>,
    reportDirectory: Provider<Directory>,
    osgiExportedPackages: Provider<List<String>>? = null,
    acceptedClassChanges: Map<String, String> = emptyMap(),
) {
    accessModifier.set("protected")
    ignoreMissingClasses.set(false)
    includeSynthetic.set(false)
    onlyModified.set(true)
    onlyBinaryIncompatibleModified.set(false)
    packageIncludes.set(packages)

    // Never inside the worker: it would fail before the summary below exists.
    failOnModification.set(false)
    failOnSourceIncompatibility.set(false)
    // The summary action is not an input of the task by itself, so a cached report-only run must
    // not satisfy a blocking one.
    inputs.property("failOnIncompatibility", blocking)
    inputs.property("acceptedClassChanges", acceptedClassChanges)

    htmlOutputFile.set(reportDirectory.map { it.file("index.html") })
    mdOutputFile.set(reportDirectory.map { it.file("report.md") })
    xmlOutputFile.set(reportDirectory.map { it.file("report.xml") })

    doLast(
        "summarise and gate API incompatibilities",
        ApiCompatibilitySummary(
            xmlOutputFile, mdOutputFile, htmlOutputFile, blocking, osgiExportedPackages, acceptedClassChanges,
        ),
    )
}

/**
 * The packages a jar lists in its OSGi `Export-Package` header, without their attributes.
 *
 * A comma inside a quoted value, such as `uses:="a,b"`, does not separate two packages.
 */
fun exportedPackages(jar: File): List<String> =
    JarFile(jar).use { it.manifest?.mainAttributes?.getValue("Export-Package") }
        .orEmpty()
        .split(COMMA_OUTSIDE_QUOTES)
        .map { it.substringBefore(";").trim() }
        .filter(String::isNotEmpty)

// A comma followed by an even number of quotes up to the end of the header.
private val COMMA_OUTSIDE_QUOTES = Regex(""",(?=(?:[^"]*"[^"]*")*[^"]*$)""")

/** One compatibility change japicmp found, on [element] of [className]. */
data class ApiIncompatibility(
    val className: String,
    val element: String,
    val change: String,
    val binaryCompatible: Boolean,
    val sourceCompatible: Boolean,
)

/** Every incompatible change of a japicmp XML report, in report order. */
fun readApiIncompatibilities(xmlReport: File): List<ApiIncompatibility> {
    val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlReport)
    val changes = document.getElementsByTagName("compatibilityChange")
    return (0 until changes.length)
        .map { changes.item(it) as Element }
        .filter { it.getAttribute("binaryCompatible") == "false" || it.getAttribute("sourceCompatible") == "false" }
        .map { change ->
            val owner = generateSequence(change.parentNode) { it.parentNode }
                .filterIsInstance<Element>()
                .first { it.tagName in OWNERS }
            val type = generateSequence<Node>(owner) { it.parentNode }
                .filterIsInstance<Element>()
                .first { it.tagName == "class" }
            ApiIncompatibility(
                className = type.getAttribute("fullyQualifiedName"),
                element = owner.describe(),
                change = change.getAttribute("type"),
                binaryCompatible = change.getAttribute("binaryCompatible") != "false",
                sourceCompatible = change.getAttribute("sourceCompatible") != "false",
            )
        }
}

/** Whether a japicmp XML report lists any class, that is, with `onlyModified`, any changed class. */
fun hasChangedClasses(xmlReport: File): Boolean =
    DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlReport)
        .getElementsByTagName("class").length > 0

private val OWNERS = setOf("class", "constructor", "method", "field", "superclass", "interface", "annotation")

private fun Element.describe(): String = when (tagName) {
    "class" -> "class"
    "method", "constructor" -> {
        val parameters = getElementsByTagName("parameter")
        val types = (0 until parameters.length)
            .map { parameters.item(it) as Element }
            .filter { it.parentNode.parentNode == this }
            .joinToString(", ") { it.getAttribute("type") }
        "$tagName ${getAttribute("name")}($types)"
    }
    "field" -> "field ${getAttribute("name")}"
    "superclass" -> "superclass ${getAttribute("superclassOld")} -> ${getAttribute("superclassNew")}"
    "interface" -> "interface ${getAttribute("fullyQualifiedName")}"
    else -> "annotation ${getAttribute("fullyQualifiedName")}"
}

/**
 * The binary and source sections, as Markdown.
 *
 * @param osgiExportedPackages when given, each row says whether its class's package is one of
 *   them, in an `OSGi-exported` column; when null, the column is left out.
 */
fun apiIncompatibilitySummaryMarkdown(
    incompatibilities: List<ApiIncompatibility>,
    osgiExportedPackages: List<String>? = null,
): String = buildString {
    val osgi = osgiExportedPackages?.toSet()
    for ((title, selected) in sections(incompatibilities)) {
        append("## $title (${selected.size})\n\n")
        if (selected.isEmpty()) {
            append("None.\n\n")
            continue
        }
        append("| Type | Element | Change |")
        append(if (osgi == null) "\n" else " OSGi-exported |\n")
        append("|------|---------|--------|")
        append(if (osgi == null) "\n" else "---------------|\n")
        for (it in selected) {
            append("| `${it.className}` | `${it.element}` | ${it.change} |")
            append(if (osgi == null) "\n" else " ${it.exportedFlag(osgi)} |\n")
        }
        append("\n")
    }
}

/**
 * The binary and source sections, as HTML.
 *
 * @param osgiExportedPackages as for [apiIncompatibilitySummaryMarkdown].
 */
fun apiIncompatibilitySummaryHtml(
    incompatibilities: List<ApiIncompatibility>,
    osgiExportedPackages: List<String>? = null,
): String = buildString {
    val osgi = osgiExportedPackages?.toSet()
    append("<div class=\"incompatibility-summary\">\n")
    for ((title, selected) in sections(incompatibilities)) {
        append("<h2>${title.escapeHtml()} (${selected.size})</h2>\n")
        if (selected.isEmpty()) {
            append("<p>None.</p>\n")
            continue
        }
        append("<table>\n<tr><th>Type</th><th>Element</th><th>Change</th>")
        append(if (osgi == null) "</tr>\n" else "<th>OSGi-exported</th></tr>\n")
        for (it in selected) {
            append("<tr><td><code>${it.className.escapeHtml()}</code></td>")
            append("<td><code>${it.element.escapeHtml()}</code></td><td>${it.change.escapeHtml()}</td>")
            append(if (osgi == null) "</tr>\n" else "<td>${it.exportedFlag(osgi)}</td></tr>\n")
        }
        append("</table>\n")
    }
    append("</div>\n")
}

/** `yes` when this class's package (nested classes included, `$` separated) is exported, else `no`. */
private fun ApiIncompatibility.exportedFlag(exported: Set<String>) =
    if (className.substringBeforeLast('.', "") in exported) "yes" else "no"

private fun sections(incompatibilities: List<ApiIncompatibility>) = listOf(
    "Binary incompatibilities" to incompatibilities.filter { !it.binaryCompatible },
    "Source incompatibilities" to incompatibilities.filter { !it.sourceCompatible },
)

private fun String.escapeHtml() =
    replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/**
 * Adds the binary and source sections to the stock Markdown and HTML reports, then fails when
 * [blocking] and any incompatibility is left. A class rather than a lambda, so the task stays
 * cacheable.
 */
class ApiCompatibilitySummary(
    private val xmlReport: Provider<RegularFile>,
    private val markdownReport: Provider<RegularFile>,
    private val htmlReport: Provider<RegularFile>,
    private val blocking: Boolean,
    private val osgiExportedPackages: Provider<List<String>>? = null,
    private val acceptedClassChanges: Map<String, String> = emptyMap(),
) : Action<Task> {
    override fun execute(task: Task) {
        val xml = xmlReport.get().asFile
        val incompatibilities = readApiIncompatibilities(xml).filterNot {
            it.element == "class" && acceptedClassChanges[it.className] == it.change
        }
        val osgi = osgiExportedPackages?.get()
        // With onlyModified, the stock reports write no results nor table of contents when no
        // class changed; the summary then goes before their footer.
        val unchanged = !hasChangedClasses(xml)

        val markdown = markdownReport.get().asFile
        markdown.writeText(
            markdown.readText().insertBefore(
                "\n## Results",
                "\n___\n".takeIf { unchanged },
                "\n" + apiIncompatibilitySummaryMarkdown(incompatibilities, osgi),
            )
        )
        val html = htmlReport.get().asFile
        html.writeText(
            html.readText().insertBefore(
                "<div class=\"toc\"",
                "</body>".takeIf { unchanged },
                apiIncompatibilitySummaryHtml(incompatibilities, osgi),
            )
        )

        val binary = incompatibilities.count { !it.binaryCompatible }
        val source = incompatibilities.count { !it.sourceCompatible }
        if (binary + source == 0) {
            return
        }
        val message = "$binary binary and $source source incompatibilities, see ${markdown.toURI()}"
        if (blocking) {
            throw GradleException("API compatibility check failed: $message")
        }
        task.logger.warn("API compatibility (report only): $message")
    }

    /**
     * Inserts [text] before the first [anchor], or before the last [fallback] when [anchor] is
     * missing and a fallback is given. Fails rather than drop the section when the stock report
     * changes its layout.
     */
    private fun String.insertBefore(anchor: String, fallback: String?, text: String): String {
        val at = indexOf(anchor).takeIf { it >= 0 }
            ?: fallback?.let { lastIndexOf(it) }?.takeIf { it >= 0 }
            ?: throw GradleException("japicmp report layout changed: '${fallback ?: anchor}' not found")
        return substring(0, at) + text + substring(at)
    }
}
