package com.prism.music

import com.prism.music.data.anchorwave.JournalBlock
import com.prism.music.data.anchorwave.JournalBlocks
import com.prism.music.data.anchorwave.JournalBlocks.BOLD
import com.prism.music.data.anchorwave.JournalBlocks.ITALIC
import com.prism.music.data.anchorwave.JournalBlocks.MARK
import com.prism.music.data.anchorwave.JournalSpan
import com.prism.music.data.anchorwave.JournalVoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The journal's writing styles: looks that follow the text, lines that split and join, and the plain-text mirror. */
class JournalBlocksTest {
    private fun line(text: String, vararg spans: JournalSpan, kind: String = JournalBlocks.TEXT) = JournalBlock("a", kind, text, spans = spans.toList())

    @Test fun `a look goes on a range and comes off when the whole range has it`() {
        val bold = JournalBlocks.toggleLook(line("hello world"), 0, 5, BOLD)
        assertEquals(listOf(JournalSpan(0, 5, bold = true)), bold.spans)
        assertTrue(JournalBlocks.hasLook(bold, 0, 5, BOLD))
        assertFalse(JournalBlocks.hasLook(bold, 0, 6, BOLD))
        // Part of it bold: the rest becomes bold too, rather than the look coming off.
        assertEquals(listOf(JournalSpan(0, 11, bold = true)), JournalBlocks.toggleLook(bold, 0, 11, BOLD).spans)
        assertEquals(emptyList<JournalSpan>(), JournalBlocks.toggleLook(bold, 5, 0, BOLD).spans)
    }

    @Test fun `looks overlap and are kept as separate runs`() {
        val b = JournalBlocks.toggleLook(JournalBlocks.toggleLook(line("hello world"), 0, 8, BOLD), 6, 11, MARK)
        assertEquals(
            listOf(JournalSpan(0, 6, bold = true), JournalSpan(6, 8, bold = true, mark = true), JournalSpan(8, 11, mark = true)),
            b.spans,
        )
    }

    @Test fun `typing before a look moves it along`() {
        val b = JournalBlocks.retext(line("hello world", JournalSpan(6, 11, bold = true)), "oh hello world")
        assertEquals(listOf(JournalSpan(9, 14, bold = true)), b.spans)
    }

    @Test fun `typing straight after bold words is bold too`() {
        val b = JournalBlocks.retext(line("hello world", JournalSpan(0, 5, bold = true)), "hellos world")
        assertEquals(listOf(JournalSpan(0, 6, bold = true)), b.spans)
    }

    @Test fun `deleting inside a look shortens it and deleting all of it removes it`() {
        val b = line("hello world", JournalSpan(6, 11, italic = true))
        assertEquals(listOf(JournalSpan(6, 9, italic = true)), JournalBlocks.retext(b, "hello wod").spans)
        assertEquals(emptyList<JournalSpan>(), JournalBlocks.retext(b, "hello ").spans)
        assertEquals(emptyList<JournalSpan>(), JournalBlocks.retext(b, "").spans)
    }

    @Test fun `looks chosen on an empty line are given to what is typed next`() {
        val b = JournalBlocks.retext(line(""), "Hi", like = BOLD or ITALIC)
        assertEquals(listOf(JournalSpan(0, 2, bold = true, italic = true)), b.spans)
    }

    @Test fun `enter splits a line and its looks`() {
        val (first, second) = JournalBlocks.split(line("hello world", JournalSpan(3, 8, bold = true)), 5)
        assertEquals("hello", first.text); assertEquals(" world", second.text)
        assertEquals(listOf(JournalSpan(3, 5, bold = true)), first.spans)
        assertEquals(listOf(JournalSpan(0, 3, bold = true)), second.spans)
        assertEquals("a", first.id); assertTrue(second.id != "a")
    }

    @Test fun `a bullet or tick-box carries on and other kinds go back to plain`() {
        assertEquals(JournalBlocks.BULLET, JournalBlocks.split(line("one", kind = JournalBlocks.BULLET), 3).second.kind)
        val ticked = line("one", kind = JournalBlocks.CHECK).copy(done = true)
        val next = JournalBlocks.split(ticked, 3).second
        assertEquals(JournalBlocks.CHECK, next.kind); assertFalse(next.done)
        assertEquals(JournalBlocks.TEXT, JournalBlocks.split(line("Title", kind = JournalBlocks.HEADING), 5).second.kind)
        assertEquals(JournalBlocks.TEXT, JournalBlocks.split(line("Said", kind = JournalBlocks.QUOTE), 2).second.kind)
    }

    @Test fun `backspace joins a line to the one above with both their looks`() {
        val above = line("hello ", JournalSpan(0, 5, bold = true), kind = JournalBlocks.BULLET)
        val below = JournalBlock("b", JournalBlocks.TEXT, "world", spans = listOf(JournalSpan(0, 5, mark = true)))
        val joined = JournalBlocks.merge(above, below)
        assertEquals("hello world", joined.text); assertEquals("a", joined.id); assertEquals(JournalBlocks.BULLET, joined.kind)
        assertEquals(listOf(JournalSpan(0, 5, bold = true), JournalSpan(6, 11, mark = true)), joined.spans)
    }

    @Test fun `a kind toggles on and back to plain`() {
        val quote = JournalBlocks.toggleKind(line("x"), JournalBlocks.QUOTE)
        assertEquals(JournalBlocks.QUOTE, quote.kind)
        assertEquals(JournalBlocks.TEXT, JournalBlocks.toggleKind(quote, JournalBlocks.QUOTE).kind)
        assertEquals(JournalBlocks.HEADING, JournalBlocks.toggleKind(quote, JournalBlocks.HEADING).kind)
    }

    @Test fun `the mirror is the written lines only`() {
        val blocks = listOf(
            JournalBlock("1", JournalBlocks.HEADING, "Morning"), JournalBlock("2", JournalBlocks.PHOTO, file = "p.jpg"),
            JournalBlock("3", JournalBlocks.CHECK, "Call Sam", done = true), JournalBlock("4", JournalBlocks.SAID, words = listOf("one", "day")),
            JournalBlock("5", JournalBlocks.VOICE, file = "v.m4a", seconds = 12), JournalBlock("6", JournalBlocks.TEXT, ""),
        )
        assertEquals("Morning\nCall Sam\n", JournalBlocks.mirror(blocks))
        assertEquals(listOf("p.jpg"), JournalBlocks.photos(blocks))
        assertEquals(listOf(JournalVoice("v.m4a", 12)), JournalBlocks.voices(blocks))
        assertTrue(JournalBlocks.hasSaid(blocks))
    }

    @Test fun `an older entry opens as a line per line with its files after`() {
        val blocks = JournalBlocks.open("one\n\ntwo", emptyList(), listOf("p.jpg"), listOf(JournalVoice("v.m4a", 3)))
        assertEquals(listOf("text", "text", "text", "photo", "voice", "text"), blocks.map { it.kind })
        assertEquals(listOf("one", "", "two"), blocks.take(3).map { it.text })
        assertEquals(1, JournalBlocks.open("", emptyList(), emptyList(), emptyList()).size)
    }

    @Test fun `blocks are kept when they still say what the text says and the text wins when they do not`() {
        val kept = listOf(JournalBlock("1", JournalBlocks.BULLET, "one"), JournalBlock("2", JournalBlocks.PHOTO, file = "p.jpg"), JournalBlock("3", JournalBlocks.TEXT, "two"))
        assertEquals(kept, JournalBlocks.open("one\ntwo", kept, listOf("p.jpg"), emptyList()))
        // The player's quick note changed the text since.
        val reopened = JournalBlocks.open("one\ntwo\nthree", kept, listOf("p.jpg"), emptyList())
        assertEquals(listOf("one", "two", "three"), reopened.filter { it.isText && it.text.isNotEmpty() }.map { it.text })
        assertTrue(reopened.all { it.kind != JournalBlocks.BULLET })
        assertEquals(1, reopened.count { it.kind == JournalBlocks.PHOTO })
    }

    @Test fun `new things go after the line being written with a line to carry on below`() {
        val blocks = listOf(JournalBlock("1", text = "one"), JournalBlock("2", text = "two"))
        val photo = JournalBlock("p", JournalBlocks.PHOTO, file = "p.jpg")
        assertEquals(listOf("1", "p", "2"), JournalBlocks.insertAfter(blocks, "1", listOf(photo)).map { it.id })
        val atEnd = JournalBlocks.insertAfter(blocks, "2", listOf(photo))
        assertEquals(4, atEnd.size); assertTrue(atEnd.last().isText && atEnd.last().text.isEmpty())
        // An empty first line is not left above it.
        val fresh = JournalBlocks.insertAfter(listOf(JournalBlock("1")), "1", listOf(photo))
        assertEquals(listOf("photo", "text"), fresh.map { it.kind })
        assertTrue(JournalBlocks.remove(listOf(photo), "p").single().isText)
    }

    @Test fun `words from the transcript are chosen from just before the moment and can be highlighted`() {
        val parts = listOf(
            JournalBlocks.Spoken(0, 20_000, "long before"), JournalBlocks.Spoken(700_000, 712_000, "one day at a time"),
            JournalBlocks.Spoken(750_000, 756_000, "just now"), JournalBlocks.Spoken(800_000, 805_000, "later"),
        )
        assertEquals(listOf("one day at a time", "just now"), JournalBlocks.justSaid(parts, 754_000).map { it.text })
        val said = JournalBlocks.said(parts[1])
        assertEquals(700_000L, said.at); assertEquals(listOf("one", "day", "at", "a", "time"), said.words)
        val marked = JournalBlocks.toggleWord(JournalBlocks.toggleWord(said, 3), 1)
        assertEquals(listOf(1, 3), marked.marked)
        assertEquals(listOf(3), JournalBlocks.toggleWord(marked, 1).marked)
    }

    @Test fun `a highlight remembers its colour and another colour recolours it`() {
        val yellow = JournalBlocks.toggleLook(line("hello world"), 0, 5, MARK)
        assertEquals(listOf(JournalSpan(0, 5, mark = true, color = 0)), yellow.spans)
        val pink = JournalBlocks.toggleLook(yellow, 0, 5, MARK, color = 2)
        assertEquals(listOf(JournalSpan(0, 5, mark = true, color = 2)), pink.spans)
        assertTrue(JournalBlocks.hasLook(pink, 0, 5, MARK)); assertTrue(JournalBlocks.hasLook(pink, 0, 5, MARK, 2)); assertFalse(JournalBlocks.hasLook(pink, 0, 5, MARK, 0))
        // The same colour again clears it.
        assertEquals(emptyList<JournalSpan>(), JournalBlocks.toggleLook(pink, 0, 5, MARK, color = 2).spans)
    }

    @Test fun `neighbouring highlights join only when the colour is the same`() {
        val two = JournalBlocks.toggleLook(JournalBlocks.toggleLook(line("hello world"), 0, 5, MARK, 0), 5, 11, MARK, 1)
        assertEquals(listOf(JournalSpan(0, 5, mark = true, color = 0), JournalSpan(5, 11, mark = true, color = 1)), two.spans)
        val one = JournalBlocks.toggleLook(two, 0, 5, MARK, 1)
        assertEquals(listOf(JournalSpan(0, 11, mark = true, color = 1)), one.spans)
        // Part yellow, part green: green over all of it makes it all green rather than clearing it.
        assertEquals(listOf(JournalSpan(0, 11, mark = true, color = 1)), JournalBlocks.toggleLook(two, 0, 11, MARK, 1).spans)
    }

    @Test fun `a highlight keeps its colour through typing, bold, splitting and joining`() {
        val b = JournalBlocks.toggleLook(line("hello world"), 6, 11, MARK, 3)
        assertEquals(listOf(JournalSpan(9, 15, mark = true, color = 3)), JournalBlocks.retext(JournalBlocks.retext(b, "oh hello world"), "oh hello worlds").spans)
        assertEquals(listOf(JournalSpan(6, 11, bold = true, mark = true, color = 3)), JournalBlocks.toggleLook(b, 6, 11, BOLD).spans)
        // Bold coming off leaves no colour behind on unmarked words.
        val plain = JournalBlocks.toggleLook(JournalBlocks.toggleLook(line("abc"), 0, 3, BOLD), 0, 3, BOLD)
        assertEquals(emptyList<JournalSpan>(), plain.spans)
        val (first, second) = JournalBlocks.split(b, 8)
        assertEquals(listOf(JournalSpan(6, 8, mark = true, color = 3)), first.spans)
        assertEquals(listOf(JournalSpan(0, 3, mark = true, color = 3)), second.spans)
        assertEquals(b.spans, JournalBlocks.merge(first, second).spans)
        assertEquals(listOf(JournalSpan(0, 2, mark = true, color = 4)), JournalBlocks.retext(line(""), "Hi", like = JournalBlocks.look(MARK, 4)).spans)
    }

    @Test fun `spans saved before colours are yellow`() {
        val old = line("hello", JournalSpan(0, 5, mark = true))
        assertTrue(JournalBlocks.hasLook(old, 0, 5, MARK, 0))
        assertEquals(0, JournalBlocks.runs(old).single().let { JournalBlocks.colorOf(it.mask) })
    }

    @Test fun `transcript words take the highlighter in use`() {
        val said = JournalBlock("s", JournalBlocks.SAID, words = listOf("one", "day", "at", "a", "time"), marked = listOf(1))
        assertEquals(0, JournalBlocks.wordColor(said, 1)); assertEquals(null, JournalBlocks.wordColor(said, 0))
        val more = JournalBlocks.toggleWord(said, 4, 2)
        assertEquals(listOf(1, 4), more.marked); assertEquals(listOf(0, 2), more.markedColors)
        val recoloured = JournalBlocks.toggleWord(more, 1, 3)
        assertEquals(listOf(1, 4), recoloured.marked); assertEquals(listOf(3, 2), recoloured.markedColors)
        val cleared = JournalBlocks.toggleWord(recoloured, 1, 3)
        assertEquals(listOf(4), cleared.marked); assertEquals(listOf(2), cleared.markedColors)
    }
}
