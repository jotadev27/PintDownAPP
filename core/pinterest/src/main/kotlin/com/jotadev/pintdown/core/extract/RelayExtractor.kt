package com.jotadev.pintdown.core.extract

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLDecoder

/**
 * Extractor 1 — relay JSON (GraphQL, camelCase). Pin pages embed responses as
 *   window.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__("<url-encoded request>", {"data": {...}});
 * One pin may be split across several responses, so all of them are merged before reading.
 */
internal object RelayExtractor {
    private val CALL_HEAD = Regex("^\\s*window\\.__PWS_RELAY_REGISTER_COMPLETED_REQUEST__\\(\\s*(\"(?:[^\"\\\\]|\\\\.){0,8192}\")\\s*,")

    private data class Response(val variables: JsonObject, val result: JsonObject)

    fun extract(html: String, pinId: String): SourceReading? {
        var notFound = false
        var pin: JsonObject? = null
        for ((variables, result) in responses(html)) {
            val data = result["data"].obj()
            if (data != null && data["entityId"].text() == pinId) {
                pin = mergeObjects(pin ?: JsonObject(emptyMap()), data)
            } else if (variables["pinId"].text() == pinId && isNotFound(result)) {
                notFound = true
            }
        }
        pin?.let { return PinRecordReader.read(it) }
        return if (notFound) SourceReading.NotFound else null
    }

    private fun responses(html: String): List<Response> =
        HtmlScan.scriptTags(html)
            .filter { "data-relay-completed-request" in it.attrs }
            .flatMap { tag ->
                val (key, json) = splitCall(tag.body) ?: return@flatMap emptyList()
                val variables = parseRequestKey(key)?.get("variables").obj() ?: JsonObject(emptyMap())
                val data = parseJsonOrNull(json).obj()?.get("data").obj() ?: return@flatMap emptyList()
                data.values.mapNotNull { value -> value.obj()?.let { Response(variables, it) } }
            }

    /** Splits `fn("key", {json});` into the quoted key and the JSON text. */
    private fun splitCall(body: String): Pair<String, String>? {
        val head = CALL_HEAD.find(body) ?: return null
        var json = body.substring(head.range.last + 1).trimEnd()
        if (json.endsWith(";")) json = json.dropLast(1).trimEnd()
        if (!json.endsWith(")")) return null
        return head.groupValues[1] to json.dropLast(1)
    }

    private fun parseRequestKey(quoted: String): JsonObject? {
        val encoded = (parseJsonOrNull(quoted) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        return try {
            // decodeURIComponent semantics: '+' is a literal plus, not a space.
            // The (String, String) overload: the Charset one only exists from Android 13 (API 33).
            parseJsonOrNull(URLDecoder.decode(encoded.replace("+", "%2B"), "UTF-8")).obj()
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun isNotFound(result: JsonObject) =
        result["__typename"].text() == "PinNotFound" || result["__isError"].text() == "PinNotFound"
}
