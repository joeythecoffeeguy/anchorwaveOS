package com.prism.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.prism.music.ui.theme.PrismIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.music.data.anchorwave.CheckIn
import com.prism.music.data.anchorwave.TodayStore
import com.prism.music.ui.theme.LocalContainer
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Locale

private val FEELINGS = listOf("Grateful", "Calm", "Hopeful", "Tired", "Anxious", "Lonely", "Resentful", "Ashamed")

/** Today: your day count, the next milestone, and the daily check-in. Everything stays on this phone. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AnchorwaveTodayScreen(bottomPadding: Dp) {
    val store = LocalContainer.current.today
    val since by store.since.collectAsState()
    val checkIns by store.checkIns.collectAsState()
    val today = LocalDate.now()
    var pickingDate by remember { mutableStateOf(false) }
    var checkingIn by remember { mutableStateOf(false) }
    val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
    val scheme = MaterialTheme.colorScheme

    val c = LocalContainer.current
    val nav = com.prism.music.ui.LocalNavigator.current
    val talks by c.anchorwave.songs.collectAsState()
    val shows by c.rssPodcasts.shows.collectAsState()
    val tagData by c.awTags.data.collectAsState()
    val hiddenTags by c.awTags.hidden.collectAsState()
    val inProgress by c.episodes.inProgress.collectAsState()
    val recentSongs by c.library.recent.collectAsState(emptyList())
    val current by c.player.currentSong.collectAsState()
    val start = since
    val days = start?.let { TodayStore.daysSince(it, today) }
    val done = checkIns.keys
    val doneToday = today in done
    // Talks and podcasts that fit the day, from the check-in, the day count and the tags. Worked out on this phone.
    val rows = remember(today, checkIns[today], days, talks, shows, tagData, hiddenTags, inProgress) {
        com.prism.music.data.anchorwave.TodayPicks.rows(
            today, checkIns[today], days, talks, shows, c.awTags,
            inProgress.map { it.song }.filter { it.isRss || com.prism.music.data.anchorwave.AnchorwaveTalks.isTalk(it.id) },
            recentSongs.take(25).map { it.id }.toSet(),
        )
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        Text(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())).uppercase(), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, top = 20.dp))
        Text("Today", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light, modifier = Modifier.padding(start = 20.dp, bottom = 12.dp))
        Box(Modifier.padding(horizontal = 16.dp)) { UpdateNotice() }

        // Shortcut tiles, two across (as on Prism's Home and on Listen).
        val streak = store.streak(today)
        val (reached, next) = if (start != null) TodayStore.milestones(start, today) else (null to ("" to 0))
        val tiles = listOf(
            TodayTile(if (days == null) "Day count" else "Day ${"%,d".format(days + 1)}", if (start == null) "Add your date" else if (reached != null) "Today: $reached" else "${next.first} in ${next.second} d", if (days == null) PrismIcons.Add else PrismIcons.Star, Color(0xFF4650C5)) { pickingDate = true },
            TodayTile(if (doneToday) "Checked in" else "Check in", if (streak > 0) "$streak-day streak" else "One honest minute", PrismIcons.Check, Color(0xFF139384)) { checkingIn = true },
            TodayTile("Ride it out", "It will pass", PrismIcons.Wave, Color(0xFFE0913F)) { nav.go("aw-ride") },
            TodayTile("I’m struggling", "Call someone, help now", PrismIcons.Call, Color(0xFFB8404A)) { nav.go("aw-struggle") },
            TodayTile("Meetings", "Phone and my group", PrismIcons.Calendar, Color(0xFF3566C8)) { nav.go("aw-meetings") },
            TodayTile("Breathe", "One slow minute", PrismIcons.Breathe, Color(0xFF7C5CE0)) { nav.go("aw-breathe") },
            TodayTile("Journal", "Write about your day", PrismIcons.Journal, Color(0xFFB0559F)) { nav.go("aw-journal") },
            TodayTile("My Motivations", "Your reasons", PrismIcons.Flame, Color(0xFFD6582E)) { nav.go("aw-motivations") },
        )
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { pair.forEach { t -> TodayTileView(t, Modifier.weight(1f)) } }
            }
        }

        // This week's check-ins.
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            (6 downTo 0).map { today.minusDays(it.toLong()) }.forEach { day ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    val on = day in done
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).background(if (on) scheme.primary else Color.Transparent)
                            .border(2.dp, if (on) scheme.primary else scheme.outlineVariant, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (on) Icon(PrismIcons.Check, null, tint = scheme.onPrimary, modifier = Modifier.size(14.dp)) }
                }
            }
        }

        // The picks: square covers in rows that scroll sideways.
        rows.forEach { row ->
            SectionTitle(row.title, onMore = row.more?.let { route -> { nav.go(route) } })
            row.why?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, bottom = 8.dp)) }
            val list = row.cards.map { it.song }
            androidx.compose.foundation.lazy.LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(row.cards.size) { i ->
                    val card = row.cards[i]
                    Column(Modifier.width(138.dp).clickable { c.player.playTapped(list, i, com.prism.music.playback.QueueSource(com.prism.music.playback.QueueKind.LIBRARY, "Today")) }) {
                        Box {
                            com.prism.music.ui.components.Artwork(card.song.thumbnail, Modifier.size(138.dp), RoundedCornerShape(8.dp))
                            if (card.label.isNotBlank()) Text(
                                card.label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(8.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 6.dp, vertical = 3.dp),
                            )
                            Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(34.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                                Icon(if (current?.id == card.song.id) PrismIcons.Pause else PrismIcons.Play, null, tint = Color(0xFF33408F), modifier = Modifier.size(16.dp))
                            }
                        }
                        Text(card.song.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, lineHeight = 17.sp, modifier = Modifier.padding(top = 6.dp))
                        Text(card.song.artistText, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // The next meeting
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { NextMeetingCard() }
        Spacer(Modifier.height(bottomPadding + 16.dp))
    }

    if (pickingDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (since ?: today).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms -> store.setSince(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().coerceAtMost(today)) }
                    pickingDate = false
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (since != null) TextButton(onClick = { store.setSince(null); pickingDate = false }) { Text("Clear") }
                    TextButton(onClick = { pickingDate = false }) { Text("Cancel") }
                }
            },
        ) { DatePicker(state) }
    }

    if (checkingIn) {
        val existing = checkIns[today]
        var sober by remember { mutableStateOf(existing?.sober) }
        var urges by remember { mutableStateOf(existing?.urges) }
        var feelings by remember { mutableStateOf(existing?.feelings?.toSet() ?: emptySet()) }
        var gratitude by remember { mutableStateOf(existing?.gratitude ?: "") }
        ModalBottomSheet(onDismissRequest = { checkingIn = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Daily check-in", style = MaterialTheme.typography.headlineSmall)
                Text("One honest minute. Saved only on this phone.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                Text("Sober today?", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = sober == true, onClick = { sober = true }, label = { Text("Yes") })
                    FilterChip(selected = sober == false, onClick = { sober = false }, label = { Text("No") })
                }
                Text("How strong were the urges?", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..5).forEach { n -> FilterChip(selected = urges == n, onClick = { urges = n }, label = { Text("$n") }) }
                }
                Text("How do you feel?", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FEELINGS.forEach { f -> FilterChip(selected = f in feelings, onClick = { feelings = if (f in feelings) feelings - f else feelings + f }, label = { Text(f) }) }
                }
                OutlinedTextField(value = gratitude, onValueChange = { gratitude = it }, label = { Text("One thing I’m grateful for") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                Button(
                    onClick = { store.saveCheckIn(today, CheckIn(sober, urges, feelings.toList(), gratitude.trim())); checkingIn = false },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save") }
            }
        }
    }
}

/** A shortcut on Today: a coloured square with a mark, a title and a line under it. */
private class TodayTile(val title: String, val detail: String, val mark: androidx.compose.ui.graphics.vector.ImageVector, val color: Color, val onClick: () -> Unit)

@Composable
private fun TodayTileView(t: TodayTile, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).clickable(onClick = t.onClick).height(58.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(58.dp).background(t.color), contentAlignment = Alignment.Center) { Icon(t.mark, null, tint = Color.White, modifier = Modifier.size(24.dp)) }
        Column(Modifier.padding(horizontal = 10.dp)) {
            Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(t.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

private fun LocalDate.coerceAtMost(max: LocalDate): LocalDate = if (isAfter(max)) max else this
