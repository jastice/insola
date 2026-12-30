package com.insola.uv.dashboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.insola.uv.domain.OutdoorSession
import com.insola.uv.domain.UvDay
import kotlin.math.max

private val ChartLeftPad = 20.dp
private val PlotHeight = 132.dp
private val StripGap = 10.dp
private val StripHeight = 10.dp
private val AxisLabelHeight = 22.dp

/** Headroom above the day's peak, as a multiple of it. */
private const val PEAK_HEADROOM = 1.06

/** Shared horizontal-axis mapping for drawing and touch. */
private class ChartCoords(val leftPad: Float, val totalWidth: Float) {
    val plotWidth: Float get() = (totalWidth - leftPad).coerceAtLeast(1f)
    fun hourToX(hour: Double): Float =
        leftPad + (hour.coerceIn(0.0, 24.0) / 24.0).toFloat() * plotWidth
    fun xToHour(x: Float): Double =
        ((x - leftPad) / plotWidth * 24.0).coerceIn(0.0, 24.0)
}

/**
 * Touch-to-peek gesture: [onPreview] follows the finger and gets null on release. [onScrub] fires
 * only for a tap or a *horizontal* drag; vertical drags pass through so the enclosing list scrolls.
 */
private fun Modifier.scrubHour(onPreview: (Double?) -> Unit, onScrub: (Double) -> Unit): Modifier =
    pointerInput(onPreview, onScrub) {
        val leftPad = ChartLeftPad.toPx()
        fun hourAt(x: Float) = ChartCoords(leftPad, size.width.toFloat()).xToHour(x)
        awaitEachGesture {
            try {
                val down = awaitFirstDown()
                onPreview(hourAt(down.position.x))
                val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                if (drag == null) {
                    val released = currentEvent.changes.firstOrNull { it.id == down.id }
                    if (released != null && released.changedToUp()) onScrub(hourAt(released.position.x))
                } else {
                    fun moveTo(x: Float) = hourAt(x).let { onPreview(it); onScrub(it) }
                    moveTo(drag.position.x)
                    horizontalDrag(drag.id) { change ->
                        moveTo(change.position.x)
                        change.consume()
                    }
                }
            } finally {
                onPreview(null)
            }
        }
    }

/** Morphs between day curves (estimate → live forecast) instead of jumping. */
@Composable
private fun animatedCurve(target: List<Double>): List<Double> {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    fun current() = from.zip(to) { a, b -> a + (b - a) * progress.value }
    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        from = current()
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 700, easing = FastOutSlowInEasing))
    }
    return current()
}

/**
 * The day's UV curve with the outdoor timeline beneath it, drawn straight onto the sky.
 *
 * - Smooth curve colored by a vertical gradient anchored at the WHO UV-index thresholds.
 * - Solid marker at [nowHour]. Touching or dragging shows a second, dotted marker with a
 *   "time · UV" bubble that disappears on release.
 * - Outdoor sessions are green, on both the plot and the strip; open ones run out to [nowHour].
 * - [onScrub] reports the touched hour; live mode ignores it, dev fixtures use it as "now".
 */
@Composable
internal fun UvCurveChart(
    day: UvDay,
    nowHour: Double,
    currentUv: Double,
    sunriseHour: Double?,
    sunsetHour: Double?,
    sessions: List<OutdoorSession>,
    onScrub: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sky = LocalSkyPalette.current
    val curve = animatedCurve(day.hourlyUv)
    val tangents = remember(curve) { monotoneTangents(curve) }
    val yMax = max(1.0, curve.max() * PEAK_HEADROOM)
    val gradient = remember(yMax) { uvGradientStops(yMax) }
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = sky.secondary)
    val bubbleStyle = MaterialTheme.typography.labelLarge.copy(color = sky.sheet, fontWeight = FontWeight.SemiBold)
    val textMeasurer = rememberTextMeasurer()
    var previewHour by remember { mutableStateOf<Double?>(null) }
    val setPreview = remember { { hour: Double? -> previewHour = hour } }
    val latestOnScrub by rememberUpdatedState(onScrub)
    val scrub = remember { { hour: Double -> latestOnScrub(hour) } }
    val nightShade = sky.content.copy(alpha = 0.05f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(PlotHeight + StripGap + StripHeight + AxisLabelHeight)
            .semantics {
                contentDescription =
                    "UV forecast chart. UV index ${formatNumber(currentUv, 1)} at ${formatClock(nowHour)}, " +
                        "peaking at ${formatNumber(day.hourlyUv.max(), 1)}. Drag horizontally to see another hour."
            }
            .scrubHour(setPreview, scrub),
    ) {
        val coords = ChartCoords(ChartLeftPad.toPx(), size.width)
        val h = PlotHeight.toPx()
        val stripTop = h + StripGap.toPx()
        val stripBottom = stripTop + StripHeight.toPx()
        val yFor: (Double) -> Float = { uv -> h - (uv / yMax).toFloat() * h }
        val pointAt: (Double) -> Offset = { hour ->
            Offset(coords.hourToX(hour), yFor(smoothValueAt(curve, tangents, hour)))
        }

        drawNightBands(coords, h, sunriseHour, sunsetHour, nightShade)

        UvBandStops.map { it.first }.filter { it <= yMax }.forEach { uv ->
            val y = yFor(uv)
            drawLine(sky.fill, Offset(coords.leftPad, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            val label = textMeasurer.measure(uv.toInt().toString(), style = labelStyle)
            drawText(label, topLeft = Offset(coords.leftPad - label.size.width - 6.dp.toPx(), y - label.size.height / 2f))
        }

        sessionSpans(coords, day, sessions, nowHour).forEach { (x0, x1) ->
            drawRoundRect(
                color = OutdoorGreen.copy(alpha = 0.18f),
                topLeft = Offset(x0, 0f),
                size = Size(x1 - x0, h),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
        }

        val outline = smoothPath(curve, tangents, coords, yFor)
        val area = Path().apply {
            addPath(outline)
            lineTo(size.width, h)
            lineTo(coords.leftPad, h)
            close()
        }
        // Fade the fill toward the baseline so the curve reads as light rather than a solid block.
        drawPath(area, Brush.verticalGradient(*gradient.faded(), startY = 0f, endY = h))
        drawPath(
            outline,
            Brush.verticalGradient(*gradient.toTypedArray(), startY = 0f, endY = h),
            style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // Outdoor strip, clipped to a pill.
        val strip = Path().apply {
            addRoundRect(
                RoundRect(
                    Rect(coords.leftPad, stripTop, size.width, stripBottom),
                    CornerRadius((stripBottom - stripTop) / 2f),
                ),
            )
        }
        drawPath(strip, sky.fill)
        clipPath(strip) {
            sessionSpans(coords, day, sessions, nowHour).forEach { (x0, x1) ->
                drawRoundRect(
                    color = OutdoorGreen,
                    topLeft = Offset(x0, stripTop),
                    size = Size(max(x1 - x0, 2.dp.toPx()), stripBottom - stripTop),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
            }
        }

        listOf(0, 6, 12, 18, 24).forEach { hour ->
            val label = textMeasurer.measure(hour.toString(), style = labelStyle)
            val x = (coords.hourToX(hour.toDouble()) - label.size.width / 2f)
                .coerceIn(coords.leftPad, size.width - label.size.width)
            drawText(label, topLeft = Offset(x, stripBottom + 6.dp.toPx()))
        }

        val now = pointAt(nowHour)
        drawLine(sky.content, now, Offset(now.x, stripBottom), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(Color.White, radius = 8.5.dp.toPx(), center = now)
        drawCircle(uvBandColor(currentUv), radius = 6.dp.toPx(), center = now)

        previewHour?.let { hour ->
            val point = pointAt(hour)
            drawLine(
                color = sky.content.copy(alpha = 0.7f),
                start = point,
                end = Offset(point.x, stripBottom),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 5.dp.toPx())),
            )
            drawCircle(sky.sheet, radius = 6.dp.toPx(), center = point)
            drawCircle(sky.content, radius = 6.dp.toPx(), center = point, style = Stroke(2.dp.toPx()))
            val text = "${formatClock(hour)} · UV ${formatNumber(day.uvAtHour(hour), 1)}"
            drawBubble(textMeasurer.measure(text, style = bubbleStyle), above = point, color = sky.content)
        }
    }
}

private fun DrawScope.drawBubble(text: TextLayoutResult, above: Offset, color: Color) {
    val padX = 12.dp.toPx()
    val padY = 6.dp.toPx()
    val bubble = Size(text.size.width + 2 * padX, text.size.height + 2 * padY)
    val left = (above.x - bubble.width / 2f).coerceIn(0f, (size.width - bubble.width).coerceAtLeast(0f))
    val top = above.y - bubble.height - 16.dp.toPx()
    drawRoundRect(color, Offset(left, top), bubble, CornerRadius(bubble.height / 2f))
    drawText(text, topLeft = Offset(left + padX, top + padY))
}

private fun smoothPath(
    values: List<Double>,
    tangents: List<Double>,
    coords: ChartCoords,
    yFor: (Double) -> Float,
): Path = Path().apply {
    moveTo(coords.hourToX(0.0), yFor(values.first()))
    // A cubic Hermite segment is the Bézier with control points a third of the way along each tangent.
    values.indices.drop(1).forEach { i ->
        cubicTo(
            coords.hourToX(i - 2.0 / 3.0), yFor(values[i - 1] + tangents[i - 1] / 3.0),
            coords.hourToX(i - 1.0 / 3.0), yFor(values[i] - tangents[i] / 3.0),
            coords.hourToX(i.toDouble()), yFor(values[i]),
        )
    }
}

/**
 * Shades the plot area before sunrise and after sunset. `null` for either bound means that
 * transition doesn't happen on the chart's day (polar night ⇒ both null ⇒ full plot shaded;
 * polar day ⇒ `0.0` / `24.0` ⇒ no shading).
 */
private fun DrawScope.drawNightBands(
    coords: ChartCoords,
    h: Float,
    sunriseHour: Double?,
    sunsetHour: Double?,
    color: Color,
) {
    val nights = if (sunriseHour == null && sunsetHour == null) {
        listOf(0.0 to 24.0)
    } else {
        listOfNotNull(sunriseHour?.let { 0.0 to it }, sunsetHour?.let { it to 24.0 })
    }
    nights.filter { (from, to) -> to > from }.forEach { (from, to) ->
        val x = coords.hourToX(from)
        drawRoundRect(color, Offset(x, 0f), Size(coords.hourToX(to) - x, h), CornerRadius(8.dp.toPx()))
    }
}

/** Pixel spans of the outdoor sessions, clipped to the day. Open sessions run out to [nowHour]. */
private fun sessionSpans(
    coords: ChartCoords,
    day: UvDay,
    sessions: List<OutdoorSession>,
    nowHour: Double,
): List<Pair<Float, Float>> = sessions.mapNotNull { s ->
    val end = s.end?.let { day.instantToHour(it) ?: return@mapNotNull null } ?: nowHour
    val span = coords.hourToX(day.instantToHour(s.start) ?: 0.0) to coords.hourToX(end)
    span.takeIf { it.second > it.first }
}

/** Same linear interpolation the model uses, so the bubble and the headline number always agree. */
private fun UvDay.uvAtHour(hour: Double): Double {
    val lo = hour.toInt().coerceIn(0, 23)
    val frac = (hour - lo).coerceIn(0.0, 1.0)
    return hourlyUv[lo] * (1.0 - frac) + hourlyUv[lo + 1] * frac
}

/**
 * Vertical gradient stops (0 = top = [yMax]) anchored at the WHO band thresholds, blending
 * continuously between them.
 */
private fun uvGradientStops(yMax: Double): List<Pair<Float, Color>> {
    val raw = UvBandStops.filter { it.first <= yMax }
    val withTop = if (raw.last().first < yMax) raw + (yMax to uvBandColor(yMax)) else raw
    return withTop
        .map { (uv, color) -> (1.0 - uv / yMax).toFloat().coerceIn(0f, 1f) to color }
        .sortedBy { it.first }
}

private fun List<Pair<Float, Color>>.faded(): Array<Pair<Float, Color>> =
    map { (pos, color) -> pos to color.copy(alpha = 0.55f - 0.43f * pos) }.toTypedArray()
