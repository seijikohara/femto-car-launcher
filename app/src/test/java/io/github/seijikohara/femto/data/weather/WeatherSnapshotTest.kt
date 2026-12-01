package io.github.seijikohara.femto.data.weather

import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals

/**
 * Boundary table for [isStale]: the threshold is inclusive, and `abs()` reads a
 * future fetch the same as an equal age.
 */
@RunWith(Parameterized::class)
internal class WeatherSnapshotTest(
    private val case: String,
    private val sinceFetch: Duration,
    private val expectedStale: Boolean,
) {
    @Test
    fun `a snapshot is stale from the threshold on`() {
        val snapshot = fakeWeatherSnapshot(fetchedAt = FETCHED_AT)
        assertEquals(expectedStale, snapshot.isStale(FETCHED_AT + sinceFetch), case)
    }

    companion object {
        private val FETCHED_AT = Instant.parse("2026-05-01T05:32:00Z")

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> =
            listOf(
                arrayOf("a just-fetched snapshot is fresh", Duration.ZERO, false),
                arrayOf(
                    "a snapshot just under the threshold is fresh",
                    WEATHER_STALE_THRESHOLD - Duration.ofSeconds(1),
                    false,
                ),
                // Threshold is inclusive: two full missed refresh windows is an outage.
                arrayOf("a snapshot exactly at the threshold is stale", WEATHER_STALE_THRESHOLD, true),
                // A clock moved backwards (NTP correction) must not read a future fetch as
                // fresh forever; abs() treats the skew the same as an equal age.
                arrayOf(
                    "a snapshot fetched in the future is stale once the skew exceeds the threshold",
                    Duration.ofHours(-2),
                    true,
                ),
            )
    }
}
