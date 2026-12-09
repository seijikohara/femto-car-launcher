package io.github.seijikohara.femto.ui.common

import android.content.Context
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.github.seijikohara.femto.ui.locale.toAsciiDigits

/**
 * A download size in the device's locale, e.g. "45 MB": the update's size as
 * the Updates section's rows and the dashboard's update prompt state it.
 */
@Composable
internal fun fileSize(bytes: Long): String = fileSizeText(LocalContext.current, bytes)

/** Return [bytes] as [fileSize] writes it, the platform's short file size with ASCII digits ([toAsciiDigits]). */
internal fun fileSizeText(
    context: Context,
    bytes: Long,
): String = Formatter.formatShortFileSize(context, bytes).toAsciiDigits()

/**
 * Return the share of a download received so far, from 0 to 1, for its progress bar: 0 while the total is unknown
 * (0 or less), and 1 for a download that reports more than its total.
 *
 * Two Longs to the end: a 58 GB file overflows an Int, so the fraction is taken in floating point.
 */
internal fun downloadFraction(
    receivedBytes: Long,
    totalBytes: Long,
): Float = if (totalBytes > 0) (receivedBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f) else 0f
