package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.ui.theme.FemtoDimens

/**
 * A text button's tap target at [FemtoDimens.MinTouchTarget] both ways: a short label such as "Later" or "Done" alone
 * makes a button narrower than the floor.
 */
internal val TextButtonTouchTarget: Modifier =
    Modifier.sizeIn(minWidth = FemtoDimens.MinTouchTarget, minHeight = FemtoDimens.MinTouchTarget)
