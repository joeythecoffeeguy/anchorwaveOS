package com.prism.music.data.anchorwave

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * A few SA talks (Roy K.'s) are kept on MediaFire, whose file page hands out an address that only lasts a while. Their
 * feed names them as `anchorwave.app/api/mf/<key>.mp3`; the phone reads the file's page itself and plays the address
 * it finds there, remembered for half an hour.
 */
object MediaFireLink {
    private val feedLink = Regex("""^https://anchorwave\.app/api/mf/([a-z0-9]{8,24})(?:\.mp3)?$""")
    private val download = Regex("""https://download\d*\.mediafire\.com/[^"'\s<>]+""")
    private val found = ConcurrentHashMap<String, Pair<String, Long>>()
    private const val KEPT_MS = 30 * 60_000L
    private const val BROWSER = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"

    /** [link] as it is, unless it's one of these: then the file's current address. */
    fun resolve(http: OkHttpClient, link: String): String {
        val key = feedLink.find(link)?.groupValues?.get(1) ?: return link
        found[key]?.let { (url, at) -> if (System.currentTimeMillis() - at < KEPT_MS) return url }
        // MediaFire answers with either the file's page or a redirect straight to the file, and the feed client follows
        // redirects by itself: when the answer came from the download host, its address is the one wanted and the
        // recording isn't read here.
        val url = http.newCall(Request.Builder().url("https://www.mediafire.com/file/$key/file").header("User-Agent", BROWSER).build())
            .execute().use { r ->
                val at = r.request.url.toString()
                when {
                    download.matches(at) -> at
                    r.isRedirect -> r.header("Location")?.takeIf { download.matches(it) }
                    r.isSuccessful -> r.peekBody(2_000_000).string().let { download.find(it)?.value }
                    else -> throw IOException("This talk can't be reached right now (${r.code})")
                }
            } ?: throw IOException("This talk can't be reached right now")
        found[key] = url to System.currentTimeMillis()
        return url
    }
}
