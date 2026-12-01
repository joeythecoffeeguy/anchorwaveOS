package com.prism.music.ui.screens

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.music.data.anchorwave.AnchorwaveTalks
import com.prism.music.data.anchorwave.Topic
import com.prism.music.data.anchorwave.Topics
import com.prism.music.data.model.Song
import com.prism.music.playback.QueueKind
import com.prism.music.playback.QueueSource
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.components.SongRow
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons

private val SpeakerColours = listOf(Color(0xFF6A4FC7), Color(0xFF3E7BD6), Color(0xFFB5530A), Color(0xFFC75A7A), Color(0xFF5B6770), Color(0xFF8E55C8))

private fun recents(c: Context): List<String> = c.getSharedPreferences("anchorwave_search", Context.MODE_PRIVATE).getString("recent", "")?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
private fun saveRecents(c: Context, list: List<String>) { c.getSharedPreferences("anchorwave_search", Context.MODE_PRIVATE).edit().putString("recent", list.take(8).joinToString("\n")).apply() }

/** A striped, coloured tile for a topic (the same colours as the iPhone app). */
@Composable
fun TopicTile(topic: Topic, modifier: Modifier = Modifier, count: Int? = null, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(Color(topic.c1), Color(topic.c2)))).clickable(onClick = onClick)) {
        Canvas(Modifier.matchParentSize()) {
            val step = 10.dp.toPx()
            var x = -size.height
            while (x < size.width) {
                drawLine(Color.White.copy(alpha = 0.12f), Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = 2.dp.toPx())
                x += step
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(topic.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp, maxLines = 2)
            if (count != null) Text("$count talks", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
        }
    }
}

@Composable
private fun SectionHeader(title: String, onMore: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (onMore != null) Modifier.clickable(onClick = onMore) else Modifier).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        if (onMore != null) Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SpeakerCircle(name: String, count: Int, onClick: () -> Unit) {
    Column(Modifier.width(84.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).background(SpeakerColours[(name.hashCode() and 0x7fffffff) % SpeakerColours.size], CircleShape), contentAlignment = Alignment.Center) {
            Text(AnchorwaveTalks.initialsOf(name), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(name, style = MaterialTheme.typography.bodySmall, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
        Text("$count talks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TopicsRow(topics: List<Pair<Topic, Int>>, onTopic: (Topic) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(topics.size) { i -> TopicTile(topics[i].first, Modifier.width(150.dp).height(84.dp), onClick = { onTopic(topics[i].first) }) }
    }
}

/** A row of topic tiles for Listen (SA and AA are left out there, as on the iPhone). */
@Composable
fun TopicsStrip() {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val entries by c.anchorwave.entries.collectAsState()
    val topics = remember(entries) { Topics.withTalks(entries).filter { it.first.id != "sa" && it.first.id != "aa" } }
    if (topics.isEmpty()) return
    Column(Modifier.padding(top = 4.dp)) {
        SectionHeader("Topics") { nav.go("aw-topics") }
        TopicsRow(topics) { nav.go("aw-topic/${it.id}") }
        Spacer(Modifier.height(8.dp))
    }
}

/** Search: recent searches, speakers and topics to start from, and sorted results as you type. */
@Composable
fun AnchorwaveSearchScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val songs by c.anchorwave.songs.collectAsState()
    val entries by c.anchorwave.entries.collectAsState()
    val current by c.player.currentSong.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var chip by rememberSaveable { mutableStateOf(0) }
    var recent by remember { mutableStateOf(recents(context)) }
    val words = remember(query) { query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() } }
    val topics = remember(entries) { Topics.withTalks(entries) }
    val speakers = remember(songs) {
        songs.mapNotNull { s -> s.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() } }.groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key to it.value }
    }
    val found = remember(songs, words) {
        if (words.isEmpty()) songs
        else songs.filter { s ->
            val hay = (s.title + " " + s.artistText + " " + (s.album?.title ?: "")).lowercase()
            words.all { it in hay }
        }
    }
    val topicHits = remember(topics, words) { topics.filter { (t, _) -> words.isNotEmpty() && words.all { it in t.title.lowercase() } } }
    val speakerHits = remember(speakers, words) { speakers.filter { (n, _) -> words.isNotEmpty() && words.all { it in n.lowercase() } } }
    val source = QueueSource(QueueKind.LIBRARY, "Search")
    fun saveRecent(q: String) { if (q.isNotBlank()) { recent = (listOf(q.trim()) + recent.filter { !it.equals(q.trim(), true) }).take(8); saveRecents(context, recent) } }
    fun playFound(i: Int) { saveRecent(query); c.player.playTapped(found, i, source) }
    fun openTopic(t: Topic) { saveRecent(query); nav.go("aw-topic/${t.id}") }
    fun songsBy(name: String) = songs.filter { it.artists.firstOrNull()?.name == name }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text("Search", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light, modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it; if (it.isBlank()) chip = 0 },
            singleLine = true,
            placeholder = { Text("Speaker, title, topic or year") },
            trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { query = ""; chip = 0 }) { Text("✕") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { saveRecent(query) }),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (words.isEmpty()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
                if (recent.isNotEmpty()) item {
                    SectionHeader("Recent searches")
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recent.size) { i -> FilterChip(selected = false, onClick = { query = recent[i] }, label = { Text(recent[i]) }) }
                    }
                    TextButton(onClick = { recent = emptyList(); saveRecents(context, emptyList()) }, modifier = Modifier.padding(start = 8.dp)) { Text("Clear all") }
                }
                if (speakers.isNotEmpty()) item {
                    SectionHeader("Speakers")
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(speakers.take(24).size) { i -> SpeakerCircle(speakers[i].first, speakers[i].second) { query = speakers[i].first; chip = 2 } }
                    }
                }
                if (topics.isNotEmpty()) item {
                    SectionHeader("Topics") { nav.go("aw-topics") }
                    TopicsRow(topics.map { it }) { nav.go("aw-topic/${it.id}") }
                }
            }
        } else {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Top results", "Talks", "Speakers", "Topics").forEachIndexed { i, t -> FilterChip(selected = chip == i, onClick = { chip = i }, label = { Text(t, maxLines = 1) }) }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
                when (chip) {
                    1 -> {
                        item { Text("${found.size} found", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
                        itemsIndexed(found, key = { _, s -> s.id }) { i, s -> SongRow(s, playing = current?.id == s.id, showAlbum = false) { playFound(i) } }
                    }
                    2 -> items(speakerHits.size) { i ->
                        val (name, n) = speakerHits[i]
                        Row(Modifier.fillMaxWidth().clickable { query = name; chip = 1 }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(Modifier.size(52.dp).background(SpeakerColours[(name.hashCode() and 0x7fffffff) % SpeakerColours.size], CircleShape), contentAlignment = Alignment.Center) { Text(AnchorwaveTalks.initialsOf(name), color = Color.White, fontWeight = FontWeight.SemiBold) }
                            Column { Text(name, style = MaterialTheme.typography.titleMedium); Text("$n talks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    3 -> item {
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            topicHits.chunked(2).forEach { pair -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { pair.forEach { (t, n) -> TopicTile(t, Modifier.weight(1f).height(84.dp), n) { openTopic(t) } }; if (pair.size == 1) Spacer(Modifier.weight(1f)) } }
                            if (topicHits.isEmpty()) Text("No topic matches", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        // Top result: a topic if one matches, else a speaker, else the first talk.
                        item {
                            val top = topicHits.firstOrNull()
                            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth()) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    when {
                                        top != null -> TopicTile(top.first, Modifier.size(88.dp), onClick = { openTopic(top.first) })
                                        speakerHits.isNotEmpty() -> Box(Modifier.size(88.dp).background(SpeakerColours[(speakerHits[0].first.hashCode() and 0x7fffffff) % SpeakerColours.size], CircleShape), contentAlignment = Alignment.Center) { Text(AnchorwaveTalks.initialsOf(speakerHits[0].first), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold) }
                                        else -> Box(Modifier.size(88.dp).background(SpeakerColours[0], RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) { Text(AnchorwaveTalks.initialsOf(found.firstOrNull()?.artistText ?: "?"), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold) }
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text("TOP RESULT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.4.sp)
                                        Text(top?.first?.title ?: speakerHits.firstOrNull()?.first ?: found.firstOrNull()?.title ?: "No match", style = MaterialTheme.typography.titleLarge, maxLines = 2)
                                        Text(if (top != null) "Topic · ${top.second} talks" else if (speakerHits.isNotEmpty()) "Speaker · ${speakerHits[0].second} talks" else found.firstOrNull()?.artistText.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    val playable: List<Song> = when {
                                        top != null -> Topics.talksIn(top.first, entries, songs)
                                        speakerHits.isNotEmpty() -> songsBy(speakerHits[0].first)
                                        else -> found.take(1)
                                    }
                                    if (playable.isNotEmpty()) Button(onClick = { saveRecent(query); c.player.playQueue(playable, 0, source) }, shape = CircleShape, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(48.dp)) { Text("▶", fontSize = 16.sp) }
                                }
                            }
                        }
                        if (topicHits.isNotEmpty()) item { SectionHeader("Topics") { chip = 3 }; TopicsRow(topicHits) { openTopic(it) } }
                        if (speakerHits.isNotEmpty()) item {
                            SectionHeader("Speakers") { chip = 2 }
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(speakerHits.take(12).size) { i -> SpeakerCircle(speakerHits[i].first, speakerHits[i].second) { query = speakerHits[i].first; chip = 1 } } }
                        }
                        if (found.isNotEmpty()) item { SectionHeader("Talks") { chip = 1 } }
                        itemsIndexed(found.take(6), key = { _, s -> "t" + s.id }) { i, s -> SongRow(s, playing = current?.id == s.id, showAlbum = false) { playFound(i) } }
                    }
                }
            }
        }
    }
}

/** All the topics, as tiles. */
@Composable
fun AnchorwaveTopicsScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val entries by c.anchorwave.entries.collectAsState()
    val topics = remember(entries) { Topics.withTalks(entries) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Text("Topics", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
        }
        LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding + 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(topics) { (t, n) -> TopicTile(t, Modifier.fillMaxWidth().height(96.dp), n) { nav.go("aw-topic/${t.id}") } }
        }
    }
}

/** One topic: its talks, with Play all and Shuffle. */
@Composable
fun AnchorwaveTopicScreen(id: String, bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val songs by c.anchorwave.songs.collectAsState()
    val entries by c.anchorwave.entries.collectAsState()
    val current by c.player.currentSong.collectAsState()
    val topic = Topics.find(id)
    val list = remember(topic, entries, songs) { topic?.let { Topics.talksIn(it, entries, songs) }.orEmpty() }
    val source = QueueSource(QueueKind.LIBRARY, topic?.title ?: "Topic")
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
        }
        if (topic == null) { Text("That topic isn’t here.", modifier = Modifier.padding(24.dp)); return@Column }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
            item {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Color(topic.c1), Color(topic.c2))))) {
                    Canvas(Modifier.matchParentSize()) {
                        val step = 10.dp.toPx(); var x = -size.height
                        while (x < size.width) { drawLine(Color.White.copy(alpha = 0.12f), Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = 2.dp.toPx()); x += step }
                    }
                    Column(Modifier.padding(20.dp)) {
                        Text(topic.title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Medium, lineHeight = 32.sp)
                        Text("Topic · ${list.size} talks", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { c.player.playQueue(list, 0, source) }, enabled = list.isNotEmpty(), colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(topic.c2))) { Text("Play all") }
                            OutlinedButton(onClick = { c.player.playQueue(list, 0, source, shuffle = true) }, enabled = list.isNotEmpty(), colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) { Text("Shuffle") }
                        }
                    }
                }
            }
            itemsIndexed(list, key = { _, s -> s.id }) { i, s -> SongRow(s, playing = current?.id == s.id, showAlbum = false) { c.player.playTapped(list, i, source) } }
        }
    }
}


/** The Topics tab inside Library (Prism's Library with one more page): every topic as a tile. */
@Composable
fun LibraryTopicsPage(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val entries by c.anchorwave.entries.collectAsState()
    val topics = remember(entries) { Topics.withTalks(entries) }
    LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding + 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(topics) { (t, n) -> TopicTile(t, Modifier.fillMaxWidth().height(96.dp), n) { nav.go("aw-topic/${t.id}") } }
    }
}
