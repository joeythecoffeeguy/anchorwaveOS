package com.prism.music.data.anchorwave

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Finds a podcast's public feed from what a person has: a Spotify, YouTube, YouTube Music or Apple Podcasts link, a feed
 * address, or just the name. No account or sign-in. The only hosts asked are Apple's free podcast directory, and the
 * link's own site for the show's name (Spotify's and YouTube's public "oEmbed" pages, which send only the link).
 */
object PodcastFinder {
    data class Found(val title: String, val author: String?, val feedUrl: String, val image: String?, val genre: String? = null, val episodes: Int? = null, val latest: String? = null)

    /** A show's own words and its newest episodes, read from its feed without adding it. */
    data class Preview(val description: String, val episodes: List<Pair<String, String>>)

    sealed interface Result {
        data class Shows(val list: List<Found>) : Result
        /** The input is a feed address itself: add it as it is. */
        data class Feed(val url: String) : Result
        data class Problem(val text: String) : Result
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }
    private val spotifyOnly = "Couldn't find a public feed for that. Some Spotify shows are Spotify-only and can't be added anywhere else."

    suspend fun find(input: String): Result = withContext(Dispatchers.IO) {
        val text = input.trim()
        if (text.isEmpty()) return@withContext Result.Shows(emptyList())
        runCatching { resolve(text) }.getOrElse { Result.Problem("Couldn't reach the directory. Check your connection and try again.") }
    }

    private fun resolve(text: String): Result {
        if (!text.startsWith("http://", true) && !text.startsWith("https://", true)) return searched(text, null)
        val url = text.toHttpUrlOrNull() ?: return Result.Problem("That doesn't look like a link.")
        val host = url.host.lowercase()
        return when {
            host.endsWith("podcasts.apple.com") -> {
                val id = Regex("id(\\d+)").find(url.encodedPath + (url.encodedQuery ?: ""))?.groupValues?.get(1)
                    ?: return Result.Problem("Couldn't read that Apple Podcasts link.")
                val found = lookup(id)
                if (found.isEmpty()) Result.Problem(spotifyOnly) else Result.Shows(found)
            }
            host == "open.spotify.com" || host.endsWith(".spotify.com") || host == "spotify.link" -> {
                if (!url.encodedPath.startsWith("/show/") && !url.encodedPath.startsWith("/episode/")) return Result.Problem("Paste a link to a Spotify show.")
                val name = oembed("https://open.spotify.com/oembed?url=" + java.net.URLEncoder.encode(text, "UTF-8"))
                    ?: return Result.Problem("Couldn't read that Spotify link.")
                searched(name.first, null, spotify = true)
            }
            host.endsWith("youtube.com") || host == "youtu.be" -> {
                val name = oembed("https://www.youtube.com/oembed?format=json&url=" + java.net.URLEncoder.encode(text, "UTF-8"))
                    ?: return Result.Problem("Couldn't read that YouTube link. Try typing the show's name instead.")
                searched(name.second.ifBlank { name.first }, name.first)
            }
            else -> Result.Feed(text)
        }
    }

    private fun searched(term: String, alt: String?, spotify: Boolean = false): Result {
        var list = search(term)
        if (list.isEmpty() && alt != null) list = search(alt)
        return if (list.isEmpty()) Result.Problem(if (spotify) spotifyOnly else "Nothing found for “$term”. Try other words.") else Result.Shows(list)
    }

    /** The title and author of a page, from its public oEmbed. */
    private fun oembed(address: String): Pair<String, String>? {
        val body = get(address) ?: return null
        val o = json.parseToJsonElement(body).jsonObject
        val title = o["title"]?.jsonPrimitive?.contentOrNull ?: return null
        return title to (o["author_name"]?.jsonPrimitive?.contentOrNull ?: "")
    }

    private fun search(term: String): List<Found> =
        parse(get("https://itunes.apple.com/search?media=podcast&entity=podcast&limit=10&term=" + java.net.URLEncoder.encode(term, "UTF-8")))

    private fun lookup(id: String): List<Found> = parse(get("https://itunes.apple.com/lookup?entity=podcast&id=$id"))

    private fun parse(body: String?): List<Found> {
        val results: JsonArray = body?.let { json.parseToJsonElement(it).jsonObject["results"]?.jsonArray } ?: return emptyList()
        return results.mapNotNull { e ->
            val o: JsonObject = e.jsonObject
            val feed = o["feedUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            Found(
                o["collectionName"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                o["artistName"]?.jsonPrimitive?.contentOrNull,
                feed,
                (o["artworkUrl600"] ?: o["artworkUrl100"])?.jsonPrimitive?.contentOrNull,
                o["primaryGenreName"]?.jsonPrimitive?.contentOrNull,
                o["trackCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull(),
                o["releaseDate"]?.jsonPrimitive?.contentOrNull?.take(10),
            )
        }.distinctBy { it.feedUrl }
    }

    private fun clean(text: String) = text.replace(Regex("<!\\[CDATA\\[|\\]\\]>"), "").replace(Regex("<[^>]+>"), " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace(Regex("\\s+"), " ").trim()

    /** What a show says about itself and its newest episodes, so you can look before adding it. Null when its feed can't be read. */
    suspend fun preview(feedUrl: String): Preview? = withContext(Dispatchers.IO) {
        runCatching {
            val xml = get(feedUrl.replace(Regex("^http://", RegexOption.IGNORE_CASE), "https://")) ?: return@runCatching null
            val firstItem = Regex("<item[\\s>]").find(xml)?.range?.first ?: xml.length
            val channel = xml.substring(0, firstItem)
            val description = Regex("<description[^>]*>([\\s\\S]*?)</description>").find(channel)?.groupValues?.get(1)
                ?: Regex("<itunes:summary[^>]*>([\\s\\S]*?)</itunes:summary>").find(channel)?.groupValues?.get(1) ?: ""
            val items = Regex("<item[\\s>][\\s\\S]*?</item>").findAll(xml).take(8).map { m ->
                val t = Regex("<title[^>]*>([\\s\\S]*?)</title>").find(m.value)?.groupValues?.get(1)?.let(::clean).orEmpty()
                val d = Regex("<pubDate[^>]*>([\\s\\S]*?)</pubDate>").find(m.value)?.groupValues?.get(1)?.let(::clean)?.take(16).orEmpty()
                t to d
            }.filter { it.first.isNotBlank() }.toList()
            Preview(clean(description).take(700), items)
        }.getOrNull()
    }

    private fun get(address: String): String? =
        http.newCall(Request.Builder().url(address).header("User-Agent", "Anchorwave/1.0").build()).execute().use { if (it.isSuccessful) it.body?.string() else null }
}
