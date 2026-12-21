package com.prism.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.data.anchorwave.JournalEntry
import com.prism.music.data.anchorwave.JournalStore
import com.prism.music.data.model.Song
import com.prism.music.ui.theme.PrismIcons

/** Whether the player's Notes panel is open (the Notes button lights from it). */
object NotesPane {
    val open = mutableStateOf(false)
}

internal fun momentText(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** A new note on [song] at [positionMs], not saved yet. */
internal fun noteDraft(song: Song, positionMs: Long, text: String = "") = JournalEntry(
    id = JournalStore.newId(), created = System.currentTimeMillis(), text = text, journal = JournalStore.TALKS,
    talkId = song.id, talkTitle = song.title, talkArtist = song.artistText, positionMs = positionMs,
)

/**
 * The player's Notes panel: the notes on this talk in the talk's order, each with the moment it belongs to, and a
 * field that writes a new one at the moment typing started. Drawn white on the player's own ground, like the queue.
 */
@Composable
fun NotesPanel(song: Song, positionNow: () -> Long, onSeek: (Long) -> Unit, onOpen: (JournalEntry) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalContainer.current
    val all by c.journal.entries.collectAsState()
    val notes = remember(all, song.id) { c.journal.notesOn(song.id) }
    var text by remember(song.id) { mutableStateOf("") }
    // The moment the note belongs to: where the talk was when the first letter was typed.
    var moment by remember(song.id) { mutableStateOf<Long?>(null) }
    val focus = LocalFocusManager.current
    val save = {
        if (text.isNotBlank()) c.journal.save(noteDraft(song, moment ?: positionNow(), text.trim()))
        text = ""; moment = null; focus.clearFocus()
    }
    Column(modifier.padding(horizontal = 24.dp)) {
        Text("Notes", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelLarge)
        if (notes.isEmpty()) Text(
            "Nothing written on this talk yet. A note keeps the moment you wrote it at, so you can come back to it.",
            color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp),
        )
        LazyColumn(Modifier.weight(1f).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(notes, key = { it.id }) { n ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onOpen(n) }.padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                    val at = n.positionMs
                    if (at != null) Row(
                        Modifier.clip(CircleShape).background(Color.White).clickable { onSeek(at) }.padding(horizontal = 9.dp, vertical = 4.dp)
                            .semantics { contentDescription = "Play from ${momentText(at)}" },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(PrismIcons.Play, null, tint = Color.Black, modifier = Modifier.size(10.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(momentText(at), color = Color.Black, fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n.text.ifBlank { n.title.ifBlank { "Picture or recording" } }, color = Color.White, style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        if (n.photos.isNotEmpty() || n.voices.isNotEmpty()) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (n.photos.isNotEmpty()) Icon(PrismIcons.Photo, "Has a picture", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(15.dp))
                            if (n.voices.isNotEmpty()) Icon(PrismIcons.Voice, "Has a recording", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.10f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp)).padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PrismIcons.Edit, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
            Box(Modifier.weight(1f).heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text("Write a note here", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
                BasicTextField(
                    value = text,
                    onValueChange = { if (text.isEmpty() && it.isNotEmpty()) moment = positionNow(); text = it },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White, fontSize = 15.sp),
                    cursorBrush = SolidColor(Color.White), maxLines = 4,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (text.isNotBlank()) Box(
                Modifier.size(36.dp).clip(CircleShape).background(Color.White).clickable { save() }.semantics { contentDescription = "Save the note" },
                contentAlignment = Alignment.Center,
            ) { Icon(PrismIcons.Check, null, tint = Color.Black, modifier = Modifier.size(18.dp)) }
            else Row(
                Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.16f)).clickable { onOpen(noteDraft(song, positionNow())) }.padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Full page", color = Color.White, fontSize = 13.sp)
                Icon(PrismIcons.ChevronRight, null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
    }
}
