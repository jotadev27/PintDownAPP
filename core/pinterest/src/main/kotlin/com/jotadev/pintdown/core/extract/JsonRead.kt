package com.jotadev.pintdown.core.extract

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// Small helpers for reading untrusted JSON without throwing.

internal val JSON = Json { ignoreUnknownKeys = true }

internal fun parseJsonOrNull(text: String): JsonElement? =
    try {
        JSON.parseToJsonElement(text)
    } catch (_: Exception) {
        null
    } catch (_: StackOverflowError) {
        null // absurdly deep nesting in hostile input
    }

internal fun JsonElement?.obj(): JsonObject? = this as? JsonObject

internal fun JsonElement?.arr(): List<JsonElement> = (this as? JsonArray) ?: emptyList()

internal fun JsonElement?.objects(): List<JsonObject> = arr().mapNotNull { it as? JsonObject }

/** Non-empty trimmed string, else null. */
internal fun JsonElement?.text(): String? {
    val p = this as? JsonPrimitive ?: return null
    if (!p.isString) return null
    return p.content.trim().takeIf { it.isNotEmpty() }
}

internal fun JsonElement?.isTrue(): Boolean = (this as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull == true

internal fun JsonElement?.positiveInt(): Int? {
    val p = this as? JsonPrimitive ?: return null
    if (p.isString) return null
    val d = p.doubleOrNull ?: return null
    return if (d > 0 && d <= Int.MAX_VALUE && d == Math.floor(d)) d.toInt() else null
}

internal fun JsonElement?.number(): Double? = (this as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull

/** First present, non-null value among camelCase / snake_case spellings of one field. */
internal fun JsonObject.field(vararg names: String): JsonElement? =
    names.firstNotNullOfOrNull { name -> this[name]?.takeUnless { it is JsonNull } }

/** Deep merge; the first non-null value wins, nested objects merge. */
internal fun mergeObjects(base: JsonObject, extra: JsonObject): JsonObject {
    val out = LinkedHashMap<String, JsonElement>(base)
    for ((key, value) in extra) {
        val current = out[key]
        if (current is JsonObject && value is JsonObject) {
            out[key] = mergeObjects(current, value)
        } else if (current == null || current is JsonNull) {
            out[key] = value
        }
    }
    return JsonObject(out)
}
