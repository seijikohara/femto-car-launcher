package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.infopanel.InfoOpenings
import io.github.seijikohara.femto.data.infopanel.Opening
import io.github.seijikohara.femto.ui.locale.asciiPluralStringResource
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import kotlin.math.cos
import kotlin.math.sin

private val GlyphLength = 46.dp
private val GlyphWidth = 26.dp

// Opening angle of a drawn open door, from the body side.
private const val DOOR_SWING_RAD = 0.6f

// Body outline as fractions of the glyph drawn front-up; the row turns it to lie lengthwise, front to the right.
private const val BODY_WIDTH = 0.58f
private const val BODY_TOP = 0.08f
private const val BODY_BOTTOM = 0.88f
private const val WINDSHIELD = 0.32f
private const val FRONT_DOOR_TOP = 0.36f
private const val REAR_DOOR_TOP = 0.56f
private const val REAR_DOOR_BOTTOM = 0.74f
private const val REAR_WINDOW = 0.78f
private const val LID_LIFT = 0.07f
private const val GLASS_FILL_ALPHA = 0.18f
private const val OPENING_TINT_ALPHA = 0.35f

/**
 * A source's [InfoOpenings] as a small top view of a car with the open doors swung out and an open trunk, hood or
 * sunroof drawn in [alert], beside "All closed", the one open item's name, or a count. Positions are physical
 * (front left, not driver), so the view reads the same in left- and right-hand-drive cars.
 */
@Composable
internal fun InfoOpeningsRow(
    openings: InfoOpenings,
    outline: Color,
    alert: Color,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    val status = openingsStatus(openings.open)
    val description = stringResource(R.string.info_openings_status, status)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Canvas(Modifier.size(width = GlyphLength, height = GlyphWidth)) {
            val box = Size(GlyphWidth.toPx(), GlyphLength.toPx())
            rotate(degrees = 90f) {
                translate(left = (size.width - box.width) / 2, top = (size.height - box.height) / 2) {
                    drawCarTopView(box, openings.known, openings.open, outline, alert)
                }
            }
        }
        Text(
            text = status,
            style = textStyle,
            color = if (openings.open.isEmpty()) outline else alert,
            modifier = Modifier.padding(start = FemtoDimens.CardSectionGapCompact),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val OpeningNames =
    mapOf(
        Opening.FRONT_LEFT to R.string.info_opening_front_left,
        Opening.FRONT_RIGHT to R.string.info_opening_front_right,
        Opening.REAR_LEFT to R.string.info_opening_rear_left,
        Opening.REAR_RIGHT to R.string.info_opening_rear_right,
        Opening.TRUNK to R.string.info_opening_trunk,
        Opening.HOOD to R.string.info_opening_hood,
        Opening.SUNROOF to R.string.info_opening_sunroof,
    )

/** "All closed", "Front left door open" for one open item, "3 open" for more. */
@Composable
internal fun openingsStatus(open: Set<Opening>): String =
    when (open.size) {
        0 -> stringResource(R.string.info_openings_closed)
        1 -> stringResource(R.string.info_opening_open, stringResource(checkNotNull(OpeningNames[open.single()])))
        else -> asciiPluralStringResource(R.plurals.info_openings_open_count, open.size, open.size)
    }

private fun DrawScope.drawCarTopView(
    box: Size,
    known: Set<Opening>,
    open: Set<Opening>,
    outline: Color,
    alert: Color,
) {
    val w = box.width
    val h = box.height
    val stroke = 1.5.dp.toPx()
    val openStroke = 2.5.dp.toPx()
    val bodyW = w * BODY_WIDTH
    val left = (w - bodyW) / 2
    val right = left + bodyW
    val top = h * BODY_TOP
    val bottom = h * BODY_BOTTOM
    val corner = CornerRadius(bodyW * 0.32f, bodyW * 0.32f)
    val inset = bodyW * 0.14f

    val glass =
        Path().apply {
            moveTo(left + inset, h * WINDSHIELD)
            quadraticTo(w / 2, h * (WINDSHIELD - 0.04f), right - inset, h * WINDSHIELD)
            lineTo(right - inset, h * REAR_WINDOW)
            quadraticTo(w / 2, h * (REAR_WINDOW + 0.03f), left + inset, h * REAR_WINDOW)
            close()
        }
    drawPath(glass, outline.copy(alpha = GLASS_FILL_ALPHA))
    drawPath(glass, outline, style = Stroke(width = stroke * 0.7f))
    drawRoundRect(outline, Offset(left, top), Size(bodyW, bottom - top), corner, style = Stroke(width = stroke))

    // Door seams on the sides the vehicle reports, so closed doors still read as doors.
    listOf(FRONT_DOOR_TOP, REAR_DOOR_TOP, REAR_DOOR_BOTTOM).forEach { y ->
        drawLine(outline, Offset(left, h * y), Offset(left + inset * 0.6f, h * y), stroke * 0.7f)
        drawLine(outline, Offset(right, h * y), Offset(right - inset * 0.6f, h * y), stroke * 0.7f)
    }

    // Doors hinge at their front edge and swing outward.
    fun door(
        opening: Opening,
        leftSide: Boolean,
        from: Float,
        to: Float,
    ) {
        if (opening !in open) return
        val x = if (leftSide) left else right
        val length = h * (to - from)
        val dir = if (leftSide) -1f else 1f
        val hinge = Offset(x, h * from)
        val tip = Offset(x + dir * length * sin(DOOR_SWING_RAD), h * from + length * cos(DOOR_SWING_RAD))
        drawLine(alert.copy(alpha = OPENING_TINT_ALPHA), hinge, Offset(x, h * to), stroke)
        drawLine(alert, hinge, tip, openStroke, cap = StrokeCap.Round)
    }
    door(Opening.FRONT_LEFT, leftSide = true, from = FRONT_DOOR_TOP, to = REAR_DOOR_TOP)
    door(Opening.FRONT_RIGHT, leftSide = false, from = FRONT_DOOR_TOP, to = REAR_DOOR_TOP)
    door(Opening.REAR_LEFT, leftSide = true, from = REAR_DOOR_TOP, to = REAR_DOOR_BOTTOM)
    door(Opening.REAR_RIGHT, leftSide = false, from = REAR_DOOR_TOP, to = REAR_DOOR_BOTTOM)

    // A lid (trunk at the back, hood at the front) lifts past the body's end.
    fun lid(rear: Boolean) {
        val lift = h * LID_LIFT * if (rear) 1 else -1
        val base = h * if (rear) REAR_WINDOW else WINDSHIELD
        val end = if (rear) bottom else top
        val bulge = corner.y * if (rear) 0.2f else -0.2f
        val back = corner.y * if (rear) 0.4f else -0.4f
        Path()
            .apply {
                moveTo(left + inset * 0.4f, base + lift * 0.3f)
                lineTo(left + inset * 0.4f, end + lift - back)
                quadraticTo(w / 2, end + lift + bulge, right - inset * 0.4f, end + lift - back)
                lineTo(right - inset * 0.4f, base + lift * 0.3f)
            }.let { drawPath(it, alert, style = Stroke(width = openStroke, cap = StrokeCap.Round)) }
    }
    if (Opening.TRUNK in open) lid(rear = true)
    if (Opening.HOOD in open) lid(rear = false)

    // The sunroof sits in the roof between the door pillars; drawn only for a vehicle that reports one.
    if (Opening.SUNROOF in known) {
        val roofTop = h * (FRONT_DOOR_TOP + 0.02f)
        val roofHeight = h * (REAR_DOOR_TOP - FRONT_DOOR_TOP)
        val roofInset = inset * 1.6f
        val sunroofOpen = Opening.SUNROOF in open
        drawRoundRect(
            color = if (sunroofOpen) alert else outline,
            topLeft = Offset(left + roofInset, roofTop),
            size = Size(bodyW - roofInset * 2, roofHeight),
            cornerRadius = CornerRadius(stroke, stroke),
            style = Stroke(width = if (sunroofOpen) openStroke else stroke * 0.7f),
        )
    }
}
