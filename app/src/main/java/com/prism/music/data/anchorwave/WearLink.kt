package com.prism.music.data.anchorwave

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.prism.music.AppContainer
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate

// What the phone shares with an Anchorwave watch, over Google's direct phone-to-watch link (no server in between):
// the day count's date, which of the last days have a check-in, the people to call, and the phone meetings' times and
// numbers (no names). The watch sends back a check-in, or a tap on its player buttons.

@Serializable private data class WearPerson(val name: String, val note: String = "", val number: String)
@Serializable private data class WearMeeting(val time: String, val tz: String, val days: List<Int>, val number: String, val pin: String = "")
@Serializable private data class WearState(val since: String? = null, val checked: List<String> = emptyList(), val people: List<WearPerson> = emptyList(), val meetings: List<WearMeeting> = emptyList())
@Serializable private data class WearNow(val title: String = "", val artist: String = "", val playing: Boolean = false)
@Serializable private data class WearCheckIn(val day: String, val sober: Boolean? = null, val urges: Int? = null)

object WearLink {
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile private var started = false

    private fun put(c: AppContainer, path: String, text: String) {
        runCatching {
            val request = PutDataMapRequest.create(path).apply { dataMap.putString("json", text) }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(c.app).putDataItem(request)
        }
    }

    private fun state(c: AppContainer): String {
        val today = LocalDate.now()
        val done = c.today.checkIns.value.keys
        return json.encodeToString(
            WearState.serializer(),
            WearState(
                since = c.today.since.value?.toString(),
                checked = (0L..6L).map { today.minusDays(it) }.filter { it in done }.map { it.toString() },
                people = c.contacts.people.value.map { WearPerson(it.name, it.note, it.number) },
                meetings = c.meetings.meetings.value.filter { it.number.isNotBlank() }.map { WearMeeting(it.time, it.tz, it.days, it.number, it.pin) },
            ),
        )
    }

    private fun now(c: AppContainer): String {
        val song = c.player.currentSong.value
        return json.encodeToString(WearNow.serializer(), WearNow(song?.title.orEmpty(), song?.artistText.orEmpty(), c.player.isPlaying.value))
    }

    /** Sends everything again (the watch asks for this when it opens). */
    fun push(c: AppContainer) {
        put(c, "/aw/state", state(c))
        put(c, "/aw/now", now(c))
    }

    /** Keeps the watch's copy up to date while the app is alive. Does nothing harmful when no watch is paired. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    fun start(c: AppContainer) {
        if (started) return
        started = true
        c.scope.launch {
            combine(c.today.since, c.today.checkIns, c.contacts.people, c.meetings.meetings) { _, _, _, _ -> state(c) }
                .distinctUntilChanged().debounce(800).collect { put(c, "/aw/state", it) }
        }
        c.scope.launch {
            combine(c.player.currentSong, c.player.isPlaying) { _, _ -> now(c) }.distinctUntilChanged().debounce(400).collect { put(c, "/aw/now", it) }
        }
    }

    internal fun received(c: AppContainer, path: String, text: String) {
        when (path) {
            "/aw/hello" -> push(c)
            "/aw/checkin" -> runCatching {
                val w = json.decodeFromString(WearCheckIn.serializer(), text)
                val day = LocalDate.parse(w.day)
                // What was already written on the phone for that day (feelings, gratitude) is kept.
                val before = c.today.checkIns.value[day] ?: CheckIn()
                c.today.saveCheckIn(day, before.copy(sober = w.sober ?: before.sober, urges = w.urges ?: before.urges))
                put(c, "/aw/state", state(c))
            }
            "/aw/player" -> when (text) {
                "toggle" -> c.player.togglePlay()
                "back" -> c.player.seekBy(-15_000L)
                "fwd" -> c.player.seekBy(30_000L)
            }
        }
    }
}

/** Hears the watch: a check-in, a player button, or a request for a fresh copy. */
class WearListener : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val c = (applicationContext as? com.prism.music.PrismApp)?.container ?: return
        WearLink.received(c, event.path, String(event.data))
    }
}
