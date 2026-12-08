package dev.osianj.gazette.fetch

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Produces a comparison key for article URLs so the same story syndicated by two feeds
 * dedupes: scheme and `www.` dropped, host lower-cased, fragment and tracking parameters
 * removed, remaining parameters sorted, trailing slash trimmed.
 */
object UrlNormalizer {

    private val trackingParams = setOf(
        "fbclid", "gclid", "dclid", "msclkid", "mc_cid", "mc_eid", "igshid",
        "ref", "ref_src", "ref_url", "cmpid", "cmp", "ocid", "smid", "smtyp",
        "src", "source", "via", "share", "taid", "at_medium", "at_campaign",
        "guccounter", "guce_referrer", "guce_referrer_sig", "rss", "feed",
    )

    /** The site's name as people say it: "bbc.co.uk" for "https://www.bbc.co.uk/news/…". */
    fun displayHost(url: String): String =
        url.trim().toHttpUrlOrNull()?.host?.removePrefix("www.")?.removePrefix("m.") ?: url.trim()

    fun canonical(url: String): String {
        val parsed = url.trim().toHttpUrlOrNull() ?: return url.trim().lowercase()
        val host = parsed.host.removePrefix("www.").removePrefix("m.")
        val path = parsed.encodedPath.trimEnd('/').ifEmpty { "/" }
        val params = (0 until parsed.querySize)
            .map { parsed.queryParameterName(it) to parsed.queryParameterValue(it) }
            .filterNot { (name, _) ->
                val n = name.lowercase()
                n.startsWith("utm_") || n in trackingParams
            }
            .sortedWith(compareBy({ it.first }, { it.second }))
        val query = if (params.isEmpty()) "" else params.joinToString("&", prefix = "?") { (k, v) ->
            if (v == null) k else "$k=$v"
        }
        val port = if (parsed.port == 80 || parsed.port == 443) "" else ":${parsed.port}"
        return "$host$port$path$query"
    }

    /** Resolves [href] against [base]; returns null for anything that isn't http(s). */
    fun resolve(base: String?, href: String?): String? {
        val raw = href?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        raw.toHttpUrlOrNull()?.let { return it.toString() }
        if (raw.startsWith("//")) return "https:$raw".toHttpUrlOrNull()?.toString()
        val baseUrl = base?.trim()?.toHttpUrlOrNull() ?: return null
        return baseUrl.resolve(raw)?.toString()
    }
}
