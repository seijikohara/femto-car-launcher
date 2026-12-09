package io.github.seijikohara.femto.ui.home.components

import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.ShippedLanguage
import io.github.seijikohara.femto.testfixtures.shippedLanguages
import io.github.seijikohara.femto.testfixtures.stringRes
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * The speed readout's metric keys (DISTANCE, AVG., Since) share one look: the key's capitals come from the string text,
 * not from a text transform, so a key written in sentence case stands out from its neighbours. In a script without
 * case (Japanese, Korean, Chinese, Arabic, Thai) the text is its own capitalised form, so the check holds there too.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class SpeedMetricKeyCaseTest(
    private val language: ShippedLanguage,
) {
    @Before
    fun useLanguage() = RuntimeEnvironment.setQualifiers(language.qualifier)

    @Test
    fun every_metric_key_is_written_in_capitals() {
        keys.forEach { (name, id) ->
            val text = stringRes(id)
            assertEquals(text.uppercase(language.locale), text, "$name in $language is not in capitals")
        }
    }

    companion object {
        private val keys =
            listOf(
                "speed_metric_distance" to R.string.speed_metric_distance,
                "speed_metric_avg" to R.string.speed_metric_avg,
                "speed_trip_since_label" to R.string.speed_trip_since_label,
            )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> = shippedLanguages().map { arrayOf<Any>(it) }
    }
}
