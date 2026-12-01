package com.prism.music.data.anchorwave

import com.prism.music.data.model.Song

/**
 * A browsable group of talks, worked out from the title, the year and the fellowship. Nothing is tagged by hand,
 * so a new talk falls into its topics by itself. Same 13 topics, in the same order and colours, as the iPhone app.
 */
class Topic(val id: String, val title: String, val c1: Long, val c2: Long, val matches: (AnchorwaveTalks.Entry) -> Boolean)

object Topics {
    private fun titled(pattern: String): (AnchorwaveTalks.Entry) -> Boolean {
        val re = Regex(pattern, RegexOption.IGNORE_CASE)
        return { e -> re.containsMatchIn(e.title) }
    }

    val all: List<Topic> = listOf(
        Topic("start", "New Here? Start With These", 0xFFF2B45A, 0xFFC2591F, titled("newcomer|beginner|first step|\\bstep (1|one)\\b|\\bwelcome\\b")),
        Topic("sa", "SA Talks", 0xFF19B3A1, 0xFF0A5F6E) { "SA" in it.fellowships },
        Topic("aa", "AA Talks", 0xFF6FA5F2, 0xFF3050C0) { "AA" in it.fellowships },
        Topic("steps", "The Twelve Steps", 0xFFEBA24A, 0xFFB8601C, titled("\\bsteps?\\b")),
        Topic("stories", "Personal Stories", 0xFFEE8F9B, 0xFFB03260, titled("\\bstor(y|ies)\\b|\\bshares?\\b")),
        Topic("sobriety", "Sobriety", 0xFF6FBF73, 0xFF267A4E, titled("\\bsobriety\\b|\\bsober\\b")),
        Topic("surrender", "Surrender", 0xFF9B8CF0, 0xFF5B3FC0, titled("surrender|powerless")),
        Topic("higher-power", "Higher Power", 0xFF7C8CF5, 0xFF3B3BA3, titled("\\bgod\\b|higher power|spiritual|prayer|faith")),
        Topic("conventions", "Conventions", 0xFFF08A6A, 0xFFBE3F2A, titled("conven|conference|round-?up|international|retreat|marathon")),
        Topic("workshops", "Workshops", 0xFF55C2D2, 0xFF1B7890, titled("workshop")),
        Topic("history", "Old-timers & History", 0xFFC49A6C, 0xFF7F5230, titled("old.?timer|pioneer|founder|history")),
        Topic("recent", "Recent Years", 0xFF4FB3A5, 0xFF1C6B7A) { (it.year ?: 0) >= 2020 },
        Topic("classics", "Classics", 0xFF8E9AAF, 0xFF465166) { it.year != null && it.year < 2000 },
    )

    fun find(id: String?): Topic? = all.firstOrNull { it.id == id }

    /** The talks in a topic, in the order of the folder. */
    fun talksIn(topic: Topic, entries: List<AnchorwaveTalks.Entry>, songs: List<Song>): List<Song> {
        val ids = entries.filter(topic.matches).mapTo(HashSet()) { AnchorwaveTalks.PREFIX + it.id }
        return songs.filter { it.id in ids }
    }

    /** Topics that have at least one talk, with how many. */
    fun withTalks(entries: List<AnchorwaveTalks.Entry>): List<Pair<Topic, Int>> =
        all.map { t -> t to entries.count(t.matches) }.filter { it.second > 0 }
}
