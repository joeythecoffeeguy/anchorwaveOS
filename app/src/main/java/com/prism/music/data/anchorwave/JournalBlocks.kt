package com.prism.music.data.anchorwave

import kotlinx.serialization.Serializable
import java.util.UUID

// What an entry is made of, and every change to it. Kept free of Android and Compose so it can be tested on its own
// (JournalBlocksTest). The iPhone app's src/notes/blocks.ts is the same logic.

/** A run of characters in a line with its own look: from [start] up to, not including, [end]. */
@Serializable
data class JournalSpan(
    val start: Int, val end: Int,
    val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false, val mark: Boolean = false,
    /** Which highlighter the marked words were drawn with: an index into [JournalBlocks.MARKERS] (0, yellow, on older entries). */
    val color: Int = 0,
)

/**
 * One piece of an entry, in the order it was written.
 *
 * [kind] is one of [JournalBlocks.TEXT], HEADING, BULLET, CHECK, QUOTE (a line the person wrote: [text], [spans], and
 * [done] for a tick-box), PHOTO ([file], a name inside `JournalStore.files`), VOICE ([file] and its length in
 * [seconds]) or SAID (words from the talk's transcript: [words], the positions in it that are highlighted in
 * [marked], and [at], **milliseconds** into the talk where the words begin).
 */
@Serializable
data class JournalBlock(
    val id: String,
    val kind: String = JournalBlocks.TEXT,
    val text: String = "",
    val done: Boolean = false,
    val spans: List<JournalSpan> = emptyList(),
    val file: String = "",
    val seconds: Int = 0,
    val at: Long = 0,
    val words: List<String> = emptyList(),
    val marked: List<Int> = emptyList(),
    /** For "said": the highlighter of each position in [marked], in the same order (yellow where there is none). */
    val markedColors: List<Int> = emptyList(),
) {
    /** A line the person wrote (plain, heading, bullet, tick-box or quote). */
    val isText: Boolean get() = kind in JournalBlocks.TEXT_KINDS
}

object JournalBlocks {
    const val TEXT = "text"
    const val HEADING = "heading"
    const val BULLET = "bullet"
    const val CHECK = "check"
    const val QUOTE = "quote"
    const val PHOTO = "photo"
    const val VOICE = "voice"
    const val SAID = "said"
    val TEXT_KINDS = setOf(TEXT, HEADING, BULLET, CHECK, QUOTE)

    // The looks, one bit each.
    const val BOLD = 1
    const val ITALIC = 2
    const val UNDERLINE = 4
    const val MARK = 8
    // Which highlighter, kept beside the looks in the same small number (only when MARK is set).
    private const val COLOR_SHIFT = 4
    private const val LOOKS = BOLD or ITALIC or UNDERLINE or MARK

    /** The highlighters, by name and colour (0xAARRGGBB). The first is the one older entries were marked with. */
    val MARKERS: List<Pair<String, Long>> = listOf(
        "Yellow" to 0xFFFFEB3B, "Green" to 0xFF69F0AE, "Pink" to 0xFFFF80AB, "Blue" to 0xFF80D8FF, "Orange" to 0xFFFFAB40,
    )
    /** A look as [retext]'s `like` takes it: the looks, and the highlighter when MARK is among them. */
    fun look(flags: Int, color: Int = 0): Int = (flags and LOOKS) or (if (flags and MARK != 0) color.coerceIn(0, MARKERS.size - 1) shl COLOR_SHIFT else 0)
    fun colorOf(look: Int): Int = if (look and MARK != 0) look shr COLOR_SHIFT else 0

    fun newId(): String = UUID.randomUUID().toString()
    fun empty(kind: String = TEXT): JournalBlock = JournalBlock(newId(), kind)

    // The look of each character as a small number. Lines are short, so this stays cheap and keeps every change to the
    // spans simple and easy to trust.
    fun masks(length: Int, spans: List<JournalSpan>): IntArray {
        val out = IntArray(length)
        for (s in spans) {
            val bits = (if (s.bold) BOLD else 0) or (if (s.italic) ITALIC else 0) or (if (s.underline) UNDERLINE else 0)
            for (i in s.start.coerceAtLeast(0) until s.end.coerceAtMost(length)) {
                out[i] = out[i] or bits
                // A later span's highlighter wins over an earlier one's.
                if (s.mark) out[i] = look(out[i] or MARK, s.color)
            }
        }
        return out
    }

    fun spansOf(looks: IntArray): List<JournalSpan> {
        val out = ArrayList<JournalSpan>()
        var start = 0
        for (i in 1..looks.size) {
            if (i < looks.size && looks[i] == looks[start]) continue
            val bits = looks[start]
            if (bits != 0) out += JournalSpan(start, i, bits and BOLD != 0, bits and ITALIC != 0, bits and UNDERLINE != 0, bits and MARK != 0, colorOf(bits))
            start = i
        }
        return out
    }

    /** A run of a line that has one look ([mask]), ready to draw. */
    data class Run(val start: Int, val end: Int, val mask: Int)

    fun runs(block: JournalBlock): List<Run> {
        val looks = masks(block.text.length, block.spans)
        val out = ArrayList<Run>()
        var start = 0
        for (i in 1..looks.size) {
            if (i < looks.size && looks[i] == looks[start]) continue
            out += Run(start, i, looks[start])
            start = i
        }
        return out
    }

    /**
     * Whether every character from [from] to [to] already has the look. False for an empty range. With [color], a
     * highlight counts only if it is that highlighter's.
     */
    fun hasLook(block: JournalBlock, from: Int, to: Int, flag: Int, color: Int? = null): Boolean {
        val a = minOf(from, to).coerceAtLeast(0)
        val b = maxOf(from, to).coerceAtMost(block.text.length)
        if (a >= b) return false
        val looks = masks(block.text.length, block.spans)
        return (a until b).all { looks[it] and flag != 0 && (color == null || flag != MARK || colorOf(looks[it]) == color) }
    }

    /**
     * Turns a look on for the characters from [from] to [to], or off if they all have it already. A highlight is drawn
     * with the highlighter [color]: over words marked in another colour it recolours them, and it comes off only when
     * they are all in that colour already.
     */
    fun toggleLook(block: JournalBlock, from: Int, to: Int, flag: Int, color: Int = 0): JournalBlock {
        val a = minOf(from, to).coerceAtLeast(0)
        val b = maxOf(from, to).coerceAtMost(block.text.length)
        if (a >= b) return block
        val looks = masks(block.text.length, block.spans)
        val off = (a until b).all { looks[it] and flag != 0 && (flag != MARK || colorOf(looks[it]) == color) }
        for (i in a until b) looks[i] = look(if (off) looks[i] and flag.inv() else looks[i] or flag, if (flag == MARK) color else colorOf(looks[i]))
        return block.copy(spans = spansOf(looks))
    }

    /**
     * The line after its text changed by typing, deleting or pasting, with the looks moved to match: the characters the
     * old and new text share at the start and at the end keep theirs. What is typed inside or straight after bold words
     * is bold too, as in any writing app; [like] says the look of new characters instead (looks chosen on an empty line,
     * for what is typed next).
     */
    fun retext(block: JournalBlock, text: String, like: Int? = null): JournalBlock {
        val old = block.text
        if (text == old) return block
        if (block.spans.isEmpty() && (like == null || like == 0)) return block.copy(text = text)
        var head = 0
        val most = minOf(old.length, text.length)
        while (head < most && old[head] == text[head]) head++
        var tail = 0
        while (tail < most - head && old[old.length - 1 - tail] == text[text.length - 1 - tail]) tail++
        val looks = masks(old.length, block.spans)
        val added = (text.length - head - tail).coerceAtLeast(0)
        // New characters take the look of the one before them, or of the one after at the start of the line.
        val look = like ?: if (head > 0) looks[head - 1] else looks.getOrElse(old.length - tail) { 0 }
        val moved = IntArray(text.length)
        for (i in 0 until head) moved[i] = looks[i]
        for (i in 0 until added) moved[head + i] = look
        for (i in 0 until tail) moved[head + added + i] = looks[old.length - tail + i]
        return block.copy(text = text, spans = spansOf(moved))
    }

    /** Splits a line in two where the cursor is, for Enter. A bullet or tick-box carries on as the same kind (not ticked). */
    fun split(block: JournalBlock, at: Int): Pair<JournalBlock, JournalBlock> {
        val cut = at.coerceIn(0, block.text.length)
        val carries = block.kind == BULLET || block.kind == CHECK
        val looks = masks(block.text.length, block.spans)
        val first = block.copy(text = block.text.substring(0, cut), spans = spansOf(looks.copyOfRange(0, cut)))
        val second = JournalBlock(newId(), if (carries) block.kind else TEXT, block.text.substring(cut), spans = spansOf(looks.copyOfRange(cut, looks.size)))
        return first to second
    }

    /** Joins [second] onto the end of [first] (Backspace at the start of a line). The result is [first]'s kind of line. */
    fun merge(first: JournalBlock, second: JournalBlock): JournalBlock {
        val looks = masks(first.text.length, first.spans) + masks(second.text.length, second.spans)
        return first.copy(text = first.text + second.text, spans = spansOf(looks))
    }

    /** Makes the line a heading, bullet, tick-box or quote, or plain again if it is that already. */
    fun toggleKind(block: JournalBlock, kind: String): JournalBlock = block.copy(kind = if (block.kind == kind) TEXT else kind, done = false)

    /** The highlighter a transcript word is marked with, or null when it is not marked. */
    fun wordColor(block: JournalBlock, index: Int): Int? = block.marked.indexOf(index).takeIf { it >= 0 }?.let { block.markedColors.getOrElse(it) { 0 } }

    /** Highlights one word of a transcript excerpt with the highlighter [color], recolours it, or clears it if it is that colour already. */
    fun toggleWord(block: JournalBlock, index: Int, color: Int = 0): JournalBlock {
        val now = block.marked.mapIndexed { i, word -> word to block.markedColors.getOrElse(i) { 0 } }.toMap().toMutableMap()
        if (now[index] == color) now.remove(index) else now[index] = color
        val sorted = now.toSortedMap()
        return block.copy(marked = sorted.keys.toList(), markedColors = sorted.values.toList())
    }

    /** The entry's plain text: what the person wrote, a line per text block. Lists, search and the player read this. */
    fun mirror(blocks: List<JournalBlock>): String = blocks.filter { it.isText }.joinToString("\n") { it.text }

    fun photos(blocks: List<JournalBlock>): List<String> = blocks.filter { it.kind == PHOTO }.map { it.file }
    fun voices(blocks: List<JournalBlock>): List<JournalVoice> = blocks.filter { it.kind == VOICE }.map { JournalVoice(it.file, it.seconds) }
    /** Whether there are words from a transcript in it (an entry with only those is still an entry). */
    fun hasSaid(blocks: List<JournalBlock>): Boolean = blocks.any { it.kind == SAID && it.words.isNotEmpty() }

    /**
     * The blocks to edit for an entry as it was kept. Its own [blocks] if they still say what [text] says. Otherwise
     * (an older entry, a quick note from the player, or text the player changed since) [text] wins: one plain block
     * per line, keeping the pictures, recordings and transcript words in order after them. Pictures and recordings
     * that are in the entry's lists but in no block are added at the end. There is always a line to write on.
     */
    fun open(text: String, blocks: List<JournalBlock>, photos: List<String>, voices: List<JournalVoice>): List<JournalBlock> {
        val base = if (blocks.isNotEmpty() && mirror(blocks) == text) blocks
        else (if (text.isEmpty()) emptyList() else text.split('\n').map { JournalBlock(newId(), TEXT, it) }) + blocks.filterNot { it.isText }
        val files = base.map { it.file }.toSet()
        val all = base +
            photos.filter { it !in files }.map { JournalBlock(newId(), PHOTO, file = it) } +
            voices.filter { it.file !in files }.map { JournalBlock(newId(), VOICE, file = it.file, seconds = it.seconds) }
        return if (all.lastOrNull()?.isText == true) all else all + empty()
    }

    /**
     * Puts [made] in after the block [afterId] (at the end when there is none), with a fresh line below when they would
     * end the entry. An empty first line that would be left sitting above them is dropped.
     */
    fun insertAfter(blocks: List<JournalBlock>, afterId: String?, made: List<JournalBlock>): List<JournalBlock> {
        val index = blocks.indexOfFirst { it.id == afterId }
        val at = if (index < 0) blocks.size else index + 1
        val head = blocks.subList(0, at).let { h -> if (h.size == 1 && h[0].isText && h[0].kind == TEXT && h[0].text.isBlank()) emptyList() else h }
        val rest = blocks.subList(at, blocks.size)
        return head + made + rest.ifEmpty { listOf(empty()) }
    }

    /** Without the block [id]. There is always a line to write on. */
    fun remove(blocks: List<JournalBlock>, id: String): List<JournalBlock> {
        val next = blocks.filterNot { it.id == id }
        return if (next.any { it.isText }) next else next + empty()
    }

    /** A part of a transcript: when it starts and ends in the talk, and its words. */
    data class Spoken(val startMs: Long, val endMs: Long, val text: String)

    /** The parts of a transcript spoken in the minute or so before [positionMs], oldest first. */
    fun justSaid(parts: List<Spoken>, positionMs: Long, beforeMs: Long = 75_000, afterMs: Long = 8_000): List<Spoken> =
        parts.filter { it.text.isNotBlank() && it.endMs > positionMs - beforeMs && it.startMs < positionMs + afterMs }

    /** A transcript part as a block of words. */
    fun said(part: Spoken): JournalBlock = JournalBlock(newId(), SAID, at = part.startMs, words = part.text.trim().split(Regex("\\s+")))
}
