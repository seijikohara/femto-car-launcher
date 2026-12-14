package io.github.seijikohara.femto.testfixtures

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * One piece of the English source text in `res/values/strings.xml`: a `<string>`, one `<item>` of a `<plurals>`, or
 * one `<item>` of a `<string-array>`.
 *
 * @property key The resource type and name, and for an item its quantity or index: `string/map_unavailable`,
 *   `plurals/trip_viz_point_count/one`, `string-array/units/0`. Unique across the file.
 * @property name The resource name, as `R` names it.
 * @property text The text as the file writes it, escapes and inline markup included, with each run of whitespace
 *   collapsed to one space as aapt2 collapses it, so re-wrapping a long line is not a change of text.
 * @property translatable False for a resource marked `translatable="false"`, which no language folder carries.
 */
internal data class SourceString(
    val key: String,
    val name: String,
    val text: String,
    val translatable: Boolean,
)

/**
 * Read every piece of English source text from [stringsFile], in file order. The working directory of a unit test is
 * the module's, as [shippedLanguages] assumes.
 */
internal fun englishSourceStrings(stringsFile: File = File("src/main/res/values/strings.xml")): List<SourceString> =
    DocumentBuilderFactory
        .newInstance()
        .newDocumentBuilder()
        .parse(stringsFile)
        .documentElement
        .childElements()
        .flatMap { resource ->
            val name = resource.getAttribute("name")
            val translatable = resource.getAttribute("translatable") != "false"
            when (resource.tagName) {
                "string" -> {
                    listOf(SourceString("string/$name", name, resource.sourceText(), translatable))
                }

                "plurals" -> {
                    resource.childElements().map { item ->
                        SourceString(
                            "plurals/$name/${item.getAttribute("quantity")}",
                            name,
                            item.sourceText(),
                            translatable,
                        )
                    }
                }

                "string-array" -> {
                    resource.childElements().mapIndexed { index, item ->
                        SourceString("string-array/$name/$index", name, item.sourceText(), translatable)
                    }
                }

                else -> {
                    emptyList()
                }
            }
        }

private fun Node.children(): List<Node> = (0 until childNodes.length).map(childNodes::item)

private fun Node.childElements(): List<Element> = children().filterIsInstance<Element>()

private fun Element.sourceText(): String = children().joinToString("") { it.markup() }.collapseWhitespace()

// Inline markup (<xliff:g>, <b>) stays in the text: wrapping a placeholder or a word in it changes what a translator
// must mirror. Comments drop out: they are notes, not text.
private fun Node.markup(): String =
    when (this) {
        is Element -> {
            val attributeText =
                (0 until attributes.length)
                    .map { attributes.item(it) }
                    .sortedBy { it.nodeName }
                    .joinToString("") { " ${it.nodeName}=\"${it.nodeValue}\"" }
            "<$tagName$attributeText>" + children().joinToString("") { it.markup() } + "</$tagName>"
        }

        else -> {
            if (nodeType == Node.TEXT_NODE || nodeType == Node.CDATA_SECTION_NODE) nodeValue else ""
        }
    }

private fun String.collapseWhitespace(): String = trim().replace(Regex("\\s+"), " ")
