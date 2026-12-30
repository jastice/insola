package com.insola.uv.data

import com.insola.uv.domain.Acclimatization
import com.insola.uv.domain.AttenuationTimeline
import com.insola.uv.domain.GeoPoint
import com.insola.uv.domain.OutdoorSession
import com.insola.uv.domain.SkinProfile
import com.insola.uv.domain.SkinSensitivity
import com.insola.uv.location.Place
import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Everything the user entered that should survive closing the app. */
data class UserData(
    val profile: SkinProfile = SkinProfile.Default,
    val sessions: List<OutdoorSession> = emptyList(),
    val attenuation: AttenuationTimeline = AttenuationTimeline.Empty,
    /** Hand-picked place; null means the phone's location. */
    val place: Place? = null,
) {
    /**
     * Drops what belongs to earlier days. An entry still running from yesterday goes too: it almost
     * always means a forgotten switch, and counting it would invent hours of sun. Sunscreen is kept
     * while any of it can still be on the skin.
     */
    fun forDay(dayStart: Instant): UserData = copy(
        sessions = sessions.filter { it.start >= dayStart },
        attenuation = AttenuationTimeline(attenuation.patches.filter { it.expiresAt > dayStart }),
    )
}

/** On-device storage for [UserData]. */
interface UserDataStore {
    fun load(): UserData
    fun save(data: UserData)

    /** Keeps nothing; for tests and previews. */
    object None : UserDataStore {
        override fun load() = UserData()
        override fun save(data: UserData) = Unit
    }
}

/** [UserDataStore] over a single text slot, so a platform only has to provide [read] and [write]. */
class JsonUserDataStore(
    private val read: () -> String?,
    private val write: (String) -> Unit,
) : UserDataStore {

    /** Unreadable data (e.g. from a newer version) falls back to defaults instead of crashing at launch. */
    override fun load(): UserData =
        runCatching { read()?.let { json.decodeFromString<Stored>(it).toUserData() } }.getOrNull() ?: UserData()

    override fun save(data: UserData) = write(json.encodeToString(Stored.serializer(), data.toStored()))

    @Serializable
    private data class Stored(
        val skinType: SkinSensitivity,
        val tan: Acclimatization,
        val sessions: List<StoredSession> = emptyList(),
        val sunscreen: List<StoredSunscreen> = emptyList(),
        val place: StoredPlace? = null,
    )

    @Serializable
    private data class StoredSession(val startMs: Long, val endMs: Long? = null)

    @Serializable
    private data class StoredSunscreen(val appliedMs: Long, val labelTransmittance: Double)

    @Serializable
    private data class StoredPlace(
        val name: String,
        val detail: String? = null,
        val latitude: Double,
        val longitude: Double,
        val timeZoneId: String? = null,
    )

    private fun Stored.toUserData() = UserData(
        profile = SkinProfile(skinType, tan),
        sessions = sessions.map { s ->
            OutdoorSession(Instant.fromEpochMilliseconds(s.startMs), s.endMs?.let(Instant::fromEpochMilliseconds))
        },
        attenuation = AttenuationTimeline(
            sunscreen.map { AttenuationTimeline.Patch(Instant.fromEpochMilliseconds(it.appliedMs), it.labelTransmittance) },
        ),
        place = place?.let { Place(it.name, it.detail, GeoPoint(it.latitude, it.longitude), it.timeZoneId) },
    )

    private fun UserData.toStored() = Stored(
        skinType = profile.phototype,
        tan = profile.acclimatization,
        sessions = sessions.map { StoredSession(it.start.toEpochMilliseconds(), it.end?.toEpochMilliseconds()) },
        sunscreen = attenuation.patches.map { StoredSunscreen(it.appliedAt.toEpochMilliseconds(), it.labelTransmittance) },
        place = place?.let { StoredPlace(it.name, it.detail, it.point.latitude, it.point.longitude, it.timeZoneId) },
    )

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
