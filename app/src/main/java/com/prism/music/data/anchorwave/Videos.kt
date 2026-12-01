package com.prism.music.data.anchorwave

import android.content.Context
import com.prism.music.data.innertube.InnerTube
import com.prism.music.data.model.ArtistRef
import com.prism.music.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

@Serializable
data class VideoItem(val id: String, val title: String, val channel: String, val seconds: Int = 0, val ago: String? = null) {
    val thumbnail: String get() = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
    /** For Listen (audio only): the player plays a YouTube id the way Prism plays a song. */
    fun song() = Song(id = id, title = title, artists = listOf(ArtistRef(channel)), durationSec = seconds, thumbnail = thumbnail)
}

class VideoChannel(val id: String, val name: String)

/**
 * Videos from a few YouTube channels of 12-step speakers, so they can be watched (YouTube's own embedded player) or
 * listened to (audio only), and searched like the talks and the podcasts. The newest videos come from each channel's
 * public feed; the rest of its history is read page by page in the background (the way Prism browses a channel),
 * kept on the phone, and refreshed about once a week.
 */
class AnchorwaveVideos(private val context: Context, private val http: OkHttpClient, private val tube: InnerTube, private val scope: CoroutineScope) {
    val channels = listOf(
        VideoChannel("UCFUpNlUFv965psOGJnpZkhQ", "Sober Cast"),
        VideoChannel("UCFUgHDtT_gKwhalYiBVzoag", "Odomtology"),
    )
    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(context.filesDir, "aw-videos.json")
    private val prefs = context.getSharedPreferences("anchorwave_videos", Context.MODE_PRIVATE)
    private val byChannel = LinkedHashMap<String, List<VideoItem>>()
    private val _items = MutableStateFlow<List<VideoItem>>(emptyList())
    /** Every video known so far, the channels taking turns (each newest first). */
    val items: StateFlow<List<VideoItem>> = _items
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    @Volatile private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch(Dispatchers.IO) {
            runCatching { if (file.exists()) json.decodeFromString(ListSerializer(VideoItem.serializer()), file.readText()).groupBy { it.channel }.forEach { (k, v) -> byChannel[k] = v }; publish(save = false) }
            refresh()
        }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _loading.value = true
        try {
            for (ch in channels) {
                runCatching { merge(ch, newest(ch)) }
                val last = prefs.getLong("full:${ch.id}", 0L)
                if (System.currentTimeMillis() - last > WEEK) {
                    val done = runCatching { fullHistory(ch) }.getOrDefault(false)
                    if (done) prefs.edit().putLong("full:${ch.id}", System.currentTimeMillis()).apply()
                }
            }
        } finally { _loading.value = false }
    }

    private fun publish(save: Boolean = true) {
        val lists = channels.map { byChannel[it.name].orEmpty() }
        val out = ArrayList<VideoItem>()
        var i = 0
        while (lists.any { i < it.size }) { lists.forEach { l -> if (i < l.size) out += l[i] }; i++ }
        _items.value = out
        if (save) runCatching { file.writeText(json.encodeToString(ListSerializer(VideoItem.serializer()), out)) }
    }

    /** New videos go first; ones already known keep their place (and any length or date they have). */
    @Synchronized
    private fun merge(ch: VideoChannel, found: List<VideoItem>, newestFirst: Boolean = true) {
        val old = byChannel[ch.name].orEmpty()
        val known = old.associateBy { it.id }
        val fresh = found.filter { it.id !in known }
        val updated = old.map { o -> found.firstOrNull { it.id == o.id }?.let { f -> o.copy(seconds = if (o.seconds > 0) o.seconds else f.seconds, ago = f.ago ?: o.ago) } ?: o }
        byChannel[ch.name] = if (newestFirst) fresh + updated else updated + fresh
        publish()
    }

    private fun get(url: String): String? = http.newCall(Request.Builder().url(url).header("User-Agent", "Anchorwave/1.0").build()).execute().use { if (it.isSuccessful) it.body?.string() else null }

    /** The channel's public feed: its newest videos (YouTube gives the latest 15). */
    private fun newest(ch: VideoChannel): List<VideoItem> {
        val xml = get("https://www.youtube.com/feeds/videos.xml?channel_id=${ch.id}") ?: return emptyList()
        return Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL).findAll(xml).mapNotNull { m ->
            val e = m.groupValues[1]
            val id = Regex("<yt:videoId>(.*?)</yt:videoId>").find(e)?.groupValues?.get(1) ?: return@mapNotNull null
            val title = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL).find(e)?.groupValues?.get(1)?.let(::unescape) ?: return@mapNotNull null
            val date = Regex("<published>(\\d{4}-\\d{2}-\\d{2})").find(e)?.groupValues?.get(1)
            VideoItem(id, title, ch.name, 0, date)
        }.toList()
    }

    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&")

    /** The whole channel, newest first: the Videos tab, page by page. Returns true when it reached the end. */
    private suspend fun fullHistory(ch: VideoChannel): Boolean {
        var body = buildJsonObject { put("browseId", ch.id); put("params", "EgZ2aWRlb3PyBgQKAjoA") }
        val seen = HashSet<String>()
        var pages = 0
        while (pages < MAX_PAGES) {
            val answer = tube.webPost("browse", body)
            val videos = parseVideos(answer, ch.name).filter { seen.add(it.id) }
            if (videos.isNotEmpty()) merge(ch, videos, newestFirst = false)
            val token = continuation(answer)
            if (token == null) return true
            if (videos.isEmpty() && pages > 0) return false
            body = buildJsonObject { put("continuation", token) }
            pages++
            delay(250)
        }
        return false
    }

    private fun JsonElement.walk(visit: (JsonObject) -> Unit) {
        when (this) {
            is JsonObject -> { visit(this); values.forEach { it.walk(visit) } }
            is JsonArray -> forEach { it.walk(visit) }
            else -> {}
        }
    }

    private fun seconds(text: String): Int = text.split(":").map { it.toIntOrNull() ?: 0 }.fold(0) { a, n -> a * 60 + n }

    private fun parseVideos(root: JsonElement, channel: String): List<VideoItem> {
        val out = ArrayList<VideoItem>()
        val clock = Regex("^\\d{1,2}(:\\d{2}){1,2}$")
        root.walk { o ->
            // The current layout (a lockup per video).
            (o["lockupViewModel"] as? JsonObject)?.let { lv ->
                val id = (lv["contentId"] as? JsonPrimitive)?.contentOrNull
                val type = (lv["contentType"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (id != null && id.length == 11 && type.contains("VIDEO")) {
                    val title = ((((lv["metadata"] as? JsonObject)?.get("lockupMetadataViewModel") as? JsonObject)?.get("title") as? JsonObject)?.get("content") as? JsonPrimitive)?.contentOrNull
                    val texts = ArrayList<String>()
                    lv.walk { x -> listOf("text", "content").forEach { k -> (x[k] as? JsonPrimitive)?.contentOrNull?.let(texts::add) } }
                    if (!title.isNullOrBlank()) out += VideoItem(id, title, channel, texts.firstOrNull { clock.matches(it) }?.let(::seconds) ?: 0, texts.firstOrNull { it.endsWith(" ago") })
                }
            }
            // The older layout.
            (o["videoRenderer"] as? JsonObject)?.let { v ->
                val id = (v["videoId"] as? JsonPrimitive)?.contentOrNull
                val title = (((v["title"] as? JsonObject)?.get("runs") as? JsonArray)?.firstOrNull() as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
                if (id != null && !title.isNullOrBlank()) {
                    val len = ((v["lengthText"] as? JsonObject)?.get("simpleText") as? JsonPrimitive)?.contentOrNull
                    val ago = ((v["publishedTimeText"] as? JsonObject)?.get("simpleText") as? JsonPrimitive)?.contentOrNull
                    out += VideoItem(id, title, channel, len?.takeIf { clock.matches(it) }?.let(::seconds) ?: 0, ago)
                }
            }
        }
        return out
    }

    private fun continuation(root: JsonElement): String? {
        var token: String? = null
        root.walk { o ->
            (o["continuationItemRenderer"] as? JsonObject)?.let { c ->
                var t: String? = null
                c.walk { x -> ((x["continuationCommand"] as? JsonObject)?.get("token") as? JsonPrimitive)?.contentOrNull?.let { t = it } }
                if (t != null) token = t
            }
        }
        return token
    }

    private companion object {
        const val WEEK = 7L * 24 * 3600 * 1000
        const val MAX_PAGES = 150
    }
}
