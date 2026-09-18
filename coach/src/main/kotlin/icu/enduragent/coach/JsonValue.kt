package icu.enduragent.coach

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

sealed interface JsonValue {
    data object Null : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data class Number(val value: Double) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Arr(val items: List<JsonValue>) : JsonValue
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue

    companion object {
        fun parse(raw: String): JsonValue = Json.parseToJsonElement(raw).toJsonValue()
    }
}

internal fun JsonElement.toJsonValue(): JsonValue = when (this) {
    JsonNull -> JsonValue.Null
    is JsonPrimitive -> {
        val bool = booleanOrNull
        val number = doubleOrNull
        when {
            bool != null && !isString -> JsonValue.Bool(bool)
            number != null && !isString -> JsonValue.Number(number)
            else -> JsonValue.Str(content)
        }
    }
    is JsonArray -> JsonValue.Arr(map { it.toJsonValue() })
    is JsonObject -> JsonValue.Obj(entries.associate { it.key to it.value.toJsonValue() })
}

internal val JsonValue.fields: Map<String, JsonValue>
    get() = if (this is JsonValue.Obj) fields else emptyMap()

internal val JsonValue.str: String?
    get() = if (this is JsonValue.Str) value else null

internal fun JsonValue.int(): Int? = when (this) {
    is JsonValue.Number -> if (value % 1.0 == 0.0) value.toInt() else null
    is JsonValue.Str -> value.toIntOrNull()
    else -> null
}

internal fun JsonPrimitive.intish(): Int? = contentOrNull?.toIntOrNull() ?: doubleOrNull?.toInt()

internal fun JsonObject.string(key: String): String? {
    val value = this[key]
    return if (value is JsonPrimitive) value.contentOrNull else null
}
