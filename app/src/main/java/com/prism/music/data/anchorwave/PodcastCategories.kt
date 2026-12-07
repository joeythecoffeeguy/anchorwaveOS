package com.prism.music.data.anchorwave

import android.content.Context
import com.prism.music.data.model.Song
import com.prism.music.data.podcast.RssEpisode
import com.prism.music.data.podcast.RssShow
import com.prism.music.data.podcast.song
import java.util.Calendar

/**
 * How the podcasts are sorted: by fellowship (worked out from the show's name and description, and movable by hand), by topic
 * (worked out from episode titles, the same topics as the talks) and by host. Nothing leaves the phone.
 */
object PodcastCategories {
    class Fellowship(val id: String, val title: String)

    val fellowships = listOf(
        Fellowship("aa", "AA"),
        Fellowship("na", "NA"),
        Fellowship("sa", "SA, SAA & SLAA"),
        Fellowship("alanon", "Al-Anon & family"),
        Fellowship("other", "Other fellowships"),
        Fellowship("general", "Recovery in general"),
    )

    fun fellowshipTitle(id: String) = fellowships.firstOrNull { it.id == id }?.title ?: "Recovery in general"

    private fun prefs(c: Context) = c.getSharedPreferences("anchorwave_podcast_cat", Context.MODE_PRIVATE)

    private val patterns = listOf(
        "sa" to Regex("sexaholics|sex addict|sex and love addict|\\bsa\\b|\\bsaa\\b|\\bslaa\\b"),
        "na" to Regex("narcotics|\\bna\\b"),
        "aa" to Regex("alcoholics anonymous|\\baa\\b|alcoholic"),
        "alanon" to Regex("al-?anon|alateen|codepend|adult children|\\baca\\b"),
        "other" to Regex("overeaters|\\boa\\b|marijuana anonymous|gamblers anonymous|food addicts|cocaine anonymous|debtors anonymous"),
    )

    /** The fellowship the show's own words point to, else "general". A word in its title counts three times a word in its text. */
    fun guess(show: RssShow): String {
        val head = (show.title + " " + (show.author ?: "")).lowercase()
        val body = ((show.description ?: "").take(800) + " " + show.feedUrl).lowercase()
        val best = patterns.map { (id, re) -> id to (re.findAll(head).count() * 3 + re.findAll(body).count()) }.maxByOrNull { it.second }
        return best?.takeIf { it.second > 0 }?.first ?: "general"
    }

    fun movedTo(c: Context, show: RssShow): String? = prefs(c).getString("f:" + show.id, null)

    fun of(c: Context, show: RssShow): String = movedTo(c, show) ?: guess(show)

    /** Puts [show] under [fellowshipId]; null goes back to the automatic one. */
    fun move(c: Context, show: RssShow, fellowshipId: String?) {
        prefs(c).edit().apply { if (fellowshipId == null) remove("f:" + show.id) else putString("f:" + show.id, fellowshipId) }.apply()
    }

    /** The hosts' name for a show. */
    fun hostOf(show: RssShow): String = (show.author?.trim()?.takeIf { it.isNotEmpty() } ?: show.title).trim()

    private val topicIds = listOf("start", "steps", "stories", "sobriety", "surrender", "higher-power", "conventions", "workshops", "history")

    private val womenRe = Regex("\\bwom[ae]n\\b|\\bfemales?\\b|\\bwives\\b|\\bsisters?\\b|\\bladies\\b|\\bshe\\b", RegexOption.IGNORE_CASE)

    /** Episodes whose title speaks of women: women's conferences, women in meetings, and so on. */
    private val women = Topic("women", "Women", 0xFFC0479B, 0xFF8E2F70) { womenRe.containsMatchIn(it.title) }

    val topics: List<Topic> get() = listOf(women) + topicIds.mapNotNull { Topics.find(it) }

    private fun entryOf(e: RssEpisode): AnchorwaveTalks.Entry {
        val year = e.publishedAt?.let { Calendar.getInstance().apply { timeInMillis = it }.get(Calendar.YEAR) }
        return AnchorwaveTalks.Entry(id = e.id, title = e.title, year = year)
    }

    fun episodeInTopic(topic: Topic, e: RssEpisode) = topic.matches(entryOf(e))

    /**
     * The podcast episodes that belong to one of the talks' topics, newest first: by title like the talks, and for the
     * SA and AA topics by the fellowship of the show. The year-based topics (Recent Years, Classics) take no episodes.
     */
    fun episodesInTalkTopic(c: Context, topic: Topic, shows: List<RssShow>): List<Song> {
        if (topic.id == "recent" || topic.id == "classics") return emptyList()
        return shows.flatMap { sh ->
            val byFellowship = topic.id == "sa" || topic.id == "aa"
            if (byFellowship && of(c, sh) != topic.id) emptyList()
            else sh.episodes.filter { byFellowship || episodeInTopic(topic, it) }.take(if (byFellowship) 15 else 400).map { it to sh }
        }.sortedByDescending { it.first.publishedAt ?: 0L }.map { (e, sh) -> e.song(sh) }.distinctBy { it.id }
    }

    /** Every topic with how many talks and podcast episodes it holds (only those that hold any). */
    fun topicsWithCounts(entries: List<AnchorwaveTalks.Entry>, shows: List<RssShow>, c: Context): List<Pair<Topic, Int>> =
        Topics.all.map { t -> t to (entries.count(t.matches) + episodesInTalkTopic(c, t, shows).size) }.filter { it.second > 0 }

    /** Every episode of [shows] in [topic], newest first. */
    fun episodesIn(topic: Topic, shows: List<RssShow>): List<Song> =
        shows.flatMap { sh -> sh.episodes.filter { episodeInTopic(topic, it) }.map { it to sh } }
            .sortedByDescending { it.first.publishedAt ?: 0L }.map { (e, sh) -> e.song(sh) }.distinctBy { it.id }

    fun topicCounts(shows: List<RssShow>): List<Pair<Topic, Int>> =
        topics.map { t -> t to shows.sumOf { sh -> sh.episodes.count { episodeInTopic(t, it) } } }.filter { it.second > 0 }

    /** The newest episodes of [shows]. */
    fun newest(shows: List<RssShow>, limit: Int = 60): List<Song> =
        shows.flatMap { sh -> sh.episodes.take(40).map { it to sh } }.sortedByDescending { it.first.publishedAt ?: 0L }
            .take(limit).map { (e, sh) -> e.song(sh) }.distinctBy { it.id }
}
