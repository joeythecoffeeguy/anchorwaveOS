package app.anchorwave.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * What the phone's Settings → Watch needs from this side: which build is on the watch, and a way to put a newer one on
 * without a computer. The phone carries the watch app built with it and sends it over the direct phone-to-watch link;
 * this hands it to Android's installer. Android asks the wearer to confirm the first time (the app was put here by
 * ADB, so it isn't yet its own installer); after one update through here, later ones need no tap.
 *
 * The method is BitChord's (GPL-3.0, github.com/kushagrasinghx/BitChord).
 */
object SelfUpdate {
    const val INFO_ASK = "/aw/info?"
    const val INFO = "/aw/info"
    const val APK = "/aw/apk"
    private const val TAG = "AnchorwaveWear"
    private const val CHANNEL = "updates"
    private const val NOTIFICATION_ID = 7

    /** Answers the phone: this build's version and its file's SHA-256. Blocking: a listener thread. */
    fun answer(context: Context, nodeId: String) {
        val app = context.applicationContext
        val info = runCatching { app.packageManager.getPackageInfo(app.packageName, 0) }.getOrNull() ?: return
        val text = info.versionName.orEmpty() + "\n" + apkHash(app, info.lastUpdateTime)
        runCatching { Tasks.await(Wearable.getMessageClient(app).sendMessage(nodeId, INFO, text.toByteArray()), 10, TimeUnit.SECONDS) }
            .onFailure { Log.w(TAG, "info answer failed: ${it.message}") }
    }

    /** SHA-256 of the installed APK, remembered per install so it is read once. */
    private fun apkHash(context: Context, installedAt: Long): String {
        val prefs = context.getSharedPreferences("self_update", Context.MODE_PRIVATE)
        if (prefs.getLong("hashed_at", -1) == installedAt) prefs.getString("hash", null)?.let { return it }
        val digest = MessageDigest.getInstance("SHA-256")
        File(context.applicationInfo.sourceDir).inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        prefs.edit().putLong("hashed_at", installedAt).putString("hash", hash).apply()
        return hash
    }

    private fun incoming(context: Context) = File(context.cacheDir, "update/Anchorwave.apk")

    /**
     * A newer APK is arriving. Play services fills the file rather than this app reading the stream: a watch freezes a
     * background app after a few seconds, and the transfer takes longer than that. It says when it is done ([received]).
     */
    fun receive(context: Context, channel: ChannelClient.Channel) {
        val app = context.applicationContext
        val file = incoming(app).apply { parentFile?.mkdirs(); delete() }
        runCatching { Tasks.await(Wearable.getChannelClient(app).receiveFile(channel, Uri.fromFile(file), false), 30, TimeUnit.SECONDS) }
            .onFailure { Log.w(TAG, "update receive failed", it) }
    }

    /** The transfer has ended; a complete file goes to the installer. */
    fun received(context: Context, closeReason: Int) {
        val app = context.applicationContext
        val file = incoming(app)
        if (closeReason != ChannelClient.ChannelCallback.CLOSE_REASON_NORMAL || !file.exists()) {
            Log.w(TAG, "update transfer ended early ($closeReason)")
            file.delete()
            return
        }
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            // Silent when Android allows it: once this app is its own installer.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        var sessionId = -1
        try {
            sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out, 64 * 1024) }
                    session.fsync(out)
                }
                val result = PendingIntent.getBroadcast(
                    app, sessionId, Intent(app, InstallResultReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(result.intentSender)
            }
        } catch (e: Exception) {
            Log.w(TAG, "update install failed", e)
            if (sessionId >= 0) runCatching { installer.abandonSession(sessionId) }
        } finally {
            file.delete()
        }
    }

    /** Android's install question, waiting for the app to be on screen to show it (the phone opens the app). */
    val pendingConfirm = MutableStateFlow<Intent?>(null)

    /** The installer needs the wearer's yes: held for the app, and offered as a notification too. */
    internal fun askToConfirm(context: Context, confirm: Intent) {
        pendingConfirm.value = confirm
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Updates", NotificationManager.IMPORTANCE_HIGH),
        )
        val tap = PendingIntent.getActivity(
            context, 0, Intent(confirm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_wear)
            .setContentTitle("Update ready")
            .setContentText("Tap to install")
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    internal fun done(context: Context) {
        pendingConfirm.value = null
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}

/** The installer's answer for [SelfUpdate.received]'s session. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { SelfUpdate.askToConfirm(context, it) }
            }
            PackageInstaller.STATUS_SUCCESS -> SelfUpdate.done(context)
            else -> Log.w("AnchorwaveWear", "update failed: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        }
    }
}
