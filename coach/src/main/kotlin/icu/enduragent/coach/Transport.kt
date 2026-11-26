package icu.enduragent.coach

import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class TurnPrompt(
    val messages: List<ChatMessage>,
    val systemPrefix: String,
    val gatedCalendarTools: Boolean,
    val deadline: Duration,
)

sealed interface TransportEvent {
    data class TextDelta(val delta: String) : TransportEvent
    data class ToolCall(val id: String, val name: String, val arguments: String) : TransportEvent
    data object Heartbeat : TransportEvent
    data class Finished(val reason: String) : TransportEvent
}

interface ModelTransport {
    fun stream(prompt: TurnPrompt): Flow<TransportEvent>
}

data class ProviderAuthError(val statusCode: Int, val body: String) :
    RuntimeException("provider auth $statusCode")

data class OpenRouterHTTPError(val statusCode: Int, val body: String) :
    RuntimeException("openrouter http $statusCode")

fun interface ChatBearer {
    fun current(): OpenRouterKey
}

class OpenRouterTransport(
    private val bearer: ChatBearer,
    private val model: String = DEFAULT_MODEL,
    private val http: OkHttpClient,
    private val baseUrl: HttpUrl = DEFAULT_BASE,
) : ModelTransport {
    override fun stream(prompt: TurnPrompt): Flow<TransportEvent> = flow {
        val key = bearer.current()
        val request = Request.Builder()
            .url(baseUrl.newBuilder().addPathSegment("chat").addPathSegment("completions").build())
            .header("Authorization", "Bearer ${key.secret}")
            .header("Content-Type", "application/json")
            .post(openRouterBody(model, prompt).toRequestBody(JSON_MEDIA))
            .build()
        val call = http.newCall(request)
        val timeoutMs = prompt.deadline.inWholeMilliseconds.coerceAtLeast(1)
        call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
        call.execute().use { response ->
            val body = response.body
            when (response.code) {
                401 -> throw ProviderAuthError(401, body.string())
                200 -> {
                    val parser = OpenRouterSseParser()
                    val source = body.source()
                    while (!source.exhausted()) {
                        currentCoroutineContext().ensureActive()
                        val line = source.readUtf8Line() ?: break
                        for (event in parser.consume(line)) {
                            emit(event)
                            yield()
                        }
                        if (parser.isComplete) break
                    }
                    if (!parser.isComplete) {
                        for (event in parser.finish()) emit(event)
                    }
                }
                else -> throw OpenRouterHTTPError(response.code, body.string())
            }
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        const val DEFAULT_MODEL: String = "deepseek/deepseek-v4.1-flash-20260910"
        val DEFAULT_BASE: HttpUrl = "https://openrouter.ai/api/v1".toHttpUrl()
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}

class FakeModelTransport : ModelTransport {
    var script: List<TransportEvent> = emptyList()
    var requestDelay: Duration = Duration.ZERO
    private var index = 0
    private val lock = Any()

    override fun stream(prompt: TurnPrompt): Flow<TransportEvent> = flow {
        val batch = synchronized(lock) {
            val out = mutableListOf<TransportEvent>()
            while (index < script.size) {
                val next = script[index++]
                out += next
                if (next is TransportEvent.Finished) break
            }
            out
        }
        if (requestDelay.isPositive()) {
            kotlinx.coroutines.delay(requestDelay)
        }
        for (event in batch) emit(event)
    }
}

object AthleteFacingErrors {
    const val CHAT_PROVIDER_ERROR: String = "CHAT_PROVIDER_ERROR"
    const val CHAT_FAILURE: String = "The coach couldn't respond. Please try again."

    fun fromProvider(message: String): String = when (message) {
        CHAT_PROVIDER_ERROR,
        "CHAT_TTFT_TIMEOUT",
        "CHAT_INTER_CHUNK_TIMEOUT",
        -> CHAT_FAILURE
        else -> CHAT_FAILURE
    }
}

internal class OpenRouterSseParser {
    private val partials = sortedMapOf<Int, PartialToolCall>()
    private var lastFinishReason: String? = null
    var isComplete: Boolean = false
        private set

    fun consume(line: String): List<TransportEvent> {
        if (line.isEmpty()) return emptyList()
        if (line.startsWith(":")) return listOf(TransportEvent.Heartbeat)
        if (!line.startsWith("data:")) return emptyList()
        var payload = line.substring(5)
        if (payload.startsWith(" ")) payload = payload.drop(1)
        if (payload == "[DONE]") return finish()
        if (payload.isEmpty()) return emptyList()
        return consumeJson(payload)
    }

    fun finish(): List<TransportEvent> {
        if (isComplete) return emptyList()
        isComplete = true
        val events = emitToolCalls().toMutableList()
        events += TransportEvent.Finished(lastFinishReason ?: "stop")
        return events
    }

    private fun consumeJson(payload: String): List<TransportEvent> {
        val element = try {
            Json.parseToJsonElement(payload)
        } catch (_: Exception) {
            throw OpenRouterHTTPError(200, "malformed SSE")
        }
        val obj = element as? JsonObject ?: throw OpenRouterHTTPError(200, "malformed SSE")
        val choices = obj["choices"] as? JsonArray
        val choice = choices?.firstOrNull() as? JsonObject
        if (choice == null) return listOf(TransportEvent.Heartbeat)
        val reason = choice["finish_reason"]
        if (reason is JsonPrimitive && reason !is JsonNull) {
            reason.contentOrNull?.let { lastFinishReason = it }
        }
        val delta = choice["delta"] as? JsonObject ?: JsonObject(emptyMap())
        val events = mutableListOf<TransportEvent>()
        var emitted = false
        val content = delta["content"]?.jsonPrimitive?.contentOrNull
        if (!content.isNullOrEmpty()) {
            events += TransportEvent.TextDelta(content)
            emitted = true
        }
        val toolCalls = delta["tool_calls"] as? JsonArray
        if (toolCalls != null && toolCalls.isNotEmpty()) {
            mergeToolCalls(toolCalls)
            events += TransportEvent.Heartbeat
            emitted = true
        }
        if (!emitted) events += TransportEvent.Heartbeat
        return events
    }

    private fun mergeToolCalls(toolCalls: JsonArray) {
        for (item in toolCalls) {
            val fragment = item as? JsonObject ?: continue
            val index = fragment["index"]?.jsonPrimitive?.intish() ?: 0
            val partial = partials.getOrPut(index) { PartialToolCall() }
            fragment["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { partial.id = it }
            val function = fragment["function"] as? JsonObject
            if (function != null) {
                function["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { partial.name = it }
                function["arguments"]?.jsonPrimitive?.contentOrNull?.let { partial.arguments += it }
            }
        }
    }

    private fun emitToolCalls(): List<TransportEvent> {
        val events = partials.values.map { partial ->
            TransportEvent.ToolCall(partial.id, partial.name, partial.arguments)
        }
        partials.clear()
        return events
    }
}

private class PartialToolCall {
    var id: String = ""
    var name: String = ""
    var arguments: String = ""
}

private fun openRouterBody(model: String, prompt: TurnPrompt): String {
    val messages = buildJsonArray {
        if (prompt.systemPrefix.isNotEmpty()) {
            add(buildJsonObject {
                put("role", "system")
                put("content", prompt.systemPrefix)
            })
        }
        for (message in prompt.messages) {
            add(buildJsonObject {
                put("role", if (message.role == Role.User) "user" else "assistant")
                put("content", message.text)
            })
        }
    }
    return buildJsonObject {
        put("model", model)
        put("messages", messages)
        put("stream", true)
        put("usage", buildJsonObject { put("include", true) })
        if (prompt.gatedCalendarTools) {
            put("tools", gatedToolSchemas())
            put("tool_choice", "auto")
        }
    }.toString()
}

private fun gatedToolSchemas() = buildJsonArray {
    for (tool in listOf(
        "intervals_create_workout" to "Propose a cycling workout on the intervals.icu calendar.",
        "intervals_create_strength_workout" to "Propose a strength workout on the intervals.icu calendar.",
        "intervals_delete_workout" to "Propose deleting a coach-created workout.",
        "intervals_update_workout" to "Propose updating a coach-created workout.",
    )) {
        add(
            buildJsonObject {
                put("type", "function")
                put(
                    "function",
                    buildJsonObject {
                        put("name", tool.first)
                        put("description", tool.second)
                        put("parameters", buildJsonObject { put("type", "object") })
                    },
                )
            },
        )
    }
}

internal const val PLAN_SAVE_TOOL: String = "plan_save"
internal const val CREATE_WORKOUT_TOOL: String = "intervals_create_workout"
internal const val CREATE_STRENGTH_TOOL: String = "intervals_create_strength_workout"
internal const val DELETE_WORKOUT_TOOL: String = "intervals_delete_workout"
internal const val UPDATE_WORKOUT_TOOL: String = "intervals_update_workout"
