package com.prism.music.data.anchorwave

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Reminders: a daily check-in and meetings you ask for. They are set on this phone with Android's alarm service (no
 * server, no account). Android may deliver them a minute or two late to save battery, which is fine for these.
 * The wording never says what the app is for.
 */
object Reminders {
    private const val CHANNEL = "reminders"
    private const val LEAD_MINUTES = 10L
    /** The kind of a "My Motivations" reminder: one a day for each reason that has a time. */
    const val MOTIVATION = "motivation"
    private fun prefs(c: Context) = c.getSharedPreferences("anchorwave_reminders", Context.MODE_PRIVATE)

    data class Settings(val dailyOn: Boolean, val hour: Int, val minute: Int, val meetingsOn: Boolean, val picked: Set<String>)

    fun settings(c: Context): Settings = prefs(c).let {
        Settings(it.getBoolean("daily_on", false), it.getInt("hour", 20), it.getInt("minute", 0), it.getBoolean("meetings_on", false), it.getStringSet("picked", emptySet()).orEmpty())
    }

    fun setDaily(c: Context, on: Boolean, hour: Int = settings(c).hour, minute: Int = settings(c).minute) {
        prefs(c).edit().putBoolean("daily_on", on).putInt("hour", hour).putInt("minute", minute).apply(); schedule(c)
    }
    fun setMeetingsOn(c: Context, on: Boolean) { prefs(c).edit().putBoolean("meetings_on", on).apply(); schedule(c) }
    fun togglePicked(c: Context, id: String) {
        val now = settings(c).picked
        prefs(c).edit().putStringSet("picked", if (id in now) now - id else now + id).putBoolean("meetings_on", true).apply(); schedule(c)
    }

    private fun intentFor(c: Context, kind: String, id: String) = Intent(c, ReminderReceiver::class.java).setAction("reminder:$kind:$id").putExtra("kind", kind).putExtra("id", id)
    private fun pending(c: Context, kind: String, id: String, flags: Int = 0) =
        PendingIntent.getBroadcast(c, (kind + id).hashCode(), intentFor(c, kind, id), PendingIntent.FLAG_IMMUTABLE or flags)

    /** Cancels every reminder and sets the next one of each that is switched on. */
    fun schedule(c: Context, meetings: List<PhoneMeeting>? = null) {
        val alarms = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val s = settings(c)
        val now = ZonedDateTime.now()
        val all = meetings ?: (c.applicationContext as? com.prism.music.PrismApp)?.container?.meetings?.reminderList().orEmpty()
        // Everything we may have set before is cancelled, then set again as the settings say.
        alarms.cancel(pending(c, "checkin", "daily"))
        (s.picked + all.map { it.id }).forEach { alarms.cancel(pending(c, "meeting", it)) }
        // My Motivations: each reason may ask for a daily reminder. The ones set last time are remembered so that a
        // reason that was deleted (or had its bell switched off) is cancelled too.
        val reasons = (c.applicationContext as? com.prism.music.PrismApp)?.container?.motivations?.list?.value.orEmpty().filter { it.remindAt != null }
        (prefs(c).getStringSet("motivation_ids", emptySet()).orEmpty() + reasons.map { it.id }).forEach { alarms.cancel(pending(c, MOTIVATION, it)) }
        prefs(c).edit().putStringSet("motivation_ids", reasons.map { it.id }.toSet()).apply()
        fun set(at: ZonedDateTime, kind: String, id: String) {
            // At the exact minute when the phone allows it (see the setup screen), else as close as Android will give.
            val exact = android.os.Build.VERSION.SDK_INT < 31 || runCatching { alarms.canScheduleExactAlarms() }.getOrDefault(false)
            runCatching {
                if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), pending(c, kind, id))
                else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), pending(c, kind, id))
            }.onFailure { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), pending(c, kind, id)) }
        }
        if (s.dailyOn) {
            var at = now.with(LocalTime.of(s.hour, s.minute))
            if (!at.isAfter(now)) at = at.plusDays(1)
            set(at, "checkin", "daily")
        }
        reasons.forEach { m ->
            val minutes = (m.remindAt ?: return@forEach).coerceIn(0, 24 * 60 - 1)
            var at = now.with(LocalTime.of(minutes / 60, minutes % 60))
            if (!at.isAfter(now)) at = at.plusDays(1)
            set(at, MOTIVATION, m.id)
        }
        if (s.meetingsOn) all.filter { it.id in s.picked }.forEach { m ->
            MeetingsRepo.nextStart(m, now.plusMinutes(LEAD_MINUTES))?.let { set(it.minusMinutes(LEAD_MINUTES), "meeting", m.id) }
        }
    }

    internal fun notify(c: Context, kind: String, id: String, meeting: PhoneMeeting?) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply { lockscreenVisibility = android.app.Notification.VISIBILITY_SECRET })
        val open = PendingIntent.getActivity(c, 1, c.packageManager.getLaunchIntentForPackage(c.packageName), PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(com.prism.music.R.drawable.ic_notification).setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_SECRET)
        if (kind == MOTIVATION) {
            // Never the reason itself: a notification can be read by anyone who sees the phone.
            b.setContentTitle("A reminder from you").setContentText("Open Anchorwave to read it.")
            NotificationManagerCompat.from(c).notify(MOTIVATION.hashCode(), b.build())
            return
        }
        if (kind == "checkin") {
            b.setContentTitle("A quiet moment").setContentText("Time for today’s check-in.")
        } else if (meeting != null) {
            b.setContentTitle("Meeting in $LEAD_MINUTES minutes").setContentText(meeting.title)
            if (meeting.number.isNotBlank()) {
                val dial = PendingIntent.getActivity(c, ("dial" + meeting.id).hashCode(), Intent(Intent.ACTION_DIAL, MeetingsRepo.dialUri(meeting)), PendingIntent.FLAG_IMMUTABLE)
                b.addAction(0, "Call In", dial)
            }
        } else return
        NotificationManagerCompat.from(c).notify((kind + id).hashCode(), b.build())
    }
}

/** Fires when a reminder is due: shows it, then sets the next one. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra("kind") ?: return
        val id = intent.getStringExtra("id") ?: return
        val container = (context.applicationContext as? com.prism.music.PrismApp)?.container
        val meeting = container?.meetings?.reminderList()?.firstOrNull { it.id == id }
        Reminders.notify(context, kind, id, meeting)
        Reminders.schedule(context)
    }
}

/** After a restart, the alarms are gone: set them again. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) Reminders.schedule(context)
    }
}
