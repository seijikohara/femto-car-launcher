package io.github.seijikohara.femto.data.calendar

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.seijikohara.femto.data.common.catchIoAsDefaults
import io.github.seijikohara.femto.data.common.editOrLog
import io.github.seijikohara.femto.data.common.resetOnCorruption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val TAG = "CalendarPreferences"

private val Context.calendarDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "calendar_preferences", corruptionHandler = resetOnCorruption(TAG))

/** Persists which calendars the user has hidden from the dashboard agenda. */
internal interface CalendarPreferencesStore {
    /** Calendar IDs the user has hidden; empty means every visible calendar shows. */
    val hiddenCalendarIds: Flow<Set<Long>>

    suspend fun setCalendarHidden(
        id: Long,
        hidden: Boolean,
    )

    /** Restore the hidden-calendar set to its default (empty — every calendar shown). */
    suspend fun resetToDefaults()
}

internal class CalendarPreferences(
    private val context: Context,
) : CalendarPreferencesStore {
    override val hiddenCalendarIds: Flow<Set<Long>> =
        context.calendarDataStore.data
            .catchIoAsDefaults(TAG)
            .map { prefs ->
                // Stored as strings; drop any malformed entry defensively.
                prefs[HIDDEN_IDS_KEY].orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
            }

    override suspend fun setCalendarHidden(
        id: Long,
        hidden: Boolean,
    ) {
        context.calendarDataStore.editOrLog(TAG) { prefs ->
            val current = prefs[HIDDEN_IDS_KEY].orEmpty().toMutableSet()
            if (hidden) current.add(id.toString()) else current.remove(id.toString())
            prefs[HIDDEN_IDS_KEY] = current
        }
    }

    // Clearing the key makes the read path above fall back to an empty set
    // (every calendar shown), mirroring DisplayPreferences.resetToDefaults.
    override suspend fun resetToDefaults() {
        context.calendarDataStore.editOrLog(TAG) { it.clear() }
    }

    private companion object {
        val HIDDEN_IDS_KEY = stringSetPreferencesKey("hidden_calendar_ids")
    }
}
