package com.prism.music.data.anchorwave

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Talks saved on this phone, to hear without a connection. A talk is saved as one audio file in the app's private
 * folder (nothing is shared with other apps), and plays from there whenever it is present.
 */
class TalkDownloads(
    private val context: Context,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
    /** Where a talk would be fetched from (its Anchorwave copy, or Drive). */
    private val remote: (String) -> Uri,
) {
    private val folder = File(context.filesDir, "talks").apply { mkdirs() }
    private val _saved = MutableStateFlow(scan())
    /** Drive ids of the talks saved on this phone. */
    val saved: StateFlow<Set<String>> = _saved
    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    /** Talks being saved right now. */
    val busy: StateFlow<Set<String>> = _busy
    private val _failed = MutableStateFlow<String?>(null)
    /** The talk that could not be saved last, so the screen can say so. */
    val failed: StateFlow<String?> = _failed

    private fun scan(): Set<String> = folder.listFiles()?.filter { it.name.endsWith(".audio") }?.map { it.name.removeSuffix(".audio") }?.toSet().orEmpty()

    fun fileOf(driveId: String) = File(folder, "$driveId.audio")
    fun has(driveId: String) = fileOf(driveId).exists()
    fun sizeOf(driveId: String): Long = fileOf(driveId).takeIf { it.exists() }?.length() ?: 0L

    fun remove(driveId: String) {
        fileOf(driveId).delete()
        _saved.value = scan()
    }

    fun save(driveId: String) {
        if (driveId in _busy.value || has(driveId)) return
        _busy.value = _busy.value + driveId
        _failed.value = null
        scope.launch(Dispatchers.IO) {
            val part = File(folder, "$driveId.part")
            try {
                http.newCall(Request.Builder().url(remote(driveId).toString()).build()).execute().use { res ->
                    if (!res.isSuccessful) error("HTTP ${res.code}")
                    val body = res.body ?: error("empty")
                    part.outputStream().use { out -> body.byteStream().copyTo(out) }
                }
                // A Drive page that is not audio (a warning page) is far too small to be a talk.
                if (part.length() < 100_000) error("not audio")
                part.renameTo(fileOf(driveId))
            } catch (_: Throwable) {
                part.delete()
                _failed.value = driveId
            } finally {
                withContext(Dispatchers.Main) {
                    _busy.value = _busy.value - driveId
                    _saved.value = scan()
                }
            }
        }
    }
}
