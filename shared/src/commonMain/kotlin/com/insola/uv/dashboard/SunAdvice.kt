package com.insola.uv.dashboard

import com.insola.uv.domain.AttenuationTimeline
import com.insola.uv.dose.BurnModel
import kotlinx.datetime.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** Leave a margin before the projected first reddening, so "then cover up" comes in time. */
private const val ADVICE_SAFETY_MARGIN = 0.8

/** Below this the UV is negligible: the sun is down or barely up. */
private const val NEGLIGIBLE_UV = 0.1

/** The one-line answer at the top of the Day tab: what should I do about the sun right now? */
internal fun sunAdvice(state: DashboardState): String {
    // Judge "low risk" on bare skin: an all-clear must not hinge on sunscreen staying put.
    val bareSkinCanRedden = BurnModel.timeToThreshold(
        now = state.now,
        forecast = state.day.forecast,
        profile = state.profile,
        assumedFactor = 1.0,
        alreadyAccumulated = state.accumulatedDose,
    ) != null
    val patch = state.activeAttenuation
    val wearingSunscreen = state.attenuation.transmittanceAt(state.now) < 1.0
    val safeFor = (state.timeToFirstReddening ?: Duration.INFINITE) * ADVICE_SAFETY_MARGIN
    val untilReapply = patch?.let { minOf(reapplyAt(state, it) - state.now, safeFor) }
    val out = state.isCurrentlyOutside
    return when {
        state.budgetPercent >= 100.0 && state.currentUv >= 1.0 ->
            "You've had enough sun today. Find shade or cover up."
        state.budgetPercent >= 100.0 ->
            "You've had a lot of sun today. Give your skin a rest."
        !bareSkinCanRedden && state.currentUv < NEGLIGIBLE_UV -> "No strong sun for the rest of the day."
        !bareSkinCanRedden -> "Low burn risk for the rest of the day."
        state.currentUv < NEGLIGIBLE_UV -> "The sun isn't strong yet."
        wearingSunscreen && (patch == null || isInReapplyZone(state.attenuation, state.reapplyAdvisor, state.now)) ->
            if (out) "Reapply sunscreen now." else "Reapply sunscreen before you go out."
        untilReapply != null && safeFor >= 10.minutes ->
            "You're covered for now. Reapply by ${formatClock(state.nowHour + untilReapply.inWholeMilliseconds / 3_600_000.0)}."
        safeFor < 10.minutes ->
            if (out) "Cover up or put on sunscreen now." else "Cover up or put on sunscreen before you go out."
        out -> "Fine for about ${formatDuration(safeFor.roundedDown())}, then cover up."
        else -> "You can go out for about ${formatDuration(safeFor.roundedDown())}, then cover up."
    }
}

/**
 * When the decay line asks for more: once it dips into the chart's red zone, and after the
 * recommended 2 hours at the latest.
 */
private fun reapplyAt(state: DashboardState, patch: AttenuationTimeline.Patch): Instant {
    val latest = patch.appliedAt + AttenuationTimeline.REAPPLY_HINT_DURATION
    return generateSequence(state.now) { it + 1.minutes }
        .takeWhile { it < latest }
        .firstOrNull { isInReapplyZone(state.attenuation, state.reapplyAdvisor, it) }
        ?: latest
}

/** Round *down* to a natural step, so the advice never sounds more precise or generous than it is. */
private fun Duration.roundedDown(): Duration {
    val step = if (inWholeMinutes < 60) 5 else 15
    return (inWholeMinutes / step * step).minutes
}
