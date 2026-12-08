package io.github.seijikohara.femto.ui.common

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * A plain message with one or two actions, as settings and the sheets over it (Saved map regions, Routing data) ask
 * their confirmations; [dismissLabel] null leaves the confirm action alone.
 */
@Composable
internal fun MessageDialog(
    title: String?,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String? = null,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = title?.let { { Text(text = it) } },
    text = {
        DialogFullscreenEffect()
        Text(text = text)
    },
    confirmButton = { DialogButton(label = confirmLabel, onClick = onConfirm) },
    dismissButton = dismissLabel?.let { { DialogButton(label = it, onClick = onDismiss) } },
)

/**
 * A text action of a dialog or sheet, on [TextButtonTouchTarget] so the automotive touch floor holds both ways wherever
 * a dialog offers one, a short label such as "OK" included.
 */
@Composable
internal fun DialogButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = TextButton(
    onClick = onClick,
    modifier = modifier.then(TextButtonTouchTarget),
    enabled = enabled,
) {
    Text(text = label)
}
