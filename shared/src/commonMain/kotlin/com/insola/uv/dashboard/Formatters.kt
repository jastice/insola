package com.insola.uv.dashboard

import com.insola.uv.dose.BurnTier
import com.insola.uv.dose.VitaminDModel
import kotlin.math.round
import kotlin.time.Duration

internal fun formatNumber(value: Double, decimals: Int): String {
    if (value.isNaN() || value.isInfinite()) return "—"
    val factor = listOf(1.0, 10.0, 100.0, 1000.0).getOrElse(decimals) { 1.0 }
    val rounded = round(value * factor) / factor
    return if (decimals == 0) rounded.toLong().toString()
    else {
        val s = rounded.toString()
        val dotIdx = s.indexOf('.')
        if (dotIdx < 0) "$s.${"0".repeat(decimals)}"
        else {
            val frac = s.substring(dotIdx + 1).padEnd(decimals, '0').take(decimals)
            s.substring(0, dotIdx) + "." + frac
        }
    }
}

internal fun formatClock(hourOfDay: Double): String {
    // The scrubber clamps to 24.0; display end-of-day as 23:59 rather than rolling minutes into
    // an out-of-band hour or showing a misleading "23:00".
    // The epsilon keeps a picked 13:20 (13.3333… h) from truncating to 13:19.
    val totalMinutes = (hourOfDay * 60 + 1e-6).toInt().coerceIn(0, 24 * 60 - 1)
    val hh = totalMinutes / 60
    val mm = totalMinutes % 60
    return hh.toString().padStart(2, '0') + ":" + mm.toString().padStart(2, '0')
}

internal fun formatDuration(d: Duration): String {
    val totalMinutes = d.inWholeMinutes.coerceAtLeast(0)
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return when {
        h <= 0 -> "${m}m"
        m == 0L -> "${h}h"
        else -> "${h}h ${m}m"
    }
}

internal fun vitaminDLabel(bucket: VitaminDModel.Bucket): String = when (bucket) {
    VitaminDModel.Bucket.None -> "None"
    VitaminDModel.Bucket.Trace -> "Trace"
    VitaminDModel.Bucket.Low -> "Low"
    VitaminDModel.Bucket.Adequate -> "Adequate"
    VitaminDModel.Bucket.Sufficient -> "Sufficient"
}

/** Share of the burn bar spent on the way to the first-reddening limit; the rest covers up to 4× it. */
private const val BURN_LIMIT_POSITION = 0.5

/**
 * Position (0..1) of a dose on the burn bar, given as a fraction of the user's limit. The scale is
 * stretched below the limit so "40% of your limit" doesn't look like a nearly empty bar.
 */
internal fun burnBarPosition(fractionOfLimit: Double): Double {
    val f = fractionOfLimit.coerceIn(0.0, BurnTier.CEILING_FRACTION_OF_MED)
    return if (f <= 1.0) {
        f * BURN_LIMIT_POSITION
    } else {
        BURN_LIMIT_POSITION + (f - 1.0) / (BurnTier.CEILING_FRACTION_OF_MED - 1.0) * (1.0 - BURN_LIMIT_POSITION)
    }
}
