package com.prism.music.data.anchorwave

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.min

@Serializable data class RoomPerson(val pid: String, val name: String, val passing: Boolean = false, val late: Boolean = false)
@Serializable data class RoomCurrent(val pid: String, val name: String, val passing: Boolean = false, val late: Boolean = false, val startedAt: Long = 0, val limit: Int = 120)
@Serializable data class RoomQuestion(val n: Int, @SerialName("of") val total: Int, val text: String)
@Serializable
data class RoomState(
    val now: Long = 0, val code: String = "", val title: String = "", val limit: Int = 120, val locked: Boolean = false,
    val started: Boolean = false, val shared: Int = 0, val here: Int = 0, val current: RoomCurrent? = null,
    val queue: List<RoomPerson> = emptyList(), val question: RoomQuestion? = null, val you: String? = null, val mod: Boolean = false,
)
@Serializable data class RoomSession(val code: String, val mod: Boolean, val token: String? = null, val pid: String? = null, val name: String? = null)

enum class RoomStatus { IDLE, CONNECTING, LIVE, OFFLINE, ENDED, MISSING, LOCKED, FULL, BUSY }
data class RoomStore(val status: RoomStatus = RoomStatus.IDLE, val session: RoomSession? = null, val state: RoomState? = null, val skew: Long = 0)

/** Whole seconds left on the current turn (negative once over). */
fun RoomState.secondsLeft(nowMs: Long): Int = current?.let { ceil((it.startedAt + it.limit * 1000L - nowMs) / 1000.0).toInt() } ?: 0

fun clockText(seconds: Int): String {
    val s = kotlin.math.abs(seconds)
    return (if (seconds < 0) "+" else "") + "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

/** Where a member is in the line, counting whoever is sharing now as first. Null when they are not waiting. */
fun RoomState.placeInLine(): Int? {
    val me = you ?: return null
    if (current?.pid == me) return 1
    val at = queue.filter { !it.passing }.indexOfFirst { it.pid == me }
    return if (at < 0) null else at + 1 + (if (current != null) 1 else 0)
}

fun ordinalText(n: Int): String = listOf("", "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth").getOrNull(n) ?: "number $n"

/** The numbered questions in a script's "Questions" part, in order. */
fun MeetingScript.questions(): List<String> {
    val part = sections.firstOrNull { it.title == "Questions" } ?: return emptyList()
    val re = Regex("^(?:Question\\s+#?(\\w+)[:.]?\\s+|(\\d{1,2})\\.\\s+)(.+)$", RegexOption.DOT_MATCHES_ALL)
    return part.body.mapNotNull { re.find(it)?.groupValues?.get(3) }
}

/**
 * The Meeting Room: a shared turn order for a meeting that runs on a phone line or Zoom. No audio passes through it.
 * The room lives on anchorwave.app only while the meeting runs, holds first names and the order of turns, and is
 * deleted when the moderator ends it. Same rooms as the iPhone app, so both can be in one meeting.
 */
class MeetingRoomClient(private val app: Context, http: OkHttpClient, private val scope: CoroutineScope) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val ws = http.newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).pingInterval(20, TimeUnit.SECONDS).build()
    private val plain = http
    private val prefs = app.getSharedPreferences("anchorwave_room", Context.MODE_PRIVATE)
    private val site = "https://anchorwave.app"

    private val _store = MutableStateFlow(RoomStore())
    val store: StateFlow<RoomStore> = _store

    @Volatile private var socket: WebSocket? = null
    @Volatile private var wanted = false
    private var retry: Job? = null
    private var attempts = 0
    private var lastKey: Pair<Int?, Boolean>? = null
    private var earlyClosed: WebSocket? = null

    var savedName: String
        get() = prefs.getString("name", "") ?: ""
        set(v) { prefs.edit().putString("name", v.trim().take(24)).apply() }

    private fun remember() {
        val s = _store.value.session
        prefs.edit().apply { if (s == null) remove("session") else putString("session", json.encodeToString(RoomSession.serializer(), s)) }.apply()
    }

    private fun drop(status: RoomStatus) {
        wanted = false
        retry?.cancel(); retry = null
        val old = socket; socket = null
        runCatching { old?.close(1000, null) }
        lastKey = null
        _store.update { RoomStore(status = status) }
        remember()
    }

    private fun later() {
        if (!wanted || retry?.isActive == true) return
        val wait = min(15_000L, 1000L * (1L shl min(attempts, 4)))
        attempts += 1
        retry = scope.launch { delay(wait); retry = null; connect() }
    }

    private suspend fun exists(code: String): Boolean? = withContext(Dispatchers.IO) {
        try {
            plain.newCall(Request.Builder().url("$site/api/room/$code").build()).execute().use { r -> if (r.code == 200) true else if (r.code == 404) false else null }
        } catch (e: Exception) { null }
    }

    private fun connect() {
        scope.launch(Dispatchers.IO) {
            val session = _store.value.session ?: return@launch
            if (!wanted || socket != null) return@launch
            val found = exists(session.code)
            if (!wanted || _store.value.session != session) return@launch
            if (found == false) return@launch drop(if (_store.value.status == RoomStatus.OFFLINE) RoomStatus.ENDED else RoomStatus.MISSING)
            if (found == null) {
                _store.update { it.copy(status = if (it.state != null) RoomStatus.OFFLINE else RoomStatus.CONNECTING) }
                return@launch later()
            }
            val socketNow = ws.newWebSocket(Request.Builder().url("wss://anchorwave.app/api/room/${session.code}/ws").build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    attempts = 0
                    val s = _store.value.session ?: return
                    webSocket.send(if (s.mod) buildJsonObject { put("t", "hello"); put("token", s.token) }.toString()
                    else buildJsonObject { put("t", "join"); put("name", s.name); put("pid", s.pid) }.toString())
                }
                override fun onMessage(webSocket: WebSocket, text: String) { handle(text) }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { closed(webSocket) }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { closed(webSocket) }
            })
            // A connection that failed before this line ran was already dealt with: keeping it would block every retry.
            synchronized(this@MeetingRoomClient) { if (earlyClosed === socketNow) earlyClosed = null else socket = socketNow }
        }
    }

    private fun closed(w: WebSocket) {
        synchronized(this) {
            if (socket != null && socket !== w) return
            if (socket == null) earlyClosed = w
            socket = null
        }
        if (!wanted) return
        _store.update { it.copy(status = if (it.state != null) RoomStatus.OFFLINE else RoomStatus.CONNECTING) }
        later()
    }

    private fun handle(text: String) {
        val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        when (o["t"]?.jsonPrimitive?.contentOrNull) {
            "state" -> {
                val st = runCatching { json.decodeFromJsonElement(RoomState.serializer(), o) }.getOrNull() ?: return
                _store.update { it.copy(status = RoomStatus.LIVE, state = st, skew = st.now - System.currentTimeMillis()) }
                heardPlace(st)
            }
            "joined" -> o["pid"]?.jsonPrimitive?.contentOrNull?.let { pid ->
                _store.update { it.copy(session = it.session?.copy(pid = pid)) }; remember()
                // With "your turn" alerts on, the room may reach this phone when the app is closed.
                AwPush.turnToken(app)?.let { t -> socket?.send(buildJsonObject { put("t", "push"); put("token", t) }.toString()) }
            }
            "error" -> drop(when (o["code"]?.jsonPrimitive?.contentOrNull) { "locked" -> RoomStatus.LOCKED; "full" -> RoomStatus.FULL; else -> RoomStatus.MISSING })
            "ended" -> drop(RoomStatus.ENDED)
        }
    }

    /** A buzz, and a quiet notice, when you become next or when it is your turn. */
    private fun heardPlace(st: RoomState) {
        if (st.mod) return
        val place = st.placeInLine()
        val key = place to (st.current?.pid != null && st.current?.pid == st.you)
        val before = lastKey
        lastKey = key
        if (key == before) return
        val message = when { place == 1 && st.current?.pid == st.you -> "You’re up"; place == 2 -> "You’re next"; else -> return }
        runCatching {
            val v = app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= 26) v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 200, 120, 200), -1)) else @Suppress("DEPRECATION") v?.vibrate(400)
        }
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        runCatching {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("meetingroom", "Meeting Room", NotificationManager.IMPORTANCE_HIGH).apply { lockscreenVisibility = android.app.Notification.VISIBILITY_SECRET })
            val open = PendingIntent.getActivity(app, 2, app.packageManager.getLaunchIntentForPackage(app.packageName), PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(app, "meetingroom").setSmallIcon(com.prism.music.R.drawable.ic_notification).setContentTitle(message).setContentText(st.title)
                .setContentIntent(open).setAutoCancel(true).setTimeoutAfter(120_000).setVisibility(NotificationCompat.VISIBILITY_SECRET).build()
            NotificationManagerCompat.from(app).notify(7001, n)
        }
    }

    private fun begin(session: RoomSession) {
        wanted = true; attempts = 0; lastKey = null
        _store.value = RoomStore(status = RoomStatus.CONNECTING, session = session)
        remember()
        connect()
    }

    /** Picks a saved room back up after the app was closed, and reconnects when the app comes back. */
    fun resume() {
        val s = _store.value
        if (s.session != null || wanted) {
            if (wanted && socket == null) { retry?.cancel(); retry = null; attempts = 0; connect() }
            return
        }
        val raw = prefs.getString("session", null) ?: return
        runCatching { json.decodeFromString(RoomSession.serializer(), raw) }.getOrNull()?.let(::begin)
    }

    /** Starts a room as its moderator. Returns the four-digit code, or null with the reason in [lastError]. */
    suspend fun start(title: String, limit: Int): String? = withContext(Dispatchers.IO) {
        try {
            val body = buildJsonObject { put("title", title); put("limit", limit) }.toString().toRequestBody("text/plain".toMediaType())
            plain.newCall(Request.Builder().url("$site/api/room").post(body).build()).execute().use { r ->
                if (!r.isSuccessful) { lastError = "busy"; return@use null }
                val o = json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject
                val code = o["code"]?.jsonPrimitive?.contentOrNull ?: run { lastError = "busy"; return@use null }
                begin(RoomSession(code, true, token = o["token"]?.jsonPrimitive?.contentOrNull))
                code
            }
        } catch (e: Exception) { lastError = "offline"; null }
    }
    @Volatile var lastError: String = ""

    fun join(code: String, name: String) { savedName = name; begin(RoomSession(code, false, name = name.trim().take(24))) }

    private fun send(build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) { socket?.send(buildJsonObject(build).toString()) }
    fun next() = send { put("t", "next") }
    fun skip(pid: String) = send { put("t", "skip"); put("pid", pid) }
    fun extend(secs: Int) = send { put("t", "extend"); put("secs", secs) }
    fun move(pid: String, to: Int) = send { put("t", "move"); put("pid", pid); put("to", to) }
    fun add(name: String) = send { put("t", "add"); put("name", name) }
    fun remove(pid: String) = send { put("t", "remove"); put("pid", pid) }
    fun lock(on: Boolean) = send { put("t", "lock"); put("on", on) }
    fun limit(secs: Int) = send { put("t", "limit"); put("secs", secs) }
    fun question(q: RoomQuestion?) = send {
        put("t", "question")
        if (q == null) put("q", JsonNull) else put("q", buildJsonObject { put("n", q.n); put("of", q.total); put("text", q.text) })
    }
    fun end() = send { put("t", "end") }
    fun pass(on: Boolean) = send { put("t", "pass"); put("on", on) }
    fun done() = send { put("t", "done") }
    fun leave() { send { put("t", "leave") }; drop(RoomStatus.IDLE) }
    /** Stops showing a notice (ended, missing...) on this phone. */
    fun clearNotice() { if (_store.value.session == null) _store.value = RoomStore() }
}
