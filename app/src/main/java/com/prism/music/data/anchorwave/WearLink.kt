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
/** The Meeting Room as the watch shows it: the place in line and when the turn ends. No names. */
@Serializable private data class WearRoom(val live: Boolean = false, val status: String = "", val place: Int = 0, val up: Boolean = false, val passing: Boolean = false, val mod: Boolean = false, val sharing: Boolean = false, val endsAt: Long = 0, val waiting: Int = 0)
/** A podcast, and something to play, as the watch lists them. The watch plays these itself, over its own connection. */
@Serializable private data class WearShow(val title: String, val feed: String, val image: String? = null)
@Serializable private data class WearTrack(val title: String, val sub: String = "", val url: String, val image: String? = null)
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

    private fun shows(c: AppContainer): String = json.encodeToString(
        kotlinx.serialization.builtins.ListSerializer(WearShow.serializer()),
        c.rssPodcasts.shows.value.map { WearShow(it.title, it.feedUrl, it.image?.takeIf { i -> i.startsWith("https://") }) },
    )

    /** Today's picks, the same ones the phone shows, with the address each plays from. */
    private fun picks(c: AppContainer): String {
        val today = LocalDate.now()
        val days = c.today.since.value?.let { TodayStore.daysSince(it, today) }
        val rows = runCatching {
            TodayPicks.rows(today, c.today.checkIns.value[today], days, c.anchorwave.songs.value, c.rssPodcasts.shows.value, c.awTags, emptyList(), emptySet())
        }.getOrDefault(emptyList())
        val tracks = rows.flatMap { it.cards }.map { it.song }.distinctBy { it.id }.take(12).mapNotNull { s ->
            val url = if (s.isRss) c.rssPodcasts.audioUrl(s.id) else if (AnchorwaveTalks.isTalk(s.id)) c.anchorwave.remoteUri(s.id).toString() else null
            url?.let { WearTrack(s.title, s.artistText, it, s.thumbnail?.takeIf { t -> t.startsWith("https://") }) }
        }
        return json.encodeToString(kotlinx.serialization.builtins.ListSerializer(WearTrack.serializer()), tracks)
    }

    private fun room(c: AppContainer): String {
        val store = c.room.store.value
        val st = store.state
        val live = store.session != null && st != null
        val me = st?.you
        val current = st?.current
        return json.encodeToString(
            WearRoom.serializer(),
            if (!live || st == null) WearRoom(status = store.status.name)
            else WearRoom(
                live = true, status = store.status.name, place = st.placeInLine() ?: 0, up = current != null && current.pid == me,
                passing = (st.queue.firstOrNull { it.pid == me }?.passing ?: false) || (current != null && current.pid == me && current.passing),
                mod = st.mod, sharing = current != null,
                // The moment the turn ends, by this phone's clock.
                endsAt = current?.let { it.startedAt + it.limit * 1000L - store.skew } ?: 0L,
                waiting = st.queue.count { !it.passing },
            ),
        )
    }

    /** Sends everything again (the watch asks for this when it opens). */
    fun push(c: AppContainer) {
        put(c, "/aw/state", state(c))
        put(c, "/aw/now", now(c))
        put(c, "/aw/room", room(c))
        put(c, "/aw/shows", shows(c))
        put(c, "/aw/picks", picks(c))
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
        c.scope.launch {
            c.room.store.collect { put(c, "/aw/room", room(c)) }
        }
        c.scope.launch {
            c.rssPodcasts.shows.debounce(3000).collect {
                put(c, "/aw/shows", shows(c))
                put(c, "/aw/picks", picks(c))
            }
        }
        c.scope.launch {
            combine(c.today.checkIns, c.anchorwave.songs) { _, _ -> Unit }.debounce(3000).collect { put(c, "/aw/picks", picks(c)) }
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
            "/aw/room" -> when (text) {
                "pass" -> c.room.pass(true)
                "unpass" -> c.room.pass(false)
                "done" -> c.room.done()
                "next" -> c.room.next()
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
        // The watch saying which build of its app it has (Settings → Watch).
        if (event.path == WatchInstaller.INFO) { WatchInstaller.answered(event.sourceNodeId, String(event.data)); return }
        val c = (applicationContext as? com.prism.music.PrismApp)?.container ?: return
        WearLink.received(c, event.path, String(event.data))
    }
}
