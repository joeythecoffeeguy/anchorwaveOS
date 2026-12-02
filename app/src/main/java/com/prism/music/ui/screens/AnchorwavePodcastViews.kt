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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.music.data.anchorwave.PodcastCategories
import com.prism.music.data.podcast.RssShow
import com.prism.music.playback.QueueKind
import com.prism.music.playback.QueueSource
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.Routes
import com.prism.music.ui.components.Artwork
import com.prism.music.ui.components.SongRow
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons

val PODCAST_VIEWS = listOf("Shows", "Fellowship", "Topics", "Hosts")

private val TILES = listOf(
    Color(0xFF7C5CE0) to Color(0xFF5236B0), Color(0xFFF2B25C) to Color(0xFFD9822B), Color(0xFF5C8DE8) to Color(0xFF3566C8),
    Color(0xFF3CC4AD) to Color(0xFF139384), Color(0xFFE8736C) to Color(0xFFB8404A),
)

@Composable
fun PodcastChips(view: String, onPick: (String) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
        items(PODCAST_VIEWS.size) { i -> FilterChip(selected = view == PODCAST_VIEWS[i], onClick = { onPick(PODCAST_VIEWS[i]) }, label = { Text(PODCAST_VIEWS[i]) }) }
    }
}

@Composable
private fun CategoryTile(title: String, detail: String, index: Int, onClick: () -> Unit) {
    val pair = TILES[index % TILES.size]
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).height(78.dp).clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(pair.first, pair.second))).clickable(onClick = onClick),
    ) {
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Text(detail, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
        }
    }
}

private fun count(n: Int, one: String) = if (n == 1) "1 $one" else "$n ${one}s"

/** The Fellowship, Topics and Hosts views of the Podcasts page. */
fun LazyListScope.podcastCategoryItems(view: String, shows: List<RssShow>, ctx: android.content.Context, onOpen: (String) -> Unit) {
    when (view) {
        "Fellowship" -> {
            val by = shows.groupBy { PodcastCategories.of(ctx, it) }
            PodcastCategories.fellowships.filter { by[it.id].orEmpty().isNotEmpty() }.forEachIndexed { i, f ->
                item(key = "f:" + f.id) { CategoryTile(f.title, count(by[f.id].orEmpty().size, "show"), i) { onOpen("aw-pcat/f/" + android.net.Uri.encode(f.id)) } }
            }
        }
        "Topics" -> PodcastCategories.topicCounts(shows).forEachIndexed { i, (t, n) ->
            item(key = "t:" + t.id) { CategoryTile(t.title, count(n, "episode"), i + 1) { onOpen("aw-pcat/t/" + android.net.Uri.encode(t.id)) } }
        }
        "Hosts" -> {
            val hosts = shows.groupBy { PodcastCategories.hostOf(it) }.entries.sortedBy { it.key.lowercase() }
            hosts.forEachIndexed { i, (name, list) ->
                item(key = "h:" + name) { CategoryTile(name, count(list.size, "show"), i) { onOpen("aw-pcat/h/" + android.net.Uri.encode(name)) } }
            }
        }
    }
    if (shows.isEmpty()) item(key = "none") { Text("No podcasts yet. Add one to see it here.", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** A fellowship, a topic or a host: its shows (each can be moved) and its episodes, newest first. */
@Composable
fun AnchorwavePodcastCategoryScreen(kind: String, arg: String, bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val shows by c.rssPodcasts.shows.collectAsState()
    val current by c.player.currentSong.collectAsState()
    var version by remember { mutableIntStateOf(0) }
    var moving by remember { mutableStateOf<RssShow?>(null) }
    val title: String
    val mine: List<RssShow>
    val episodes: List<com.prism.music.data.model.Song>
    when (kind) {
        "f" -> {
            title = PodcastCategories.fellowshipTitle(arg)
            if (version < 0) return
            mine = shows.filter { PodcastCategories.of(ctx, it) == arg }
            episodes = PodcastCategories.newest(mine)
        }
        "t" -> {
            val topic = com.prism.music.data.anchorwave.Topics.find(arg)
            title = topic?.title ?: arg
            mine = emptyList()
            episodes = topic?.let { PodcastCategories.episodesIn(it, shows) }.orEmpty()
        }
        else -> {
            title = arg
            mine = shows.filter { PodcastCategories.hostOf(it) == arg }
            episodes = PodcastCategories.newest(mine)
        }
    }
    val source = QueueSource(QueueKind.OTHER, title)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp, end = 16.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(count(episodes.size, "episode"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { c.player.playQueue(episodes, 0, source) }, enabled = episodes.isNotEmpty()) { Text("Play all") }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
            if (mine.isNotEmpty()) {
                item(key = "shows-h") { Text("Shows", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp)) }
                mine.forEach { sh ->
                    item(key = "s:" + sh.id) {
                        Row(
                            Modifier.fillMaxWidth().clickable { nav.go(Routes.podcast(sh.id)) }.padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Artwork(sh.image, Modifier.size(52.dp), placeholderIcon = PrismIcons.Podcasts)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(sh.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Text(PodcastCategories.fellowshipTitle(PodcastCategories.of(ctx, sh)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                            TextButton(onClick = { moving = sh }) { Text("Move") }
                        }
                    }
                }
            }
            if (episodes.isNotEmpty()) item(key = "eps-h") { Text("Episodes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp)) }
            itemsIndexed(episodes, key = { _, s -> "e:" + s.id }) { i, s ->
                SongRow(s, playing = current?.id == s.id, showAlbum = false) { c.player.playTapped(episodes, i, source) }
            }
            if (episodes.isEmpty() && mine.isEmpty()) item(key = "empty") { Text("Nothing here yet.", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    moving?.let { sh -> MoveShowDialog(sh, ctx, onDone = { moving = null; version++ }) }
}

/** Pick the fellowship a show belongs under, or go back to the automatic one. */
@Composable
fun MoveShowDialog(show: RssShow, ctx: android.content.Context, onDone: () -> Unit) {
    val now = PodcastCategories.of(ctx, show)
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Move “${show.title}” to", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                PodcastCategories.fellowships.forEach { f ->
                    Row(
                        Modifier.fillMaxWidth().clickable { PodcastCategories.move(ctx, show, f.id); onDone() }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(f.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        if (f.id == now) Text("now", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (PodcastCategories.movedTo(ctx, show) != null) TextButton(onClick = { PodcastCategories.move(ctx, show, null); onDone() }) { Text("Back to automatic") }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}
