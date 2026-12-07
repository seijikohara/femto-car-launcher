package io.github.seijikohara.femto.data.diagnostics

import io.github.seijikohara.femto.data.weather.WeatherAttempt
import io.github.seijikohara.femto.data.weather.WeatherOutcome
import org.junit.Test
import kotlin.test.assertEquals

// The NETWORK section's Weather fact: why the weather card is empty, and when
// the refresh that left it so ran.
class WeatherFactsTest {
    @Test
    fun `a launcher that has not refreshed the weather says so`() {
        assertEquals(
            DiagnosticFact("Weather", FactValue.Text("no refresh since the launcher started")),
            weatherFact(null),
        )
    }

    @Test
    fun `a fetch is information with the time of its refresh`() {
        assertEquals(
            FactValue.Text("fetched (last refresh ${formatEpochMillis(ATTEMPT_MS)})"),
            weatherFact(WeatherAttempt(WeatherOutcome.Fetched, ATTEMPT_MS)).value,
        )
    }

    @Test
    fun `a forecast the disk cache served is information that says cached`() {
        assertEquals(
            FactValue.Text("cached (last refresh ${formatEpochMillis(ATTEMPT_MS)})"),
            weatherFact(WeatherAttempt(WeatherOutcome.Cached, ATTEMPT_MS)).value,
        )
    }

    @Test
    fun `waiting for a location fix is information, not a finding`() {
        assertEquals(
            FactValue.Text("waiting for a location fix (last refresh ${formatEpochMillis(ATTEMPT_MS)})"),
            weatherFact(WeatherAttempt(WeatherOutcome.NoFix, ATTEMPT_MS)).value,
        )
    }

    @Test
    fun `a refusal, a throttle and a failure are warnings naming their cause`() {
        val time = formatEpochMillis(ATTEMPT_MS)
        assertEquals(
            listOf(
                FactValue.Status("refused: HTTP 403 (last refresh $time)", FactHealth.WARNING),
                FactValue.Status("throttled by the service (last refresh $time)", FactHealth.WARNING),
                FactValue.Status("failed: SocketTimeoutException (last refresh $time)", FactHealth.WARNING),
            ),
            listOf(
                WeatherOutcome.Refused(403),
                WeatherOutcome.Throttled,
                WeatherOutcome.Failed("SocketTimeoutException"),
            ).map { weatherFact(WeatherAttempt(it, ATTEMPT_MS)).value },
        )
    }

    private companion object {
        const val ATTEMPT_MS = 1_790_000_000_000L
    }
}
