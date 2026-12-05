package com.jotadev.pintdown.core.extract

/**
 * Extractor 2 — REST resource (snake_case) in
 *   <script id="__PWS_INITIAL_PROPS__"> → initialReduxState.resources.PinResource
 * Each entry is keyed by its request options (a JSON list of [name, value] pairs) and holds either
 * { data: <pin> } or { error: { httpStatus: 404 } }. Present in page variants without relay JSON.
 */
internal object ResourceExtractor {
    private val PROPS_ID = Regex("id=[\"']__PWS_INITIAL_PROPS__[\"']")
    private val NOT_FOUND_STATUSES = setOf(404.0, 410.0)

    fun extract(html: String, pinId: String): SourceReading? {
        val props = HtmlScan.scriptTags(html).firstOrNull { PROPS_ID.containsMatchIn(it.attrs) } ?: return null
        val pinResources = parseJsonOrNull(props.body).obj()
            ?.get("initialReduxState").obj()
            ?.get("resources").obj()
            ?.get("PinResource").obj() ?: return null

        for ((key, value) in pinResources) {
            val entry = value.obj() ?: continue
            val data = entry["data"].obj()
            if (data != null && data["id"].text() == pinId) return PinRecordReader.read(data)
            if (requestedId(key) == pinId && entry["error"].obj()?.get("httpStatus").number() in NOT_FOUND_STATUSES) {
                return SourceReading.NotFound
            }
        }
        return null
    }

    /** The "id" option of a resource key like [["field_set_key","…"],["id","123"]]. */
    private fun requestedId(key: String): String? =
        parseJsonOrNull(key).arr().firstNotNullOfOrNull { pair ->
            val items = pair.arr()
            if (items.size >= 2 && items[0].text() == "id") items[1].text() else null
        }
}
