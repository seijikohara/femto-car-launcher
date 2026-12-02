package io.github.seijikohara.femto.data.common

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import java.io.IOException
import kotlin.enums.enumEntries

// Decode a stored enum name to [T], falling back to [fallback] for a missing or
// unrecognised value so the read never throws on a downgrade / renamed entry.
// Shared by every preferences store under data/.
internal inline fun <reified T : Enum<T>> String?.toEnumOr(fallback: T): T = this?.toEnumOrNull<T>() ?: fallback

// Decode a stored enum name to [T], or null when no entry carries that name (a
// removed / renamed entry), so each caller picks its own fallback.
internal inline fun <reified T : Enum<T>> String.toEnumOrNull(): T? = enumEntries<T>().firstOrNull { it.name == this }

// Split a persisted, [separator]-joined list, dropping empty elements (a blank
// string, a trailing separator, two separators in a row). The separator is each
// store's own: every store persists its own list format.
internal fun String.splitStoredList(separator: String): List<String> = split(separator).filter { it.isNotEmpty() }

// Join a list to the persisted form [splitStoredList] reads: in order, no
// trailing separator.
internal fun Iterable<String>.joinStoredList(separator: String): String = joinToString(separator)

// DataStore surfaces a prefs file it cannot read as an IOException on the read
// flow. The launcher is the HOME app, so an unreadable file must degrade to
// defaults instead of crash-looping every cold start. A file that cannot be
// parsed (e.g. after a power loss mid-write) is replaced first, by
// resetOnCorruption below, and reaches this only when the replacement itself
// cannot be written. Shared by every preferences store under data/.
internal fun Flow<Preferences>.catchIoAsDefaults(tag: String): Flow<Preferences> =
    catch { e ->
        if (e is IOException) {
            Log.e(tag, "preferences read failed; falling back to defaults", e)
            emit(emptyPreferences())
        } else {
            throw e
        }
    }

// Without a handler, a file DataStore cannot parse stays on disk: every read
// falls back to defaults and every later edit fails until the app's data is
// cleared. Replacing the file with empty preferences discards only values that
// are unreadable already, so later changes are saved again. The line names the
// exception class only: a parse error can quote bytes of a file that holds
// coordinates. Shared by every preferences store under data/.
internal fun resetOnCorruption(tag: String): ReplaceFileCorruptionHandler<Preferences> =
    ReplaceFileCorruptionHandler { e ->
        emptyPreferences().also {
            Log.w(tag, "preferences file corrupt; replaced with defaults: ${e.javaClass.simpleName}")
        }
    }

// A null optional field is an absent key, not a stored sentinel, so the read
// path's plain `prefs[KEY]` yields null for it. Shared by every preferences
// store under data/ that persists an optional value.
internal fun <T> MutablePreferences.setOrRemove(
    key: Preferences.Key<T>,
    value: T?,
) {
    // A statement, not an expression: remove() returns the old value and set()
    // Unit, so the expression form would infer Any for a side-effect helper.
    when (value) {
        null -> remove(key)
        else -> set(key, value)
    }
}

// Preference writes are launched fire-and-forget, so an IOException thrown by
// edit() would otherwise escape the launching coroutine and kill the HOME
// process. Losing one write is acceptable; crashing the launcher is not.
// Cancellation is rethrown to keep structured concurrency intact.
internal suspend fun DataStore<Preferences>.editOrLog(
    tag: String,
    transform: suspend (MutablePreferences) -> Unit,
) {
    runCatching { edit(transform) }
        .onFailure { e ->
            if (e is CancellationException) throw e
            Log.e(tag, "preferences write failed", e)
        }
}
