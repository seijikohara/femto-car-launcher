package io.github.seijikohara.femto.data.weather

import java.util.concurrent.atomic.AtomicReference

/**
 * How the last weather refresh ended, for the diagnostics report: the card shows one icon for every way it can be
 * empty. Names no place, no address, no URL and no exception message, since a report is pasted into public issues.
 */
internal sealed interface WeatherOutcome {
    /** No location fix has arrived yet, so nothing was asked. */
    data object NoFix : WeatherOutcome

    /** A forecast arrived and the card has a snapshot from it. */
    data object Fetched : WeatherOutcome

    /**
     * The HTTP disk cache answered without the network (the stored forecast had not expired yet), and the card has a
     * snapshot from it. Kept apart from [Fetched] so a refresh made offline does not read as a fresh download.
     */
    data object Cached : WeatherOutcome

    /** What [MetNorwayApi.forecast] answers in place of a forecast. */
    sealed interface NoForecast :
        WeatherOutcome,
        ForecastResult

    /** The service answered with the non-2xx [httpCode]. */
    data class Refused(
        val httpCode: Int,
    ) : NoForecast

    /** The service answered 429, or its Retry-After horizon held the request back. */
    data object Throttled : NoForecast

    /**
     * The request or the reading of its answer failed; [cause] is the exception's class name, or a fixed phrase for an
     * answer that decodes but carries no current temperature.
     */
    data class Failed(
        val cause: String,
    ) : NoForecast
}

/** One refresh's [outcome] at [atMs], epoch millis. */
internal data class WeatherAttempt(
    val outcome: WeatherOutcome,
    val atMs: Long,
)

/**
 * Process-wide record of the last weather refresh, which the NETWORK diagnostics section reads when it is collected.
 * Session-scoped by design, like the music resume record.
 */
internal object WeatherAttempts {
    private val latest = AtomicReference<WeatherAttempt?>(null)

    fun record(attempt: WeatherAttempt) = latest.set(attempt)

    fun latestOrNull(): WeatherAttempt? = latest.get()
}
