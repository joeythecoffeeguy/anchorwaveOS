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
                Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(f.image, Modifier.size(56.dp), placeholderIcon = PrismIcons.Podcasts)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    f.author?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = { add(f.feedUrl) }, enabled = !added && adding == null) {
                    Text(if (added) "Added" else if (adding == f.feedUrl) "Adding…" else "Add")
                }
            }
        }
        Text(
            "Only the show's name goes to Apple's free podcast directory (and the link to Spotify or YouTube, to read the name). Some Spotify shows are Spotify-only and have no public feed.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 24.dp, start = 4.dp),
        )
        Spacer(Modifier.padding(bottom = bottomPadding + 16.dp))
    }
}

@Composable
private fun produceShows(): kotlinx.coroutines.flow.StateFlow<List<com.prism.music.data.podcast.RssShow>> {
    val c = LocalContainer.current
    return remember { c.rssPodcasts.shows }
}
