package com.prism.music.data.anchorwave

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * "Women in SA": everything on Sexaholics Anonymous' Welcome Packet for Women (sa.org/women), inside the app. Nothing of
 * SA's is kept in the app or on Anchorwave's server: recordings play from sa.org, and the words, brochures and scripts are
 * fetched from sa.org (or the Google document SA links to) when a page is opened. Only the map of what is where lives here.
 */
object WomenInSa {
    const val PAGE = "https://www.sa.org/women/"
    const val PACKET_FEED = "https://anchorwave.app/feeds/sa-women-packet.xml"
    const val ESSAY_FEED = "https://anchorwave.app/feeds/sa-women-essay.xml"
    const val VIMEO_ID = "1176959780"
    const val MEETINGS = "https://www.sa.org/meetings/"
    const val EMAIL = "saico@sa.org"
    const val PHONE = "+16153706062"
    const val TOLL_FREE = "+18664248777"

    /** A recording of the packet, and the page on sa.org with its words (if it has one). */
    class Section(val title: String, val audioFile: String, val read: String?)

    val amI = Section("Am I a Sexaholic?", "Am-I-a-Sexaholic-v2.mp3", "am-i-a-sexaholic")
    val meetings = listOf(
        Section("The Vital Importance of Mixed Meetings", "The-Vital-Importance-of-Mixed-Meetings-v3.mp3", "vital-importance-of-mixed-meetings"),
        Section("Practicing Healthy Interactions", "PRACTICING-HEALTHY-INTERACTIONS-AUDIO.mp3", "practicing-healthy-interactions"),
        Section("The Role of Women’s Meetings", "The-Role-of-Womens-Meetings-v2.mp3", "role-of-womens-meetings"),
        Section("Mixed Meetings", "Mixed-Meetings-From-SA-Book-Shawn.mp3", "mixed-meetings"),
        Section("SA Meeting Participation Statement", "sa-meeting-participating-statement.mp3", null),
    )
    val sponsor = Section("Finding a Sponsor", "Looking-for-a-Sponsor-a-Temporary-Sponsor-and-Women-in-Recovery.mp3", null)

    class Doc(val title: String, val kind: String, val url: String)

    val brochures = listOf(
        Doc("SA is for Women", "Brochure", "https://www.sa.org/w/wp-content/uploads/WomenPamphlet.pdf"),
        Doc("Why Stop Lusting?", "Brochure", "https://www.sa.org/w/wp-content/uploads/whystop.pdf"),
        Doc("SA Sponsorship", "Pamphlet", "https://www.sa.org/w/wp-content/uploads/sponsorship.pdf"),
        Doc("Take the Steps", "Brochure", "https://www.sa.org/w/wp-content/uploads/WhyWorkingTheStepsPamphlet.pdf"),
        Doc("Women’s Welcome Packet", "Printable brochure", "https://www.sa.org/?sdm_process_download=1&download_id=10891"),
        Doc("ESSAY: Supporting Women in SA", "Magazine, August 2021", "https://essay.sa.org/wp-content/uploads/2021.3-August-Essay-single-page-view.pdf"),
    )

    /** The printable scripts of the recordings: Google documents SA links to. */
    val scripts = listOf(
        Doc("Am I a Sexaholic?", "Script", "1vvykXlY4RYsPSj2bVMF_xmgtK7qq5y71"),
        Doc("The Vital Importance of Mixed Meetings", "Script", "18x3uyZfv5V2x7SGSnOtlx_rC_QPfwyKYpWV7nBTC32U"),
        Doc("Practicing Healthy Interactions", "Script", "1j8RRxzwbBzOlVcZOwI-dkm25jd6FCoCmenmTDmU9OG0"),
        Doc("The Role of Women’s Meetings", "Script", "1AxdCjTAfHN_EzfekBglxi9UEnHKIZ0TDrvL8OlhjToc"),
        Doc("How to Find a Sponsor, a Temporary Sponsor, and Other Women in Recovery", "Script", "1N_V-eXvj21rh6GvpI3eUR6Jna4F1clstIHCChywnb7k"),
    )

    class Book(val title: String, val url: String)

    val literature = listOf(
        Book("Sexaholics Anonymous", "https://store.sa.org/product/sexaholics-anonymous-white-book/"),
        Book("Alcoholics Anonymous", "https://www.aa.org/the-big-book"),
        Book("Step Into Action", "https://store.sa.org/product/step-into-action/"),
        Book("Twelve Steps and Twelve Traditions", "https://www.aa.org/twelve-steps-and-twelve-traditions"),
    )

    /** A piece of a page: 'h' a heading, 'p' a paragraph, 'q' a quotation, 'l' a list item. */
    class Block(val kind: Char, val text: String)

    private val BLOCK = Regex("<(h[1-4]|p|li|blockquote|div class=\"wwp-quote\")[^>]*>(.*?)</(?:h[1-4]|p|li|blockquote|div)>", RegexOption.DOT_MATCHES_ALL)

    private fun blocks(html: String, from: String, to: String): List<Block> {
        val a = html.indexOf(from).takeIf { it >= 0 } ?: return emptyList()
        val b = html.indexOf(to, a).takeIf { it > a } ?: html.length
        return BLOCK.findAll(html.substring(a, b)).mapNotNull { m ->
            val text = android.text.Html.fromHtml(m.groupValues[2], android.text.Html.FROM_HTML_MODE_COMPACT).toString().replace(Regex("\\s+"), " ").trim()
            val tag = m.groupValues[1]
            if (text.isEmpty()) null else Block(if (tag.startsWith("h")) 'h' else if (tag == "p") 'p' else if (tag == "li") 'l' else 'q', text)
        }.toList()
    }

    private fun get(http: OkHttpClient, url: String): String =
        http.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android) Anchorwave").build()).execute().use {
            if (!it.isSuccessful) error("sa.org answered ${it.code}")
            it.body?.string().orEmpty()
        }

    /** The words of one of the packet's pages, from sa.org. [what] is "questions", "sponsor", "read:<page>" or "script:<n>". */
    suspend fun text(http: OkHttpClient, what: String): List<Block> = withContext(Dispatchers.IO) {
        when {
            what == "questions" -> blocks(get(http, PAGE), "class=\"ami-modal-list\"", "</ol>")
            what == "sponsor" -> blocks(get(http, PAGE), "class=\"sponsor-content-cards\"", "Fellowship Literature")
            what.startsWith("read:") -> blocks(get(http, PAGE + what.removePrefix("read:") + "/"), "class=\"wwp-page\"", "wwp-hope-section").drop(1)
            what.startsWith("script:") -> {
                val doc = scripts.getOrNull(what.removePrefix("script:").toIntOrNull() ?: -1) ?: return@withContext emptyList()
                get(http, "https://docs.google.com/document/d/${doc.url}/export?format=txt").removePrefix("﻿").split(Regex("\\r?\\n"))
                    .map { it.trim() }.filter { it.isNotEmpty() }.drop(1).map { Block(if (it.length < 70 && !it.endsWith(".") && !it.endsWith(",")) 'h' else 'p', it) }
            }
            else -> emptyList()
        }
    }

    /** A brochure, fetched from sa.org into the cache (kept there until Android clears it). */
    suspend fun pdf(c: Context, http: OkHttpClient, index: Int): File = withContext(Dispatchers.IO) {
        val doc = brochures[index]
        val file = File(File(c.cacheDir, "women").apply { mkdirs() }, "brochure-$index.pdf")
        if (file.length() > 1000) return@withContext file
        val part = File(file.path + ".part")
        http.newCall(Request.Builder().url(doc.url).header("User-Agent", "Mozilla/5.0 (Android) Anchorwave").build()).execute().use { r ->
            if (!r.isSuccessful) error("sa.org answered ${r.code}")
            part.outputStream().use { out -> r.body!!.byteStream().copyTo(out) }
        }
        if (part.inputStream().use { s -> ByteArray(4).also { s.read(it) }.decodeToString() } != "%PDF") { part.delete(); error("That was not a brochure") }
        part.renameTo(file)
        file
    }

    // Twenty Questions: the answers stay on this phone.
    private fun prefs(c: Context) = c.getSharedPreferences("anchorwave_women", Context.MODE_PRIVATE)
    fun answers(c: Context): Map<Int, Boolean> = prefs(c).all.mapNotNull { (k, v) -> (k.removePrefix("q").toIntOrNull() ?: return@mapNotNull null) to (v as? Boolean ?: return@mapNotNull null) }.toMap()
    fun answer(c: Context, n: Int, yes: Boolean?) = prefs(c).edit().apply { if (yes == null) remove("q$n") else putBoolean("q$n", yes) }.apply()
    fun clear(c: Context) = prefs(c).edit().clear().apply()

    /** Set before opening Meetings so it starts on the women's filter. Read once. */
    @Volatile var openMeetingsOnWomen = false
}
