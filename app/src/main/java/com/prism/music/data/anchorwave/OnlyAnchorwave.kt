package com.prism.music.data.anchorwave

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Privacy guard: the app may only reach Anchorwave's own servers, and the public Drive file a talk plays from.
 * Every other address (YouTube, Spotify, Last.fm, lyrics sites, analytics...) is refused before a connection is made.
 */
object OnlyAnchorwave : Interceptor {
    private val allowed = listOf("anchorwave.app", "drive.usercontent.google.com", "drive.google.com")

    fun allows(host: String): Boolean = allowed.any { host == it || host.endsWith(".$it") }

    override fun intercept(chain: Interceptor.Chain): Response {
        val host = chain.request().url.host
        if (!allows(host)) throw IOException("Blocked: Anchorwave does not connect to $host")
        return chain.proceed(chain.request())
    }
}
