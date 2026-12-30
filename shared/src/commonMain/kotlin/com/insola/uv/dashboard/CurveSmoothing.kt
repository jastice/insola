package com.insola.uv.dashboard

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Monotone cubic (Fritsch–Carlson) tangents for unit-spaced [values]. Unlike a plain spline the
 * resulting curve never overshoots its samples: no UV below zero at dawn, no invented peak.
 */
internal fun monotoneTangents(values: List<Double>): List<Double> {
    if (values.size < 2) return values.map { 0.0 }
    val slopes = values.zipWithNext { a, b -> b - a }
    val initial = listOf(slopes.first()) +
        slopes.zipWithNext { a, b -> if (a * b <= 0.0) 0.0 else (a + b) / 2.0 } +
        slopes.last()
    return slopes.foldIndexed(initial.toMutableList()) { i, m, slope ->
        if (abs(slope) < 1e-9) {
            m[i] = 0.0
            m[i + 1] = 0.0
        } else {
            val length = hypot(m[i] / slope, m[i + 1] / slope)
            if (length > 3.0) {
                m[i] = m[i] * 3.0 / length
                m[i + 1] = m[i + 1] * 3.0 / length
            }
        }
        m
    }
}

/** Height of the smoothed curve at fractional index [x]; used to seat markers exactly on the line. */
internal fun smoothValueAt(values: List<Double>, tangents: List<Double>, x: Double): Double {
    val i = floor(x).toInt().coerceIn(0, values.lastIndex - 1)
    val t = (x - i).coerceIn(0.0, 1.0)
    val t2 = t * t
    val t3 = t2 * t
    return (2 * t3 - 3 * t2 + 1) * values[i] +
        (t3 - 2 * t2 + t) * tangents[i] +
        (-2 * t3 + 3 * t2) * values[i + 1] +
        (t3 - t2) * tangents[i + 1]
}
