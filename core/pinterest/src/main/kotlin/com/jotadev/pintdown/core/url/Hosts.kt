package com.jotadev.pintdown.core.url

/** Outbound host allowlists. Every request and every redirect hop is checked against one of these. */
object Hosts {
    /** www.pinterest.com, regional subdomains (es.pinterest.com) and country domains (pinterest.co.uk). */
    private val PAGE_HOST = Regex("^(?:www\\.|[a-z]{2}\\.)?pinterest\\.(?:com|[a-z]{2}|co\\.[a-z]{2}|com\\.[a-z]{2})$")

    fun isPinterestPage(host: String): Boolean = PAGE_HOST.matches(host)

    /** Hosts a pin.it short link may pass through: pin.it → api.pinterest.com → a pin page. */
    fun isShortLink(host: String): Boolean = host == "pin.it" || host == "api.pinterest.com" || isPinterestPage(host)

    /** Pinterest's image CDN. */
    fun isImage(host: String): Boolean = host == "i.pinimg.com"

    /** Pinterest's video CDN. */
    fun isVideo(host: String): Boolean = host == "v1.pinimg.com"

    /** Any host the app may contact. */
    fun isAllowed(host: String): Boolean = isShortLink(host) || isImage(host) || isVideo(host)

    const val PIN_PAGE_HOST = "www.pinterest.com"
    const val PIN_PAGE_ORIGIN = "https://$PIN_PAGE_HOST"
}
