package app.anchorwave.wear

import android.content.Context
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A podcast as the phone shares it: its name, where its feed is, and its cover. */
@Serializable data class Show(val title: String, val feed: String, val image: String? = null)

/**
 * What there is to listen to, fetched by the watch itself: the talks from anchorwave.app, and a show's newest episodes
 * from its own feed. The list of shows and the day's picks come from the phone (they are kept, so they are still here
 * when the phone is not).
 */
object WatchCatalog {
    private val json = Json { ignoreUnknownKeys = true }
    @Serializable private data class Entry(val id: String, val number: Int? = null, val speaker: String? = null, val title: String, val year: Int? = null, val image: String? = null)

    private fun open(address: String): HttpURLConnection = (URL(address).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "Anchorwave (Wear OS)")
    }

    private fun text(address: String): String? = runCatching {
        val c = open(address)
        try { if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null } finally { c.disconnect() }
    }.getOrNull()

    /** One of the set of night covers, always the same one for the same recording. */
    fun cover(key: String): String {
        var h = 7
        for (ch in key) h = h * 31 + ch.code
        return "https://anchorwave.app/art/show-pool-" + ((h.toLong() and 0xFFFFFFFFL) % 60) + ".jpg"
    }

    /** Every talk, newest number first. The copy from last time is used when the watch has no connection. */
    suspend fun talks(c: Context): List<Track> = withContext(Dispatchers.IO) {
        val cache = File(c.filesDir, "talks.json")
        val fresh = runCatching {
            val entries = json.decodeFromString<List<Entry>>(text("https://anchorwave.app/api/catalog") ?: error("catalog"))
            // Anchorwave's own copy of a talk when it has one, else the Drive file.
            val manifest = text("https://anchorwave.app/api/audio")?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
            val base = manifest?.get("base")?.jsonPrimitive?.content?.takeIf { it.startsWith("https://") && it.endsWith("/") } ?: "https://audio.anchorwave.app/"
            val own = (manifest?.get("talks") as? kotlinx.serialization.json.JsonObject)?.filter { (it.value.jsonPrimitive.intOrNull ?: 0) > 0 }?.keys.orEmpty()
            entries.sortedByDescending { it.number ?: 0 }.map { e ->
                Track(
                    title = listOfNotNull(e.speaker, e.title).joinToString(": ").ifBlank { "Talk" }, sub = listOfNotNull(e.number?.let { "No. $it" }, e.year?.toString()).joinToString(" · "),
                    url = if (e.id in own) "$base${e.id}.mp3" else "https://drive.usercontent.google.com/download?id=${e.id}&export=download&confirm=t",
                    image = e.image?.takeIf { it.startsWith("https://anchorwave.app/") } ?: cover(e.id),
                )
            }
        }.getOrNull()
        if (fresh != null) {
            runCatching { cache.writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Track.serializer()), fresh)) }
            fresh
        } else runCatching { json.decodeFromString<List<Track>>(cache.readText()) }.getOrDefault(emptyList())
    }

    /** A show's newest episodes, read from the start of its feed (the rest of a long feed is not downloaded). */
    suspend fun episodes(show: Show, limit: Int = 40): List<Track> = withContext(Dispatchers.IO) {
        val out = ArrayList<Track>()
        runCatching {
            val c = open(show.feed)
            try {
                if (c.responseCode != 200) return@runCatching
                c.inputStream.use { input ->
                    val p = Xml.newPullParser()
                    p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                    p.setInput(input, null)
                    var inItem = false
                    var title = ""; var audio: String? = null; var image: String? = null
                    var event = p.eventType
                    while (event != XmlPullParser.END_DOCUMENT && out.size < limit) {
                        if (event == XmlPullParser.START_TAG) {
                            when (p.name) {
                                "item" -> { inItem = true; title = ""; audio = null; image = null }
                                "title" -> if (inItem && title.isEmpty()) title = p.nextText().trim()
                                "enclosure" -> if (inItem) p.getAttributeValue(null, "url")?.let { audio = it.replaceFirst("http://", "https://") }
                                "itunes:image" -> if (inItem) image = p.getAttributeValue(null, "href")
                            }
                        } else if (event == XmlPullParser.END_TAG && p.name == "item") {
                            inItem = false
                            audio?.takeIf { it.startsWith("https://") }?.let { out += Track(title.ifBlank { "Episode" }, show.title, it, image?.takeIf { i -> i.startsWith("https://") } ?: show.image) }
                        }
                        event = p.next()
                    }
                }
            } finally {
                c.disconnect()
            }
        }
        out
    }
}
