package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.ui.theme.FemtoDimens

/**
 * Render the shell of a sheet over settings that holds its rows in a [SheetCard]: the sheet-coloured surface and a
 * padded column that stacks the [content] with [FemtoDimens.SheetGap] between its parts. The Saved map regions and
 * Routing data sheets share it, so the two line up.
 */
@Composable
internal fun SheetScreen(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) = Surface(
    modifier = modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(FemtoDimens.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(FemtoDimens.SheetGap),
        content = content,
    )
}

/**
 * Render a [SheetScreen]'s title without a back arrow. The row is as tall as the region picker's back arrow, so the
 * Saved map regions title does not jump between its list and its picker, and the Routing data sheet lines up with it.
 */
@Composable
internal fun SheetTitleRow(
    text: String,
    modifier: Modifier = Modifier,
) = Box(
    modifier = modifier.heightIn(min = FemtoDimens.MinTouchTarget),
    contentAlignment = Alignment.CenterStart,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
}
