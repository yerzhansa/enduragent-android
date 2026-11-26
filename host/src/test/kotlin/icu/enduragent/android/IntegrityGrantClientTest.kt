package icu.enduragent.android

import icu.enduragent.coach.CreditsAthleteId
import icu.enduragent.coach.GrantAbsence
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

class IntegrityGrantClientTest {
    @Test
    fun postsIntegrityGrantNotAppleGrant() {
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"kind":"grantMinted","key":"sk-or-child","credits":200}"""),
                )
                val client = IntegrityGrantClient(
                    http = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build(),
                    workerBase = server.url("/").toUri(),
                )
                val result = client.exchange(
                    athleteId = CreditsAthleteId.parse("19980613-0000-4000-8000-000000000001")!!,
                    attemptId = GrantAttemptId.parse("19980613-0000-4000-8000-000000000099")!!,
                    token = IntegrityToken.parse("pi-wire-token")!!,
                )
                assertIs<IntegrityGrantResult.Minted>(result)
                assertEquals("sk-or-child", result.key.secret)
                assertEquals(200, result.credits.units)
                val recorded = server.takeRequest()
                assertEquals("POST", recorded.method)
                assertEquals("/integrity-grant", recorded.path)
                val body = recorded.body.readUtf8()
                assertTrue("integrityToken" in body)
                assertTrue("pi-wire-token" in body)
                assertTrue("deviceCheckToken" !in body)
                assertTrue("/grant" != recorded.path)
                assertTrue("19980613-0000-4000-8000-000000000001" in body)
                assertTrue("19980613-0000-4000-8000-000000000099" in body)
            }
        }
    }

    @Test
    fun forbiddenMapsToBanned() {
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"banned"}"""))
                val client = IntegrityGrantClient(
                    http = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build(),
                    workerBase = server.url("/").toUri(),
                )
                val failure = assertFailsWith<IntegrityGrantFailure> {
                    client.exchange(
                        athleteId = CreditsAthleteId(UUID.randomUUID()),
                        attemptId = GrantAttemptId.allocate(),
                        token = IntegrityToken.parse("pi-banned")!!,
                    )
                }
                assertEquals(GrantAbsence.Banned, failure.absence)
            }
        }
    }
}
