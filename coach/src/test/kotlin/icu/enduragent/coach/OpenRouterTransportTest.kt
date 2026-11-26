package icu.enduragent.coach

import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

class OpenRouterTransportTest {
    @Test
    fun parsesFixtureSseIntoTextThenFinished() {
        runBlocking {
            val sse = javaClass.classLoader.getResourceAsStream("openrouter-text-usage.sse")!!
                .bufferedReader()
                .readText()
            MockWebServer().use { server ->
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody(sse),
                )
                val http = OkHttpClient.Builder()
                    .callTimeout(5, TimeUnit.SECONDS)
                    .build()
                val transport = OpenRouterTransport(
                    bearer = ChatBearer { OpenRouterKey("test-key") },
                    http = http,
                    baseUrl = server.url("/api/v1/"),
                )
                val events = transport.stream(
                    TurnPrompt(
                        messages = listOf(ChatMessage(Role.User, "How did the week look?")),
                        systemPrefix = "",
                        gatedCalendarTools = false,
                        deadline = 5.seconds,
                    ),
                ).toList()
                val recorded = server.takeRequest()
                assertEquals("POST", recorded.method)
                assertEquals("Bearer test-key", recorded.getHeader("Authorization"))
                assertNull(recorded.getHeader("Referer"))
                assertNull(recorded.getHeader("HTTP-Referer"))
                assertNull(recorded.getHeader("X-OpenRouter-Title"))
                val text = events.mapNotNull { event ->
                    (event as? TransportEvent.TextDelta)?.delta
                }
                assertEquals(listOf("Your week ", "looked strong, Ada."), text)
                assertIs<TransportEvent.Finished>(events.last())
            }
        }
    }

    @Test
    fun authorizationFollowsKeyStoredAfterConstruction() {
        runBlocking {
            val secrets = MemorySecretStore()
            val sse = javaClass.classLoader.getResourceAsStream("openrouter-text-usage.sse")!!
                .bufferedReader()
                .readText()
            MockWebServer().use { server ->
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/event-stream")
                        .setBody(sse),
                )
                val http = OkHttpClient.Builder()
                    .callTimeout(5, TimeUnit.SECONDS)
                    .build()
                val transport = OpenRouterTransport(
                    bearer = ChatBearer { secrets.openRouterKey() ?: OpenRouterKey("") },
                    http = http,
                    baseUrl = server.url("/api/v1/"),
                )
                secrets.storeOpenRouterKey(OpenRouterKey("minted-after-graph"))
                transport.stream(
                    TurnPrompt(
                        messages = listOf(ChatMessage(Role.User, "How did the week look?")),
                        systemPrefix = "",
                        gatedCalendarTools = false,
                        deadline = 5.seconds,
                    ),
                ).toList()
                val recorded = server.takeRequest()
                assertEquals("Bearer minted-after-graph", recorded.getHeader("Authorization"))
            }
        }
    }
}
