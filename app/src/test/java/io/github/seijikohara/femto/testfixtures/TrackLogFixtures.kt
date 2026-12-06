package io.github.seijikohara.femto.testfixtures

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.data.location.TrackLogDatabase
import java.util.concurrent.Executor

/** The instant the track-log tests treat as now: 2025-07-17T00:00:00Z. */
internal const val TRACK_LOG_NOW_EPOCH_MS = 1_752_710_400_000L

/**
 * Build an empty in-memory track log. Direct executors make every insert land before the read that follows it, so
 * counts and aggregates are asserted deterministically. The caller closes it.
 */
internal fun inMemoryTrackLogDatabase(): TrackLogDatabase =
    Executor { it.run() }.let { directExecutor ->
        Room
            .inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                TrackLogDatabase::class.java,
            ).allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()
    }
