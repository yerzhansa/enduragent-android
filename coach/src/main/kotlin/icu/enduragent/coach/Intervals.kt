package icu.enduragent.coach

import java.net.URI
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@JvmInline
value class EventID(val raw: Int)

data class ChatExternalID(val date: CivilDate, val slug: String) {
    val raw: String get() = "cycling-coach:${date.raw}:$slug"

    companion object {
        fun slugify(name: String): String {
            val characters = StringBuilder()
            var pendingDash = false
            for (character in name.lowercase()) {
                val ascii = character.code
                val isDigit = ascii in 48..57
                val isLetter = ascii in 97..122
                if (isDigit || isLetter) {
                    if (pendingDash && characters.isNotEmpty()) characters.append('-')
                    characters.append(character)
                    pendingDash = false
                } else {
                    pendingDash = true
                }
            }
            var slug = characters.toString()
            if (slug.length > 40) {
                slug = slug.take(40).trimEnd('-')
            }
            return slug.ifEmpty { "workout" }
        }
    }
}

data class ChatCalendarCreate(
    val date: CivilDate,
    val name: String,
    val description: String,
    val type: CalendarEventType,
    val externalId: ChatExternalID,
    val tags: List<String>,
)

enum class CalendarEventType(val wire: String) { Ride("Ride"), WeightTraining("WeightTraining") }

data class CalendarEvent(
    val id: EventID,
    val startDateLocal: String,
    val name: String,
    val category: String,
    val externalId: String?,
    val tags: List<String>,
    val coachCreated: Boolean,
)

data class IntervalsError(val code: String, val details: String, val status: Int? = null) : RuntimeException(details)

interface IntervalsClient {
    suspend fun fetchAthlete(): AthleteProfile
    suspend fun fetchWellness(oldest: CivilDate, newest: CivilDate): List<WellnessDay>
    suspend fun fetchActivities(oldest: CivilDate, newest: CivilDate): JsonValue
    suspend fun fetchActivity(id: String): JsonValue
    suspend fun fetchStreams(id: String): JsonValue
    suspend fun listEvents(oldest: CivilDate, newest: CivilDate): List<CalendarEvent>
    suspend fun createChatEvent(draft: ChatCalendarCreate): CalendarEvent
    suspend fun updateEvent(id: EventID, name: String?, description: String?, date: CivilDate?): CalendarEvent
    suspend fun deleteEvent(id: EventID)
}

object IntervalsPolicy {
    const val ATHLETE_PATH: String = "0"
    val BASE: URI = URI("https://intervals.icu/api/v1")
    const val COACH_TAG: String = "cycling-coach"
    const val LIST_MAX_RANGE_DAYS: Int = 366
    fun chatCreateQuery(): String = "upsertOnUid=false"

    fun isCoachOwned(externalId: String?, tags: List<String>): Boolean {
        if (COACH_TAG in tags) return true
        return externalId?.startsWith("$COACH_TAG:") == true
    }

    fun rejectListRange(oldest: CivilDate, newest: CivilDate) {
        if (oldest > newest) {
            throw IntervalsError(
                "invalid_range",
                "oldest (${oldest.raw}) is after newest (${newest.raw}). Swap the bounds.",
            )
        }
        var days = 1
        var cursor = oldest
        while (cursor < newest) {
            cursor = cursor.adding(1)
            days += 1
            if (days > LIST_MAX_RANGE_DAYS) {
                throw IntervalsError(
                    "range_too_wide",
                    "Range is wider than $LIST_MAX_RANGE_DAYS days; fetch in chunks.",
                )
            }
        }
    }
}

class IntervalsRestClient(
    private val credential: IntervalsApiKey,
    private val clock: Clock,
    private val http: OkHttpClient,
    private val baseUrl: HttpUrl = IntervalsPolicy.BASE.toString().toHttpUrl(),
) : IntervalsClient {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val authorization: String
        get() {
            val token = Base64.getEncoder().encodeToString(
                "API_KEY:${credential.secret}".toByteArray(Charsets.UTF_8),
            )
            return "Basic $token"
        }

    override suspend fun fetchAthlete(): AthleteProfile {
        val json = getJson("athlete", IntervalsAthletePath.ACCOUNT.raw)
        val fields = json.jsonObject
        return AthleteProfile(
            id = fields.string("id") ?: IntervalsAthletePath.ACCOUNT.raw,
            name = fields.string("name") ?: "",
            ftp = fields["icu_ftp"]?.jsonPrimitive?.intish()
                ?: fields["icuFtp"]?.jsonPrimitive?.intish(),
        )
    }

    override suspend fun fetchWellness(oldest: CivilDate, newest: CivilDate): List<WellnessDay> {
        IntervalsPolicy.rejectListRange(oldest, newest)
        val json = getJson(
            "athlete",
            IntervalsAthletePath.ACCOUNT.raw,
            "wellness",
            query = listOf("oldest" to oldest.raw, "newest" to newest.raw),
        )
        val rows = json as? JsonArray ?: return emptyList()
        return rows.mapNotNull { row ->
            val obj = row as? JsonObject ?: return@mapNotNull null
            val dateRaw = obj.string("id") ?: obj.string("date") ?: return@mapNotNull null
            val date = CivilDate.parse(dateRaw) ?: return@mapNotNull null
            val fitness = obj["ctl"]?.jsonPrimitive?.doubleOrNull
            val fatigue = obj["atl"]?.jsonPrimitive?.doubleOrNull
            val form = if (fitness != null && fatigue != null) fitness - fatigue else null
            WellnessDay(date, fitness, fatigue, form)
        }
    }

    override suspend fun fetchActivities(oldest: CivilDate, newest: CivilDate): JsonValue {
        IntervalsPolicy.rejectListRange(oldest, newest)
        return getJson(
            "athlete",
            IntervalsAthletePath.ACCOUNT.raw,
            "activities",
            query = listOf("oldest" to oldest.raw, "newest" to newest.raw),
        ).toJsonValue()
    }

    override suspend fun fetchActivity(id: String): JsonValue =
        getJson("activity", id).toJsonValue()

    override suspend fun fetchStreams(id: String): JsonValue =
        summarizeStreams(
            getJson(
                "activity",
                id,
                "streams.json",
                query = listOf("types" to "watts,heartrate,cadence,time,altitude"),
            ).toJsonValue(),
        )

    override suspend fun listEvents(oldest: CivilDate, newest: CivilDate): List<CalendarEvent> {
        IntervalsPolicy.rejectListRange(oldest, newest)
        val query = mutableListOf("oldest" to oldest.raw, "newest" to newest.raw)
        for (category in listOf("WORKOUT", "RACE_A", "RACE_B", "RACE_C")) {
            query += "category" to category
        }
        val json = getJson("athlete", IntervalsAthletePath.ACCOUNT.raw, "events", query = query)
        val rows = json as? JsonArray ?: return emptyList()
        return rows.mapNotNull { calendarEvent(it.toJsonValue()) }
    }

    override suspend fun createChatEvent(draft: ChatCalendarCreate): CalendarEvent {
        val body = buildJsonObject {
            put("start_date_local", "${draft.date.raw}T00:00:00")
            put("category", "WORKOUT")
            put("type", draft.type.wire)
            put("name", draft.name)
            put("description", draft.description)
            put("external_id", draft.externalId.raw)
            put("tags", buildJsonArray { draft.tags.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        }
        val json = sendJson(
            "POST",
            listOf("athlete", IntervalsAthletePath.ACCOUNT.raw, "events"),
            listOf("upsertOnUid" to "false"),
            body,
        )
        return calendarEvent(json.toJsonValue())
            ?: throw IntervalsError("invalid_json", "create event response was not an event")
    }

    override suspend fun updateEvent(
        id: EventID,
        name: String?,
        description: String?,
        date: CivilDate?,
    ): CalendarEvent {
        val existing = fetchEvent(id)
        refuseMutable(existing, id, "update", date)
        val body = buildJsonObject {
            if (name != null) put("name", name)
            if (description != null) put("description", description)
            if (date != null) put("start_date_local", "${date.raw}T00:00:00")
        }
        val json = sendJson(
            "PUT",
            listOf("athlete", IntervalsAthletePath.ACCOUNT.raw, "events", id.raw.toString()),
            emptyList(),
            body,
        )
        return calendarEvent(json.toJsonValue())
            ?: throw IntervalsError("invalid_json", "update event response was not an event")
    }

    override suspend fun deleteEvent(id: EventID) {
        val existing = fetchEvent(id)
        refuseMutable(existing, id, "delete", null)
        send("DELETE", listOf("athlete", IntervalsAthletePath.ACCOUNT.raw, "events", id.raw.toString()))
    }

    private suspend fun fetchEvent(id: EventID): CalendarEvent {
        val json = getJson("athlete", IntervalsAthletePath.ACCOUNT.raw, "events", id.raw.toString())
        return calendarEvent(json.toJsonValue())
            ?: throw IntervalsError("invalid_json", "event ${id.raw} was not an event")
    }

    private fun refuseMutable(
        event: CalendarEvent,
        eventId: EventID,
        action: String,
        nextDate: CivilDate?,
    ) {
        val today = CivilDates.today(clock)
        val verb = if (action == "delete") "deleted" else "updated"
        if (event.category != "WORKOUT") {
            throw IntervalsError(
                "not_a_workout",
                "Event ${eventId.raw} is not a scheduled workout and cannot be $verb.",
            )
        }
        if (!IntervalsPolicy.isCoachOwned(event.externalId, event.tags)) {
            throw IntervalsError(
                "not_coach_created",
                "This workout was not created by this coach and will not be $verb.",
            )
        }
        val eventDate = event.startDateLocal.take(10)
        if (eventDate < today.raw) {
            throw IntervalsError(
                "past_workout_protected",
                "Cannot $action workout dated $eventDate — it's before today (${today.raw}).",
            )
        }
        if (nextDate != null && nextDate.raw < today.raw) {
            throw IntervalsError(
                "past_workout_destination",
                "Cannot move workout to ${nextDate.raw} — it's before today (${today.raw}).",
            )
        }
    }

    private suspend fun getJson(vararg path: String, query: List<Pair<String, String>> = emptyList()) =
        parseJson(send("GET", path.toList(), query))

    private suspend fun sendJson(
        method: String,
        path: List<String>,
        query: List<Pair<String, String>>,
        body: JsonObject,
    ) = parseJson(send(method, path, query, body.toString()))

    private suspend fun send(
        method: String,
        path: List<String>,
        query: List<Pair<String, String>> = emptyList(),
        body: String? = null,
    ): String = withContext(Dispatchers.IO) {
        val urlBuilder = baseUrl.newBuilder()
        path.forEach { urlBuilder.addPathSegment(it) }
        query.forEach { (key, value) -> urlBuilder.addQueryParameter(key, value) }
        val request = Request.Builder()
            .url(urlBuilder.build())
            .method(method, body?.toRequestBody(jsonMedia))
            .header("Authorization", authorization)
            .header("Accept", "application/json")
            .apply { if (body != null) header("Content-Type", "application/json") }
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body.string()
            if (response.code !in 200..299) {
                throw IntervalsError("http", "status ${response.code}", response.code)
            }
            text
        }
    }

    private fun parseJson(text: String) = try {
        Json.parseToJsonElement(text)
    } catch (_: Exception) {
        throw IntervalsError("invalid_json", "response was not JSON")
    }
}

private fun calendarEvent(json: JsonValue): CalendarEvent? {
    val fields = json.fields
    val id = fields["id"]?.int() ?: return null
    val start = fields["start_date_local"]?.str ?: fields["startDateLocal"]?.str ?: ""
    val name = fields["name"]?.str ?: ""
    val category = fields["category"]?.str ?: ""
    val externalId = fields["external_id"]?.str ?: fields["externalId"]?.str
    val tags = (fields["tags"] as? JsonValue.Arr)?.items?.mapNotNull { it.str } ?: emptyList()
    return CalendarEvent(
        id = EventID(id),
        startDateLocal = start,
        name = name,
        category = category,
        externalId = externalId,
        tags = tags,
        coachCreated = IntervalsPolicy.isCoachOwned(externalId, tags),
    )
}

private fun summarizeStreams(raw: JsonValue): JsonValue {
    val channels = mutableMapOf<String, JsonValue>()
    var sampleCount = 0
    val arrays: List<Pair<String, List<JsonValue>>> = when (raw) {
        is JsonValue.Arr -> raw.items.mapNotNull { element ->
            val fields = element.fields
            val type = fields["type"]?.str ?: return@mapNotNull null
            val data = (fields["data"] as? JsonValue.Arr)?.items ?: return@mapNotNull null
            type to data
        }
        is JsonValue.Obj -> raw.fields.mapNotNull { (key, value) ->
            val data = (value as? JsonValue.Arr)?.items ?: return@mapNotNull null
            key to data
        }
        else -> emptyList()
    }
    for ((name, values) in arrays) {
        var min = Double.POSITIVE_INFINITY
        var max = Double.NEGATIVE_INFINITY
        var sum = 0.0
        var count = 0
        for (value in values) {
            val number = (value as? JsonValue.Number)?.value ?: continue
            if (!number.isFinite()) continue
            if (number < min) min = number
            if (number > max) max = number
            sum += number
            count += 1
        }
        if (count == 0) continue
        val mean = kotlin.math.round(sum / count * 10.0) / 10.0
        channels[name] = JsonValue.Obj(
            mapOf(
                "min" to JsonValue.Number(min),
                "max" to JsonValue.Number(max),
                "mean" to JsonValue.Number(mean),
            ),
        )
        if (values.size > sampleCount) sampleCount = values.size
    }
    return JsonValue.Obj(
        mapOf(
            "sampleCount" to JsonValue.Number(sampleCount.toDouble()),
            "channels" to JsonValue.Obj(channels),
        ),
    )
}

class UnconnectedIntervalsClient : IntervalsClient {
    private fun n(): Nothing = throw IntervalsError("not_connected", "not_connected")
    override suspend fun fetchAthlete(): AthleteProfile = n()
    override suspend fun fetchWellness(oldest: CivilDate, newest: CivilDate): List<WellnessDay> = n()
    override suspend fun fetchActivities(oldest: CivilDate, newest: CivilDate): JsonValue = n()
    override suspend fun fetchActivity(id: String): JsonValue = n()
    override suspend fun fetchStreams(id: String): JsonValue = n()
    override suspend fun listEvents(oldest: CivilDate, newest: CivilDate): List<CalendarEvent> = n()
    override suspend fun createChatEvent(draft: ChatCalendarCreate): CalendarEvent = n()
    override suspend fun updateEvent(
        id: EventID,
        name: String?,
        description: String?,
        date: CivilDate?,
    ): CalendarEvent = n()
    override suspend fun deleteEvent(id: EventID): Unit = n()
}

class FakeIntervalsClient(
    private val athleteName: String,
    private val ftp: Int,
) : IntervalsClient {
    override suspend fun fetchAthlete(): AthleteProfile =
        AthleteProfile(id = IntervalsAthletePath.ACCOUNT.raw, name = athleteName, ftp = ftp)

    override suspend fun fetchWellness(oldest: CivilDate, newest: CivilDate): List<WellnessDay> = emptyList()

    override suspend fun fetchActivities(oldest: CivilDate, newest: CivilDate): JsonValue = JsonValue.Arr(emptyList())

    override suspend fun fetchActivity(id: String): JsonValue = JsonValue.Obj(emptyMap())

    override suspend fun fetchStreams(id: String): JsonValue = JsonValue.Obj(emptyMap())

    override suspend fun listEvents(oldest: CivilDate, newest: CivilDate): List<CalendarEvent> = emptyList()

    override suspend fun createChatEvent(draft: ChatCalendarCreate): CalendarEvent =
        CalendarEvent(
            id = EventID(1),
            startDateLocal = "${draft.date.raw}T00:00:00",
            name = draft.name,
            category = "WORKOUT",
            externalId = draft.externalId.raw,
            tags = draft.tags,
            coachCreated = true,
        )

    override suspend fun updateEvent(
        id: EventID,
        name: String?,
        description: String?,
        date: CivilDate?,
    ): CalendarEvent =
        CalendarEvent(
            id = id,
            startDateLocal = "${date?.raw ?: "1998-06-14"}T00:00:00",
            name = name ?: "",
            category = "WORKOUT",
            externalId = null,
            tags = listOf(IntervalsPolicy.COACH_TAG),
            coachCreated = true,
        )

    override suspend fun deleteEvent(id: EventID) = Unit
}
