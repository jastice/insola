package com.insola.uv.dashboard

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Time-of-day theme colors driven by solar elevation.
 *
 * The sky is one vertical gradient ([top] → [bottom]) behind the whole screen. Tiles are a
 * translucent [card] tint over it, so they always share its hue. [sheet] is the opaque equivalent
 * for surfaces that float above the sky (bottom sheets, dialogs, the tab bar).
 *
 * Solar elevation is location-aware: the equator at noon reaches the bright end of the palette,
 * while polar winter stays near the twilight/night end without ever brightening up.
 */
data class SkyPalette(
    /** True when the sky is dark, i.e. [content] is light. Also drives the system-bar icon color. */
    val isDark: Boolean,
    val top: Color,
    val bottom: Color,
    val card: Color,
    val sheet: Color,
    /** Primary text and icons, on any of the surfaces above. */
    val content: Color,
    /** Supporting text; still ≥ 4.5:1 on every surface (pinned by SkyThemeTest). */
    val secondary: Color,
    /** Translucent wells: bar tracks, selector backgrounds, grid lines. */
    val fill: Color,
) {
    val background: Brush get() = Brush.verticalGradient(listOf(top, bottom))
}

internal val LocalSkyPalette = staticCompositionLocalOf { skyPalette(45.0) }

/**
 * Elevation at which the palette switches between its light-text and dark-text families. It is a
 * step, not a blend: any mid-brightness sky halfway between would leave neither text color legible.
 */
internal const val DAYLIGHT_ELEVATION_DEG = 4.0

private data class SkyStop(val elevDeg: Double, val top: Color, val bottom: Color, val card: Color, val sheet: Color)

private val NightStops = listOf(
    SkyStop(-18.0, Color(0xFF070D26), Color(0xFF262B68), Color(0x17FFFFFF), Color(0xFF161D45)),
    SkyStop(-12.0, Color(0xFF0C1440), Color(0xFF2F3478), Color(0x17FFFFFF), Color(0xFF1B2250)),
    SkyStop(-6.0, Color(0xFF1E2058), Color(0xFF553874), Color(0x40150A30), Color(0xFF251F4C)),
    SkyStop(0.0, Color(0xFF33265F), Color(0xFF8F435C), Color(0x66200D38), Color(0xFF32204C)),
    SkyStop(DAYLIGHT_ELEVATION_DEG, Color(0xFF3A2A66), Color(0xFF93444F), Color(0x66200D38), Color(0xFF38224C)),
)

private val DayStops = listOf(
    SkyStop(DAYLIGHT_ELEVATION_DEG, Color(0xFFFFC48C), Color(0xFFFFE9D2), Color(0x8CFFFFFF), Color(0xFFFFF4E8)),
    SkyStop(10.0, Color(0xFFFFCF85), Color(0xFFFFF0D4), Color(0x8CFFFFFF), Color(0xFFFFF7E8)),
    SkyStop(20.0, Color(0xFFFFD877), Color(0xFFFFF4DA), Color(0x8CFFFFFF), Color(0xFFFFF9EA)),
    SkyStop(45.0, Color(0xFFFFD95E), Color(0xFFFFF6DD), Color(0x8CFFFFFF), Color(0xFFFFFAEB)),
    SkyStop(70.0, Color(0xFFFFDB4D), Color(0xFFFFF7DC), Color(0x8CFFFFFF), Color(0xFFFFFAEA)),
)

fun skyPalette(elevationDeg: Double): SkyPalette {
    val isDark = elevationDeg < DAYLIGHT_ELEVATION_DEG
    val sky = interpolate(if (isDark) NightStops else DayStops, elevationDeg)
    return SkyPalette(
        isDark = isDark,
        top = sky.top,
        bottom = sky.bottom,
        card = sky.card,
        sheet = sky.sheet,
        content = if (isDark) Color(0xFFF6F3FF) else Color(0xFF2B2108),
        secondary = if (isDark) Color(0xFFDDD6EA) else Color(0xFF5C4A20),
        fill = if (isDark) Color(0x2BFFFFFF) else Color(0x225A4300),
    )
}

private fun interpolate(stops: List<SkyStop>, elevationDeg: Double): SkyStop {
    val e = elevationDeg.coerceIn(stops.first().elevDeg, stops.last().elevDeg)
    val (a, b) = stops.zipWithNext().first { (_, b) -> e <= b.elevDeg }
    val t = ((e - a.elevDeg) / (b.elevDeg - a.elevDeg)).toFloat()
    return SkyStop(
        elevDeg = e,
        top = lerp(a.top, b.top, t),
        bottom = lerp(a.bottom, b.bottom, t),
        card = lerp(a.card, b.card, t),
        sheet = lerp(a.sheet, b.sheet, t),
    )
}
