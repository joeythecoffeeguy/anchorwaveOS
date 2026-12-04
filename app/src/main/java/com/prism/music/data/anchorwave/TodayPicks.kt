package com.prism.music.data.anchorwave

import com.prism.music.data.model.Song
import com.prism.music.data.podcast.RssShow
import com.prism.music.data.podcast.song
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * What Today offers to listen to: a few talks and podcast episodes that fit how the day is going. It reads only what is
 * already on the phone (today's check-in, the day count, the tags) and is worked out here; nothing is sent anywhere.
 */
object TodayPicks {
    class Card(val label: String, val song: Song)
    class Row(val title: String, val why: String?, val cards: List<Card>, val more: String? = null)

    private val hardFeelings = mapOf("Resentful" to "Resentment", "Anxious" to "Fear", "Ashamed" to "Shame", "Lonely" to "Relationships")

    fun minutes(sec: Int) = if (sec <= 0) "" else "${(sec + 30) / 60} MIN"

    fun rows(
        today: LocalDate, checkIn: CheckIn?, daysSober: Int?, talks: List<Song>, shows: List<RssShow>, tags: AnchorwaveTags,
        inProgress: List<Song>, recentIds: Set<String>,
    ): List<Row> {
        if (talks.isEmpty() && shows.isEmpty()) return emptyList()
        val feelings = checkIn?.feelings.orEmpty()
        val hard = (checkIn?.urges ?: 0) >= 4 || checkIn?.sober == false || feelings.any { it in hardFeelings }
        // The tags that fit the day, most fitting first.
        val wanted = LinkedHashSet<String>()
        feelings.forEach { f -> hardFeelings[f]?.let { wanted += it } }
        if ((checkIn?.urges ?: 0) >= 4 || checkIn?.sober == false) wanted += listOf("Surrender", "Relapse", "Step 1")
        if (!hard) {
            if ("Grateful" in feelings) wanted += "Gratitude"
            if ("Calm" in feelings || "Hopeful" in feelings) wanted += listOf("Service", "Spirituality")
        }
        if (daysSober != null && daysSober < 90) wanted += listOf("Newcomers", "Early recovery", "Step 1")
        if (wanted.isEmpty()) wanted += listOf("The Steps", "Higher Power", "Gratitude", "Service")

        // The same picks all day, different tomorrow.
        val random = java.util.Random(today.toEpochDay() * 31 + (if (hard) 7 else 0))
        fun <T> List<T>.dayShuffled(): List<T> = toMutableList().also { java.util.Collections.shuffle(it, random) }
        val fresh = talks.filter { it.id !in recentIds }.ifEmpty { talks }
        fun fits(s: Song) = tags.smart(s).any { it in wanted }
        val weekend = today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY

        val used = HashSet<String>()
        fun Song.take(): Song = also { used += it.id }

        val first = ArrayList<Card>()
        if (hard) {
            // Something short to start with, on the day's theme when there is one.
            val short = fresh.filter { it.durationSec in 240..900 }.ifEmpty { fresh.filter { it.durationSec in 240..1500 } }
            (short.filter(::fits).dayShuffled().firstOrNull() ?: short.dayShuffled().firstOrNull())?.let { first += Card("START · " + minutes(it.durationSec), it.take()) }
        } else {
            inProgress.firstOrNull()?.let { first += Card("CONTINUE", it.take()) }
        }
        val talkPool = fresh.filter { it.id !in used && fits(it) && (weekend || it.durationSec <= 3000 || it.durationSec <= 0) }.ifEmpty { fresh.filter { it.id !in used && fits(it) } }.ifEmpty { fresh.filter { it.id !in used } }
        talkPool.dayShuffled().firstOrNull()?.let { s ->
            val theme = tags.smart(s).firstOrNull { it in wanted }
            first += Card(if (hard && theme != null) theme.uppercase() else "TODAY'S TALK", s.take())
        }
        val episodes = shows.flatMap { sh -> sh.episodes.take(40).map { it to sh } }.sortedByDescending { it.first.publishedAt ?: 0L }.map { (e, sh) -> e.song(sh) }
        (episodes.filter { it.id !in recentIds && fits(it) }.take(30).dayShuffled().firstOrNull() ?: episodes.firstOrNull { it.id !in recentIds } ?: episodes.firstOrNull())
            ?.let { first += Card("PODCAST", it.take()) }
        if (hard) inProgress.firstOrNull { it.id !in used }?.let { first += Card("CONTINUE", it.take()) }

        val rows = ArrayList<Row>()
        if (first.isNotEmpty()) rows += Row(
            if (hard) "For right now" else "For today",
            if (hard) "Because today felt hard" else if (daysSober != null) "Picked for day ${daysSober + 1}" else null,
            first,
        )
        if (hard) {
            val theme = wanted.first()
            val more = (fresh.filter { it.id !in used && theme in tags.smart(it) }.dayShuffled().take(6) + episodes.filter { it.id !in used && theme in tags.smart(it) }.take(4))
                .map { Card(if (it.isRss) "PODCAST" else minutes(it.durationSec).ifEmpty { "TALK" }, it) }
            if (more.isNotEmpty()) rows += Row("More on $theme", null, more, more = "aw-tag/" + android.net.Uri.encode(theme))
        }
        if (rows.size < 2) {
            val short = fresh.filter { it.id !in used && it.durationSec in 600..1500 }.dayShuffled().take(8).map { Card(minutes(it.durationSec), it) }
            if (short.isNotEmpty()) rows += Row("Short and steady", null, short, more = "aw-list/short")
        }
        return rows
    }
}
