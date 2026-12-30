package com.insola.uv.location

import com.insola.uv.domain.GeoPoint
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.datetime.TimeZone
import kotlinx.serialization.Serializable

/** A place the user picked by hand instead of using the phone's location. */
data class Place(
    val name: String,
    /** Tells same-named places apart, e.g. "Bavaria, Germany". */
    val detail: String?,
    val point: GeoPoint,
    val timeZoneId: String?,
) {
    /** The place's own time zone, or null when it's missing or unknown on this device. */
    val timeZone: TimeZone? get() = timeZoneId?.let { runCatching { TimeZone.of(it) }.getOrNull() }
}

/** Finds places by name. Throws when the search itself fails; no match is an empty list. */
fun interface PlaceSearch {
    suspend fun search(query: String): List<Place>
}

/** Keyless place search from Open-Meteo, the same service that supplies the forecast. */
class OpenMeteoPlaceSearch(
    private val client: HttpClient,
    /** Language for place names, e.g. "de". */
    private val language: String,
) : PlaceSearch {

    override suspend fun search(query: String): List<Place> =
        client.get(ENDPOINT) {
            expectSuccess = true
            parameter("name", query)
            parameter("count", MAX_RESULTS)
            parameter("language", language)
            parameter("format", "json")
        }.body<PlaceSearchResponse>().results.map { it.toPlace() }

    companion object {
        const val ENDPOINT: String = "https://geocoding-api.open-meteo.com/v1/search"
        private const val MAX_RESULTS = 8
    }
}

/** The service leaves out `results` altogether when nothing matches. */
@Serializable
internal data class PlaceSearchResponse(val results: List<PlaceResult> = emptyList())

@Serializable
internal data class PlaceResult(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val timezone: String? = null,
    val country: String? = null,
    val admin1: String? = null,
    val admin3: String? = null,
) {
    fun toPlace() = Place(
        name = name,
        detail = listOf(admin3, admin1, country)
            .filterNot { it.isNullOrBlank() || it == name }
            .distinct()
            .joinToString(", ")
            .ifEmpty { null },
        point = GeoPoint(latitude, longitude),
        timeZoneId = timezone,
    )
}
