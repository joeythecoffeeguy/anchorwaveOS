package com.prism.music.data.anchorwave

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Looks for a new version about once a day, on an unmetered connection (Wi-Fi), downloads it, and says so in a
 * notification. Installing still needs the listener's tap: Android does not let an app outside the Play Store install
 * itself silently.
 */
object AutoUpdate {
    private const val WORK = "anchorwave-update-check"
    private fun prefs(c: Context) = c.getSharedPreferences("anchorwave_prefs", Context.MODE_PRIVATE)

    fun isOn(c: Context): Boolean = prefs(c).getBoolean("auto_updates", true)

    fun setOn(c: Context, on: Boolean) { prefs(c).edit().putBoolean("auto_updates", on).apply(); apply(c) }

    /** Makes the daily check match the setting. Called every time the app opens. */
    fun apply(c: Context) {
        val wm = WorkManager.getInstance(c)
        if (!isOn(c)) { wm.cancelUniqueWork(WORK); return }
        val request = PeriodicWorkRequestBuilder<UpdateWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    internal fun notifyReady(c: Context, version: String) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        if (prefs(c).getString("notified", null) == version) return
        prefs(c).edit().putString("notified", version).apply()
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("updates", "Updates", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, 2, c.packageManager.getLaunchIntentForPackage(c.packageName), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, "updates").setSmallIcon(com.prism.music.R.drawable.ic_notification).setVisibility(NotificationCompat.VISIBILITY_SECRET).setContentIntent(open).setAutoCancel(true)
            .setContentTitle("Update ready").setContentText("Version $version is downloaded. Open the app to see what’s new.").build()
        NotificationManagerCompat.from(c).notify(7, n)
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? com.prism.music.PrismApp)?.container ?: return Result.success()
        return try {
            container.updates.checkNow()
            val update = container.updates.available.value
            if (update != null && update.isApk && container.updates.prefetch(update)) AutoUpdate.notifyReady(applicationContext, update.version)
            Result.success()
        } catch (_: Throwable) { Result.retry() }
    }
}

/** "What's new" for the version that is installed: the notes bundled with it (assets/whatsnew.md). */
object WhatsNew {
    private fun prefs(c: Context) = c.getSharedPreferences("anchorwave_prefs", Context.MODE_PRIVATE)

    fun lines(c: Context): List<String> = runCatching { c.assets.open("whatsnew.md").bufferedReader().readLines() }.getOrDefault(emptyList())
        .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { it.removePrefix("- ").removePrefix("* ") }

    /** True the first time this version is opened. */
    fun due(c: Context, versionCode: Int): Boolean {
        val p = prefs(c)
        val seen = p.getInt("seen_version", -1)
        // A brand-new install has no earlier version to hear about: remember this one and show nothing.
        if (seen == -1) { p.edit().putInt("seen_version", versionCode).apply(); return false }
        return seen != versionCode && lines(c).isNotEmpty()
    }

    fun markSeen(c: Context, versionCode: Int) = prefs(c).edit().putInt("seen_version", versionCode).apply()
}
