package com.insola.uv.dashboard

import com.insola.uv.dev.Fixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CurveSmoothingTest {

    @Test
    fun curve_passesThroughSamples_andNeverOvershootsThem() {
        val spiky = listOf(0.0, 0.0, 0.0, 9.0, 0.2, 0.2, 7.0, 7.0, 0.0)
        (Fixtures.all.map { it.day.hourlyUv } + listOf(spiky)).forEach { values ->
            val tangents = monotoneTangents(values)
            values.zipWithNext().forEachIndexed { i, (a, b) ->
                assertEquals(a, smoothValueAt(values, tangents, i.toDouble()), 1e-9)
                (0..20).map { smoothValueAt(values, tangents, i + it / 20.0) }.forEach { y ->
                    assertTrue(y >= minOf(a, b) - 1e-9 && y <= maxOf(a, b) + 1e-9, "segment $i: $y not in $a..$b")
                }
            }
            assertEquals(values.last(), smoothValueAt(values, tangents, values.lastIndex.toDouble()), 1e-9)
        }
    }
}
