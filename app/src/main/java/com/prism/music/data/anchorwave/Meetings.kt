package com.prism.music.data.anchorwave

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

@Serializable
data class PhoneMeeting(
    val id: String,
    /** 24-hour time in the meeting's own time zone. */
    val time: String,
    val tz: String,
    /** Days it meets, 0 (Sunday) to 6 (Saturday). */
    val days: List<Int>,
    val title: String,
    val kind: String = "other",
    val men: Boolean = false,
    /** Marked for women only (none in the bundled list yet; corrections from anchorwave.app can add them). */
    val women: Boolean = false,
    val number: String,
    val pin: String = "",
    val note: String = "",
    val script: String? = null,
)

@Serializable
data class ScriptSection(val title: String, val body: List<String>)

@Serializable
data class MeetingScript(val id: String, val title: String, val subtitle: String = "", val sections: List<ScriptSection>)

/** One meeting in a group's own schedule (shown in the group's own clock). */
@Serializable
data class GroupMeeting(
    val id: String,
    /** 0 (Sunday) to 6 (Saturday). */
    val day: Int,
    val time: String,
    val title: String,
    val place: String = "",
    val men: Boolean = false,
    val women: Boolean = false,
    val note: String = "",
    val link: String? = null,
)

@Serializable
data class GroupSchedule(
    val name: String,
    val tz: String = "America/New_York",
    val updated: String = "",
    val places: Map<String, String> = emptyMap(),
    val notes: Map<String, String> = emptyMap(),
    val meetings: List<GroupMeeting> = emptyList(),
)

@Serializable
private data class MeetingsFile(val version: Int = 1, val updated: String = "", val phone: List<PhoneMeeting> = emptyList(), val scripts: List<MeetingScript> = emptyList())

@Serializable
private data class MeetingsPatch(val remove: List<String> = emptyList(), val upsert: List<PhoneMeeting> = emptyList())

/** One meeting at a particular moment. */
data class Occurrence(val meeting: PhoneMeeting, val start: ZonedDateTime)

/**
 * The phone meetings and scripts. They are built into the app, so they work with no connection; small corrections are
 * fetched from anchorwave.app (which is sent nothing) and kept for next time.
 */
class MeetingsRepo(private val context: Context, private val http: OkHttpClient, private val scope: CoroutineScope) {
    private val json = Json { ignoreUnknownKeys = true }
    private val patchFile = File(context.filesDir, "meetings-patch.json")
    private val base: MeetingsFile = context.assets.open("meetings.json").use { json.decodeFromString(it.readBytes().decodeToString()) }
    private val _meetings = MutableStateFlow(base.phone)
    val meetings: StateFlow<List<PhoneMeeting>> = _meetings
    val scripts: List<MeetingScript> get() = base.scripts

    private val groupFile = File(context.filesDir, "group-schedule.json")
    private val groupPrefs = context.getSharedPreferences("anchorwave_group", Context.MODE_PRIVATE)
    private val _group = MutableStateFlow<GroupSchedule?>(runCatching { if (groupFile.exists()) json.decodeFromString<GroupSchedule>(groupFile.readText()) else null }.getOrNull())
    /** The schedule behind the group code, when one has been entered. */
    val group: StateFlow<GroupSchedule?> = _group

    /** Phone meetings plus the group's own, as reminders see them. */
    fun reminderList(): List<PhoneMeeting> {
        val g = _group.value
        val mine = g?.meetings?.map { PhoneMeeting("grp:" + it.id, it.time, g.tz, listOf(it.day), it.title, "other", it.men, it.women, "", "", it.note, null) }.orEmpty()
        return _meetings.value + mine
    }

    /** "ok", "wrong" (the code is not right) or "offline". On success the schedule is kept on this phone. */
    suspend fun unlock(raw: String): String = withContext(Dispatchers.IO) {
        val code = raw.trim().uppercase()
        try {
            http.newCall(Request.Builder().url("https://anchorwave.app/api/local?code=" + Uri.encode(code)).build()).execute().use { r ->
                if (r.code == 403) return@withContext "wrong"
                if (!r.isSuccessful) return@withContext "offline"
                val text = r.body?.string() ?: return@withContext "offline"
                val schedule = json.decodeFromString<GroupSchedule>(text)
                groupFile.writeText(text)
                groupPrefs.edit().putString("code", code).apply()
                _group.value = schedule
                "ok"
            }
        } catch (_: Throwable) { "offline" }
    }

    fun forgetGroup() {
        groupFile.delete()
        groupPrefs.edit().remove("code").apply()
        _group.value = null
    }
    fun script(id: String?): MeetingScript? = id?.let { i -> base.scripts.firstOrNull { it.id == i } }

    fun start() {
        scope.launch(Dispatchers.IO) {
            runCatching { if (groupFile.exists()) _group.value = json.decodeFromString<GroupSchedule>(groupFile.readText()) }
            // If the group has changed its code, the saved schedule is no longer shown.
            groupPrefs.getString("code", null)?.let { code -> if (unlock(code) == "wrong") forgetGroup() }
            runCatching { if (patchFile.exists()) apply(json.decodeFromString<MeetingsPatch>(patchFile.readText())) }
            runCatching {
                val text = http.newCall(Request.Builder().url("https://anchorwave.app/api/meetings").build()).execute().use { if (it.isSuccessful) it.body?.string() else null } ?: return@runCatching
                val patch = json.decodeFromString<MeetingsPatch>(text)
                patchFile.writeText(text)
                apply(patch)
            }
        }
    }

    private fun apply(p: MeetingsPatch) {
        val removed = p.remove.toSet()
        val changed = p.upsert.associateBy { it.id }
        val kept = base.phone.filterNot { it.id in removed }.map { changed[it.id] ?: it }
        _meetings.value = kept + p.upsert.filter { u -> base.phone.none { it.id == u.id } }
    }

    companion object {
        /** The next time [m] starts at or after [from], or null if it never meets. */
        fun nextStart(m: PhoneMeeting, from: ZonedDateTime): ZonedDateTime? {
            if (m.days.isEmpty()) return null
            val zone = runCatching { ZoneId.of(m.tz) }.getOrDefault(ZoneId.of("America/New_York"))
            val time = LocalTime.parse(m.time)
            val there = from.withZoneSameInstant(zone)
            for (ahead in -1L..8L) {
                val day: LocalDate = there.toLocalDate().plusDays(ahead)
                // 0 is Sunday in the data; Java's Sunday is 7.
                val dow = if (day.dayOfWeek == DayOfWeek.SUNDAY) 0 else day.dayOfWeek.value
                if (dow !in m.days) continue
                val start = ZonedDateTime.of(day, time, zone)
                if (!start.isBefore(from)) return start.withZoneSameInstant(from.zone)
            }
            return null
        }

        /** Every meeting's next start, soonest first. */
        fun upcoming(list: List<PhoneMeeting>, from: ZonedDateTime): List<Occurrence> =
            list.mapNotNull { m -> nextStart(m, from)?.let { Occurrence(m, it) } }.sortedBy { it.start }

        /** The dialer address: the number, a pause, then the PIN (a "#" is written %23). */
        fun dialUri(m: PhoneMeeting): Uri {
            val digits = m.number.filter { it.isDigit() }
            val full = when { digits.length == 10 -> "+1$digits"; digits.length == 11 && digits.startsWith("1") -> "+$digits"; else -> digits }
            val code = m.pin.filter { it.isDigit() || it == '#' || it == '*' }
            return Uri.parse("tel:$full" + if (code.isNotEmpty()) ",,${code.replace("#", "%23")}" else "")
        }
    }
}
