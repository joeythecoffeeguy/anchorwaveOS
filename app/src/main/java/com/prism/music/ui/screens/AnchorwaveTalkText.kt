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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.music.data.anchorwave.AnchorwaveTalks
import com.prism.music.data.model.Song
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons
import kotlinx.coroutines.delay
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive

private class Line(val start: Double, val text: String)

private fun mmss(sec: Double): String { val s = sec.toInt(); return "${s / 60}:${(s % 60).toString().padStart(2, '0')}" }

/** A talk's transcript: the lines light up as it plays, and a tap jumps there. */
@Composable
fun AnchorwaveTranscriptScreen(id: String, bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    var text by remember { mutableStateOf<AnchorwaveTalks.TalkText?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(id) { text = c.anchorwave.text(id); failed = text == null }
    val song by c.player.currentSong.collectAsState()
    val playingThis = song?.id == AnchorwaveTalks.PREFIX + id
    var pos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(playingThis) { while (playingThis) { pos = c.player.position; delay(400) } }
    val lines = remember(text) { text?.segments.orEmpty().mapNotNull { a -> runCatching { Line(a[0].jsonPrimitive.double, a[2].jsonPrimitive.content) }.getOrNull() }.filter { it.text.isNotBlank() } }
    val current = if (playingThis) lines.indexOfLast { it.start * 1000 <= pos } else -1
    val state = rememberLazyListState()
    LaunchedEffect(current) { if (current >= 0) state.animateScrollToItem((current - 1).coerceAtLeast(0)) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp, end = 16.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text("Transcript", style = MaterialTheme.typography.titleLarge)
                Text(text?.title.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        when {
            failed -> Text("There is no transcript for this talk yet. They are being made a few at a time.", modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            text == null -> Text("Loading…", modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottomPadding + 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text("Made automatically from the audio. Names and words can be wrong.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                itemsIndexed(lines) { i, l ->
                    val on = i == current
                    Row(Modifier.fillMaxWidth().clickable(enabled = playingThis) { c.player.seekTo((l.start * 1000).toLong()) }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(mmss(l.start), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                        Text(l.text, fontSize = if (on) 18.sp else 16.sp, lineHeight = 24.sp, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    }
                }
                if (!playingThis) item { Text("Play this talk to follow along. Tap a line to jump there.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

/** A short summary of the talk, its key points and topics (written by AI, so it says so). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnchorwaveSummarySheet(song: Song, onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val id = song.id.removePrefix(AnchorwaveTalks.PREFIX)
    var text by remember { mutableStateOf<AnchorwaveTalks.TalkText?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(id) { text = c.anchorwave.text(id); failed = text == null }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Summary", style = MaterialTheme.typography.headlineSmall)
            val t = text
            when {
                failed -> Text("There is no summary for this talk yet. They are being made a few at a time.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                t == null -> Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {
                    Text(t.summary ?: "No summary could be made for this talk.", style = MaterialTheme.typography.bodyLarge, lineHeight = 24.sp)
                    t.points?.takeIf { it.isNotEmpty() }?.let { pts ->
                        Text("KEY POINTS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                        pts.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium, lineHeight = 21.sp) }
                    }
                    t.topics?.takeIf { it.isNotEmpty() }?.let { tp ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) { tp.take(3).forEach { AssistChip(onClick = {}, label = { Text(it) }) } }
                    }
                    Text("Made by AI. It can contain mistakes.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}
