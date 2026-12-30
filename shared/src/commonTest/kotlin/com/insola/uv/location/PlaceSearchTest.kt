package com.insola.uv.location

import com.insola.uv.domain.GeoPoint
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PlaceSearchTest {

    private fun search(body: String, status: HttpStatusCode = HttpStatusCode.OK, onQuery: (String?) -> Unit = {}) =
        OpenMeteoPlaceSearch(
            HttpClient(
                MockEngine { request ->
                    onQuery(request.url.parameters["name"])
                    respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
                },
            ) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } },
            language = "de",
        )

    @Test
    fun results_becomePlaces_withDetailThatTellsThemApart() = runTest {
        val json = """{"results":[
            {"id":1,"name":"München","latitude":48.13743,"longitude":11.57549,"timezone":"Europe/Berlin",
             "country":"Deutschland","admin1":"Bayern","admin3":"München"},
            {"id":2,"name":"Singapur","latitude":1.29,"longitude":103.85}]}"""
        var sent: String? = null
        val places = search(json) { sent = it }.search("München")
        assertEquals("München", sent)
        assertEquals(
            Place("München", "Bayern, Deutschland", GeoPoint(48.13743, 11.57549), "Europe/Berlin"),
            places.first(),
        )
        assertEquals(null, places.last().detail)
    }

    @Test
    fun noMatch_isEmpty_butAFailingServiceThrows() = runTest {
        assertEquals(emptyList(), search("""{"generationtime_ms":0.07}""").search("zzzz"))
        assertFailsWith<ServerResponseException> {
            search("{}", HttpStatusCode.InternalServerError).search("Berlin")
        }
    }
}
