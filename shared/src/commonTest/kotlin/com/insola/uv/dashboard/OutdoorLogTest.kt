package com.insola.uv.dashboard

import com.insola.uv.domain.OutdoorSession
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OutdoorLogTest {

    private fun at(time: String) = Instant.parse("2026-07-02T${time}Z")
    private val now = at("14:00:00")
    private val morning = OutdoorSession(at("09:00:00"), at("10:00:30"))

    @Test
    fun validEntries_areAccepted_includingOnesTouchingAnother() {
        assertNull(sessionProblem(OutdoorSession(at("11:00:00"), at("12:00:00")), listOf(morning), now))
        // Logged to the second, picked to the minute: 10:00 right after an entry shown as "10:00" is fine.
        assertNull(sessionProblem(OutdoorSession(at("10:00:00"), at("11:00:00")), listOf(morning), now))
        assertNull(sessionProblem(OutdoorSession(at("13:00:00")), listOf(morning), now))
    }

    @Test
    fun impossibleEntries_nameTheProblem() {
        fun problem(start: String, end: String?) =
            sessionProblem(OutdoorSession(at(start), end?.let(::at)), listOf(morning), now)
        assertEquals(SessionProblem.InFuture, problem("15:00:00", null))
        assertEquals(SessionProblem.InFuture, problem("13:00:00", "14:30:00"))
        assertEquals(SessionProblem.EndsBeforeStart, problem("12:00:00", "11:00:00"))
        assertEquals(SessionProblem.EndsBeforeStart, problem("12:00:00", "12:00:00"))
        assertEquals(SessionProblem.Overlaps, problem("08:00:00", "13:00:00"))
        assertEquals(SessionProblem.Overlaps, problem("09:30:00", null))
    }

    @Test
    fun entryOverlappingARunningOne_isRejected() {
        val running = OutdoorSession(at("13:00:00"))
        assertEquals(
            SessionProblem.Overlaps,
            sessionProblem(OutdoorSession(at("12:00:00"), at("13:30:00")), listOf(running), now),
        )
    }
}
