package com.insola.uv.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.insola.uv.domain.Spf
import com.insola.uv.dose.BurnTier
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val BurnStroke = 16.dp
private val VitDStroke = 10.dp
private val LabelGap = 6.dp

/** Outer burn dial is 6h end-to-end; inner vit-D dial is 30 min end-to-end. */
private const val BURN_DIAL_MINUTES = 360.0
private const val VITD_DIAL_MINUTES = 30.0

/**
 * Top of the UV slider. ~13 is about the strongest UV index seen at sea level in the deep
 * tropics; the rare higher readings need extreme altitude, so 13 is a sane real-world ceiling
 * that still comfortably contains every scenario's peak.
 */
private const val MAX_REALISTIC_UV: Float = 13f

/** Drop ticks landing within this many minutes of an already-kept tick to avoid label crowding. */
private const val TICK_MIN_GAP_MINUTES = 1.0

/** Number of arc segments rendered per dial — small enough to draw smoothly, large enough that
 *  per-segment lerping reads as a continuous gradient (≈ 1° per segment for 180°). */
private const val GRADIENT_SEGMENTS = 180

/**
 * Two concentric sundial-style half-arcs sharing a center at the bottom of the canvas.
 *
 *   - **Outer (burn)** — 180° = 6 h. Smooth gradient through [BurnTier] colors, anchored at
 *     the same MED-fraction stops the Day-tab burn bar uses (½, 1, 2, 4 MED). Ticks at the
 *     "Reddening" (1 MED) and "Sunburn" (2 MED) lines plus the 6h endpoint, labels rendered
 *     *outside* the ring. Names match the Day-tab burn-time chips.
 *
 *   - **Inner (vit-D)** — 180° = 30 min. Smooth gradient grey → amber → mid-green →
 *     deep-green positioned at ¼ / ½ / 1 SDD. Ticks named after the matching Day-tab
 *     vit-D buckets ("Low" / "Adequate" / "Sufficient") listed *inside* the ring.
 *
 * Both scales are fixed so visual comparison across scenarios stays honest. Move the
 * phototype or acclimatization pickers and the tick positions slide live; the arc lengths
 * never change.
 *
 * **UV slider.** [previewUv] picks the UV index the whole tile is evaluated at — the dials and
 * caption recompute live via [SkinSummary.atUvLevel]. It defaults to the day's peak (the
 * [summary] as computed) and the "Peak" button snaps back to it.
 *
 * **SPF what-if.** The dial is drawn for *bare* skin. Picking a [previewSpf] above `Bare`
 * overlays a [ShieldBlue] "protected reddening" tick further along the burn arc and shades the
 * gap you'd gain — computed through the decaying-patch model ([SkinSummary.protectedMinutesToBurn]),
 * so the payoff is honestly *less* than a flat ×SPF.
 */
@Composable
internal fun SkinSummaryChart(
    summary: SkinSummary,
    previewSpf: Spf,
    onPreviewSpfChange: (Spf) -> Unit,
    previewUv: Float,
    onPreviewUvChange: (Float) -> Unit,
    onInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val display = summary.atUvLevel(previewUv.toDouble())
    Tile("Time in the sun at UV ${formatNumber(previewUv.toDouble(), 1)}", onInfo, modifier) {
        if (summary.peakUv <= 0.0) {
            Text("The sun is too weak today to burn or to make vitamin D.", style = MaterialTheme.typography.bodyMedium)
            return@Tile
        }
        UvLevelSlider(value = previewUv, peakUv = summary.peakUv, onChange = onPreviewUvChange)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SPF", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 12.dp))
            SlidingSelector(
                options = PreviewSpfChoices.map { if (it == Spf.Off) "None" else it.factor.toString() },
                selectedIndex = PreviewSpfChoices.indexOf(previewSpf),
                onSelect = { onPreviewSpfChange(PreviewSpfChoices[it]) },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(16.dp))
        ConcentricSundial(display, previewSpf)
        Spacer(Modifier.height(12.dp))
        Text(sunTimeCaption(display, previewSpf), style = MaterialTheme.typography.bodyMedium)
    }
}

private val PreviewSpfChoices = listOf(Spf.Off, Spf.Spf15, Spf.Spf30, Spf.Spf50)

/**
 * UV-index slider spanning 0 to [MAX_REALISTIC_UV]. The track is painted with the app's WHO/EPA
 * UV-band gradient (green → yellow → orange → red → purple) so the position itself reads as a UV
 * level. The trailing "Peak" button is both the day-peak reference and a one-tap reset.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UvLevelSlider(value: Float, peakUv: Double, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = value.coerceIn(0f, MAX_REALISTIC_UV),
            onValueChange = onChange,
            valueRange = 0f..MAX_REALISTIC_UV,
            modifier = Modifier.weight(1f),
            thumb = { Box(Modifier.size(24.dp).background(Color.White, CircleShape).border(2.dp, LocalSkyPalette.current.content, CircleShape)) },
            track = { UvGradientTrack() },
        )
        TextButton(onClick = { onChange(peakUv.toFloat()) }) {
            Text("Peak ${formatNumber(peakUv, 1)}", style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * Full-width gradient bar standing in for the slider track. Stops sit at the shared [UvBandStops]
 * breakpoints, smoothly interpolated — so the bar mirrors the colors used everywhere else in the app.
 */
@Composable
private fun UvGradientTrack() {
    val stops = remember {
        val banded = UvBandStops.map { (uv, color) ->
            (uv / MAX_REALISTIC_UV).toFloat().coerceIn(0f, 1f) to color
        }
        (banded + (1f to banded.last().second)).toTypedArray()
    }
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        drawRoundRect(
            brush = Brush.horizontalGradient(colorStops = stops),
            cornerRadius = CornerRadius(size.height / 2f),
        )
    }
}

private data class ArcTick(val minutes: Double, val label: String, val showMinutes: Boolean = true)

/** Spoken summary of the sundial's key boundaries for accessibility services. */
private fun sundialDescription(summary: SkinSummary): String {
    fun minutes(m: Double?) = m?.let { "${it.toInt()} minutes" } ?: "not reached at this UV level"
    return "Sun dial at UV ${formatNumber(summary.peakUv, 1)}: first reddening in " +
        "${minutes(summary.minutesToFirstReddening)}, sunburn in ${minutes(summary.minutesToSunburn)}, " +
        "adequate vitamin D in ${minutes(summary.minutesToAdequateVitD)}."
}

@Composable
private fun ConcentricSundial(summary: SkinSummary, previewSpf: Spf) {
    val sky = LocalSkyPalette.current
    val onSurface = sky.content
    val shield = if (sky.isDark) ShieldBlueOnDark else ShieldBlue
    // The dial can't grow with the text size, so its labels only follow it part of the way.
    val labelSize = 10.sp * minOf(1f, 1.15f / LocalDensity.current.fontScale)
    val labelStyle = MaterialTheme.typography.labelSmall.copy(fontSize = labelSize, color = onSurface)
    val shieldLabelStyle = labelStyle.copy(fontWeight = FontWeight.Bold)
    val textMeasurer = rememberTextMeasurer()

    val burnStops = burnStops(summary)
    val burnTicks = dedupTicks(burnTicks(summary))
    val vitDStops = vitDStops(summary)
    val vitDTicks = dedupTicks(vitDTicks(summary))

    // SPF what-if overlay: the bare-skin reddening line and the decay-aware protected one. The
    // shaded arc between them is the extra safe time this SPF buys before first reddening.
    val bareReddening = summary.minutesToFirstReddening
    val protReddening = if (previewSpf != Spf.Off) summary.protectedMinutesToBurn(previewSpf, 1.0) else null
    val protTicks = protReddening
        ?.takeIf { it < BURN_DIAL_MINUTES }
        ?.let { listOf(ArcTick(it, "SPF ${previewSpf.factor}")) }
        .orEmpty()

    Box(Modifier.fillMaxWidth().aspectRatio(2f)) {
        Canvas(
            Modifier.fillMaxSize().semantics {
                contentDescription = sundialDescription(summary)
            },
        ) {
            val burnStroke = BurnStroke.toPx()
            val vitDStroke = VitDStroke.toPx()
            val labelGap = LabelGap.toPx()
            val outerLabelBand = 26.dp.toPx()
            // Room beside the ring for the widest label ("Reddening").
            val sideLabelBand = labelGap + burnStroke / 2f + textMeasurer.measure("Reddening", labelStyle).size.width
            val outerRadius = minOf(
                size.width / 2f - sideLabelBand,
                size.height - outerLabelBand - burnStroke / 2f,
            )
            val center = Offset(size.width / 2f, size.height - burnStroke / 2f - 2.dp.toPx())

            // Inner arc small enough that its inside-anchored labels fit between the two
            // strokes without colliding with either.
            val vitDOuter = (outerRadius - burnStroke / 2f) * 0.62f

            drawGradientArc(center, outerRadius, burnStroke, burnStops)
            drawGradientArc(center, vitDOuter, vitDStroke, vitDStops)

            // Extra-safe band (under the ticks so they stay crisp). When protected reddening runs
            // off the 6 h dial it's clamped, so the band simply fills to the end.
            if (bareReddening != null && protReddening != null && protReddening > bareReddening) {
                drawArcBand(
                    center = center,
                    radius = outerRadius,
                    stroke = burnStroke,
                    fromMinutes = bareReddening,
                    toMinutes = protReddening,
                    axisMax = BURN_DIAL_MINUTES,
                    color = shield.copy(alpha = 0.55f),
                )
            }

            drawTicks(center, outerRadius, burnStroke, burnTicks, BURN_DIAL_MINUTES, onSurface)
            drawTicks(center, vitDOuter, vitDStroke, vitDTicks, VITD_DIAL_MINUTES, onSurface)
            if (protTicks.isNotEmpty()) {
                drawTicks(center, outerRadius, burnStroke, protTicks, BURN_DIAL_MINUTES, shield)
            }

            val outerLabels = burnTicks.map { it to labelStyle } + protTicks.map { it to shieldLabelStyle }
            drawOuterLabels(center, outerRadius + burnStroke / 2f + labelGap, outerLabels, textMeasurer)
            drawInnerLabels(center, vitDTicks, labelStyle, textMeasurer)
        }
    }
}

/** Highlight a sweep of the burn arc between two minute marks (used for the SPF extra-safe band). */
private fun DrawScope.drawArcBand(
    center: Offset,
    radius: Float,
    stroke: Float,
    fromMinutes: Double,
    toMinutes: Double,
    axisMax: Double,
    color: Color,
) {
    val fromFrac = (fromMinutes / axisMax).coerceIn(0.0, 1.0)
    val toFrac = (toMinutes / axisMax).coerceIn(0.0, 1.0)
    if (toFrac <= fromFrac) return
    drawArc(
        color = color,
        startAngle = (180.0 + 180.0 * fromFrac).toFloat(),
        sweepAngle = (180.0 * (toFrac - fromFrac)).toFloat(),
        useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = Size(radius * 2, radius * 2),
        style = Stroke(width = stroke, cap = StrokeCap.Butt),
    )
}

/** Day-tab burn-bar gradient positioned on the 6 h axis via t_med = minutesToFirstReddening. */
private fun burnStops(summary: SkinSummary): List<Pair<Float, Color>> {
    val tMed = summary.minutesToFirstReddening
    if (tMed == null || tMed <= 0.0) {
        return listOf(0f to BurnTier.Safe.color(), 1f to BurnTier.Safe.color())
    }
    val raw = BurnTier.entries.map { tier ->
        (tier.minFractionOfMed * tMed / BURN_DIAL_MINUTES).toFloat().coerceIn(0f, 1f) to tier.color()
    }
    return clampToFullRange(raw, finalColor = BurnTier.SeriousBurn.color())
}

private fun vitDStops(summary: SkinSummary): List<Pair<Float, Color>> {
    val tFull = summary.minutesToAdequateVitD
    if (tFull == null || tFull <= 0.0) {
        return listOf(0f to VitDTrace, 1f to VitDTrace)
    }
    fun frac(min: Double) = (min / VITD_DIAL_MINUTES).toFloat().coerceIn(0f, 1f)
    val raw = listOf(
        0f to VitDTrace,
        frac(tFull * 0.25) to VitDLow,
        frac(tFull * 0.5) to VitDAdequate,
        frac(tFull) to VitDSufficient,
    )
    return clampToFullRange(raw, finalColor = VitDSufficient)
}

/**
 * Make sure a stops list begins at 0 and ends at 1, and that positions are strictly
 * non-decreasing. Per-segment lerping relies on a well-formed monotonic list.
 */
private fun clampToFullRange(
    stops: List<Pair<Float, Color>>,
    finalColor: Color,
): List<Pair<Float, Color>> {
    val sanitized = stops.fold(mutableListOf<Pair<Float, Color>>()) { acc, (pos, color) ->
        val last = acc.lastOrNull()
        when {
            last == null -> acc.add(pos to color)
            pos < last.first -> acc.add(last.first to color)
            else -> acc.add(pos to color)
        }
        acc
    }
    if (sanitized.first().first > 0f) sanitized.add(0, 0f to sanitized.first().second)
    if (sanitized.last().first < 1f) sanitized.add(1f to finalColor)
    return sanitized
}

private fun burnTicks(summary: SkinSummary): List<ArcTick> {
    val ticks = mutableListOf<ArcTick>()
    summary.minutesToFirstReddening?.takeIf { it < BURN_DIAL_MINUTES }
        ?.let { ticks += ArcTick(it, "Reddening") }
    summary.minutesToSunburn?.takeIf { it < BURN_DIAL_MINUTES }
        ?.let { ticks += ArcTick(it, "Sunburn") }
    ticks += ArcTick(BURN_DIAL_MINUTES, "6h", showMinutes = false)
    return ticks
}

private fun vitDTicks(summary: SkinSummary): List<ArcTick> {
    val tFull = summary.minutesToAdequateVitD
    val ticks = mutableListOf<ArcTick>()
    summary.minutesToTraceVitD?.takeIf { it < VITD_DIAL_MINUTES }
        ?.let { ticks += ArcTick(it, "Low") }
    summary.minutesToLowVitD?.takeIf { it < VITD_DIAL_MINUTES }
        ?.let { ticks += ArcTick(it, "Adequate") }
    if (tFull != null && tFull < VITD_DIAL_MINUTES) {
        ticks += ArcTick(tFull, "Sufficient")
    }
    ticks += ArcTick(VITD_DIAL_MINUTES, "30m", showMinutes = false)
    return ticks
}

/** Walk ticks in time order; drop any landing within [TICK_MIN_GAP_MINUTES] of a kept tick. */
private fun dedupTicks(ticks: List<ArcTick>): List<ArcTick> =
    ticks.sortedBy { it.minutes }.fold(mutableListOf()) { acc, t ->
        val last = acc.lastOrNull()
        if (last == null || t.minutes - last.minutes >= TICK_MIN_GAP_MINUTES) acc.add(t)
        acc
    }

/**
 * Draw the half-arc as [GRADIENT_SEGMENTS] small slices, each colored by interpolating
 * [stops] at the slice's midpoint. Compose has no native gradient-along-arc primitive; this
 * is the standard substitute and reads as continuous at typical phone DPIs.
 */
private fun DrawScope.drawGradientArc(
    center: Offset,
    radius: Float,
    stroke: Float,
    stops: List<Pair<Float, Color>>,
) {
    val topLeft = Offset(center.x - radius, center.y - radius)
    val arcSize = Size(radius * 2, radius * 2)
    val sweepPerSeg = 180f / GRADIENT_SEGMENTS
    for (i in 0 until GRADIENT_SEGMENTS) {
        val midFrac = (i + 0.5f) / GRADIENT_SEGMENTS
        drawArc(
            color = colorAtStop(stops, midFrac),
            startAngle = 180f + sweepPerSeg * i,
            sweepAngle = sweepPerSeg + 0.5f,        // 0.5° overlap erases seams between segments
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt),
        )
    }
    // Round the two ends; the slices themselves must stay butt-capped to blend.
    drawCircle(colorAtStop(stops, 0f), stroke / 2f, Offset(center.x - radius, center.y))
    drawCircle(colorAtStop(stops, 1f), stroke / 2f, Offset(center.x + radius, center.y))
}

private fun colorAtStop(stops: List<Pair<Float, Color>>, frac: Float): Color {
    if (frac <= stops.first().first) return stops.first().second
    if (frac >= stops.last().first) return stops.last().second
    for (i in 0 until stops.lastIndex) {
        val (f0, c0) = stops[i]
        val (f1, c1) = stops[i + 1]
        if (frac in f0..f1) {
            if (f1 == f0) return c1
            return lerp(c0, c1, ((frac - f0) / (f1 - f0)).coerceIn(0f, 1f))
        }
    }
    return stops.last().second
}

private fun DrawScope.drawTicks(
    center: Offset,
    radius: Float,
    stroke: Float,
    ticks: List<ArcTick>,
    axisMax: Double,
    color: Color,
) {
    val tickHalf = stroke / 2f + 2.dp.toPx()
    val tickWidth = 1.5.dp.toPx()
    ticks.forEach { tick ->
        val (c, s) = arcCosSin(tick.minutes, axisMax)
        drawLine(
            color = color,
            start = Offset(center.x + c * (radius - tickHalf), center.y + s * (radius - tickHalf)),
            end = Offset(center.x + c * (radius + tickHalf), center.y + s * (radius + tickHalf)),
            strokeWidth = tickWidth,
        )
    }
}

/**
 * Burn-ring labels, name over time, placed just outside the ring. Ticks that sit close together
 * would overlap, so on each side labels are placed bottom-up and pushed above the previous one.
 */
private fun DrawScope.drawOuterLabels(
    center: Offset,
    labelRadius: Float,
    ticks: List<Pair<ArcTick, TextStyle>>,
    measurer: TextMeasurer,
) {
    ticks
        .map { (tick, style) -> Triple(arcCosSin(tick.minutes, BURN_DIAL_MINUTES), tick, style) }
        .sortedByDescending { (cosSin) -> cosSin.second }
        .groupBy { (cosSin) -> cosSin.first < 0f }
        .values
        .forEach { side ->
            side.fold(Float.POSITIVE_INFINITY) { ceiling, (cosSin, tick, style) ->
                val (c, s) = cosSin
                val text = if (tick.showMinutes) "${tick.label}\n${formatMinutes(tick.minutes)}" else tick.label
                val align = if (c < 0f) TextAlign.End else TextAlign.Start
                val layout = measurer.measure(text, style.copy(textAlign = align, lineHeight = 1.2.em))
                val (w, h) = layout.size.width.toFloat() to layout.size.height.toFloat()
                val left = (center.x + c * labelRadius - w * (1f - c) / 2f).coerceIn(0f, (size.width - w).coerceAtLeast(0f))
                val top = minOf(center.y + s * labelRadius - h * (1f - s) / 2f, ceiling - h)
                drawText(layout, topLeft = Offset(left, top))
                top
            }
        }
}

/** Vitamin-D levels as a short list inside the inner ring, where they can't collide with its ticks. */
private fun DrawScope.drawInnerLabels(
    center: Offset,
    ticks: List<ArcTick>,
    style: TextStyle,
    measurer: TextMeasurer,
) {
    val levels = ticks.filter { it.showMinutes }.map { "${it.label} ${formatMinutes(it.minutes)}" }
        .ifEmpty { listOf("over 30m") }
    val layout = measurer.measure(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Vitamin D") }
            levels.forEach { append("\n$it") }
        },
        style.copy(textAlign = TextAlign.Center, lineHeight = 1.3.em),
    )
    drawText(layout, topLeft = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height + 6.dp.toPx()))
}

private fun arcCosSin(minutes: Double, axisMax: Double): Pair<Float, Float> {
    val frac = (minutes / axisMax).coerceIn(0.0, 1.0)
    val theta = (180.0 + 180.0 * frac) * PI / 180.0
    return cos(theta).toFloat() to sin(theta).toFloat()
}

/** One plain sentence under the dial: what the chosen UV level and sunscreen mean for this skin. */
internal fun sunTimeCaption(summary: SkinSummary, previewSpf: Spf): String {
    val bare = summary.minutesToFirstReddening ?: return "You won't burn at this UV level."
    val vitD = summary.minutesToAdequateVitD
    val protected = summary.protectedMinutesToBurn(previewSpf, 1.0)
    return when {
        previewSpf != Spf.Off && protected != null ->
            "With SPF ${previewSpf.factor}, your skin starts to redden after about ${formatMinutes(protected)} " +
                "instead of ${formatMinutes(bare)}."
        vitD != null && vitD < bare ->
            "About ${formatMinutes(vitD)} is enough for vitamin D. Your skin starts to redden after about ${formatMinutes(bare)}."
        else -> "Your skin starts to redden after about ${formatMinutes(bare)}."
    }
}

private fun formatMinutes(min: Double): String {
    val total = min.coerceAtLeast(0.0).toInt()
    return if (total < 60) "${total}m" else "${total / 60}h ${total % 60}m"
}
