package com.insola.uv.dashboard

import com.insola.uv.domain.OutdoorSession
import kotlinx.datetime.Instant
import kotlin.time.Duration.Companion.minutes

/** Why an edited outdoor entry can't be saved; [message] is shown right in the time picker. */
internal enum class SessionProblem(val message: String) {
    InFuture("That time hasn't happened yet."),
    EndsBeforeStart("Coming back in has to be after going out."),
    Overlaps("This overlaps another entry."),
}

/** Times are picked to the minute but logged to the millisecond, so touching entries may overlap by seconds. */
private val OVERLAP_TOLERANCE = 1.minutes

/** Checks [candidate] against the [others] already logged. Open entries count as running until [now]. */
internal fun sessionProblem(
    candidate: OutdoorSession,
    others: List<OutdoorSession>,
    now: Instant,
): SessionProblem? {
    val end = candidate.effectiveEnd(now)
    return when {
        candidate.start > now || end > now -> SessionProblem.InFuture
        candidate.end != null && end <= candidate.start -> SessionProblem.EndsBeforeStart
        others.any {
            minOf(end, it.effectiveEnd(now)) - maxOf(candidate.start, it.start) >= OVERLAP_TOLERANCE
        } -> SessionProblem.Overlaps
        else -> null
    }
}
