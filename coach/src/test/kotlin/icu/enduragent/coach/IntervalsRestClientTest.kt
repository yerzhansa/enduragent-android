package icu.enduragent.coach

import java.time.Instant
import java.time.ZoneOffset
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

class IntervalsRestClientTest {
    @Test
    fun fetchAthleteSendsBasicAuthAndReadsName() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"id":"0","name":"Ada Kovač","icu_ftp":250}"""),
            )
            val http = OkHttpClient.Builder()
                .callTimeout(5, TimeUnit.SECONDS)
                .build()
            val client = IntervalsRestClient(
                credential = IntervalsApiKey("secret"),
                clock = FixedClock(Instant.parse("1998-06-13T06:00:00Z"), ZoneOffset.UTC),
                http = http,
                baseUrl = server.url("/api/v1/"),
            )
            val athlete = client.fetchAthlete()
            val recorded = server.takeRequest()
            val expected = "Basic " + Base64.getEncoder().encodeToString("API_KEY:secret".toByteArray(Charsets.UTF_8))
            assertEquals(expected, recorded.getHeader("Authorization"))
            assertTrue(recorded.path!!.contains("/athlete/0"))
            assertEquals("Ada Kovač", athlete.name)
        }
    }

    @Test
    fun unconnectedFetchAthleteThrowsNotConnected() {
        val error = assertFailsWith<IntervalsError> {
            runBlocking { UnconnectedIntervalsClient().fetchAthlete() }
        }
        assertEquals("not_connected", error.code)
    }
}
