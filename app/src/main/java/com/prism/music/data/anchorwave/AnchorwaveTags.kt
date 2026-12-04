package com.prism.music.data.anchorwave

import android.content.Context
import com.prism.music.data.model.Song
import com.prism.music.data.podcast.RssShow
import com.prism.music.data.podcast.song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import java.io.File

/** What anchorwave.app's tagger made: tag names once, and for each talk (by its file id) and episode (by show and title) the tags it has. */
@Serializable
data class TagsFile(
    val v: Int = 1, val updated: String = "", val groups: Map<String, List<String>> = emptyMap(), val vocab: List<String> = emptyList(),
    val talks: Map<String, List<Int>> = emptyMap(), val eps: Map<String, List<Int>> = emptyMap(), val left: Int = 0,
)

/**
 * Smart tags for talks and podcast episodes. They are made on anchorwave.app by rules and by AI reading only the titles of
 * public talks and shows, from one fixed list, and kept here. A talk or episode the server hasn't tagged yet (or a show added by
 * hand) gets the simple title rules on this phone, so it is never left out. A tag can be hidden, just for this listener.
 */
class AnchorwaveTags(private val context: Context, private val http: OkHttpClient, private val scope: CoroutineScope) {
    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(context.filesDir, "aw-tags.json")
    private val prefs = context.getSharedPreferences("anchorwave_tags", Context.MODE_PRIVATE)
    private val _data = MutableStateFlow<TagsFile?>(null)
    val data: StateFlow<TagsFile?> = _data
    private val _hidden = MutableStateFlow(prefs.getStringSet("hidden", emptySet()).orEmpty())
    /** "songId|tag" for each smart tag this listener hid. */
    val hidden: StateFlow<Set<String>> = _hidden
    @Volatile private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch(Dispatchers.IO) {
            runCatching { if (file.exists()) _data.value = json.decodeFromString<TagsFile>(file.readText()) }
            val age = System.currentTimeMillis() - file.lastModified()
            if (!file.exists() || age > 3_600_000L) refresh()
        }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        runCatching {
            val body = http.newCall(Request.Builder().url("https://anchorwave.app/api/tags").build()).execute().use { if (it.isSuccessful) it.body?.string() else null } ?: return@runCatching
            val parsed = json.decodeFromString<TagsFile>(body)
            _data.value = parsed
            file.writeText(body)
        }
    }

    private val _ai = MutableStateFlow(prefs.getBoolean("ai_for_added", false))
    /** "Let AI tag shows I add": off unless the listener switches it on. */
    val aiForAdded: StateFlow<Boolean> = _ai

    /** The shows Anchorwave starts with (their tags are made anyway; they are never "sent"). */
    private val seeds: Set<String> by lazy {
        runCatching { json.decodeFromString<List<String>>(context.assets.open("podcasts.json").bufferedReader().use { it.readText() }) }.getOrDefault(emptyList()).map(::feedKey).toSet()
    }
    private fun feedKey(url: String) = url.lowercase().removePrefix("https://").removePrefix("http://").trimEnd('/')

    /** The shows the listener added themselves. */
    fun added(shows: List<RssShow>): List<RssShow> = shows.filter { feedKey(it.feedUrl) !in seeds }

    /** Whether the server has tagged episodes of [show] yet. */
    fun tagged(show: RssShow): Boolean = _data.value?.eps?.keys?.any { it.startsWith(norm(show.title) + "|") } == true

    /** Switches AI tagging for added shows on or off. Switching it on asks for the shows already added. */
    fun setAiForAdded(on: Boolean, shows: List<RssShow>) {
        _ai.value = on
        prefs.edit().putBoolean("ai_for_added", on).apply()
        if (on) added(shows).forEach { request(it.feedUrl) }
    }

    /** Asks anchorwave.app to tag a show's episodes: only its feed address is sent, and only with the switch on. */
    fun request(feedUrl: String) {
        if (!_ai.value || feedKey(feedUrl) in seeds) return
        val url = feedUrl.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
        if (url in prefs.getStringSet("asked", emptySet()).orEmpty()) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val body = ("{\"feed\":" + kotlinx.serialization.json.JsonPrimitive(url).toString() + "}").toRequestBody("application/json".toMediaType())
                val ok = http.newCall(Request.Builder().url("https://anchorwave.app/api/tags/request").post(body).build()).execute().use { it.isSuccessful }
                if (ok) prefs.edit().putStringSet("asked", prefs.getStringSet("asked", emptySet()).orEmpty() + url).apply()
            }
        }
    }

    /** The name of the show an episode belongs to (its artist text, without the "· Podcast" label). */
    private fun showOf(song: Song) = song.artists.firstOrNull()?.name.orEmpty().removeSuffix(" · Podcast")

    /** All the smart tags a talk or episode has, hidden ones included. */
    fun allSmart(song: Song): List<String> {
        val d = _data.value
        val found: List<String>? = when {
            d == null -> null
            AnchorwaveTalks.isTalk(song.id) -> d.talks[song.id.removePrefix(AnchorwaveTalks.PREFIX)]
            song.isRss -> d.eps[norm(showOf(song)) + "|" + norm(song.title)]
            else -> null
        }?.mapNotNull { d?.vocab?.getOrNull(it) }
        // Not tagged by the server (yet): the simple title rules.
        return found ?: TagRules.of(song.title, if (song.isRss) showOf(song) else "")
    }

    /** The smart tags to show for it: without the ones this listener hid. */
    fun smart(song: Song): List<String> = allSmart(song).filter { "${song.id}|$it" !in _hidden.value }

    fun hide(song: Song, tag: String) = setHidden(_hidden.value + "${song.id}|$tag")
    fun unhideAll(song: Song) = setHidden(_hidden.value.filterNot { it.startsWith(song.id + "|") }.toSet())
    fun hiddenCount(song: Song) = allSmart(song).count { "${song.id}|$it" in _hidden.value }

    private fun setHidden(next: Set<String>) {
        _hidden.value = next
        prefs.edit().putStringSet("hidden", next).apply()
    }

    /** Every talk and episode, with its tags. */
    private fun everything(talks: List<Song>, shows: List<RssShow>): List<Song> =
        talks + shows.flatMap { sh -> sh.episodes.map { it.song(sh) } }

    /** How many talks and episodes each tag holds. */
    fun counts(talks: List<Song>, shows: List<RssShow>): Map<String, Int> {
        val out = HashMap<String, Int>()
        for (s in everything(talks, shows)) for (t in smart(s)) out[t] = (out[t] ?: 0) + 1
        return out
    }

    /** The talks, then the episodes (newest first), that have [tag]. */
    fun songsWith(tag: String, talks: List<Song>, shows: List<RssShow>): List<Song> {
        val ts = talks.filter { tag in smart(it) }
        val eps = shows.flatMap { sh -> sh.episodes.map { it to sh } }.sortedByDescending { it.first.publishedAt ?: 0L }
            .map { (e, sh) -> e.song(sh) }.filter { tag in smart(it) }
        return (ts + eps).distinctBy { it.id }
    }

    companion object {
        /** Lower case letters and digits only, the first 60: how the server and the phone agree on a title. */
        fun norm(s: String): String = s.lowercase().replace(Regex("&amp;|&#\\d+;|&[a-z]+;"), " ").replace(Regex("[^a-z0-9]+"), "").take(60)
    }
}

/** The simple title rules (the same ones the server starts from), for what the tagger hasn't reached. */
object TagRules {
    private val words = mapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12)
    private val rules = listOf(
        "Panel" to Regex("\\bpanel\\b", RegexOption.IGNORE_CASE), "Workshop" to Regex("workshop", RegexOption.IGNORE_CASE),
        "Convention" to Regex("conven|conference|round-?up|international|retreat|marathon", RegexOption.IGNORE_CASE),
        "Q&A" to Regex("\\bq\\s*&\\s*a\\b|\\bq and a\\b", RegexOption.IGNORE_CASE),
        "Newcomers" to Regex("newcomer|beginner|first.?timer|\\bwelcome\\b", RegexOption.IGNORE_CASE),
        "Women" to Regex("\\bwom[ae]n\\b|\\bfemales?\\b|\\bladies\\b|\\bsisters?\\b", RegexOption.IGNORE_CASE),
        "Men" to Regex("\\bmen\\b|\\bmale\\b|\\bbrothers\\b", RegexOption.IGNORE_CASE),
        "Partners & family" to Regex("\\bwives\\b|\\bwife\\b|partner|spouse|\\bfamily\\b|husband|parents|mother|father", RegexOption.IGNORE_CASE),
        "Higher Power" to Regex("\\bgod\\b|higher power|\\bprayer\\b|\\bfaith\\b", RegexOption.IGNORE_CASE),
        "Spirituality" to Regex("spiritual|awakening", RegexOption.IGNORE_CASE), "Meditation" to Regex("meditat|mindful", RegexOption.IGNORE_CASE),
        "Resentment" to Regex("resent", RegexOption.IGNORE_CASE), "Fear" to Regex("\\bfears?\\b|afraid", RegexOption.IGNORE_CASE),
        "Honesty" to Regex("honest|rigorous", RegexOption.IGNORE_CASE), "Surrender" to Regex("surrender|powerless", RegexOption.IGNORE_CASE),
        "Forgiveness" to Regex("forgiv", RegexOption.IGNORE_CASE), "Gratitude" to Regex("gratitude|grateful|thankful", RegexOption.IGNORE_CASE),
        "Service" to Regex("\\bservice\\b|of service", RegexOption.IGNORE_CASE), "Sponsorship" to Regex("sponsor", RegexOption.IGNORE_CASE),
        "Relationships" to Regex("relationship|marriage|dating|intimacy", RegexOption.IGNORE_CASE),
        "Shame" to Regex("\\bshame\\b|\\bguilt\\b", RegexOption.IGNORE_CASE), "Boundaries" to Regex("boundar", RegexOption.IGNORE_CASE),
        "Relapse" to Regex("relapse|\\bslips?\\b", RegexOption.IGNORE_CASE),
        "Early recovery" to Regex("early (recovery|sobriety)|first (year|90 days)|\\bday (one|1)\\b|newly", RegexOption.IGNORE_CASE),
        "Long-term recovery" to Regex("long.?term|decades|old.?timer|\\b\\d{2} years\\b", RegexOption.IGNORE_CASE),
    )
    private val stepRe = Regex("\\bsteps?\\s*(1[0-2]|[1-9]|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)\\b", RegexOption.IGNORE_CASE)
    private val ordinalStep = Regex("\\b(1[0-2]|[1-9])(?:st|nd|rd|th)\\s+step\\b", RegexOption.IGNORE_CASE)
    private val stepsWord = Regex("(?<!next )\\bsteps\\b|twelve steps|12 steps", RegexOption.IGNORE_CASE)

    fun of(title: String, fellowshipText: String): List<String> {
        val out = LinkedHashSet<String>()
        for ((name, re) in rules) if (re.containsMatchIn(title)) out += name
        if (fellowshipText.contains("Women in SA", true)) out += "Women"
        for (m in stepRe.findAll(title)) {
            val n = words[m.groupValues[1].lowercase()] ?: m.groupValues[1].toIntOrNull() ?: 0
            if (n in 1..12) { out += "Step $n"; out += "The Steps" }
        }
        for (m in ordinalStep.findAll(title)) { out += "Step ${m.groupValues[1]}"; out += "The Steps" }
        if (stepsWord.containsMatchIn(title)) out += "The Steps"
        val f = fellowshipText.lowercase()
        if (Regex("sexaholics|\\bsa\\b").containsMatchIn(f)) out += "SA"
        if (Regex("alcoholics|\\baa\\b").containsMatchIn(f)) out += "AA"
        if (Regex("narcotics|\\bna\\b").containsMatchIn(f)) out += "NA"
        if (Regex("al-?anon|alateen").containsMatchIn(f)) out += "Al-Anon"
        return out.toList()
    }
}
