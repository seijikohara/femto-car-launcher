package io.github.seijikohara.femto.ui.settings

import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals

/**
 * Holds the website's settings reference to the rows the Settings sheet shows, in both directions: a row the app
 * shows that the page does not list fails, and so does a bold row name in one of the page's tables that names no row
 * the app shows, so a removed setting leaves the page too.
 *
 * The rows are read from the code, never listed here, so a row added to a section is caught without editing this
 * test. A row's title is a string resource that a file under `ui/settings/components/` either passes as a `title`
 * argument (`title = stringResource(R.string.…)`, the shape every row primitive takes) or returns from a helper named
 * `…Title` (the Updates section's `updateTitle`). The English text in `values/strings.xml` is the name the page must
 * use, with a format argument written as "…" ("Update to …"). The page writes each row as a bold name in the first
 * cell of a table row.
 *
 * Nightly-only rows are not checked against the page's "nightly builds only" labels: a row is nightly-only through
 * runtime state (`offlineRegionsAvailable`, `routingData`), which the row's title does not carry.
 */
class SettingsReferenceRowsTest {
    private val appRows = readAppRows()
    private val pageRows = readPageRows()

    @Test
    fun `every row the Settings sheet shows is listed in the settings reference`() {
        val missing = appRows
            .filterKeys { it !in pageRows }
            .map { (name, key) ->
                "$PAGE: the Settings row \"$name\" (R.string.$key) is missing; add a table row \"| **$name** | … |\""
            }
        assertEquals(emptyList(), missing, missing.joinToString("\n"))
    }

    @Test
    fun `every row the settings reference lists is a row the Settings sheet shows`() {
        val stale = pageRows
            .filterKeys { it !in appRows }
            .map { (name, line) ->
                "$PAGE:$line: the row \"$name\" names no Settings row; remove it or use the row's title from strings.xml"
            }
        assertEquals(emptyList(), stale, stale.joinToString("\n"))
    }

    private companion object {
        // Gradle runs unit tests with the module directory as the working directory.
        const val PAGE = "docs/src/content/pages/settings.mdx"
        val PAGE_FILE = File("../$PAGE")
        val COMPONENTS_DIR = File("src/main/java/io/github/seijikohara/femto/ui/settings/components")
        val STRINGS_FILE = File("src/main/res/values/strings.xml")

        val TITLE_KEY =
            Regex(
                """(?:\btitle\s*=|\bfun\s+\w*Title\s*\([^)]*\)\s*:\s*String\s*=)\s*(?:ascii)?[sS]tringResource\(\s*R\.string\.(\w+)""",
            )
        val BOLD_FIRST_CELL = Regex("""^\|\s*\*\*(.+?)\*\*\s*\|""")
        val FORMAT_ARGUMENT = Regex("""%(\d+\$)?[sd]""")
        val ANDROID_ESCAPE = Regex("""\\(['"@?])""")

        // Titles of the confirmation dialogs and of the reset dialog's checkboxes, which take a `title` argument too
        // but are not rows of the sheet.
        val NOT_ROWS =
            setOf(
                "settings_reset_section_confirm_title",
                "settings_reset_entered_values",
                "settings_video_show_picture_confirm_title",
            )

        /** Return each row title's English text, mapped to its string resource name. */
        fun readAppRows(): Map<String, String> {
            val english = readEnglishStrings()
            return COMPONENTS_DIR
                .listFiles { file -> file.extension == "kt" }
                .orEmpty()
                .flatMap { file -> TITLE_KEY.findAll(file.readText()).map { it.groupValues[1] } }
                .filterNot { it in NOT_ROWS }
                .distinct()
                .associateBy { key ->
                    requireNotNull(english[key]) { "R.string.$key is not in $STRINGS_FILE" }
                        .replace(FORMAT_ARGUMENT, "…")
                }
        }

        fun readEnglishStrings(): Map<String, String> =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(STRINGS_FILE)
                .getElementsByTagName("string")
                .let { nodes -> (0 until nodes.length).map { nodes.item(it) as Element } }
                .associate { it.getAttribute("name") to it.textContent.replace(ANDROID_ESCAPE, "$1") }

        /** Return each bold row name in the page's tables, mapped to its 1-based line number. */
        fun readPageRows(): Map<String, Int> =
            PAGE_FILE
                .readLines()
                .withIndex()
                .mapNotNull { (index, line) ->
                    BOLD_FIRST_CELL.find(line.trim())?.let { it.groupValues[1] to index + 1 }
                }.toMap()
    }
}
