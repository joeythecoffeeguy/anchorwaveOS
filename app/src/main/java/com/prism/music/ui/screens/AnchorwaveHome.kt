package com.prism.music.ui.screens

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.music.data.anchorwave.AnchorwaveTalks
import com.prism.music.data.anchorwave.Topics
import com.prism.music.data.model.Song
import com.prism.music.data.podcast.song
import com.prism.music.playback.QueueKind
import com.prism.music.playback.QueueSource
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.Routes
import com.prism.music.ui.components.Artwork
import com.prism.music.ui.components.SongRow
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons
import kotlinx.coroutines.launch
import java.util.Calendar

private val SpeakerTints = listOf(Color(0xFF6A4FC7), Color(0xFF3E7BD6), Color(0xFFB5530A), Color(0xFFC75A7A), Color(0xFF5B6770), Color(0xFF8E55C8))
internal fun speakerTint(name: String) = SpeakerTints[(name.hashCode() and 0x7fffffff) % SpeakerTints.size]

@Composable
internal fun SectionTitle(title: String, onMore: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (onMore != null) Modifier.clickable(onClick = onMore) else Modifier).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        if (onMore != null) Icon(PrismIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
    }
}

/** A talk as a square card with its tile, title and speaker. */
@Composable
private fun TalkCard(song: Song, subtitle: String? = null, onClick: () -> Unit) {
    Column(Modifier.width(112.dp).clickable(onClick = onClick)) {
        Artwork(song.thumbnail, Modifier.size(112.dp), RoundedCornerShape(16.dp))
        Text(song.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp))
        Text(subtitle ?: song.artistText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun Shortcut(title: String, mark: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), modifier = modifier.clickable(onClick = onClick)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) { Icon(mark, null, modifier = Modifier.size(18.dp)) }
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, lineHeight = 17.sp)
        }
    }
}

private fun lengthText(sec: Int) = if (sec <= 0) null else "${(sec + 30) / 60} min"

/** Anchorwave's Listen: sections, each a sideways row with an arrow to see all of it (as on Prism's Home). */
@Composable
fun AnchorwaveHomeScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val talks = c.anchorwave
    val songs by talks.songs.collectAsState()
    val entries by talks.entries.collectAsState()
    val state by talks.state.collectAsState()
    val shows by c.rssPodcasts.shows.collectAsState()
    val source = QueueSource(QueueKind.LIBRARY, "Listen")
    val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    var recentIds by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) { c.db.plays().historyFlow(60, 0).collect { rows -> recentIds = rows.map { it.song.id }.distinct() } }
    // Talks left part-way come first, with how long is left.
    val inProgress by c.episodes.inProgress.collectAsState()
    // Talks and podcast episodes left part-way, together.
    val resumeLeft = remember(inProgress) { inProgress.filter { it.song.id.startsWith(AnchorwaveTalks.PREFIX) || it.song.isRss }.associate { it.song.id to it.leftMs } }
    val recent = remember(recentIds, songs, resumeLeft, inProgress) { val by = songs.associateBy { it.id } + inProgress.filter { it.song.isRss }.associate { it.song.id to it.song }; (resumeLeft.keys.toList() + recentIds).distinct().mapNotNull { by[it] }.take(10) }
    val appCtx = androidx.compose.ui.platform.LocalContext.current
    val topics = remember(entries, shows) { com.prism.music.data.anchorwave.PodcastCategories.topicsWithCounts(entries, shows, appCtx) }
    val start = remember(entries, songs) { Topics.find("start")?.let { Topics.talksIn(it, entries, songs) }.orEmpty().take(12) }
    val speakers = remember(songs) { songs.mapNotNull { s -> s.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() } }.groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key to it.value } }
    val short = remember(songs) { songs.filter { it.durationSec in 600..2100 }.shuffled(java.util.Random(7)).take(12) }
    val long = remember(songs) { songs.filter { it.durationSec > 3000 }.shuffled(java.util.Random(11)).take(12) }
    val latest = remember(shows) {
        shows.flatMap { sh -> sh.episodes.take(2).map { sh to it } }.sortedByDescending { it.second.publishedAt ?: 0L }.take(12)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(greeting, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
            // As on Prism's Home: a round button to the podcasts.
            com.prism.music.ui.components.RoundAction(PrismIcons.Podcasts, "Podcasts") { nav.go(Routes.PODCASTS) }
        }
        Text("Recovery talks, kept private", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 12.dp))
        when {
            songs.isEmpty() && state == AnchorwaveTalks.State.LOADING -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator() }
            songs.isEmpty() -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Couldn’t load the talks", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Check your connection and try again.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { scope.launch { talks.refresh() } }) { Text("Try again") }
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
                item {
                    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Shortcut("Favourite talks", PrismIcons.Heart, Modifier.weight(1f)) { nav.go(Routes.liked()) }
                            Shortcut("Downloads", PrismIcons.Download, Modifier.weight(1f)) { nav.go("aw-downloads") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Shortcut("Replay", PrismIcons.Replay, Modifier.weight(1f)) { nav.go(Routes.REPLAY) }
                            Shortcut("Podcasts", PrismIcons.Podcasts, Modifier.weight(1f)) { nav.go(Routes.PODCASTS) }
                        }
                        Shortcut("Play something for me", PrismIcons.Sparkle, Modifier.fillMaxWidth()) { c.player.playTapped(listOf(songs.random()), 0, source) }
                    }
                }
                if (recent.isNotEmpty()) item {
                    SectionTitle("Continue listening") { nav.go(Routes.LIBRARY) }
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(recent) { i, s -> TalkCard(s, resumeLeft[s.id]?.let { "${it / 60000 + 1} min left" }) { c.player.playTapped(recent, i, source) } }
                    }
                }
                if (topics.isNotEmpty()) item {
                    SectionTitle("Topics") { nav.go("aw-topics") }
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(topics.size) { i -> TopicTile(topics[i].first, Modifier.width(150.dp).height(90.dp), onClick = { nav.go("aw-topic/${topics[i].first.id}") }) }
                    }
                }
                if (start.isNotEmpty()) item {
                    SectionTitle("New here? Start with these") { nav.go("aw-topic/start") }
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(start) { i, s -> TalkCard(s, lengthText(s.durationSec)?.let { s.artistText + " · " + it }) { c.player.playTapped(start, i, source) } }
                    }
                }
                if (speakers.isNotEmpty()) item {
                    SectionTitle("Speakers") { nav.go("aw-speakers") }
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(speakers.take(24).size) { i ->
                            val (name, n) = speakers[i]
                            Column(Modifier.width(84.dp).clickable { nav.go("aw-speaker/" + android.net.Uri.encode(name)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(72.dp).clip(CircleShape).background(speakerTint(name)), contentAlignment = Alignment.Center) { Text(AnchorwaveTalks.initialsOf(name), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold) }
                                Text(name, style = MaterialTheme.typography.bodySmall, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                                Text("$n talks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (latest.isNotEmpty()) item {
                    SectionTitle("Latest from podcasts") { nav.go(Routes.PODCASTS) }
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(latest.size) { i ->
                            val (show, ep) = latest[i]
                            val song = ep.song(show)
                            Column(Modifier.width(112.dp).clickable { c.player.playTapped(listOf(song), 0, QueueSource(QueueKind.LIBRARY, show.title)) }) {
                                Artwork(song.thumbnail, Modifier.size(112.dp), RoundedCornerShape(16.dp))
                                Text(ep.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp))
                                Text(show.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
                if (short.isNotEmpty()) item {
                    SectionTitle("Short talks") { nav.go("aw-list/short") }
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(short) { i, s -> TalkCard(s, lengthText(s.durationSec)?.let { s.artistText + " · " + it }) { c.player.playTapped(short, i, source) } }
                    }
                }
                if (long.isNotEmpty()) item {
                    SectionTitle("Long talks") { nav.go("aw-list/long") }
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(long) { i, s -> TalkCard(s, lengthText(s.durationSec)?.let { s.artistText + " · " + it }) { c.player.playTapped(long, i, source) } }
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}

/** The full list behind a Listen section's arrow: short talks, long talks, or one speaker's talks. */
@Composable
fun AnchorwaveTalkListScreen(kind: String, arg: String, bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val songs by c.anchorwave.songs.collectAsState()
    val current by c.player.currentSong.collectAsState()
    val (title, list) = remember(kind, arg, songs) {
        when (kind) {
            "short" -> "Short talks" to songs.filter { it.durationSec in 1..2100 }.sortedBy { it.durationSec }
            "long" -> "Long talks" to songs.filter { it.durationSec > 3000 }.sortedByDescending { it.durationSec }
            else -> arg to songs.filter { it.artists.firstOrNull()?.name == arg }
        }
    }
    val source = QueueSource(QueueKind.LIBRARY, title)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp, end = 16.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                Text("${list.size} talks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { c.player.playQueue(list, 0, source) }, enabled = list.isNotEmpty()) { Text("Play all") }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
            itemsIndexed(list, key = { _, s -> s.id }) { i, s -> SongRow(s, playing = current?.id == s.id, showAlbum = false) { c.player.playTapped(list, i, source) } }
        }
    }
}

/** Every speaker, most talks first (the Speakers tab in Library shows the same list). */
@Composable
fun LibrarySpeakersPage(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val songs by c.anchorwave.songs.collectAsState()
    val speakers = remember(songs) { songs.mapNotNull { s -> s.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() } }.groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key to it.value } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
        items(speakers.size) { i ->
            val (name, n) = speakers[i]
            Row(Modifier.fillMaxWidth().clickable { nav.go("aw-speaker/" + android.net.Uri.encode(name)) }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(speakerTint(name)), contentAlignment = Alignment.Center) { Text(AnchorwaveTalks.initialsOf(name), color = Color.White, fontWeight = FontWeight.SemiBold) }
                Column { Text(name, style = MaterialTheme.typography.titleMedium); Text("$n talks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
fun AnchorwaveSpeakersScreen(bottomPadding: Dp) {
    val nav = LocalNavigator.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Text("Speakers", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
        }
        LibrarySpeakersPage(bottomPadding)
    }
}
