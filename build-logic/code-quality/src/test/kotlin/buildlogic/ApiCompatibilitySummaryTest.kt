package buildlogic

import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The summary sections flag whether each row's package is OSGi-exported, when told which are. */
class ApiCompatibilitySummaryTest {
    private val incompatibilities = listOf(
        ApiIncompatibility("org.testng.Api", "method removed()", "METHOD_REMOVED", false, false),
        ApiIncompatibility("org.testng.internal.junit.Asserts", "class", "CLASS_REMOVED", false, false),
        ApiIncompatibility("org.testng.Api\$Nested", "field gone", "FIELD_REMOVED", false, false),
    )
    private val exported = listOf("org.testng")

    @Test
    fun markdownRowsFlagOsgiExportedPackages() {
        val markdown = apiIncompatibilitySummaryMarkdown(incompatibilities, exported)
        assertTrue(markdown.contains("| Type | Element | Change | OSGi-exported |\n"), markdown)
        assertTrue(markdown.contains("| `org.testng.Api` | `method removed()` | METHOD_REMOVED | yes |\n"), markdown)
        assertTrue(
            markdown.contains("| `org.testng.internal.junit.Asserts` | `class` | CLASS_REMOVED | no |\n"),
            markdown,
        )
        assertTrue(markdown.contains("| `org.testng.Api\$Nested` | `field gone` | FIELD_REMOVED | yes |\n"), markdown)
    }

    @Test
    fun htmlRowsFlagOsgiExportedPackages() {
        val html = apiIncompatibilitySummaryHtml(incompatibilities, exported)
        assertTrue(html.contains("<th>Change</th><th>OSGi-exported</th></tr>"), html)
        assertTrue(html.contains("<td>METHOD_REMOVED</td><td>yes</td></tr>"), html)
        assertTrue(html.contains("<td>CLASS_REMOVED</td><td>no</td></tr>"), html)
    }

    @Test
    fun withoutExportedPackagesTheColumnIsOmitted() {
        val markdown = apiIncompatibilitySummaryMarkdown(incompatibilities)
        assertTrue(markdown.contains("| Type | Element | Change |\n"), markdown)
        assertTrue(!markdown.contains("OSGi-exported"), markdown)
        assertTrue(!apiIncompatibilitySummaryHtml(incompatibilities).contains("OSGi-exported"))
    }
}
