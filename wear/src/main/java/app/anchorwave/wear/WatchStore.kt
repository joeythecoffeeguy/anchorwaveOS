package app.anchorwave.wear

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

// What the phone shares with the watch. It travels straight between the two (Google's phone-to-watch link); no server
// sees it. A copy is kept on the watch so the tile and the watch face work when the phone is out of reach.

@Serializable data class Person(val name: String, val note: String = "", val number: String)
@Serializable data class Meeting(val time: String, val tz: String, val days: List<Int>, val number: String, val pin: String = "")
@Serializable data class PhoneState(val since: String? = null, val checked: List<String> = emptyList(), val people: List<Person> = emptyList(), val meetings: List<Meeting> = emptyList())
@Serializable data class NowPlaying(val title: String = "", val artist: String = "", val playing: Boolean = false)
@Serializable data class RoomNow(val live: Boolean = false, val status: String = "", val place: Int = 0, val up: Boolean = false, val passing: Boolean = false, val mod: Boolean = false, val sharing: Boolean = false, val endsAt: Long = 0, val waiting: Int = 0)
@Serializable data class WatchCheckIn(val day: String, val sober: Boolean?, val urges: Int?)

object WatchStore {
    const val STATE = "/aw/state"
    const val NOW = "/aw/now"
    const val ROOM = "/aw/room"
    const val SHOWS = "/aw/shows"
    const val PICKS = "/aw/picks"
    val ALL = setOf(STATE, NOW, ROOM, SHOWS, PICKS)
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(PhoneState())
    val state: StateFlow<PhoneState> = _state
    private val _now = MutableStateFlow(NowPlaying())
    val now: StateFlow<NowPlaying> = _now
    private val _room = MutableStateFlow(RoomNow())
    val room: StateFlow<RoomNow> = _room
    private val _shows = MutableStateFlow<List<Show>>(emptyList())
    /** The podcasts on the phone (kept here, so they can be played with the phone away). */
    val shows: StateFlow<List<Show>> = _shows
    private val _picks = MutableStateFlow<List<Track>>(emptyList())
    /** What the phone picked for today. */
    val picks: StateFlow<List<Track>> = _picks
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences("anchorwave_watch", Context.MODE_PRIVATE)

    /** The copy kept on the watch (for the tile and the watch face). */
    fun cached(c: Context): PhoneState {
        if (!loaded) {
            loaded = true
            runCatching { prefs(c).getString("state", null)?.let { _state.value = json.decodeFromString<PhoneState>(it) } }
            runCatching { prefs(c).getString("shows", null)?.let { _shows.value = json.decodeFromString<List<Show>>(it) } }
            runCatching { prefs(c).getString("picks", null)?.let { _picks.value = json.decodeFromString<List<Track>>(it) } }
        }
        return _state.value
    }

    fun accept(c: Context, path: String, text: String) {
        runCatching {
            if (path == STATE) {
                _state.value = json.decodeFromString<PhoneState>(text)
                prefs(c).edit().putString("state", text).apply()
                loaded = true
            } else if (path == SHOWS) {
                _shows.value = json.decodeFromString<List<Show>>(text)
                prefs(c).edit().putString("shows", text).apply()
            } else if (path == PICKS) {
                _picks.value = json.decodeFromString<List<Track>>(text)
                prefs(c).edit().putString("picks", text).apply()
            } else if (path == NOW) _now.value = json.decodeFromString<NowPlaying>(text)
            else if (path == ROOM) {
                val next = json.decodeFromString<RoomNow>(text)
                // It is this person's turn: three short buzzes, wherever the watch is.
                if (next.up && !_room.value.up) runCatching {
                    (c.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator)?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 180, 120, 180, 120, 180), -1))
                }
                _room.value = next
            }
        }
    }

    /** Reads what the phone last shared, and asks it for a fresh copy. */
    suspend fun refresh(c: Context) {
        cached(c)
        runCatching {
            val items = Wearable.getDataClient(c).dataItems.await()
            for (item in items) {
                val path = item.uri.path ?: continue
                if (path in ALL) DataMapItem.fromDataItem(item).dataMap.getString("json")?.let { accept(c, path, it) }
            }
            items.release()
        }
        send(c, "/aw/hello", "")
    }

    /** Sends a short message to the phone. False when the phone could not be reached. */
    suspend fun send(c: Context, path: String, text: String): Boolean = runCatching {
        val nodes = Wearable.getNodeClient(c).connectedNodes.await()
        nodes.forEach { Wearable.getMessageClient(c).sendMessage(it.id, path, text.toByteArray()).await() }
        nodes.isNotEmpty()
    }.getOrDefault(false)

    suspend fun checkIn(c: Context, sober: Boolean?, urges: Int?): Boolean {
        val today = LocalDate.now().toString()
        val ok = send(c, "/aw/checkin", json.encodeToString(WatchCheckIn.serializer(), WatchCheckIn(today, sober, urges)))
        // Shown at once on the watch; the phone sends the real list back.
        if (ok) _state.value = _state.value.copy(checked = (_state.value.checked + today).distinct())
        return ok
    }

    fun days(s: PhoneState, today: LocalDate = LocalDate.now()): Int? =
        s.since?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { maxOf(0, ChronoUnit.DAYS.between(it, today).toInt()) + 1 }

    /** The next time [m] starts at or after [from], in the watch's own time zone. */
    fun nextStart(m: Meeting, from: ZonedDateTime): ZonedDateTime? {
        if (m.days.isEmpty()) return null
        val zone = runCatching { ZoneId.of(m.tz) }.getOrDefault(ZoneId.of("America/New_York"))
        val time = runCatching { LocalTime.parse(m.time) }.getOrNull() ?: return null
        val there = from.withZoneSameInstant(zone)
        for (ahead in -1L..8L) {
            val day = there.toLocalDate().plusDays(ahead)
            val dow = if (day.dayOfWeek == DayOfWeek.SUNDAY) 0 else day.dayOfWeek.value
            if (dow !in m.days) continue
            val start = ZonedDateTime.of(day, time, zone)
            if (!start.isBefore(from)) return start.withZoneSameInstant(from.zone)
        }
        return null
    }

    fun upcoming(s: PhoneState, from: ZonedDateTime = ZonedDateTime.now()): List<Pair<Meeting, ZonedDateTime>> =
        s.meetings.mapNotNull { m -> nextStart(m, from.minusMinutes(5))?.let { m to it } }.sortedBy { it.second }

    /** The dialer address: the number, a pause, then the PIN. */
    fun dialUri(number: String, pin: String = ""): Uri {
        val digits = number.filter { it.isDigit() }
        val full = when { number.trim().startsWith("+") -> "+$digits"; digits.length == 10 -> "+1$digits"; digits.length == 11 && digits.startsWith("1") -> "+$digits"; else -> digits }
        val code = pin.filter { it.isDigit() || it == '#' || it == '*' }
        return Uri.parse("tel:$full" + if (code.isNotEmpty()) ",,${code.replace("#", "%23")}" else "")
    }

    fun untilText(start: ZonedDateTime, now: ZonedDateTime = ZonedDateTime.now()): String {
        val mins = ChronoUnit.MINUTES.between(now, start)
        return when {
            mins <= 0 -> "now"
            mins < 60 -> "in $mins min"
            mins < 24 * 60 -> "in ${mins / 60} h ${mins % 60} min"
            else -> start.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
        }
    }
}

/** The phone changed something it shares: keep the copy, and refresh the tile and the watch face. */
class PhoneListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        for (e in events) {
            val path = e.dataItem.uri.path ?: continue
            if (path !in WatchStore.ALL) continue
            DataMapItem.fromDataItem(e.dataItem).dataMap.getString("json")?.let { WatchStore.accept(this, path, it) }
            if (path == WatchStore.STATE) Surfaces.refresh(this)
        }
    }

    /** The phone's Settings → Watch asking which build is here. */
    override fun onMessageReceived(event: com.google.android.gms.wearable.MessageEvent) {
        if (event.path == SelfUpdate.INFO_ASK) SelfUpdate.answer(this, event.sourceNodeId)
    }

    /** The phone sending a newer build of this app. */
    override fun onChannelOpened(channel: com.google.android.gms.wearable.ChannelClient.Channel) {
        if (channel.path == SelfUpdate.APK) SelfUpdate.receive(this, channel)
    }

    override fun onInputClosed(channel: com.google.android.gms.wearable.ChannelClient.Channel, closeReason: Int, appSpecificErrorCode: Int) {
        if (channel.path == SelfUpdate.APK) SelfUpdate.received(this, closeReason)
    }
}
