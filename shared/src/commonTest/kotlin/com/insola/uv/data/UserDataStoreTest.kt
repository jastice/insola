package com.insola.uv.data

import com.insola.uv.domain.Acclimatization
import com.insola.uv.domain.AttenuationTimeline
import com.insola.uv.domain.GeoPoint
import com.insola.uv.domain.OutdoorSession
import com.insola.uv.domain.SkinProfile
import com.insola.uv.domain.SkinSensitivity
import com.insola.uv.domain.Spf
import com.insola.uv.location.Place
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class UserDataStoreTest {

    private fun at(time: String) = Instant.parse("2026-07-${time}:00Z")

    private val data = UserData(
        profile = SkinProfile(SkinSensitivity.II, Acclimatization.Light),
        sessions = listOf(OutdoorSession(at("02T09:00"), at("02T10:00")), OutdoorSession(at("02T13:00"))),
        attenuation = AttenuationTimeline(listOf(AttenuationTimeline.Patch(at("02T09:00"), Spf.Spf50.transmittance))),
        place = Place("Lisbon", "Portugal", GeoPoint(38.72, -9.13), "Europe/Lisbon"),
    )

    @Test
    fun savedData_comesBackUnchanged() {
        var slot: String? = null
        val store = JsonUserDataStore(read = { slot }, write = { slot = it })
        assertEquals(UserData(), store.load())
        store.save(data)
        assertEquals(data, store.load())
    }

    @Test
    fun dataSavedBeforePlacesExisted_stillLoads() {
        val old = """{"skinType":"II","tan":"Light","sessions":[],"sunscreen":[]}"""
        assertEquals(UserData(profile = data.profile), JsonUserDataStore(read = { old }, write = {}).load())
    }

    @Test
    fun unreadableData_fallsBackToDefaults() {
        listOf("", "not json", """{"skinType":"IX","tan":"None"}""").forEach { broken ->
            assertEquals(UserData(), JsonUserDataStore(read = { broken }, write = {}).load())
        }
    }

    @Test
    fun aNewDay_keepsSkinAndPlace_andDropsTheLog() {
        assertEquals(data, data.forDay(at("02T00:00")))
        assertEquals(UserData(profile = data.profile, place = data.place), data.forDay(at("03T00:00")))
    }
}
