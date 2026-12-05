package com.jotadev.pintdown.core.extract

import com.jotadev.pintdown.core.model.PinId

/**
 * Reads the pin IDs of a multi-pin share from Pinterest's answer to /v3/multipinshare/<id>/
 * (through its web resource endpoint). Untrusted JSON: anything unexpected gives an empty list.
 */
object ShareList {
    /** More than any share Pinterest lets you build; only a stop against a runaway list. */
    const val MAX_PINS = 25

    fun pinIds(json: String): List<PinId> {
        val response = parseJsonOrNull(json).obj()?.get("resource_response").obj() ?: return emptyList()
        if (response["status"].text() != "success") return emptyList()
        return response["data"].obj()?.get("pins").objects()
            .filter { (it["type"].text() ?: "pin") == "pin" }
            .mapNotNull { it["id"].text()?.let(PinId::parse) }
            .distinct()
            .take(MAX_PINS)
    }
}
