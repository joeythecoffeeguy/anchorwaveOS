package com.prism.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.prism.music.R
import com.prism.music.data.anchorwave.MeetingsRepo
import com.prism.music.data.anchorwave.Reminders
import com.prism.music.data.anchorwave.TodayStore
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun open(c: Context, code: Int): PendingIntent = PendingIntent.getActivity(
    c, code, Intent(c, com.prism.music.PrismActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/** "Day N" since the date set in Today, and a dot for each of the last seven days checked in. Nothing leaves the phone. */
class DayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, DayWidgets.views(context)) }
    }
}

object DayWidgets {
    fun views(c: Context): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_day)
        val store = TodayStore(c)
        val today = LocalDate.now()
        val since = store.since.value
        if (since == null) {
            v.setTextViewText(R.id.day_count, "Anchorwave")
            v.setTextViewText(R.id.day_dots, c.getString(R.string.widget_day_set))
        } else {
            val n = TodayStore.daysSince(since, today)
            v.setTextViewText(R.id.day_count, "Day " + (n + 1).coerceAtLeast(1))
            val done = store.checkIns.value.keys
            v.setTextViewText(R.id.day_dots, (6 downTo 0).joinToString(" ") { if (today.minusDays(it.toLong()) in done) "●" else "○" })
        }
        v.setOnClickPendingIntent(android.R.id.background, open(c, 21))
        return v
    }

    fun refresh(c: Context) {
        val app = c.applicationContext
        val manager = AppWidgetManager.getInstance(app) ?: return
        val ids = runCatching { manager.getAppWidgetIds(ComponentName(app, DayWidget::class.java)) }.getOrNull() ?: return
        if (ids.isNotEmpty()) ids.forEach { runCatching { manager.updateAppWidget(it, views(app)) } }
    }
}

/** The next meeting among the ones picked for reminders (or any, if none is picked): its time and how long until it. */
class NextMeetingWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, NextMeetingWidgets.views(context)) }
    }
}

object NextMeetingWidgets {
    fun views(c: Context): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_next)
        val repo = (c.applicationContext as? com.prism.music.PrismApp)?.container?.meetings
        val all = repo?.reminderList().orEmpty()
        val picked = Reminders.settings(c).picked
        val pool = all.filter { it.id in picked }.ifEmpty { all }
        val next = MeetingsRepo.upcoming(pool, ZonedDateTime.now()).firstOrNull()
        if (next == null) {
            v.setTextViewText(R.id.next_time, "Anchorwave")
            v.setTextViewText(R.id.next_in, c.getString(R.string.widget_next_none))
            v.setOnClickPendingIntent(android.R.id.background, open(c, 22))
        } else {
            v.setTextViewText(R.id.next_time, next.start.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())))
            val mins = Duration.between(ZonedDateTime.now(), next.start).toMinutes().coerceAtLeast(0)
            val text = when {
                mins < 1 -> "starting now"
                mins < 60 -> "in $mins min"
                mins < 24 * 60 -> "in ${mins / 60} h ${mins % 60} min"
                else -> next.start.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
            }
            v.setTextViewText(R.id.next_in, text)
            v.setOnClickPendingIntent(
                android.R.id.background,
                PendingIntent.getActivity(c, 23, Intent(Intent.ACTION_DIAL, MeetingsRepo.dialUri(next.meeting)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        }
        return v
    }

    fun refresh(c: Context) {
        val app = c.applicationContext
        val manager = AppWidgetManager.getInstance(app) ?: return
        val ids = runCatching { manager.getAppWidgetIds(ComponentName(app, NextMeetingWidget::class.java)) }.getOrNull() ?: return
        if (ids.isNotEmpty()) ids.forEach { runCatching { manager.updateAppWidget(it, views(app)) } }
    }
}
