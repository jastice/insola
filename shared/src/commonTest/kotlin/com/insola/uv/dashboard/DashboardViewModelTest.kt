package com.insola.uv.dashboard

import com.insola.uv.data.JsonUserDataStore
import com.insola.uv.data.UvForecastProvider
import com.insola.uv.dev.Fixtures
import com.insola.uv.domain.GeoPoint
import com.insola.uv.domain.OutdoorSession
import com.insola.uv.domain.SkinSensitivity
import com.insola.uv.domain.Spf
import com.insola.uv.domain.UvForecast
import com.insola.uv.domain.UvSample
import com.insola.uv.location.LocationProvider
import com.insola.uv.location.LocationSource
import com.insola.uv.location.Place
import com.insola.uv.location.ResolvedLocation
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.todayIn
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

/**
 * Live-mode ViewModel behavior: load/upgrade/error flow, cancellation of superseded loads, the
 * action-visibility tick bump, and the midnight rollover. Runs on a [StandardTestDispatcher]
 * installed as Main (viewModelScope), with a mutable fake clock — no real time, no network.
 *
 * `advanceTimeBy` is used with exact amounts; `advanceUntilIdle` would never return because the
 * minute-ticker reschedules itself forever.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val zone = TimeZone.of("UTC") // keeps "local midnight" trivial to reason about
    private val point = GeoPoint(52.52, 13.40)

    @BeforeTest
    fun installMain() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private class MutableClock(var current: Instant) : Clock {
        override fun now(): Instant = current
    }

    private class FakeLocationProvider(private val point: GeoPoint) : LocationProvider {
        override suspend fun resolve() = ResolvedLocation(point, LocationSource.Ip, "Berlin")
    }

    /**
     * Serves a synthetic two-day forecast anchored at the local midnight current when the fetch
     * *starts* (mirroring a request issued to the real API), after first running [onFetch] — which
     * tests use to suspend the fetch or move the clock mid-flight.
     */
    private class FakeForecastProvider(
        private val clock: Clock,
        private val zone: TimeZone,
        var failWith: Throwable? = null,
        var onFetch: suspend () -> Unit = {},
    ) : UvForecastProvider {
        var fetchCount = 0

        override suspend fun fetchForecast(location: GeoPoint): UvForecast {
            fetchCount++
            val requestDayStart = clock.todayIn(zone).atStartOfDayIn(zone)
            onFetch()
            failWith?.let { throw it }
            val samples = (0..48).map { h ->
                UvSample(requestDayStart + h.hours, if (h % 24 in 8..16) 5.0 else 0.0)
            }
            return UvForecast(location, samples)
        }
    }

    private val createdViewModels = mutableListOf<DashboardViewModel>()

    private fun viewModel(
        clock: MutableClock,
        forecast: FakeForecastProvider = FakeForecastProvider(clock, zone),
    ): DashboardViewModel =
        DashboardViewModel(forecast, FakeLocationProvider(point), clock, zone)
            .also { createdViewModels += it }

    /**
     * [runTest] with ViewModel teardown *inside* the test: the VM's minute-ticker reschedules
     * itself forever, and runTest's end-of-test idling would otherwise never terminate.
     */
    private fun runVmTest(body: suspend TestScope.() -> Unit) = runTest(dispatcher.scheduler) {
        try {
            body()
        } finally {
            createdViewModels.forEach { it.viewModelScope.cancel() }
            createdViewModels.clear()
        }
    }

    @Test
    fun load_upgradesEstimateToLiveForecast_anchoredAtLocalMidnight() = runVmTest {
        val clock = MutableClock(Instant.parse("2026-07-02T10:00:00Z"))
        val vm = viewModel(clock)

        testScheduler.runCurrent()

        val state = vm.uiState.value
        assertEquals(DayMode.LiveForecast, state.mode)
        assertEquals("Berlin", state.place)
        assertNull(state.error)
        assertEquals(Instant.parse("2026-07-02T00:00:00Z"), state.dashboard.day.dayStart)
    }

    @Test
    fun fetchFailure_keepsEstimateOnScreen_withInlineError() = runVmTest {
        val clock = MutableClock(Instant.parse("2026-07-02T10:00:00Z"))
        val forecast = FakeForecastProvider(clock, zone, failWith = RuntimeException("boom"))
        val vm = viewModel(clock, forecast)

        testScheduler.runCurrent()

        val state = vm.uiState.value
        assertEquals(DayMode.LiveEstimate, state.mode)
        assertNotNull(state.error)
        assertTrue(state.errorDetail.orEmpty().contains("RuntimeException"))
        assertEquals(25, state.dashboard.day.hourlyUv.size) // still renderable
    }

    @Test
    fun supersededLoad_isCancelledSilently_neverWritesErrorOverFixture() = runVmTest {
        val clock = MutableClock(Instant.parse("2026-07-02T10:00:00Z"))
        val gate = CompletableDeferred<Unit>()
        val forecast = FakeForecastProvider(clock, zone, onFetch = { gate.await() })
        val vm = viewModel(clock, forecast)
        testScheduler.runCurrent() // initial refresh is now suspended inside the fetch

        vm.selectScenario(Fixtures.all.first().id) // cancels the in-flight load and pins the fixture
        testScheduler.runCurrent() // the cancelled coroutine resumes with CancellationException

        val state = vm.uiState.value
        assertEquals(DayMode.Fixture, state.mode)
        assertNull(state.error, "a superseded load must not surface a spurious error")
        assertNull(state.errorDetail)
        assertEquals(false, state.refreshing)
    }

    @Test
    fun toggleOutside_isVisibleImmediately_notAfterTheNextMinuteTick() = runVmTest {
        val clock = MutableClock(Instant.parse("2026-07-02T10:00:00Z"))
        val vm = viewModel(clock)
        testScheduler.runCurrent()

        // The wall clock has moved on since the last tick; the action must still show up now.
        clock.current = Instant.parse("2026-07-02T10:00:30Z")
        vm.toggleOutside()
        testScheduler.runCurrent()

        assertTrue(vm.uiState.value.dashboard.isCurrentlyOutside)
        assertEquals(1, vm.uiState.value.dashboard.sessions.size)
    }

    @Test
    fun applySunscreen_isVisibleImmediately_notAfterTheNextMinuteTick() = runVmTest {
        val clock = MutableClock(Instant.parse("2026-07-02T10:00:00Z"))
        val vm = viewModel(clock)
        testScheduler.runCurrent()

        clock.current = Instant.parse("2026-07-02T10:00:30Z")
        vm.applySunscreen(Spf.Spf30)
        testScheduler.runCurrent()

        assertNotNull(
            vm.uiState.value.dashboard.activeAttenuation,
            "a just-applied patch must be active at the recomputed 'now'",
        )
    }

    @Test
    fun fetchStraddlingLocalMidnight_staysAnchoredToTheRequestDay() = runVmTest {
        val clock = MutableClock(Instant.parse("2026-07-02T23:59:00Z"))
        val forecast = FakeForecastProvider(
            clock, zone,
            onFetch = { clock.current = Instant.parse("2026-07-03T00:00:30Z") },
        )
        val vm = viewModel(clock, forecast)

        testScheduler.runCurrent()

        // The day must be anchored to July 2 (the day the fetch was issued for), not re-derived
        // from the post-fetch clock — otherwise yesterday's forecast renders as a zero-UV "today".
        assertEquals(Instant.parse("2026-07-02T00:00:00Z"), vm.uiState.value.dashboard.day.dayStart)
    }

    @Test
    fun tickPastLocalMidnight_rollsTheDayOver_toAFreshForecast() = runVmTest {
        val clock = MutableClock(Instant.parse("2026-07-02T23:59:30Z"))
        val forecast = FakeForecastProvider(clock, zone)
        val vm = viewModel(clock, forecast)
        testScheduler.runCurrent()
        assertEquals(Instant.parse("2026-07-02T00:00:00Z"), vm.uiState.value.dashboard.day.dayStart)

        clock.current = Instant.parse("2026-07-03T00:00:30Z")
        testScheduler.advanceTimeBy(61_000) // let the minute ticker fire
        testScheduler.runCurrent()

        val state = vm.uiState.value
        assertEquals(Instant.parse("2026-07-03T00:00:00Z"), state.dashboard.day.dayStart)
        assertEquals(DayMode.LiveForecast, state.mode)
        assertEquals(2, forecast.fetchCount)
    }

    @Test
    fun tickWithinTheSameDay_doesNotRefetch() = runVmTest {
        val clock = MutableClock(Instant.parse("2026-07-02T10:00:00Z"))
        val forecast = FakeForecastProvider(clock, zone)
        val vm = viewModel(clock, forecast)
        testScheduler.runCurrent()

        clock.current = Instant.parse("2026-07-02T10:01:00Z")
        testScheduler.advanceTimeBy(61_000)
        testScheduler.runCurrent()

        assertEquals(1, forecast.fetchCount)
        assertEquals(Instant.parse("2026-07-02T00:00:00Z"), vm.uiState.value.dashboard.day.dayStart)
    }

    @Test
    fun editingTheLog_changesTimes_keepsOrder_andIgnoresInvalidEdits() = runVmTest {
        val clock = MutableClock(Instant.parse("2026-07-02T14:00:00Z"))
        val vm = viewModel(clock)
        testScheduler.runCurrent()
        fun at(time: String) = Instant.parse("2026-07-02T${time}:00Z")
        fun sessions() = testScheduler.runCurrent().let { vm.uiState.value.dashboard.sessions }

        vm.toggleOutside() // running since 14:00
        clock.current = at("14:30")
        vm.addSession(OutdoorSession(at("09:00"), at("10:00")))
        assertEquals(listOf(at("09:00"), at("14:00")), sessions().map { it.start })
        assertTrue(vm.uiState.value.dashboard.isCurrentlyOutside, "a past entry must not displace the running one")

        vm.updateSession(0, OutdoorSession(at("09:15"), at("10:00")))
        vm.updateSession(1, OutdoorSession(at("13:40")))
        assertEquals(listOf(at("09:15"), at("13:40")), sessions().map { it.start })

        vm.updateSession(0, OutdoorSession(at("09:15"), at("13:50"))) // overlaps the running entry
        assertEquals(at("10:00"), sessions().first().end)
    }

    @Test
    fun sunscreenTime_canBeCorrected_andTheLatestApplicationUndone() = runVmTest {
        val clock = MutableClock(Instant.parse("2026-07-02T10:00:00Z"))
        val vm = viewModel(clock)
        testScheduler.runCurrent()
        fun applied() = testScheduler.runCurrent().let { vm.uiState.value.dashboard.attenuation.patches.map { it.appliedAt } }
        val first = Instant.parse("2026-07-02T09:45:00Z")

        vm.applySunscreen(Spf.Spf30)
        vm.setLatestSunscreenTime(first)
        assertEquals(listOf(first), applied())
        vm.setLatestSunscreenTime(Instant.parse("2026-07-02T11:00:00Z")) // still in the future
        assertEquals(listOf(first), applied())

        vm.applySunscreen(Spf.Spf50)
        assertEquals(2, applied().size)
        vm.removeLatestSunscreen()
        assertEquals(listOf(first), applied())
    }

    @Test
    fun entries_surviveARestart_butNeitherDevScenariosNorTheNextDay() = runVmTest {
        val clock = MutableClock(Instant.parse("2026-07-02T10:00:00Z"))
        var slot: String? = null
        fun start() = DashboardViewModel(
            FakeForecastProvider(clock, zone), FakeLocationProvider(point), clock, zone,
            JsonUserDataStore(read = { slot }, write = { slot = it }),
        ).also { createdViewModels += it; testScheduler.runCurrent() }
        fun DashboardViewModel.state() = testScheduler.runCurrent().let { uiState.value.dashboard }

        val first = start()
        first.setPhototype(SkinSensitivity.I)
        first.toggleOutside()
        first.applySunscreen(Spf.Spf50)

        val second = start()
        assertEquals(SkinSensitivity.I, second.state().profile.phototype)
        assertTrue(second.state().isCurrentlyOutside)
        assertEquals(1, second.state().attenuation.patches.size)

        second.selectScenario(Fixtures.all.first().id)
        second.toggleOutside()
        second.toggleOutside()
        assertEquals(1, start().state().sessions.size)
        second.goLive()
        assertTrue(second.state().isCurrentlyOutside, "leaving dev mode brings the real log back")

        clock.current = Instant.parse("2026-07-03T09:00:00Z")
        val nextDay = start()
        assertEquals(SkinSensitivity.I, nextDay.state().profile.phototype)
        assertEquals(emptyList(), nextDay.state().sessions)
    }

    @Test
    fun chosenPlace_usesItsOwnDayAndClock_survivesRestart_andKeepsTodaysLog() = runVmTest {
        // 16:00 on 2 July here (UTC) is 01:00 on 3 July in Tokyo.
        val clock = MutableClock(Instant.parse("2026-07-02T16:00:00Z"))
        val tokyo = Place("Tokyo", "Japan", GeoPoint(35.68, 139.69), "Asia/Tokyo")
        var slot: String? = null
        fun start() = DashboardViewModel(
            FakeForecastProvider(clock, TimeZone.of("Asia/Tokyo")), FakeLocationProvider(point), clock, zone,
            JsonUserDataStore(read = { slot }, write = { slot = it }),
        ).also { createdViewModels += it; testScheduler.runCurrent() }

        val vm = start()
        vm.addSession(OutdoorSession(Instant.parse("2026-07-02T09:00:00Z"), Instant.parse("2026-07-02T09:30:00Z")))
        vm.choosePlace(tokyo)
        testScheduler.runCurrent()

        listOf(vm, start()).forEach {
            val state = it.uiState.value
            assertEquals("Tokyo", state.place)
            assertEquals(LocationSource.Manual, state.locationSource)
            assertEquals(DayMode.LiveForecast, state.mode)
            assertTrue(state.isOtherTimeZone)
            assertEquals(Instant.parse("2026-07-02T15:00:00Z"), state.dashboard.day.dayStart)
            assertEquals(1.0, state.dashboard.nowHour, 1e-6)
            assertEquals(1, state.dashboard.sessions.size)
        }

        vm.useDeviceLocation()
        testScheduler.runCurrent()
        assertEquals("Berlin", vm.uiState.value.place)
        assertEquals(false, vm.uiState.value.isOtherTimeZone)
        assertTrue(start().usesDeviceLocation)
    }
}
