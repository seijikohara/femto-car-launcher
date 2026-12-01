package io.github.seijikohara.femto.data

import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.location.LOCATION_STORE_NAME
import io.github.seijikohara.femto.data.location.TRACK_LOG_DB_NAME
import io.github.seijikohara.femto.data.music.LAST_PLAYED_STORE_NAME
import io.github.seijikohara.femto.data.places.SAVED_PLACES_STORE_NAME
import io.github.seijikohara.femto.data.routing.ACTIVE_ROUTE_DIR
import io.github.seijikohara.femto.data.update.UPDATE_STORE_NAME
import io.github.seijikohara.femto.data.video.VIDEO_STORE_NAME
import io.github.seijikohara.femto.testfixtures.excludedBackupPaths
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * Every store that holds data the privacy policy promises stays on the device,
 * or that describes only this install, must be excluded from cloud backup and
 * from device transfer (the API 31+ rules in `data_extraction_rules.xml`).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [33])
class PrivateDataBackupRulesTest(
    private val domain: String,
    private val path: String,
) {
    private val exclusion = domain to path

    @Test
    fun is_excluded_from_cloud_backup() =
        assertTrue(exclusion in excludedBackupPaths(R.xml.data_extraction_rules)["cloud-backup"].orEmpty())

    @Test
    fun is_excluded_from_device_transfer() =
        assertTrue(exclusion in excludedBackupPaths(R.xml.data_extraction_rules)["device-transfer"].orEmpty())

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}:{1}")
        fun params(): List<Array<Any>> =
            listOf(
                // Location settings: position history is not portable state.
                arrayOf("file", datastorePath(LOCATION_STORE_NAME)),
                // The recorded trip track (1 Hz position history kept for 90 days) is the most
                // sensitive data the app holds, and the database domain is backed up by default.
                arrayOf("database", TRACK_LOG_DB_NAME),
                // The updater's bookkeeping describes this install, none of it portable.
                arrayOf("file", datastorePath(UPDATE_STORE_NAME)),
                // Saved places are location data.
                arrayOf("file", datastorePath(SAVED_PLACES_STORE_NAME)),
                // The video store holds the picked file's reference, whose read grant belongs to
                // this install, and the picture gate a new install starts on.
                arrayOf("file", datastorePath(VIDEO_STORE_NAME)),
                // The route kept across a restart is location data; its directory holds both its files.
                arrayOf("file", ACTIVE_ROUTE_DIR),
                // The last played track names a title and an artist, personal data.
                arrayOf("file", datastorePath(LAST_PLAYED_STORE_NAME)),
            )

        private fun datastorePath(storeName: String) = "datastore/$storeName.preferences_pb"
    }
}
