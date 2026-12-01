package io.github.seijikohara.femto.ui.destination.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.common.downloadFraction
import io.github.seijikohara.femto.ui.common.fileSize
import io.github.seijikohara.femto.ui.destination.DestinationAction
import io.github.seijikohara.femto.ui.destination.RouteDownload
import io.github.seijikohara.femto.ui.destination.RouteFailure
import io.github.seijikohara.femto.ui.destination.RouteStep
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoLinearProgressIndicator
import io.github.seijikohara.femto.ui.theme.drawerBody

// Caps the status column on a wide panel, so a sentence stays a readable line
// length rather than running across a head unit's whole width.
private val RouteStatusMaxWidth = 560.dp

/**
 * The route under way, or why it did not come about: one sentence, a progress
 * bar while something runs, and the buttons that step on. Each failure keeps
 * its own sentence; a version mismatch offers the data again. Centred in a
 * column at least [minHeight] tall (the panel body's), which scrolls when a
 * large font makes it taller.
 */
@Composable
internal fun RouteStatus(
    step: RouteStep,
    minHeight: Dp,
    onAction: (DestinationAction) -> Unit,
    modifier: Modifier = Modifier,
) = Column(
    modifier = modifier.verticalScroll(rememberScrollState()).heightIn(min = minHeight),
    verticalArrangement = Arrangement.spacedBy(FemtoDimens.ScreenPadding, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    // The cap first: a fill applied before it would pin the width to the panel's.
    val widthModifier = Modifier.widthIn(max = RouteStatusMaxWidth).fillMaxWidth()
    Text(
        text = routeStepMessage(step),
        style = MaterialTheme.typography.drawerBody(),
        textAlign = TextAlign.Center,
        modifier = widthModifier,
    )
    when (step) {
        is RouteStep.Downloading -> {
            FemtoLinearProgressIndicator(
                progress = { downloadFraction(step.receivedBytes, step.totalBytes) },
                modifier = widthModifier,
            )
        }

        RouteStep.FindingPosition, RouteStep.Locating, RouteStep.CheckingData, RouteStep.Computing -> {
            FemtoLinearProgressIndicator(modifier = widthModifier)
        }

        else -> {}
    }
    Row(
        modifier = widthModifier,
        horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    ) {
        val buttonModifier = Modifier.weight(1f).heightIn(min = FemtoDimens.MinTouchTarget)
        val dismiss = { onAction(DestinationAction.DismissRoute) }
        when (step) {
            // An update never blocks the route: the stored data routes at once.
            is RouteStep.ConfirmDownload if step.kind == RouteDownload.NEWER -> {
                FilledTonalButton(onClick = { onAction(DestinationAction.UseStoredData) }, modifier = buttonModifier) {
                    Text(text = stringResource(R.string.destination_route_use_stored))
                }
                Button(onClick = { onAction(DestinationAction.ConfirmDownload) }, modifier = buttonModifier) {
                    Text(text = stringResource(R.string.destination_route_update))
                }
            }

            is RouteStep.ConfirmDownload -> {
                FilledTonalButton(onClick = dismiss, modifier = buttonModifier) {
                    Text(text = stringResource(R.string.destination_route_cancel))
                }
                Button(onClick = { onAction(DestinationAction.ConfirmDownload) }, modifier = buttonModifier) {
                    Text(text = stringResource(R.string.destination_route_download))
                }
            }

            RouteStep.Failed(RouteFailure.DATA_VERSION_MISMATCH) -> {
                FilledTonalButton(onClick = dismiss, modifier = buttonModifier) {
                    Text(text = stringResource(R.string.destination_route_cancel))
                }
                Button(onClick = { onAction(DestinationAction.DownloadAgain) }, modifier = buttonModifier) {
                    Text(text = stringResource(R.string.destination_route_download_again))
                }
            }

            is RouteStep.Failed -> {
                Button(onClick = dismiss, modifier = buttonModifier) {
                    Text(text = stringResource(R.string.destination_route_dismiss))
                }
            }

            else -> {
                FilledTonalButton(onClick = dismiss, modifier = buttonModifier) {
                    Text(text = stringResource(R.string.destination_route_cancel))
                }
            }
        }
    }
}

@Composable
private fun routeStepMessage(step: RouteStep): String =
    when (step) {
        RouteStep.FindingPosition -> {
            stringResource(R.string.destination_route_finding_position)
        }

        RouteStep.Locating -> {
            stringResource(R.string.destination_route_locating)
        }

        RouteStep.CheckingData -> {
            stringResource(R.string.destination_route_checking)
        }

        is RouteStep.ConfirmDownload -> {
            stringResource(
                when (step.kind) {
                    RouteDownload.MISSING -> R.string.destination_route_download_prompt
                    RouteDownload.NEWER -> R.string.destination_route_update_prompt
                    RouteDownload.MISSING_AND_NEWER -> R.string.destination_route_download_and_update_prompt
                },
                fileSize(step.bytes),
            )
        }

        is RouteStep.Downloading -> {
            stringResource(
                R.string.destination_route_downloading,
                fileSize(step.receivedBytes.coerceAtMost(step.totalBytes)),
                fileSize(step.totalBytes),
            )
        }

        RouteStep.Computing -> {
            stringResource(R.string.destination_route_computing)
        }

        is RouteStep.Failed -> {
            stringResource(step.reason.messageRes())
        }

        RouteStep.Idle, RouteStep.Done -> {
            ""
        }
    }

private fun RouteFailure.messageRes(): Int =
    when (this) {
        RouteFailure.NO_FIX -> R.string.destination_route_no_fix
        RouteFailure.NO_LOCATION_PERMISSION -> R.string.destination_route_no_permission
        RouteFailure.PLACE_NOT_FOUND -> R.string.destination_route_failed_place_not_found
        RouteFailure.LOOKUP_FAILED -> R.string.destination_route_failed_lookup
        RouteFailure.NO_ROAD_DATA -> R.string.destination_route_failed_no_road_data
        RouteFailure.NO_SPACE -> R.string.destination_route_failed_no_space
        RouteFailure.TIMED_OUT -> R.string.destination_route_failed_timed_out
        RouteFailure.TIMED_OUT_UNDER_CONDITIONS -> R.string.destination_route_timed_out_conditions
        RouteFailure.DATA_VERSION_MISMATCH -> R.string.destination_route_failed_data_version
        RouteFailure.DOWNLOAD_FAILED -> R.string.destination_route_failed_download
        RouteFailure.NO_ROUTE -> R.string.destination_route_failed
        RouteFailure.NO_ROUTE_UNDER_CONDITIONS -> R.string.destination_route_failed_conditions
    }
