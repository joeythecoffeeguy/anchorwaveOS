package com.prism.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.prism.music.data.anchorwave.AnchorwaveTalks
import com.prism.music.data.model.Song
import com.prism.music.playback.QueueKind
import com.prism.music.playback.QueueSource
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.Routes
import com.prism.music.ui.components.SongRow
import com.prism.music.ui.components.TagPicker
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons
import kotlinx.coroutines.launch

private fun tagRoute(name: String) = "aw-tag/" + android.net.Uri.encode(name)

/** One tag: smart ones (made by AI and rules) are outlined, the listener's own are filled. [onRemove] shows a close mark. */
@Composable
private fun TagChip(label: String, mine: Boolean, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.clip(RoundedCornerShape(18.dp)).background(if (mine) scheme.primary else scheme.primaryContainer.copy(alpha = 0.55f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (mine) scheme.onPrimary else scheme.onPrimaryContainer
        Row(
            Modifier.clickable(onClick = onClick).padding(start = 12.dp, end = if (onRemove == null) 12.dp else 4.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(if (mine) PrismIcons.Star else PrismIcons.Sparkle, if (mine) "Your tag" else "Made by AI", tint = ink, modifier = Modifier.size(14.dp))
            Text(label, color = ink, fontSize = 14.sp)
        }
        if (onRemove != null) Icon(
            PrismIcons.Close, "Remove $label", tint = ink,
            modifier = Modifier.clickable(onClick = onRemove).padding(start = 4.dp, end = 12.dp, top = 7.dp, bottom = 7.dp).size(14.dp),
        )
    }
}

/** A talk's or episode's details: its AI summary (talks that have one), its smart tags, and the listener's own. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TalkDetailsSheet(song: Song, onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val hidden by c.awTags.hidden.collectAsState()
    val data by c.awTags.data.collectAsState()
    val mine by remember(song.id) { c.tags.tagsOf(song.id) }.collectAsState(emptyList())
    var tagging by remember { mutableStateOf(false) }
    var summary by remember(song.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(song.id) {
        if (AnchorwaveTalks.isTalk(song.id)) summary = runCatching { c.anchorwave.text(song.id.removePrefix(AnchorwaveTalks.PREFIX))?.summary }.getOrNull()
    }
    if (tagging) { TagPicker(listOf(song), song.title) { tagging = false }; return }
    val smart = remember(song.id, hidden, data) { c.awTags.smart(song) }
    val hiddenCount = remember(song.id, hidden, data) { c.awTags.hiddenCount(song) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(song.title, style = MaterialTheme.typography.titleLarge)
            Text(song.artistText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            summary?.takeIf { it.isNotBlank() }?.let {
                Text("SUMMARY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium)
                Text("Written by AI, so it may be wrong.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("TAGS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                smart.forEach { t -> TagChip(t, mine = false, onClick = { onDismiss(); nav.go(tagRoute(t)) }, onRemove = { c.awTags.hide(song, t) }) }
                mine.forEach { t -> TagChip(t, mine = true, onClick = { onDismiss(); nav.go(Routes.tag(t)) }, onRemove = { scope.launch { c.tags.remove(t, listOf(song.id)) } }) }
                FilterChip(selected = false, onClick = { tagging = true }, label = { Text("Add your own") }, leadingIcon = { Icon(PrismIcons.Add, null, modifier = Modifier.size(16.dp)) })
            }
            if (smart.isEmpty() && mine.isEmpty()) Text("No tags yet. The title doesn't say enough to tag it. Once it has a transcript it may get some.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (hiddenCount > 0) TextButton(onClick = { c.awTags.unhideAll(song) }) { Text("Show $hiddenCount hidden") }
            Text(
                "Tags with a sparkle are made by AI and simple rules from the title. Tap the cross on one to hide it just for you. Your own tags, marked with a star, stay on this phone.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Browse by tag: the smart tags in their groups with how many each holds, or the listener's own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnchorwaveTagsScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val data by c.awTags.data.collectAsState()
    val hidden by c.awTags.hidden.collectAsState()
    val songs by c.anchorwave.songs.collectAsState()
    val shows by c.rssPodcasts.shows.collectAsState()
    val mine by c.tags.summaries.collectAsState()
    var tab by rememberSaveable { mutableStateOf(0) }
    var find by rememberSaveable { mutableStateOf("") }
    val counts = remember(data, hidden, songs, shows) { c.awTags.counts(songs, shows) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Text("Tags", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            listOf("Smart", "Mine · ${mine.size}").forEachIndexed { i, t ->
                SegmentedButton(selected = tab == i, onClick = { tab = i }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(t) }
            }
        }
        androidx.compose.material3.OutlinedTextField(
            value = find, onValueChange = { find = it }, singleLine = true, placeholder = { Text("Find a tag") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            val q = find.trim().lowercase()
            if (tab == 0) {
                val groups = data?.groups.orEmpty()
                if (groups.isEmpty()) Text("Tags are being made. Check back in a little while.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
                groups.forEach { (group, names) ->
                    val shown = names.filter { (counts[it] ?: 0) > 0 && (q.isEmpty() || q in it.lowercase()) }
                    if (shown.isEmpty()) return@forEach
                    Text(group, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        shown.forEach { n -> FilterChip(selected = false, onClick = { nav.go(tagRoute(n)) }, label = { Text("$n  ${counts[n]}") }) }
                    }
                }
            } else {
                val list = mine.filter { q.isEmpty() || q in it.tag.lowercase() }
                if (list.isEmpty()) Text("You haven't added any tags yet. Open a talk's menu (the three dots), then Details & tags.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 12.dp)) {
                    list.forEach { t -> FilterChip(selected = false, onClick = { nav.go(Routes.tag(t.tag)) }, label = { Text("${t.tag}  ${t.songs}") }, leadingIcon = { Icon(PrismIcons.Star, null, modifier = Modifier.size(16.dp)) }) }
                }
            }
            Spacer(Modifier.padding(bottom = bottomPadding + 16.dp))
        }
    }
}

/** One smart tag's page: talks and podcast episodes together, narrowed by kind and by more tags. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnchorwaveTagScreen(name: String, bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val data by c.awTags.data.collectAsState()
    val hidden by c.awTags.hidden.collectAsState()
    val songs by c.anchorwave.songs.collectAsState()
    val shows by c.rssPodcasts.shows.collectAsState()
    val current by c.player.currentSong.collectAsState()
    var kind by rememberSaveable { mutableStateOf(0) }
    var extra by remember { mutableStateOf(setOf<String>()) }
    val all = remember(name, data, hidden, songs, shows) { c.awTags.songsWith(name, songs, shows) }
    val narrowing = remember(all, extra) {
        all.flatMap { c.awTags.smart(it) }.filter { it != name && it !in extra }.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }.take(8).map { it.key }
    }
    val list = remember(all, kind, extra) {
        all.filter { s ->
            (kind == 0 || (kind == 1 && AnchorwaveTalks.isTalk(s.id)) || (kind == 2 && s.isRss)) && extra.all { it in c.awTags.smart(s) }
        }
    }
    val source = QueueSource(QueueKind.LIBRARY, name)
    val tint = remember(name) { Brush.linearGradient(listOf(Color(0xFF6A79E8), Color(0xFF4650C5))) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
            item(key = "head") {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(24.dp)).background(tint).padding(20.dp)) {
                    Column {
                        Text(name, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                        Text("${list.size} talks and episodes", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            androidx.compose.material3.Button(onClick = { c.player.playQueue(list, 0, source) }, enabled = list.isNotEmpty()) { Text("Play all") }
                            androidx.compose.material3.OutlinedButton(onClick = { c.player.playQueue(list.shuffled(), 0, source) }, enabled = list.isNotEmpty()) { Text("Shuffle") }
                        }
                    }
                }
            }
            item(key = "filters") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("All", "Talks", "Podcasts").forEachIndexed { i, t -> FilterChip(selected = kind == i, onClick = { kind = i }, label = { Text(t) }) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        extra.forEach { t -> FilterChip(selected = true, onClick = { extra = extra - t }, label = { Text(t) }, trailingIcon = { Icon(PrismIcons.Close, "Remove", modifier = Modifier.size(16.dp)) }) }
                        narrowing.forEach { t -> FilterChip(selected = false, onClick = { extra = extra + t }, label = { Text(t) }, leadingIcon = { Icon(PrismIcons.Add, null, modifier = Modifier.size(16.dp)) }) }
                    }
                }
            }
            itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
                SongRow(s, playing = current?.id == s.id, showAlbum = false) { c.player.playTapped(list, i, source) }
            }
            if (list.isEmpty()) item(key = "none") { Text("Nothing here yet. Tags are still being made.", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
