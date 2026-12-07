package com.prism.music.data.anchorwave

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Handouts: the PDFs that sit in the recordings folder beside the talk with the same number. The list (names and ids only)
 * comes from anchorwave.app; a handout itself is read from the public Drive file when it is opened, like a talk's audio.
 */
object AwHandouts {
    @Serializable
    data class Handout(val id: String, val number: Int = 0, val title: String, val talk: String? = null)

    private val json = Json { ignoreUnknownKeys = true }
    private val _byTalk = MutableStateFlow<Map<String, Handout>>(emptyMap())
    /** By the Drive id of the talk each one goes with. */
    val byTalk: StateFlow<Map<String, Handout>> = _byTalk

    fun find(id: String): Handout? = _byTalk.value.values.firstOrNull { it.id == id }

    suspend fun load(http: OkHttpClient) = withContext(Dispatchers.IO) {
        runCatching {
            val text = http.newCall(Request.Builder().url("https://anchorwave.app/api/handouts").build()).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else error("${it.code}") }
            _byTalk.value = json.decodeFromString<List<Handout>>(text).filter { it.talk != null && it.id.matches(Regex("[\\w-]{10,80}")) }.associateBy { it.talk!! }
        }
    }

    /** The handout's file, fetched from Drive into the cache. */
    suspend fun file(c: Context, http: OkHttpClient, id: String): File = withContext(Dispatchers.IO) {
        require(id.matches(Regex("[\\w-]{10,80}")))
        val file = File(File(c.cacheDir, "handouts").apply { mkdirs() }, "$id.pdf")
        if (file.length() > 1000) return@withContext file
        val part = File(file.path + ".part")
        http.newCall(Request.Builder().url("https://drive.usercontent.google.com/download?id=$id&export=download").build()).execute().use { r ->
            if (!r.isSuccessful) error("Drive answered ${r.code}")
            part.outputStream().use { out -> r.body!!.byteStream().copyTo(out) }
        }
        if (part.inputStream().use { s -> ByteArray(4).also { s.read(it) }.decodeToString() } != "%PDF") { part.delete(); error("That was not a handout") }
        part.renameTo(file)
        file
    }
}
