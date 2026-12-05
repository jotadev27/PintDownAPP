package com.jotadev.pintdown.core.extract

/** Script and meta tags from untrusted HTML, found with plain index scans (no backtracking regex). */
internal object HtmlScan {
    data class ScriptTag(val attrs: String, val body: String)

    fun scriptTags(html: String): List<ScriptTag> {
        val tags = ArrayList<ScriptTag>()
        var from = 0
        while (true) {
            val open = html.indexOf("<script", from, ignoreCase = true)
            if (open < 0) break
            val afterName = open + "<script".length
            // "<scripts" or "<script-x" is not a script tag.
            if (afterName < html.length && !(html[afterName].isWhitespace() || html[afterName] == '>')) {
                from = afterName
                continue
            }
            val headEnd = html.indexOf('>', afterName)
            if (headEnd < 0) break
            val close = html.indexOf("</script", headEnd + 1, ignoreCase = true)
            if (close < 0) break
            tags += ScriptTag(html.substring(afterName, headEnd), html.substring(headEnd + 1, close))
            from = close + "</script".length
        }
        return tags
    }

    private val META_TAG = Regex("<meta\\b[^>]{0,4096}>", RegexOption.IGNORE_CASE)
    private val ATTRIBUTE = Regex("([a-zA-Z:_-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')")

    /** Content of the first <meta> whose property or name is one of [keys]. */
    fun metaContent(html: String, keys: Set<String>): String? {
        for (tag in META_TAG.findAll(html)) {
            val attrs = HashMap<String, String>()
            for (m in ATTRIBUTE.findAll(tag.value)) {
                attrs[m.groupValues[1].lowercase()] = m.groups[2]?.value ?: m.groups[3]?.value ?: ""
            }
            val key = attrs["property"] ?: attrs["name"]
            val content = attrs["content"]
            if (key != null && !content.isNullOrEmpty() && key in keys) return decodeEntities(content)
        }
        return null
    }

    private val ENTITY = Regex("&(?:amp|quot|#39|#x27|lt|gt);")
    private val ENTITIES = mapOf(
        "&amp;" to "&", "&quot;" to "\"", "&#39;" to "'", "&#x27;" to "'", "&lt;" to "<", "&gt;" to ">",
    )

    fun decodeEntities(text: String): String = ENTITY.replace(text) { ENTITIES[it.value] ?: it.value }
}
