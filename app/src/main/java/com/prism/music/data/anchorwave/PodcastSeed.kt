package com.prism.music.data.anchorwave

import com.prism.music.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * The podcasts Anchorwave starts with: the feed addresses in `assets/podcasts.json` are added to Podcasts once each
 * (a show the listener removes stays removed). More can be added by hand in Library → Podcasts → Add a podcast by RSS.
 */
object PodcastSeed {
    suspend fun run(c: AppContainer) = withContext(Dispatchers.IO) {
        val prefs = c.app.getSharedPreferences("anchorwave_podcasts", android.content.Context.MODE_PRIVATE)
        val feeds = runCatching { Json.decodeFromString<List<String>>(c.app.assets.open("podcasts.json").bufferedReader().use { it.readText() }) }.getOrDefault(emptyList())
        val done = prefs.getStringSet("seeded", emptySet()).orEmpty().toMutableSet()
        for (feed in feeds) {
            if (feed in done) continue
            val tries = prefs.getInt("tries:$feed", 0)
            val ok = runCatching { c.rssPodcasts.add(feed) }.isSuccess
            if (ok || tries >= 2) { done += feed; prefs.edit().putStringSet("seeded", done).apply() }
            else prefs.edit().putInt("tries:$feed", tries + 1).apply()
        }
    }
}
