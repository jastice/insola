package com.insola.uv.dashboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertTrue

class SkyThemeTest {

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test
    fun textIsReadable_onEverySurface_atEverySunHeight() {
        generateSequence(-30.0) { it + 0.25 }.takeWhile { it <= 90.0 }.forEach { elevation ->
            val sky = skyPalette(elevation)
            val surfaces = mapOf(
                "top" to sky.top,
                "bottom" to sky.bottom,
                "card at top" to sky.card.compositeOver(sky.top),
                "card at bottom" to sky.card.compositeOver(sky.bottom),
                "sheet" to sky.sheet,
                "control at top" to sky.fill.compositeOver(sky.top),
            )
            surfaces.forEach { (name, surface) ->
                val content = contrast(sky.content, surface)
                assertTrue(content >= 4.5f, "content on $name at $elevation°: $content")
                if (!name.startsWith("control")) {
                    val secondary = contrast(sky.secondary, surface)
                    assertTrue(secondary >= 4.5f, "secondary on $name at $elevation°: $secondary")
                }
            }
        }
    }
}
