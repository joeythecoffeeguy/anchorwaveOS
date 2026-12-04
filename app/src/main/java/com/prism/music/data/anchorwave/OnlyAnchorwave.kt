package com.prism.music.data.anchorwave

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Privacy guard: the app may only reach Anchorwave's own servers, the public Drive file a talk plays from, and sa.org
 * for Women in SA (SA's own pages, brochures and the scripts it links to).
 * Every other address (YouTube, Spotify, Last.fm, lyrics sites, analytics...) is refused before a connection is made.
 */
object OnlyAnchorwave : Interceptor {
    private val allowed = listOf("anchorwave.app", "drive.usercontent.google.com", "drive.google.com", "sa.org", "docs.google.com")

    /** Where Google hands out the text of a document: only for the scripts in Women in SA. */
    private fun documentText(host: String) = host.endsWith("-docstext.googleusercontent.com")

    /** Only for Videos (YouTube channels of speakers): the channel feeds and pages, the pictures, and the audio. */
    private val youtube = listOf("youtube.com", "ytimg.com", "googlevideo.com", "youtubei.googleapis.com", "jnn-pa.googleapis.com")

    /** GitHub, only for Anchorwave's own update check and download (they say who they are in the User-Agent). */
    private val updateHosts = listOf("api.github.com", "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")

    fun allows(host: String): Boolean = (allowed + youtube).any { host == it || host.endsWith(".$it") } || documentText(host)

    override fun intercept(chain: Interceptor.Chain): Response {
        val host = chain.request().url.host
        val update = host in updateHosts && chain.request().header("User-Agent")?.startsWith("Anchorwave/") == true
        if (!allows(host) && !update) throw IOException("Blocked: Anchorwave does not connect to $host")
        // YouTube Music itself stays closed: its search, home, radio and library would bring music into the app. Only the
        // one call that gets a video's audio (for Videos → Listen) is let through.
        if (host == "music.youtube.com" && !chain.request().url.encodedPath.endsWith("/player")) {
            throw IOException("Blocked: Anchorwave does not use YouTube Music")
        }
        return chain.proceed(chain.request())
    }
}
