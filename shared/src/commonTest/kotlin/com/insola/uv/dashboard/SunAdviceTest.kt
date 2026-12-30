package com.insola.uv.dashboard

import com.insola.uv.dev.Fixtures
import com.insola.uv.domain.AttenuationTimeline
import com.insola.uv.domain.OutdoorSession
import com.insola.uv.domain.SkinProfile
import com.insola.uv.domain.Spf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SunAdviceTest {

    private val day = Fixtures.berlinSummer.day

    private fun advice(
        hour: Double,
        sessions: List<Pair<Double, Double?>> = emptyList(),
        sunscreenAt: Double? = null,
    ): String = sunAdvice(
        DashboardCompute.compute(
            day = day,
            hourOfDay = hour,
            profile = SkinProfile.Default,
            sessions = sessions.map { (a, b) -> OutdoorSession(day.hourToInstant(a), b?.let(day::hourToInstant)) },
            attenuation = AttenuationTimeline(
                listOfNotNull(sunscreenAt?.let { AttenuationTimeline.Patch(day.hourToInstant(it), Spf.Spf30.transmittance) }),
            ),
        ),
    )

    @Test
    fun bareSkinAtNoon_givesTimeWithMargin_roundedDown() {
        // 1 MED (3.9) at UV ~7 is ~33 min; with the 0.8 margin that's ~27, shown as 25.
        assertEquals("You can go out for about 25m, then cover up.", advice(13.0))
        assertEquals("Fine for about 25m, then cover up.", advice(13.0, sessions = listOf(13.0 to null)))
    }

    @Test
    fun almostAtTheLimit_saysCoverUpNow() =
        assertEquals("Cover up or put on sunscreen now.", advice(13.0, sessions = listOf(12.55 to null)))

    @Test
    fun overTheLimit_isAboutShadeByDay_andRestAtNight() {
        val longDay = listOf(11.0 to 14.0)
        assertEquals("You've had enough sun today. Find shade or cover up.", advice(14.5, longDay))
        assertEquals("You've had a lot of sun today. Give your skin a rest.", advice(23.0, longDay))
    }

    @Test
    fun freshSunscreen_isLimitedByReapplyTime_notByTheOptimisticProjection() =
        assertEquals("You're covered for now. Reapply by 13:30.", advice(12.0, sunscreenAt = 11.5))

    @Test
    fun wornOffSunscreen_asksToReapply() {
        assertEquals("Reapply sunscreen before you go out.", advice(13.0, sunscreenAt = 10.5))
        assertEquals("Reapply sunscreen now.", advice(13.0, listOf(12.9 to null), sunscreenAt = 10.5))
    }

    @Test
    fun darkHours_dontCountDownToATomorrowBurn() {
        assertEquals("The sun isn't strong yet.", advice(2.0))
        assertEquals("No strong sun for the rest of the day.", advice(23.0))
    }

    @Test
    fun reapplyTime_comesEarlier_whenFadingSunscreenWontLastTwoHours() {
        // Most of the limit is already used, so the fading sunscreen stops being enough before 2 hours.
        val text = advice(12.0, sessions = listOf(11.0 to 11.52), sunscreenAt = 11.75)
        val reapplyBy = text.substringAfter("Reapply by ").removeSuffix(".")
        assertTrue(reapplyBy > "12:00" && reapplyBy < "13:45", text)
    }
}
