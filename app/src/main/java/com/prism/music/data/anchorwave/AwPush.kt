package com.prism.music.data.anchorwave

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Instant alerts ("push"), through Google's Firebase Cloud Messaging: your turn in a Meeting Room, a live event starting,
 * new talks, a new version of the app. It is off until switched on in the setup screen. A push carries only its kind (never a name or a title); the
 * words shown are written here on the phone. For the kinds sent to everyone, the phone only tells Google which kinds
 * it wants; Anchorwave's server keeps no list of phones. For "your turn", the phone's push address is kept with the room
 * while the room lasts.
 */
object AwPush {
    enum class Kind(val key: String, val title: String, val detail: String) {
        TURN("turn", "Your turn in a Meeting Room", "When the app is closed or the phone is locked"),
        LIVE("live", "A live event is starting", "Broadcasts by approved hosts"),
        TALKS("talks", "New talks", "When talks are added to the library"),
        UPDATE("update", "A new version of Anchorwave", "When an update is ready to install"),
    }

    private fun prefs(c: Context) = c.getSharedPreferences("anchorwave_push", Context.MODE_PRIVATE)
    private val _on = MutableStateFlow(false)
    /** Whether instant alerts are switched on. */
    val on: StateFlow<Boolean> = _on
    @Volatile private var token: String? = null

    private fun app(c: Context): FirebaseApp? = runCatching {
        FirebaseApp.getApps(c).firstOrNull() ?: FirebaseApp.initializeApp(
            c.applicationContext,
            FirebaseOptions.Builder()
                .setApplicationId("1:552379146430:android:37639a517a254f3852feef")
                .setApiKey("AIzaSyCRuyDtQIbJiziykH6dTkVVVwdchAMe1bE")
                .setProjectId("com-anchorwave-android")
                .setGcmSenderId("552379146430")
                .build(),
        )
    }.getOrNull()

    fun wants(c: Context, kind: Kind): Boolean = prefs(c).getBoolean("on", false) && prefs(c).getBoolean("kind:" + kind.key, true)

    /** At app start: nothing reaches Google unless alerts were switched on. */
    fun start(c: Context) {
        _on.value = prefs(c).getBoolean("on", false)
        if (_on.value) sync(c)
    }

    fun setOn(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("on", on).apply()
        _on.value = on
        sync(c)
    }

    fun setKind(c: Context, kind: Kind, on: Boolean) {
        prefs(c).edit().putBoolean("kind:" + kind.key, on).apply()
        sync(c)
    }

    /** Makes Google's side match the switches: the push address, and which kinds this phone wants. */
    private fun sync(c: Context) {
        val on = prefs(c).getBoolean("on", false)
        if (!on && FirebaseApp.getApps(c).isEmpty()) return
        app(c) ?: return
        runCatching {
            val fm = FirebaseMessaging.getInstance()
            fm.isAutoInitEnabled = on
            if (!on) {
                fm.unsubscribeFromTopic("live"); fm.unsubscribeFromTopic("talks"); fm.unsubscribeFromTopic("updates")
                fm.deleteToken()
                token = null
                return
            }
            fm.token.addOnSuccessListener { t -> token = t; onToken?.invoke(t) }
            if (wants(c, Kind.LIVE)) fm.subscribeToTopic("live") else fm.unsubscribeFromTopic("live")
            if (wants(c, Kind.TALKS)) fm.subscribeToTopic("talks") else fm.unsubscribeFromTopic("talks")
            if (wants(c, Kind.UPDATE)) fm.subscribeToTopic("updates") else fm.unsubscribeFromTopic("updates")
        }
    }

    /** Called with this phone's push address when it is known (the Meeting Room passes it to the room). */
    @Volatile var onToken: ((String) -> Unit)? = null

    /** The push address to give a Meeting Room, or null when "your turn" alerts are off. */
    fun turnToken(c: Context): String? = if (wants(c, Kind.TURN)) token else null

    internal fun newToken(c: Context, t: String) { token = t; if (wants(c, Kind.TURN)) onToken?.invoke(t) }

    /** Asks the server for a test alert to this phone. Returns what happened, in words. */
    fun test(c: Context, http: okhttp3.OkHttpClient, done: (String) -> Unit) {
        val t = token
        if (t == null) { done("The phone has no push address yet. Wait a few seconds and try again."); return }
        Thread {
            val text = runCatching {
                val body = ("{\"token\":" + kotlinx.serialization.json.JsonPrimitive(t).toString() + "}").toRequestBody("application/json".toMediaType())
                http.newCall(okhttp3.Request.Builder().url("https://anchorwave.app/api/push/test").post(body).build()).execute().use {
                    if (it.isSuccessful) "Sent. It should arrive in a few seconds." else "The server could not send it (${it.code})."
                }
            }.getOrDefault("Could not reach anchorwave.app.")
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(text) }
        }.start()
    }

    /** Shows the alert for a push of [type]. The words are written here; the push itself carries none. */
    internal fun show(c: Context, type: String, data: Map<String, String>) {
        val kind = Kind.entries.firstOrNull { it.key == type }
        if (type != "test" && (kind == null || !wants(c, kind))) return
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        // A phone that already has this version (or a newer one) says nothing.
        if (type == "update") {
            val pushed = data["v"]?.substringAfterLast('.')?.toIntOrNull()
            val mine = com.prism.music.BuildConfig.VERSION_NAME.substringAfterLast('.').toIntOrNull()
            if (pushed != null && mine != null && mine >= pushed) return
        }
        val (title, text) = when (type) {
            "update" -> "A new version of Anchorwave is ready" to "Tap to open the app and install it"
            "turn" -> "You’re up" to "It’s your turn in the Meeting Room"
            "live" -> "A live event has started" to "Tap to listen"
            "talks" -> (data["n"]?.toIntOrNull()?.let { if (it == 1) "A new talk was added" else "$it new talks were added" } ?: "New talks were added") to "Open Anchorwave to listen"
            else -> "Test alert" to "Instant alerts are working"
        }
        val intent = if (type == "live" && data["id"]?.matches(Regex("[A-Za-z0-9_-]{1,40}")) == true) Intent(Intent.ACTION_VIEW, Uri.parse("https://anchorwave.app/e/" + data["id"]))
        else (c.packageManager.getLaunchIntentForPackage(c.packageName) ?: return)
        runCatching {
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = if (type == "turn") "meetingroom" else "anchorwave_alerts"
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(
                if (type == "turn") NotificationChannel("meetingroom", "Meeting Room", NotificationManager.IMPORTANCE_HIGH)
                else NotificationChannel("anchorwave_alerts", "Alerts", NotificationManager.IMPORTANCE_DEFAULT),
            )
            val open = PendingIntent.getActivity(c, if (type == "live") 31 else 30, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(c, channel).setSmallIcon(com.prism.music.R.drawable.ic_notification).setContentTitle(title).setContentText(text)
                .setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .apply { if (type == "turn") { setPriority(NotificationCompat.PRIORITY_HIGH); setTimeoutAfter(120_000) } }
                .build()
            // "Your turn" uses the same slot as the notice the open app shows, so the two never double up.
            NotificationManagerCompat.from(c).notify(if (type == "turn") 7001 else 7100 + type.hashCode() % 50, n)
        }
    }
}

/** Receives pushes and new push addresses from Google. */
class AwMessaging : FirebaseMessagingService() {
    override fun onNewToken(token: String) = AwPush.newToken(applicationContext, token)
    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        AwPush.show(applicationContext, data["type"] ?: return, data)
    }
}
