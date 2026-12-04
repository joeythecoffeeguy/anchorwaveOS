package com.prism.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prism.music.playback.QueueKind
import com.prism.music.playback.QueueSource
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.Routes
import com.prism.music.ui.components.SongRow
import com.prism.music.ui.theme.LocalContainer

/** Library: the talks you have kept, and the ones saved on this phone. */
@Composable
fun AnchorwaveLibraryScreen(bottomPadding: Dp) {
    val nav = LocalNavigator.current
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        Text("Library", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light, modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 16.dp))
        LibraryCard("Favourites", "Talks you have hearted") { nav.go(Routes.liked()) }
        LibraryCard("Podcasts", "Speaker shows from podcasts, played from their own servers") { nav.go(Routes.PODCASTS) }
        LibraryCard("Downloads", "Talks saved on this phone, to hear without a connection") { nav.go("aw-downloads") }
    }
}

@Composable
private fun LibraryCard(title: String, detail: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Settings: only what Anchorwave uses. Each line opens one of the existing settings pages. */
@Composable
fun AnchorwaveSettingsScreen(bottomPadding: Dp) {
    val nav = LocalNavigator.current
    androidx.compose.foundation.rememberScrollState().let { scroll ->
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(scroll).padding(horizontal = 16.dp)) {
            Text("Settings", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light, modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 16.dp))
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text("No account needed", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("No ads, no tracking. Anchorwave connects to anchorwave.app, to Google Drive for talks stored there, to a podcast’s own server for the podcasts you open, to GitHub only to look for updates, and to YouTube only for Videos.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f))
                }
            }
            LibraryCard("Notifications and permissions", "Reminders, on-time alarms, background") { nav.go("aw-setup") }
            LibraryCard("Reminders", "Daily check-in and meetings") { nav.go("aw-reminders") }
            LibraryCard("Updates", "New versions and what changed") { nav.go("aw-updates") }
            listOf(
                Triple("Appearance", "Theme and colors", "appearance"),
                Triple("Playback and sound", "Speed, crossfade, volume", "sound"),
                Triple("Controls", "Swipes, taps and buttons", "controls"),
                Triple("Downloads and storage", "Talks kept on this phone", "downloads"),
                Triple("Language", "Language and region", "language"),
                Triple("About and licences", "Open source, backup", "about"),
            ).forEach { (title, detail, key) -> LibraryCard(title, detail) { nav.go(Routes.settings(key)) } }
            LibraryCard("More settings", "All pages, with search: Looks, Player, Car and more") { nav.go(Routes.settings("all")) }
            androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = bottomPadding + 16.dp))
        }
    }
}


/** Library → Downloads: the talks saved on this phone. */
@Composable
fun AnchorwaveDownloadsScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val all by c.anchorwave.songs.collectAsState()
    val saved by c.anchorwave.downloads.saved.collectAsState()
    val busy by c.anchorwave.downloads.busy.collectAsState()
    val current by c.player.currentSong.collectAsState()
    val mine = remember(all, saved) { all.filter { it.id.removePrefix(com.prism.music.data.anchorwave.AnchorwaveTalks.PREFIX) in saved } }
    val source = QueueSource(QueueKind.LIBRARY, "Downloads")
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            androidx.compose.material3.IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(com.prism.music.ui.theme.PrismIcons.ArrowBack, "Back") }
            Text("Downloads", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
        }
        Text(
            if (busy.isNotEmpty()) "Saving ${busy.size}…" else "${mine.size} saved on this phone",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        if (mine.isEmpty()) {
            Text(
                "Tap the ⋯ on any talk, then Download, to keep it for listening without a connection.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
            itemsIndexed(mine, key = { _, s -> s.id }) { i, s ->
                SongRow(s, playing = current?.id == s.id, showAlbum = false) { c.player.playTapped(mine, i, source) }
            }
        }
    }
}
