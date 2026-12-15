package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.testfixtures.SettingsForCapture
import io.github.seijikohara.femto.testfixtures.ShippedLanguage
import io.github.seijikohara.femto.testfixtures.routingOfferedSettingsState
import io.github.seijikohara.femto.testfixtures.shippedLanguages
import io.github.seijikohara.femto.testfixtures.textLayoutOrNull
import io.github.seijikohara.femto.ui.settings.SettingsCategoryId
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.text.BreakIterator
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * No choice button in Settings breaks a word in two or cuts its label off on a phone held upright, in every language
 * the app ships. Three choices share the width there, and the orientation's "Landscape" read "Landsca / pe".
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class ChoiceLabelBreakTest(
    private val language: ShippedLanguage,
) {
    // Outside the Compose rule: the qualifiers must be in place before it starts the host activity. A common phone's
    // density, where the widths are no whole pixels, and tall enough for a category to show all of its rows.
    @get:Rule(order = 0)
    val qualifiers =
        object : ExternalResource() {
            override fun before() = RuntimeEnvironment.setQualifiers("${language.qualifier}-w411dp-h3000dp-420dpi")
        }

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private var category by mutableStateOf(SettingsCategoryId.entries.first())

    // Every choice a setting reveals is on screen: Google Maps' rendering, and the map's own light or dark.
    private val uiState =
        routingOfferedSettingsState().let { state ->
            state.copy(
                display = state.display.copy(mapBackend = MapBackend.GOOGLEMAPS, mapStyle = MapStyleSetting.LIGHT),
            )
        }

    @Test
    fun every_choice_label_breaks_between_words_only() {
        rule.setContent {
            key(category) { SettingsForCapture(initialCategory = category, uiState = uiState) }
        }
        val labels =
            SettingsCategoryId.entries.flatMap { shown ->
                rule.runOnIdle { category = shown }
                rule.waitForIdle()
                rule
                    .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton), true)
                    .fetchSemanticsNodes()
                    .flatMap(::textLayouts)
            }

        assertTrue(labels.isNotEmpty(), "no choice button on screen")
        assertEquals(emptyList(), labels.filter { it.hasVisualOverflow }.map { it.layoutInput.text.text }, "cut off")
        assertEquals(emptyList(), labels.mapNotNull(::brokenWord), "broken inside a word")
    }

    private fun textLayouts(node: SemanticsNode): List<TextLayoutResult> =
        listOfNotNull(node.textLayoutOrNull()) + node.children.flatMap(::textLayouts)

    // The label with its lines apart when one of them ends where the language allows no break, else null.
    private fun brokenWord(layout: TextLayoutResult): String? {
        val text = layout.layoutInput.text.text
        val breaks = BreakIterator.getLineInstance(language.locale).apply { setText(text) }
        val lineEnds = (0 until layout.lineCount - 1).map { layout.getLineEnd(it) }
        return lineEnds.firstOrNull { !breaks.isBoundary(it) }?.let { "${text.take(it)} / ${text.drop(it)}" }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages(): List<Array<Any>> = shippedLanguages().map { arrayOf<Any>(it) }
    }
}
