package com.prism.music.data.anchorwave

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** A voice recording kept with an entry: the file's name inside [JournalStore.files] and its length. */
@Serializable
data class JournalVoice(val file: String, val seconds: Int)

/**
 * One journal entry, or one note on a talk. A note on a talk has [talkId] set and [journal] == [JournalStore.TALKS];
 * a journal entry may also link a talk. Kept only on this phone.
 */
@Serializable
data class JournalEntry(
    val id: String,
    /** When it was written, epoch milliseconds. */
    val created: Long,
    val updated: Long = created,
    val title: String = "",
    val text: String = "",
    /** The shelf it sits on: [JournalStore.MAIN], [JournalStore.TALKS] or a [JournalShelf.id]. */
    val journal: String = JournalStore.MAIN,
    /** 1 (very low) to 5 (very good), or null. */
    val mood: Int? = null,
    val feelings: List<String> = emptyList(),
    /** The linked talk (a Song id), its title and speaker as they were, and the moment in it. */
    val talkId: String? = null,
    val talkTitle: String = "",
    val talkArtist: String = "",
    val positionMs: Long? = null,
    /** Picture files' names inside [JournalStore.files]. */
    val photos: List<String> = emptyList(),
    val voices: List<JournalVoice> = emptyList(),
    /**
     * The entry as it was written, piece by piece (lines with their looks, pictures, recordings, transcript words): see
     * [JournalBlock]. Empty on older entries and on quick notes from the player, which have only [text]. When set,
     * [text] is the plain-text mirror of its text blocks ([JournalBlocks.mirror]) and [photos] / [voices] list its files.
     */
    val blocks: List<JournalBlock> = emptyList(),
) {
    val day: LocalDate get() = Instant.ofEpochMilli(created).atZone(ZoneId.systemDefault()).toLocalDate()
    val isBlank: Boolean get() = title.isBlank() && text.isBlank() && photos.isEmpty() && voices.isEmpty() && !JournalBlocks.hasSaid(blocks)
}

/** A journal the person made themselves ("Gratitude"). [hue] is an index into Prism's spectrum, [icon] a name in [JournalStore.ICONS]. */
@Serializable
data class JournalShelf(val id: String, val name: String, val hue: Int = 0, val icon: String = "Journal")

/** The journal: entries, notes on talks and the person's own journals, kept in the app's private storage on this phone. */
class JournalStore(context: Context) {
    private val prefs = context.getSharedPreferences("anchorwave_journal", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    /** Where pictures and recordings are kept (private to the app, not in the gallery). */
    val files: File = File(context.filesDir, "journal").apply { mkdirs() }

    private val _entries = MutableStateFlow(runCatching { json.decodeFromString<List<JournalEntry>>(prefs.getString("entries", "[]") ?: "[]") }.getOrDefault(emptyList()))
    /** Every entry and note, newest first. */
    val entries: StateFlow<List<JournalEntry>> = _entries

    private val _shelves = MutableStateFlow(runCatching { json.decodeFromString<List<JournalShelf>>(prefs.getString("shelves", "[]") ?: "[]") }.getOrDefault(emptyList()))
    val shelves: StateFlow<List<JournalShelf>> = _shelves

    /** An entry being started (not saved yet): whoever opens the writing screen puts it here, then goes to "aw-entry/{id}". */
    var draft: JournalEntry? = null

    fun entry(id: String): JournalEntry? = _entries.value.firstOrNull { it.id == id }

    /** The notes on one talk, in the talk's order. */
    fun notesOn(talkId: String): List<JournalEntry> = _entries.value.filter { it.talkId == talkId }.sortedBy { it.positionMs ?: Long.MAX_VALUE }

    /** Adds or replaces an entry. A blank one is removed instead. */
    fun save(entry: JournalEntry) {
        if (entry.isBlank) { delete(entry.id); return }
        val rest = _entries.value.filterNot { it.id == entry.id }
        write((rest + entry.copy(updated = System.currentTimeMillis())).sortedByDescending { it.created })
    }

    fun delete(id: String) {
        val gone = entry(id) ?: return
        (gone.photos + gone.voices.map { it.file }).forEach { File(files, it).delete() }
        write(_entries.value.filterNot { it.id == id })
    }

    private fun write(next: List<JournalEntry>) {
        _entries.value = next
        prefs.edit().putString("entries", json.encodeToString(next)).apply()
    }

    fun saveShelf(shelf: JournalShelf) {
        val next = _shelves.value.filterNot { it.id == shelf.id } + shelf
        _shelves.value = next
        prefs.edit().putString("shelves", json.encodeToString(next)).apply()
    }

    /** Removes a journal; its entries move to the main journal. */
    fun deleteShelf(id: String) {
        val next = _shelves.value.filterNot { it.id == id }
        _shelves.value = next
        prefs.edit().putString("shelves", json.encodeToString(next)).apply()
        write(_entries.value.map { if (it.journal == id) it.copy(journal = MAIN) else it })
    }

    /** Consecutive days with something written, ending today (or yesterday while today is still empty). */
    fun streak(today: LocalDate): Int {
        val days = _entries.value.map { it.day }.toSet()
        var day = if (today in days) today else today.minusDays(1)
        var n = 0
        while (day in days) { n++; day = day.minusDays(1) }
        return n
    }

    companion object {
        const val MAIN = "main"
        const val TALKS = "talks"
        fun newId(): String = UUID.randomUUID().toString()

        /** Icon names a journal may use (each is a `PrismIcons` name). */
        val ICONS = listOf("Journal", "Heart", "Star", "Sun", "Moon", "Flame", "Book", "Note")
        val FEELINGS = listOf("Grateful", "Calm", "Hopeful", "Proud", "Tired", "Anxious", "Lonely", "Angry", "Sad", "Ashamed", "Restless", "Resentful")
        val MOODS = listOf("Very low", "Low", "Okay", "Good", "Very good")
        val PROMPTS = listOf(
            "What are you grateful for right now?", "What went well today?", "What was hard today, and what helped?",
            "Who could you call today?", "What are you powerless over today?", "What would you tell a newcomer about today?",
            "Where did you feel peace today?", "What do you need to let go of?", "What did you learn about yourself this week?",
            "What is one thing you can do for someone else today?",
        )
        /** The same question all day. */
        fun promptFor(day: LocalDate): String = PROMPTS[(day.toEpochDay() % PROMPTS.size).toInt()]
    }
}

/** One of the person's own reasons. [hue] is an index into Prism's spectrum; [remindAt] is minutes after midnight, or null. */
@Serializable
data class Motivation(val id: String, val text: String, val hue: Int = 0, val icon: String = "Heart", val remindAt: Int? = null)

/** "My Motivations": the person's own reasons, kept only on this phone. */
class MotivationStore(context: Context) {
    private val prefs = context.getSharedPreferences("anchorwave_motivations", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _list = MutableStateFlow(runCatching { json.decodeFromString<List<Motivation>>(prefs.getString("list", "[]") ?: "[]") }.getOrDefault(emptyList()))
    val list: StateFlow<List<Motivation>> = _list

    fun save(m: Motivation) = write(if (_list.value.any { it.id == m.id }) _list.value.map { if (it.id == m.id) m else it } else _list.value + m)
    fun delete(id: String) = write(_list.value.filterNot { it.id == id })
    private fun write(next: List<Motivation>) { _list.value = next; prefs.edit().putString("list", json.encodeToString(next)).apply() }

    companion object {
        val IDEAS = listOf("My health", "Peace of mind", "To be present", "My self-respect", "My family", "A clear head in the morning", "To be someone others can count on", "My faith")
        val ICONS = listOf("Heart", "Sun", "Person", "Star", "Flame", "Moon")
    }
}
