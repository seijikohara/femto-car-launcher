package io.github.seijikohara.femto.ui.home.components

import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.BoundedFailureDetails
import io.github.seijikohara.femto.testfixtures.NetworkFailureDetails
import io.github.seijikohara.femto.testfixtures.stringRes
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertFalse

/**
 * The words of the live-map notices, resolved as the driver reads them: [liveMapNoticeText] picks the strings, and
 * this checks what they say where they appear.
 */
@RunWith(RobolectricTestRunner::class)
class LiveMapNoticeCopyTest {
    // Every notice the OpenStreetMap page can get: with or without a renderer give-up or a custom style, after every
    // kind of page failure, or none.
    @Test fun `no notice on OpenStreetMap names OpenStreetMap as the way out`() {
        val provider = stringRes(R.string.settings_map_backend_osm)
        val hints =
            (listOf(null) + NetworkFailureDetails + BoundedFailureDetails)
                .flatMap { fatal ->
                    listOf(false, true).flatMap { gaveUp ->
                        listOf(false, true).map { custom ->
                            liveMapNoticeText(
                                rendererGaveUp = gaveUp,
                                googleMapsKeyMissing = false,
                                googleMapsBackend = false,
                                customStyleActive = custom,
                                fatalDetail = fatal,
                            ).hint
                        }
                    }
                }.distinct()
                .map { stringRes(it) }

        hints.forEach { hint -> assertFalse(provider in hint, hint) }
    }
}
