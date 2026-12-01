package com.prism.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prism.music.data.anchorwave.AnchorwaveTalks
import com.prism.music.playback.QueueKind
import com.prism.music.playback.QueueSource
import com.prism.music.ui.components.SongRow
import com.prism.music.ui.theme.LocalContainer
import kotlinx.coroutines.launch
import java.util.Calendar

/** Anchorwave's home: the talks, with "Play something for me", Play and Shuffle at the top. */
@Composable
fun AnchorwaveHomeScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = com.prism.music.ui.LocalNavigator.current
    val scope = rememberCoroutineScope()
    val talks = c.anchorwave
    val all by talks.songs.collectAsState()
    var filter by rememberSaveable { mutableStateOf("All") }
    val songs = remember(all, filter) {
        when (filter) {
            "Short" -> all.filter { it.durationSec in 1..2400 }
            "Long" -> all.filter { it.durationSec > 2400 }
            "Steps" -> all.filter { it.title.contains("step", ignoreCase = true) }
            else -> all
        }
    }
    val state by talks.state.collectAsState()
    val current by c.player.currentSong.collectAsState()
    val source = QueueSource(QueueKind.LIBRARY, "Talks")
    val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(greeting, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
            // As on Prism's Home: a round button to the podcasts.
            com.prism.music.ui.components.RoundAction(com.prism.music.ui.theme.PrismIcons.Podcasts, "Podcasts") { nav.go(com.prism.music.ui.Routes.PODCASTS) }
        }
        Text(
            "Recovery talks, kept private",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 12.dp),
        )
        when {
            all.isEmpty() && state == AnchorwaveTalks.State.LOADING -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
            }
            all.isEmpty() -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Couldn’t load the talks", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Check your connection and try again.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { scope.launch { talks.refresh() } }) { Text("Try again") }
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
                item {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().clickable {
                            val pick = songs.random()
                            c.player.playTapped(listOf(pick), 0, source)
                        },
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            Text("Play something for me", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("A talk picked at random", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                        }
                    }
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { c.player.playQueue(songs, 0, source) }, modifier = Modifier.weight(1f)) { Text("Play") }
                        OutlinedButton(onClick = { c.player.playQueue(songs, 0, source, shuffle = true) }, modifier = Modifier.weight(1f)) { Text("Shuffle") }
                    }
                    TopicsStrip()
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("All", "Short", "Long", "Steps").forEach { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f) }) }
                    }
                    Text(
                        "${songs.size} talks",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                itemsIndexed(songs, key = { _, s -> s.id }) { i, s ->
                    SongRow(s, playing = current?.id == s.id, showAlbum = false) { c.player.playTapped(songs, i, source) }
                }
            }
        }
    }
}
