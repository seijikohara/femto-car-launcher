package io.github.seijikohara.femto.ui.common

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.util.Date

/** Return [epochMs] as a medium date in the device's locale, e.g. "Nov 22, 2025". */
internal fun mediumDateText(
    context: Context,
    epochMs: Long,
): String = DateFormat.getMediumDateFormat(context).format(Date(epochMs))

/**
 * Return [epochMs] as an abbreviated date and time in the device's locale and
 * 12/24-hour choice. The 12/24-hour setting is read on each call, so a caller
 * that caches the result decides how long a toggle of that setting waits.
 */
internal fun dateTimeText(
    context: Context,
    epochMs: Long,
): String =
    DateUtils.formatDateTime(
        context,
        epochMs,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
    )

/** Return [mediumDateText] for [epochMs], remembered for the composition's context. */
@Composable
internal fun mediumDate(epochMs: Long): String {
    val context = LocalContext.current
    return remember(context, epochMs) { mediumDateText(context, epochMs) }
}

/**
 * Return a file size followed by a date through [withDate] (a string with the
 * size as its first argument and the date as its second), or the size alone
 * when [epochMs] is null.
 */
@Composable
internal fun sizeAndDate(
    sizeBytes: Long,
    epochMs: Long?,
    @StringRes withDate: Int,
): String {
    val size = fileSize(sizeBytes)
    return epochMs
        ?.let { stringResource(withDate, size, mediumDate(it)) }
        ?: size
}
