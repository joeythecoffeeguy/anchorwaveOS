package com.prism.music.data.anchorwave

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.Period
import java.time.temporal.ChronoUnit

/** One day's check-in. Kept only on this phone. */
@Serializable
data class CheckIn(
    val sober: Boolean? = null,
    /** 1 (not at all) to 5 (very strong). */
    val urges: Int? = null,
    val feelings: List<String> = emptyList(),
    val gratitude: String = "",
)

/** What "Today" shows: the sobriety date and the check-ins, kept in the app's private storage on this phone. */
class TodayStore(context: Context) {
    private val prefs = context.getSharedPreferences("anchorwave_today", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _since = MutableStateFlow(prefs.getString("since", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
    /** The sobriety date, or null when none is set. */
    val since: StateFlow<LocalDate?> = _since

    private val _checkIns = MutableStateFlow(load())
    /** Check-ins by day. */
    val checkIns: StateFlow<Map<LocalDate, CheckIn>> = _checkIns

    private fun load(): Map<LocalDate, CheckIn> = runCatching {
        json.decodeFromString<Map<String, CheckIn>>(prefs.getString("checkins", "{}") ?: "{}").mapKeys { LocalDate.parse(it.key) }
    }.getOrDefault(emptyMap())

    fun setSince(date: LocalDate?) {
        _since.value = date
        prefs.edit().apply { if (date == null) remove("since") else putString("since", date.toString()) }.apply()
    }

    fun saveCheckIn(day: LocalDate, checkIn: CheckIn) {
        val next = _checkIns.value + (day to checkIn)
        _checkIns.value = next
        prefs.edit().putString("checkins", json.encodeToString(next.mapKeys { it.key.toString() })).apply()
    }

    /** Consecutive days with a check-in, ending today (or yesterday while today's is still to do). */
    fun streak(today: LocalDate): Int {
        val done = _checkIns.value.keys
        var day = if (today in done) today else today.minusDays(1)
        var n = 0
        while (day in done) { n++; day = day.minusDays(1) }
        return n
    }

    companion object {
        fun daysSince(start: LocalDate, today: LocalDate): Int = maxOf(0, ChronoUnit.DAYS.between(start, today).toInt())

        /** Years, months and days since the start date. */
        fun breakdown(start: LocalDate, today: LocalDate): Triple<Int, Int, Int> {
            if (!today.isAfter(start)) return Triple(0, 0, 0)
            val p = Period.between(start, today)
            return Triple(p.years, p.months, p.days)
        }

        private val DAY_MARKS = listOf(1, 7, 14, 30, 60, 90)
        private val MONTH_MARKS = listOf(6, 9, 12, 18)

        private fun label(months: Int) = if (months % 12 == 0) (if (months == 12) "1 year" else "${months / 12} years") else "$months months"

        /** The milestone reached today, if any, and the next one with the days still to go. */
        fun milestones(start: LocalDate, today: LocalDate): Pair<String?, Pair<String, Int>> {
            val elapsed = daysSince(start, today)
            val marks = DAY_MARKS.map { (if (it == 1) "1 day" else "$it days") to it }.toMutableList()
            val years = elapsed / 365 + 2
            val months = MONTH_MARKS + (0 until years).map { (it + 2) * 12 }
            for (m in months) marks.add(label(m) to ChronoUnit.DAYS.between(start, start.plusMonths(m.toLong())).toInt())
            marks.sortBy { it.second }
            val reached = if (!today.isBefore(start)) marks.firstOrNull { it.second == elapsed }?.first else null
            val upcoming = marks.firstOrNull { it.second > elapsed } ?: marks.last()
            return reached to (upcoming.first to maxOf(0, upcoming.second - elapsed))
        }
    }
}
