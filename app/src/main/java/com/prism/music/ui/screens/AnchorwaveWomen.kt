package com.prism.music.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.prism.music.data.anchorwave.WomenInSa
import com.prism.music.data.model.Song
import com.prism.music.data.podcast.RssShow
import com.prism.music.data.podcast.song
import com.prism.music.playback.QueueKind
import com.prism.music.playback.QueueSource
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.components.ErrorState
import com.prism.music.ui.components.LoadingState
import com.prism.music.ui.components.SectionHeader
import com.prism.music.ui.components.SongRow
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private fun page(name: String) = "aw-women/" + Uri.encode(name)
private val SOURCE = QueueSource(QueueKind.LIBRARY, "Women in SA")
private val ROSE = Color(0xFFC0479B)
private val BLUE = Color(0xFF3566C8)
private val GREEN = Color(0xFF2E8B57)
private val VIOLET = Color(0xFF6A4FD0)
private val AMBER = Color(0xFFB7791F)
private val SLATE = Color(0xFF546078)

private fun sameFeed(a: String, b: String) = a.substringAfter("://").trimEnd('/').equals(b.substringAfter("://").trimEnd('/'), true)

/** The two sets of recordings, as the songs the player knows, in the order of SA's page. */
@Composable
private fun recordings(): Pair<List<Song>, List<Song>> {
    val c = LocalContainer.current
    val shows by c.rssPodcasts.shows.collectAsState()
    fun of(feed: String): Pair<RssShow?, List<Song>> {
        val show = shows.firstOrNull { sameFeed(it.feedUrl, feed) }
        return show to show?.episodes.orEmpty().sortedByDescending { it.publishedAt ?: 0 }.map { it.song(show!!) }
    }
    val packet = remember(shows) { of(WomenInSa.PACKET_FEED) }
    val essay = remember(shows) { of(WomenInSa.ESSAY_FEED) }
    // A listener who removed the shows from Podcasts still gets them here.
    LaunchedEffect(packet.first == null, essay.first == null) {
        if (packet.first == null) runCatching { c.rssPodcasts.add(WomenInSa.PACKET_FEED) }
        if (essay.first == null) runCatching { c.rssPodcasts.add(WomenInSa.ESSAY_FEED) }
    }
    return packet.second to essay.second
}

/** The recording of a section, found by its file's name on sa.org. */
@Composable
private fun recordingOf(section: WomenInSa.Section): Song? {
    val c = LocalContainer.current
    val shows by c.rssPodcasts.shows.collectAsState()
    return remember(shows, section) {
        val show = shows.firstOrNull { sameFeed(it.feedUrl, WomenInSa.PACKET_FEED) } ?: return@remember null
        show.episodes.firstOrNull { it.audioUrl.endsWith(section.audioFile) }?.song(show)
    }
}

/** A row in Today's look: a coloured square with a mark (an icon, or a short text such as "20"), a title and a line under it. */
@Composable
private fun WomenRow(mark: Any, color: Color, title: String, detail: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).clickable(onClick = onClick).height(58.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(58.dp).background(color), contentAlignment = Alignment.Center) {
            if (mark is androidx.compose.ui.graphics.vector.ImageVector) Icon(mark, null, tint = Color.White, modifier = Modifier.size(24.dp)) else Text(mark.toString(), color = Color.White, fontSize = 20.sp)
        }
        Column(Modifier.padding(horizontal = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Header(title: String, sub: String? = null) {
    val nav = LocalNavigator.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        IconButton(onClick = { nav.back() }) { Icon(PrismIcons.ArrowBack, "Back") }
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp))
}

@Composable
private fun Credit(text: String = "From sa.org. © Sexaholics Anonymous Inc. Opening this connects your phone to sa.org, the same as visiting their website.") {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
}

/** Women in SA: the front page. */
@Composable
fun AnchorwaveWomenScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val current by c.player.currentSong.collectAsState()
    val (packet, essay) = recordings()
    val tiles = listOf(
        listOf(PrismIcons.PlayCircle, ROSE, "Welcome", "Introduction video", "video"),
        listOf("?", VIOLET, "Am I a sexaholic?", "Listen and read", "section:ami"),
        listOf("20", BLUE, "Twenty Questions", "Private, on this phone", "questions"),
        listOf(PrismIcons.Calendar, GREEN, "Meetings", "Mixed and women’s", "meetings"),
        listOf(PrismIcons.Sparkle, AMBER, "Finding a sponsor", "Listen and read", "section:sponsor"),
        listOf(PrismIcons.Note, SLATE, "Reading", "Brochures and scripts", "reading"),
        listOf(PrismIcons.Book, VIOLET, "Literature", "The books SA uses", "literature"),
        listOf(PrismIcons.Call, GREEN, "Contact SA", "Phone and email", "contact"),
    )
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
            item(key = "head") { Header("Women in SA", "Sexaholics Anonymous’ Welcome Packet for Women") }
            tiles.chunked(2).forEachIndexed { i, pair ->
                item(key = "tiles$i") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { t -> WomenRow(t[0], t[1] as Color, t[2] as String, t[3] as String, Modifier.weight(1f)) { nav.go(page(t[4] as String)) } }
                    }
                }
            }
            item(key = "h-packet") { SectionHeader("The Welcome Packet", strapline = "${packet.size} short recordings") }
            if (packet.isEmpty()) item(key = "wait") { Text("Getting the recordings…", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            itemsIndexed(packet, key = { _, s -> s.id }) { i, s -> SongRow(s, playing = current?.id == s.id, showAlbum = false) { c.player.playTapped(packet, i, SOURCE) } }
            item(key = "h-essay") { SectionHeader("Supporting Women in SA", strapline = "ESSAY magazine, August 2021 · ${essay.size} recordings") }
            itemsIndexed(essay, key = { _, s -> s.id }) { i, s -> SongRow(s, playing = current?.id == s.id, showAlbum = false) { c.player.playTapped(essay, i, SOURCE) } }
            item(key = "credit") { Credit("Everything here is Sexaholics Anonymous’ own, played and shown straight from sa.org; Anchorwave keeps no copy. Opening it connects your phone to sa.org, the same as visiting their website. © Sexaholics Anonymous Inc.") }
        }
    }
}

/** One of the pages behind the front page's tiles. */
@Composable
fun AnchorwaveWomenPage(name: String, bottomPadding: Dp) {
    val pad = PaddingValues(bottom = bottomPadding + 16.dp)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        when {
            name == "video" -> VideoPage(pad)
            name == "section:ami" -> TextPage("Am I a sexaholic?", "read:" + WomenInSa.amI.read, WomenInSa.amI, pad) { TwentyLink() }
            name == "section:sponsor" -> TextPage("Finding a sponsor", "sponsor", WomenInSa.sponsor, pad) { BrochureLink(2) }
            name == "questions" -> QuestionsPage(pad)
            name == "meetings" -> MeetingsPage(pad)
            name == "reading" -> ReadingPage(pad)
            name == "literature" -> LinksPage("Literature", "The books SA uses. Each opens the publisher’s own page in your browser.", WomenInSa.literature.map { Triple(PrismIcons.Book, it.title, it.url) }, pad)
            name == "contact" -> LinksPage(
                "Contact SA", "SA’s International Central Office. Monday to Friday, 8:00am to 4:00pm, US Central Time.",
                listOf(
                    Triple(PrismIcons.Call, "Call +1 615-370-6062", "tel:" + WomenInSa.PHONE), Triple(PrismIcons.Call, "Call toll-free 866-424-8777 (USA and Canada)", "tel:" + WomenInSa.TOLL_FREE),
                    Triple(PrismIcons.Mail, "Email " + WomenInSa.EMAIL, "mailto:" + WomenInSa.EMAIL), Triple(PrismIcons.Calendar, "Find a meeting on sa.org", WomenInSa.MEETINGS), Triple(PrismIcons.OpenInNew, "Open sa.org/women", WomenInSa.PAGE),
                ), pad,
            )
            name.startsWith("read:") -> {
                val section = WomenInSa.meetings.firstOrNull { it.read == name.removePrefix("read:") }
                TextPage(section?.title ?: "Read", name, section, pad) {}
            }
            name.startsWith("script:") -> TextPage(WomenInSa.scripts.getOrNull(name.removePrefix("script:").toIntOrNull() ?: -1)?.title ?: "Script", name, null, pad) {}
            name.startsWith("pdf:") -> PdfPage(name.removePrefix("pdf:").toIntOrNull() ?: 0, pad)
            else -> Header("Women in SA")
        }
    }
}

@Composable
private fun TwentyLink() {
    val nav = LocalNavigator.current
    WomenRow("20", BLUE, "Twenty Questions", "Test yourself, privately", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) { nav.go(page("questions")) }
}

@Composable
private fun BrochureLink(index: Int) {
    val nav = LocalNavigator.current
    val doc = WomenInSa.brochures[index]
    WomenRow(PrismIcons.Note, SLATE, doc.title, doc.kind, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) { nav.go(page("pdf:$index")) }
}

/** The words of a page from sa.org, with its recording on top when it has one. */
@Composable
private fun TextPage(title: String, what: String, section: WomenInSa.Section?, pad: PaddingValues, extra: @Composable () -> Unit) {
    val c = LocalContainer.current
    val current by c.player.currentSong.collectAsState()
    val song = section?.let { recordingOf(it) }
    var attempt by remember { mutableIntStateOf(0) }
    val blocks by produceState<Result<List<WomenInSa.Block>>?>(null, what, attempt) { value = null; value = runCatching { WomenInSa.text(c.http, what).ifEmpty { error("empty") } } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        item(key = "head") { Header(title) }
        if (song != null) item(key = "listen") { SongRow(song, playing = current?.id == song.id, showAlbum = false) { c.player.playTapped(listOf(song), 0, SOURCE) } }
        item(key = "extra") { extra() }
        val got = blocks
        when {
            got == null -> item(key = "wait") { LoadingState(Modifier.fillMaxWidth().padding(40.dp)) }
            got.isFailure -> item(key = "fail") { ErrorState("Could not get this page from sa.org. Check your connection.", Modifier.fillMaxWidth().padding(20.dp)) { attempt++ } }
            else -> {
                itemsIndexed(got.getOrThrow()) { _, b -> BlockView(b) }
                item(key = "credit") { Credit() }
            }
        }
    }
}

@Composable
private fun BlockView(b: WomenInSa.Block) {
    val scheme = MaterialTheme.colorScheme
    when (b.kind) {
        'h' -> Text(b.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp))
        'q' -> Text(
            b.text, style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(8.dp)).background(scheme.surfaceVariant.copy(alpha = 0.6f)).padding(12.dp),
        )
        'l' -> Row(Modifier.padding(start = 24.dp, end = 20.dp, top = 3.dp, bottom = 3.dp)) {
            Text("•  ", style = MaterialTheme.typography.bodyLarge)
            Text(b.text, style = MaterialTheme.typography.bodyLarge)
        }
        else -> Text(b.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
    }
}

@Composable
private fun QuestionsPage(pad: PaddingValues) {
    val c = LocalContainer.current
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var answers by remember { mutableStateOf(WomenInSa.answers(context)) }
    val blocks by produceState<Result<List<WomenInSa.Block>>?>(null, attempt) { value = null; value = runCatching { WomenInSa.text(c.http, "questions").ifEmpty { error("empty") } } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        item(key = "head") { Header("Twenty Questions", "Test yourself. Your answers stay on this phone and are never sent anywhere.") }
        val got = blocks
        when {
            got == null -> item(key = "wait") { LoadingState(Modifier.fillMaxWidth().padding(40.dp)) }
            got.isFailure -> item(key = "fail") { ErrorState("Could not get the questions from sa.org. Check your connection.", Modifier.fillMaxWidth().padding(20.dp)) { attempt++ } }
            else -> {
                itemsIndexed(got.getOrThrow()) { i, q ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text("${i + 1}. ${q.text}", style = MaterialTheme.typography.bodyLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(true to "Yes", false to "No").forEach { (v, label) ->
                                FilterChip(selected = answers[i] == v, onClick = { WomenInSa.answer(context, i, if (answers[i] == v) null else v); answers = WomenInSa.answers(context) }, label = { Text(label) })
                            }
                        }
                    }
                }
                item(key = "sum") {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (answers.isNotEmpty()) Text("Yes to ${answers.count { it.value }} of ${answers.size} answered.", style = MaterialTheme.typography.titleSmall)
                        FilledTonalButton(onClick = { WomenInSa.clear(context); answers = emptyMap() }, modifier = Modifier.fillMaxWidth()) { Text("Clear my answers") }
                    }
                }
                item(key = "credit") { Credit("SA Literature © 1982, 1984, 1989, 2001. Shown from sa.org.") }
            }
        }
    }
}

@Composable
private fun MeetingsPage(pad: PaddingValues) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val current by c.player.currentSong.collectAsState()
    val songs = WomenInSa.meetings.map { it to recordingOf(it) }
    val list = songs.mapNotNull { it.second }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        item(key = "head") { Header("Meetings", "Mixed meetings and women’s meetings: what SA says about each.") }
        songs.forEach { (section, song) ->
            item(key = "s-" + section.audioFile) {
                Column {
                    if (song != null) SongRow(song, playing = current?.id == song.id, showAlbum = false) { c.player.playTapped(list, list.indexOf(song), SOURCE) }
                    if (section.read != null) Row(
                        Modifier.padding(start = 12.dp).clip(RoundedCornerShape(8.dp)).clickable { nav.go(page("read:" + section.read)) }.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("Read along", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Icon(PrismIcons.ArrowForward, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        item(key = "go") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { WomenInSa.openMeetingsOnWomen = true; nav.go("aw-meetings") }, modifier = Modifier.fillMaxWidth()) { Text("Find a women’s meeting") }
                FilledTonalButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(WomenInSa.MEETINGS))) } }, modifier = Modifier.fillMaxWidth()) { Text("Find a meeting near you on sa.org") }
            }
        }
        item(key = "credit") { Credit() }
    }
}

@Composable
private fun ReadingPage(pad: PaddingValues) {
    val nav = LocalNavigator.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        item(key = "head") { Header("Reading", "Each one opens here, inside the app.") }
        item(key = "h1") { SectionHeader("Brochures") }
        itemsIndexed(WomenInSa.brochures) { i, d -> WomenRow(PrismIcons.Note, SLATE, d.title, d.kind, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) { nav.go(page("pdf:$i")) } }
        item(key = "h2") { SectionHeader("Scripts of the recordings") }
        itemsIndexed(WomenInSa.scripts) { i, d -> WomenRow(PrismIcons.Note, VIOLET, d.title, d.kind, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) { nav.go(page("script:$i")) } }
        item(key = "credit") { Credit("From sa.org. © Sexaholics Anonymous Inc. Brochures come from sa.org; the scripts are Google documents SA links to, so opening one connects your phone to Google.") }
    }
}

@Composable
private fun LinksPage(title: String, sub: String, links: List<Triple<androidx.compose.ui.graphics.vector.ImageVector, String, String>>, pad: PaddingValues) {
    val context = LocalContext.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        item(key = "head") { Header(title, sub) }
        itemsIndexed(links) { _, (mark, label, url) ->
            WomenRow(mark, GREEN, label, if (url.startsWith("http")) Uri.parse(url).host.orEmpty() else "", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                val action = if (url.startsWith("tel:")) Intent.ACTION_DIAL else if (url.startsWith("mailto:")) Intent.ACTION_SENDTO else Intent.ACTION_VIEW
                runCatching { context.startActivity(Intent(action, Uri.parse(url))) }
            }
        }
    }
}

/** A brochure from sa.org. */
@Composable
private fun PdfPage(index: Int, pad: PaddingValues) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val doc = WomenInSa.brochures.getOrNull(index) ?: return
    PdfPages(doc.title, doc.kind, "women-$index", "Could not get this from sa.org. Check your connection.", pad, { Credit() }) { WomenInSa.pdf(context, c.http, index) }
}

/** A talk's handout: the PDF kept beside the recording. */
@Composable
fun AnchorwaveHandoutScreen(id: String, bottomPadding: Dp) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val handout = remember(id) { com.prism.music.data.anchorwave.AwHandouts.find(id) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PdfPages(handout?.title ?: "Handout", "Handout for this talk", "handout-$id", "Could not get the handout. Check your connection.", PaddingValues(bottom = bottomPadding + 16.dp), {}) {
            com.prism.music.data.anchorwave.AwHandouts.file(context, c.http, id)
        }
    }
}

/** A PDF, drawn page by page with Android's own reader. [file] fetches it (or finds it already fetched). */
@Composable
private fun PdfPages(title: String, sub: String, key: String, failed: String, pad: PaddingValues, credit: @Composable () -> Unit, file: suspend () -> java.io.File) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    val lock = remember { Mutex() }
    val opened by produceState<Result<PdfRenderer>?>(null, key, attempt) {
        value = null
        value = runCatching { val f = file(); withContext(Dispatchers.IO) { PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)) } }
    }
    DisposableEffect(opened) { val r = opened?.getOrNull(); onDispose { runCatching { r?.close() } } }
    val width = remember { context.resources.displayMetrics.widthPixels.coerceIn(720, 1440) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        item(key = "head") { Header(title, sub) }
        val got = opened
        when {
            got == null -> item(key = "wait") { LoadingState(Modifier.fillMaxWidth().padding(40.dp)) }
            got.isFailure -> item(key = "fail") { ErrorState(failed, Modifier.fillMaxWidth().padding(20.dp)) { attempt++ } }
            else -> {
                val pdf = got.getOrThrow()
                items(pdf.pageCount, key = { it }) { n ->
                    val bitmap by produceState<Bitmap?>(null, pdf, n) {
                        value = withContext(Dispatchers.IO) {
                            lock.withLock {
                                runCatching {
                                    pdf.openPage(n).use { p ->
                                        val h = (width.toLong() * p.height / p.width).toInt().coerceIn(1, 4096)
                                        Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                                    }
                                }.getOrNull()
                            }
                        }
                    }
                    val b = bitmap
                    if (b == null) Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).aspectRatio(0.77f).background(Color.White))
                    else Image(b.asImageBitmap(), "Page ${n + 1} of $title", Modifier.fillMaxWidth().padding(vertical = 4.dp), contentScale = ContentScale.FillWidth)
                }
                item(key = "credit") { credit() }
            }
        }
    }
}

/** SA's introduction video, in Vimeo's own player. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun VideoPage(pad: PaddingValues) {
    val context = LocalContext.current
    val web = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.setSupportMultipleWindows(false)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            webChromeClient = WebChromeClient()
            setBackgroundColor(android.graphics.Color.BLACK)
            val html = "<html><body style='margin:0;background:#000'><iframe src='https://player.vimeo.com/video/${WomenInSa.VIMEO_ID}?badge=0&autopause=0&playsinline=1&dnt=1' allow='autoplay; fullscreen; picture-in-picture' referrerpolicy='strict-origin-when-cross-origin' style='position:absolute;inset:0;width:100%;height:100%;border:0'></iframe></body></html>"
            loadDataWithBaseURL("https://anchorwave.app", html, "text/html", "utf-8", null)
        }
    }
    DisposableEffect(web) {
        onDispose {
            web.stopLoading(); web.loadUrl("about:blank")
            (web.parent as? android.view.ViewGroup)?.removeView(web)
            web.destroy()
        }
    }
    Column(Modifier.fillMaxSize().padding(pad)) {
        Header("Welcome to our community", "Watch this introduction to learn about SA’s program.")
        AndroidView(factory = { web }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        FilledTonalButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(WomenInSa.PAGE))) } }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) { Text("If it does not play, watch it on sa.org") }
        Credit("SA’s video is kept on Vimeo, so playing it connects your phone to Vimeo. Anchorwave asks Vimeo not to track (“do not track” is on) and accepts no cookies from it.")
    }
}
