package com.prism.music.data.anchorwave

import android.content.Context
import android.net.Uri
import com.prism.music.data.model.AlbumRef
import com.prism.music.data.model.ArtistRef
import com.prism.music.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Anchorwave's recovery talks: the list comes from anchorwave.app (which reads the public Drive folder and shows
 * only a first name and last initial), and each talk plays from Anchorwave's own storage when it has a copy there,
 * otherwise from Drive. A talk is an ordinary "local" song to the player (its id starts with [PREFIX]), so none of
 * the player's lookups go anywhere but to the audio file itself.
 */
class AnchorwaveTalks(
    private val context: Context,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
) {
    @Serializable
    data class Entry(
        val id: String,
        val number: Int? = null,
        val fellowships: List<String> = emptyList(),
        val speaker: String? = null,
        val title: String,
        val year: Int? = null,
        val location: String? = null,
        /** The talk's cover: a picture made to fit its title, kept on anchorwave.app. */
        val image: String? = null,
    )

    enum class State { LOADING, READY, FAILED }

    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile = File(context.filesDir, "anchorwave-catalog.json")
    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    /** Every talk, in the order of the folder. */
    val songs: StateFlow<List<Song>> = _songs
    @Serializable
    data class TalkText(
        val id: String = "", val title: String = "", val summary: String? = null, val points: List<String>? = null,
        val topics: List<String>? = null, val segments: List<kotlinx.serialization.json.JsonArray> = emptyList(),
    )

    private val _ready = MutableStateFlow<Set<String>>(emptySet())
    /** Drive ids of the talks that have a transcript and summary so far (they are made a few at a time). */
    val ready: StateFlow<Set<String>> = _ready
    private val textDir = File(context.filesDir, "aw-text")

    suspend fun refreshReady() = withContext(Dispatchers.IO) {
        runCatching { get("https://anchorwave.app/api/talks/ready")?.let { _ready.value = json.decodeFromString<List<String>>(it).toSet() } }
    }

    /** A talk's transcript and summary: the saved copy, else fetched once from anchorwave.app. Null when there is none yet. */
    suspend fun text(driveId: String): TalkText? = withContext(Dispatchers.IO) {
        val f = File(textDir, "$driveId.json")
        runCatching { if (f.exists()) return@withContext json.decodeFromString<TalkText>(f.readText()) }
        val body = runCatching { get("https://anchorwave.app/api/talk/$driveId") }.getOrNull() ?: return@withContext null
        val parsed = runCatching { json.decodeFromString<TalkText>(body) }.getOrNull() ?: return@withContext null
        runCatching { textDir.mkdirs(); f.writeText(body) }
        parsed
    }

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    /** The same talks as the catalog lists them (fellowship, title, year), for working out topics. */
    val entries: StateFlow<List<Entry>> = _entries
    private val _state = MutableStateFlow(State.LOADING)
    val state: StateFlow<State> = _state
    @Volatile private var base = "https://audio.anchorwave.app/"
    @Volatile private var lengths: Map<String, Int> = emptyMap()
    @Volatile private var started = false
    /** Talks saved on this phone. */
    val downloads = TalkDownloads(context, http, scope) { remoteFor(it) }

    /** Reads the saved list first, so the app opens with talks even offline, then asks for a fresh one. */
    fun start() {
        if (started) return
        started = true
        scope.launch { refreshReady() }
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { if (cacheFile.exists()) publish(json.decodeFromString<List<Entry>>(cacheFile.readText())) }
            }
            refresh()
        }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        try {
            runCatching {
                val manifest = get("https://anchorwave.app/api/audio")?.let { json.parseToJsonElement(it).jsonObject }
                if (manifest != null) {
                    manifest["base"]?.jsonPrimitive?.content?.takeIf { it.startsWith("https://") && it.endsWith("/") }?.let { base = it }
                    lengths = (manifest["talks"] as? JsonObject)?.mapNotNull { (k, v) -> v.jsonPrimitive.intOrNull?.let { k to it } }?.toMap().orEmpty()
                }
            }
            val text = get("https://anchorwave.app/api/catalog") ?: error("catalog")
            val entries = json.decodeFromString<List<Entry>>(text)
            if (entries.isEmpty()) error("empty")
            runCatching { cacheFile.writeText(text) }
            publish(entries)
        } catch (_: Throwable) {
            if (_songs.value.isEmpty()) _state.value = State.FAILED
        }
    }

    private fun get(url: String): String? = http.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body?.string() else null }

    private fun publish(listed: List<Entry>) {
        // One Drive file twice in the list would crash the lists that key each row by its id.
        val entries = listed.distinctBy { it.id }
        _entries.value = entries
        _songs.value = entries.map { e ->
            Song(
                id = PREFIX + e.id,
                title = e.title,
                artists = e.speaker?.let { listOf(ArtistRef(it)) } ?: emptyList(),
                album = e.year?.let { AlbumRef(it.toString()) },
                durationSec = lengths[e.id] ?: 0,
                // Its own picture when the list names one; else the tile the app draws (the speaker's initials).
                thumbnail = e.image?.takeIf { it.startsWith("https://anchorwave.app/") }
                    ?: (TILE_PREFIX + initialsOf(e.speaker ?: e.title) + "/" + colourOf(e.speaker ?: e.title)),
            )
        }
        _state.value = State.READY
    }

    private fun remoteFor(driveId: String): Uri =
        if ((lengths[driveId] ?: 0) > 0) Uri.parse("$base$driveId.mp3")
        else Uri.parse("https://drive.usercontent.google.com/download?id=$driveId&export=download&confirm=t")

    /** Where a talk is on the internet (for the watch, which plays it itself). */
    fun remoteUri(songId: String): Uri = remoteFor(songId.removePrefix(PREFIX))

    /** Where a talk plays from: the copy saved on this phone, else Anchorwave's own copy, else the Drive file. */
    fun uriFor(songId: String): Uri {
        val id = songId.removePrefix(PREFIX)
        return if (downloads.has(id)) Uri.fromFile(downloads.fileOf(id)) else remoteFor(id)
    }

    companion object {
        /** A talk's song id: this, then its Drive file id. It starts with "local:" so the player treats it as a file. */
        const val PREFIX = "local:aw:"
        fun isTalk(id: String) = id.startsWith(PREFIX)

        /** A talk's "cover" is drawn by the app, not downloaded: a coloured tile with the speaker's initials. */
        const val TILE_PREFIX = "aw-tile://"
        const val TILE_COLOURS = 6

        fun initialsOf(name: String): String {
            val words = name.replace(".", "").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            return when {
                words.isEmpty() -> "♪"
                words.size == 1 -> words[0].take(2).uppercase()
                else -> (words.first().take(1) + words.last().take(1)).uppercase()
            }
        }

        fun colourOf(seed: String): Int = (seed.hashCode().let { it xor (it ushr 15) } and 0x7fffffff) % TILE_COLOURS
    }
}
