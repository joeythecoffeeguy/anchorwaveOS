package com.prism.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prism.music.data.anchorwave.PodcastFinder
import com.prism.music.data.podcast.RssException
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.components.Artwork
import com.prism.music.ui.components.PrismTextField
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Add a podcast": paste a Spotify, YouTube, YouTube Music or Apple Podcasts link, a feed address or just a name; the show's
 * public feed is found and added, with no sign-in. Replaces the old Accounts page (music accounts Anchorwave does not use).
 */
@Composable
fun AnchorwaveAddPodcastPage(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var shows by remember { mutableStateOf<List<PodcastFinder.Found>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<PodcastFinder.Found?>(null) }
    val aiOn by c.awTags.aiForAdded.collectAsState()
    val tagData by c.awTags.data.collectAsState()
    var askAi by remember { mutableStateOf(false) }
    val mine by produceShows().collectAsState()

    fun key(url: String) = url.lowercase().removePrefix("https://").removePrefix("http://").trimEnd('/')
    fun has(url: String) = mine.any { key(it.feedUrl) == key(url) }

    fun add(url: String) {
        if (adding != null) return
        adding = url
        message = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { c.rssPodcasts.add(url) }
                c.awTags.request(url)
                message = "Added. It's in your Podcasts now."
            } catch (e: RssException) {
                message = e.message ?: "Couldn't add that feed."
            } catch (e: Exception) {
                message = "Couldn't add that feed."
            }
            adding = null
        }
    }

    fun go() {
        if (input.isBlank() || busy) return
        busy = true
        message = null
        shows = emptyList()
        scope.launch {
            when (val r = PodcastFinder.find(input)) {
                is PodcastFinder.Result.Shows -> shows = r.list
                is PodcastFinder.Result.Feed -> add(r.url)
                is PodcastFinder.Result.Problem -> message = r.text
            }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { Icon(PrismIcons.ArrowBack, "Back") }
            Text("Add a podcast", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
        }
        Text(
            "Paste a link from Spotify, YouTube, YouTube Music or Apple Podcasts, a feed address, or type the show's name. " +
                "Anchorwave finds the show's public feed. No sign-in, no account.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 12.dp),
        )
        PrismTextField(
            input, { input = it; message = null },
            Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
            placeholder = { Text("Link or show name") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onSearch = { go() }, onDone = { go() }),
        )
        FilledTonalButton(onClick = { go() }, enabled = input.isNotBlank() && !busy, modifier = Modifier.padding(top = 10.dp)) {
            Text(if (busy) "Looking…" else "Find it")
        }
        message?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 14.dp, start = 4.dp), color = MaterialTheme.colorScheme.primary)
        }
        shows.forEach { f ->
            val added = has(f.feedUrl)
            Row(
                Modifier.fillMaxWidth().clickable { detail = f }.padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(f.image, Modifier.size(56.dp), placeholderIcon = PrismIcons.Podcasts)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    f.author?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text("Tap for details", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = { add(f.feedUrl) }, enabled = !added && adding == null) {
                    Text(if (added) "Added" else if (adding == f.feedUrl) "Adding…" else "Add")
                }
            }
        }
        // "Let AI tag shows I add": off unless switched on; says plainly what is sent.
        androidx.compose.material3.Card(Modifier.fillMaxWidth().padding(top = 22.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("\u2728 Let AI tag shows I add", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    androidx.compose.material3.Switch(checked = aiOn, onCheckedChange = { on -> if (on) askAi = true else c.awTags.setAiForAdded(false, mine) })
                }
                Text(
                    if (aiOn) "On: the feed address of each show you add is sent to anchorwave.app, which reads the public feed and tags its episodes. Nothing about you is sent."
                    else "Off: shows you add get simple tags from their titles, worked out on this phone. Nothing is sent.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val addedShows = remember(mine, tagData) { c.awTags.added(mine) }
                if (aiOn) addedShows.forEach { sh ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(sh.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(if (c.awTags.tagged(sh)) "Tagged" else "Being made\u2026", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (askAi) androidx.compose.material3.AlertDialog(
            onDismissRequest = { askAi = false },
            title = { Text("Let AI tag shows you add?") },
            text = {
                Text(
                    "What is sent: the feed address of each show you add.\n\nWhere: anchorwave.app only.\n\nWhat it learns: that someone added that show. Not who, and nothing you listen to. " +
                        "The tags join the list every Anchorwave phone downloads, so the show's tags are visible to others, without saying who added it.\n\n" +
                        "What you get: the same \u2728 tags as the built-in shows, usually within a few hours.\n\nYou can switch it off any time. Shows already tagged keep their tags.",
                )
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { askAi = false; c.awTags.setAiForAdded(true, mine) }) { Text("Turn it on") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { askAi = false }) { Text("Keep it off") } },
        )
        Text(
            "Only the show's name goes to Apple's free podcast directory (and the link to Spotify or YouTube, to read the name). Some Spotify shows are Spotify-only and have no public feed.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 24.dp, start = 4.dp),
        )
        Spacer(Modifier.padding(bottom = bottomPadding + 16.dp))
    }
    detail?.let { f -> PodcastDetailSheet(f, added = has(f.feedUrl), busy = adding != null, onAdd = { add(f.feedUrl) }, onDismiss = { detail = null }) }
}

/** Look at a show before adding it: its cover, its own description, how many episodes and the newest few. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PodcastDetailSheet(f: PodcastFinder.Found, added: Boolean, busy: Boolean, onAdd: () -> Unit, onDismiss: () -> Unit) {
    var preview by remember(f.feedUrl) { mutableStateOf<PodcastFinder.Preview?>(null) }
    var failed by remember(f.feedUrl) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(f.feedUrl) {
        val p = PodcastFinder.preview(f.feedUrl)
        preview = p
        failed = p == null
    }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(f.image, Modifier.size(84.dp), placeholderIcon = PrismIcons.Podcasts)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.title, style = MaterialTheme.typography.titleLarge)
                    f.author?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            val facts = listOfNotNull(f.genre, f.episodes?.let { "$it episodes" }, f.latest?.let { "latest $it" }).joinToString(" · ")
            if (facts.isNotEmpty()) Text(facts, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            FilledTonalButton(onClick = onAdd, enabled = !added && !busy, modifier = Modifier.fillMaxWidth()) { Text(if (added) "Added" else "Add this podcast") }
            val p = preview
            when {
                p != null -> {
                    if (p.description.isNotBlank()) Text(p.description, style = MaterialTheme.typography.bodyMedium)
                    if (p.episodes.isNotEmpty()) {
                        Text("Newest episodes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                        p.episodes.forEach { (title, date) ->
                            Column(Modifier.padding(vertical = 4.dp)) {
                                Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (date.isNotBlank()) Text(date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                failed -> Text("Couldn't read this show's feed to preview it. You can still add it.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> Text("Reading the show\u2026", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(f.feedUrl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun produceShows(): kotlinx.coroutines.flow.StateFlow<List<com.prism.music.data.podcast.RssShow>> {
    val c = LocalContainer.current
    return remember { c.rssPodcasts.shows }
}
