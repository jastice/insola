package com.insola.uv.dashboard

import com.insola.uv.domain.SkinSensitivity
import com.insola.uv.location.LocationSource

/** What a tile's info sheet can explain. */
internal enum class InfoTopic { Uv, Burn, VitaminD, Sunscreen, SkinType, Tan, SunTime }

/** Plain-language body first; [details] carries the exact numbers in small print. */
internal data class Explanation(val title: String, val body: List<String>, val details: List<String> = emptyList())

internal fun explain(topic: InfoTopic, state: DashboardState, mode: DayMode, source: LocationSource?): Explanation {
    val profile = state.profile
    val tan = profile.effectiveAcclimatizationFactor
    val percent = formatNumber(state.budgetPercent.coerceAtLeast(0.0), 0)
    return when (topic) {
        InfoTopic.Uv -> Explanation(
            title = "UV index",
            body = listOf(
                "The UV index says how strongly the sun can burn skin. Below 3 is low. From 3 up, shade, " +
                    "clothing or sunscreen are a good idea. From 8, avoid the midday sun.",
                "Touch and drag along the curve to see another time of day. Green marks when you were outside.",
            ) + if (mode == DayMode.LiveEstimate) {
                listOf("This is an estimate for a cloudless sky, because the real forecast hasn't loaded.")
            } else {
                emptyList()
            },
            details = listOfNotNull(
                "Sun height now: ${formatNumber(state.solarElevationDeg, 0)}° above the horizon",
                state.sunriseHour?.let { "Sunrise: ${formatClock(it)}" },
                state.sunsetHour?.let { "Sunset: ${formatClock(it)}" },
                when (source) {
                    LocationSource.Gps, null -> null
                    LocationSource.Manual -> "Location: picked by you"
                    LocationSource.LastKnown -> "Location: the last one your phone knew"
                    LocationSource.Ip -> "Location: approximate, from your internet connection"
                    LocationSource.Timezone -> "Location: approximate, from your time zone"
                },
            ),
        )
        InfoTopic.Burn -> Explanation(
            title = "Burn risk",
            body = listOfNotNull(
                "You've had about $percent% of the sun your skin can take today before it starts to redden.",
                "The mark in the middle of the bar is that limit. The next one is about where it becomes a sunburn.",
                "Your tan gives you some extra room, but it doesn't replace protection.".takeIf { tan > 1.0001 },
                "The times assume you stay in the sun from now on. Sunscreen is counted as it wears off, not at full strength. " +
                    "Skin varies, so treat them as a guide.",
            ),
            details = listOfNotNull(
                "UV dose so far: ${formatNumber(state.accumulatedDose, 2)} UV index hours",
                "Your limit (minimal erythemal dose): ${formatNumber(profile.effectiveMedUvIndexHours, 1)} UV index hours",
                "Without a tan: ${formatNumber(profile.phototype.medThresholdUvIndexHours, 1)}, raised ×${formatNumber(tan, 1)}"
                    .takeIf { tan > 1.0001 },
            ),
        )
        InfoTopic.VitaminD -> Explanation(
            title = "Vitamin D",
            body = listOf(
                "A rough estimate of the vitamin D your skin made from today's sun. Your body needs far less sun " +
                    "for this than it takes to burn.",
                "Once it says Sufficient, staying out longer adds little and only raises your burn risk.",
                "Early and late in the day the sun is too low to help much, even when it's bright.",
            ),
            details = listOf("Assumes about a quarter of your skin is uncovered, for example face, arms and hands."),
        )
        InfoTopic.Sunscreen -> Explanation(
            title = "Sunscreen",
            body = listOf(
                "The blue line shows how your protection fades over the next 4 hours. When it drops into the red area, " +
                    "it's time to put on more.",
                "Most people use less than the bottle's label assumes, so the app counts on about half its protection.",
                "Reapply every 2 hours, and after swimming or sweating.",
            ),
            details = state.activeAttenuation?.let {
                listOf(
                    "Protection now: about SPF ${formatNumber(1.0 / state.effectiveTransmittance, 0)}",
                    "When applied: about SPF ${formatNumber(it.initialSpf, 0)}",
                )
            }.orEmpty(),
        )
        InfoTopic.SkinType -> Explanation(
            title = "Skin type",
            body = listOf(
                "Pick the one that matches how your untanned skin reacts to sun, not only its color.",
            ) + SkinSensitivity.entries.map { "${it.name}: ${it.description}" },
            details = listOf("Based on the Fitzpatrick scale."),
        )
        InfoTopic.Tan -> Explanation(
            title = "Tan",
            body = listOf(
                "Skin that has had regular sun lately burns more slowly. Pick your current state; it fades again " +
                    "within 4 to 6 weeks.",
                "A tan is a sign of skin damage, so it's not a safe way to protect yourself.",
            ),
            details = listOfNotNull(
                "Your limit is ×${formatNumber(tan, 1)} that of untanned skin",
                "Skin type ${profile.phototype.name} can't build up more than that"
                    .takeIf { tan < profile.acclimatization.factor - 1e-9 },
            ),
        )
        InfoTopic.SunTime -> Explanation(
            title = "Time in the sun",
            body = listOf(
                "The outer ring covers 6 hours and shows when your skin would redden and burn. The inner ring covers " +
                    "30 minutes and shows how fast you make vitamin D.",
                "Slide to try another UV level, or pick a sunscreen to see how much time it adds. The blue part is the time gained.",
                "Sunscreen adds less time than its number suggests, because it wears off.",
            ),
            details = listOf(
                "Your limit (minimal erythemal dose): ${formatNumber(profile.effectiveMedUvIndexHours, 1)} UV index hours",
            ),
        )
    }
}
