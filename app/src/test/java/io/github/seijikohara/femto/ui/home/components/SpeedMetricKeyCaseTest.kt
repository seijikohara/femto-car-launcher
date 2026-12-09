package io.github.seijikohara.femto.ui.home.components

import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.stringRes
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import kotlin.test.assertEquals

/**
 * The speed readout's metric keys (DISTANCE, AVG., Since) share one look: the key's capitals come from the string text,
 * not from a text transform, so a key written in sentence case stands out from its neighbours. In a script without
 * case (Japanese, Korean, Chinese, Arabic, Thai) the text is its own capitalised form, so the check holds there too.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class SpeedMetricKeyCaseTest(
    private val qualifier: String,
    private val locale: Locale,
) {
    @Before
    fun useLanguage() = RuntimeEnvironment.setQualifiers(qualifier)

    @Test
    fun every_metric_key_is_written_in_capitals() {
        keys.forEach { (name, id) ->
            val text = stringRes(id)
            assertEquals(text.uppercase(locale), text, "$name in $qualifier is not in capitals")
        }
    }

    companion object {
        private val keys =
            listOf(
                "speed_metric_distance" to R.string.speed_metric_distance,
                "speed_metric_avg" to R.string.speed_metric_avg,
                "speed_trip_since_label" to R.string.speed_trip_since_label,
            )

        // The English source text and one entry per `values-*` folder: the folder's own qualifier, and the language tag
        // that decides how its letters change case (Turkish dotted and dotless i).
        private val languages =
            listOf(
                "en" to "en",
                "ar" to "ar",
                "b+zh+Hans" to "zh-Hans",
                "b+zh+Hant" to "zh-Hant",
                "de" to "de",
                "es" to "es",
                "fr" to "fr",
                "in" to "id",
                "it" to "it",
                "ja" to "ja",
                "ko" to "ko",
                "pt" to "pt",
                "ru" to "ru",
                "th" to "th",
                "tr" to "tr",
                "vi" to "vi",
            )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> =
            languages.map { (qualifier, tag) -> arrayOf<Any>(qualifier, Locale.forLanguageTag(tag)) }
    }
}
