package app.anchorwave.wear

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

// The watch's look, after Samsung's own (One UI Watch): a black background, rounded grey cards with a round coloured
// icon, and a thin scroll line down the side. The bezel (or crown) scrolls every list.

internal val AwBlue = Color(0xFF3E91FF)
internal val AwCard = Color(0xFF1C1D21)
internal val AwRed = Color(0xFFFF5A4F)
internal val AwGreen = Color(0xFF3DDC84)
internal val AwOrange = Color(0xFFF26A1B)
internal val AwPurple = Color(0xFFA78BFA)
internal val AwDim = Color(0xFF9AA0AA)

internal fun callNumber(c: Context, number: String, pin: String = "") {
    runCatching { c.startActivity(Intent(Intent.ACTION_DIAL, WatchStore.dialUri(number, pin)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** A list page: its name on top, then cards. The bezel scrolls it, and a line on the side shows where it is. */
@Composable
internal fun ListPage(title: String?, centerFirst: Boolean = false, content: ScalingLazyListScope.() -> Unit) {
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    Scaffold(positionIndicator = { PositionIndicator(scalingLazyListState = state) }, timeText = { if (!centerFirst) TimeText() }) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize().background(Color.Black)
                .onRotaryScrollEvent { e -> scope.launch { state.scrollBy(e.verticalScrollPixels) }; true }
                .focusRequester(focus).focusable(),
            state = state, horizontalAlignment = Alignment.CenterHorizontally,
            autoCentering = AutoCenteringParams(itemIndex = 0),
        ) {
            if (title != null) item { Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(bottom = 2.dp)) }
            content()
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** One card: a round coloured icon (or a cover), a name, and a quieter second line. */
@Composable
internal fun Card(title: String, sub: String? = null, icon: String? = null, color: Color = AwBlue, image: String? = null, fill: Color = AwCard, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(fill).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (image != null) {
            AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF0E1A2B)))
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) { Text(icon, fontSize = 13.sp, color = Color.White) }
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
            if (!sub.isNullOrBlank()) Text(sub, fontSize = 10.sp, color = AwDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun Note(text: String, color: Color = AwDim) {
    Text(text, color = color, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 10.dp))
}

/**
 * Home: three rings for the last seven days around the day count (check-ins, minutes listened on the watch, days with
 * a meeting called into from the watch), then Help now and Listen first. The numbers never leave the watch and phone.
 */
@Composable
internal fun Home(go: (String) -> Unit) {
    val c = LocalContext.current
    val state by WatchStore.state.collectAsState()
    val phone by WatchStore.now.collectAsState()
    val room by WatchStore.room.collectAsState()
    val mine by WatchPlayer.now.collectAsState()
    val today = LocalDate.now()
    val days = WatchStore.days(state, today)
    val checked = (0L..6L).count { today.minusDays(it).toString() in state.checked }
    val minutes = remember(mine.playing, mine.url) { WeekLog.listeningMinutes(c) }
    val meetings = remember(room.live) { WeekLog.meetingDays(c) }
    LaunchedEffect(room.live) { if (room.live) WeekLog.markMeeting(c) }
    val side = LocalConfiguration.current.screenHeightDp.dp
    ListPage(null, centerFirst = true) {
        item {
            Box(Modifier.size(side - 8.dp), contentAlignment = Alignment.Center) {
                Ring(checked / 7f, AwGreen, 0)
                Ring((minutes / 60f).coerceAtMost(1f), AwBlue, 1)
                Ring((meetings / 3f).coerceAtMost(1f), AwOrange, 2)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (days == null) Text("Set your date\non the phone", color = AwDim, fontSize = 12.sp, textAlign = TextAlign.Center)
                    else {
                        Text(days.toString(), fontSize = 38.sp, fontWeight = FontWeight.Light)
                        Text("days", color = AwDim, fontSize = 11.sp)
                    }
                }
            }
        }
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 4.dp)) {
                Text("This week", color = AwDim, fontSize = 10.sp)
                Text("\u25cf check-ins  $checked of 7", color = AwGreen, fontSize = 11.sp)
                Text("\u25cf listening  $minutes min", color = AwBlue, fontSize = 11.sp)
                Text("\u25cf meetings  $meetings", color = AwOrange, fontSize = 11.sp)
            }
        }
        item { Card("Help now", icon = "!", color = AwRed) { go("help") } }
        if (mine.url.isNotEmpty()) item { Card(mine.title, if (mine.playing) "Playing on watch" else "Paused on watch", image = mine.image ?: WatchCatalog.cover(mine.url)) { go("wplayer") } }
        item { Card("Listen", icon = "\u25b6", color = AwBlue) { go("listen") } }
        item { Card(if (today.toString() in state.checked) "Checked in today" else "Check-in", icon = "\u2713", color = AwGreen) { go("checkin") } }
        item { Card("Meetings", icon = "\u260e", color = AwOrange) { go("meetings") } }
        item { Card(if (room.live) (if (room.up) "Your turn" else "In a Meeting Room") else "Meeting Room", icon = "\u25cb", color = if (room.live) AwBlue else Color(0xFF3A3F48)) { go("room") } }
        item { Card("Ride It Out", icon = "\u25d4", color = AwPurple) { go("ride") } }
        item { Card("Breathe", icon = "\u25ce", color = AwPurple) { go("breathe") } }
        if (phone.title.isNotEmpty()) item { Card(phone.title, "On your phone", icon = "\u25b6", color = Color(0xFF3A3F48)) { go("player") } }
    }
}

@Composable
private fun Ring(progress: Float, color: Color, index: Int) {
    CircularProgressIndicator(
        progress = progress.coerceIn(0f, 1f), modifier = Modifier.fillMaxSize().padding((2 + index * 10).dp),
        startAngle = 270f, endAngle = 270f, indicatorColor = color, trackColor = AwCard, strokeWidth = 7.dp,
    )
}

/** Help now: the sponsor (or the first person on the list) first, then the next person, then the two calming tools. */
@Composable
internal fun HelpScreen(go: (String) -> Unit) {
    val c = LocalContext.current
    val state by WatchStore.state.collectAsState()
    val people = state.people
    val sponsor = people.firstOrNull { "sponsor" in it.note.lowercase() || "sponsor" in it.name.lowercase() } ?: people.firstOrNull()
    val next = people.firstOrNull { it != sponsor }
    ListPage("Help now") {
        if (sponsor == null) item { Note("Add people to call in the phone app. They will show here.") }
        else item { Card("Call ${sponsor.name}", sponsor.note.ifBlank { null }, icon = "\u260e", color = AwRed) { callNumber(c, sponsor.number) } }
        if (next != null) item { Card("Call ${next.name}", next.note.ifBlank { null }, icon = "\u260e", color = AwOrange) { callNumber(c, next.number) } }
        if (people.size > 2) item { Card("Everyone", "${people.size} people", icon = "\u2026", color = Color(0xFF3A3F48)) { go("call") } }
        item { Card("Ride It Out", "15 minutes", icon = "\u25d4", color = AwPurple) { go("ride") } }
        item { Card("Breathe", icon = "\u25ce", color = AwPurple) { go("breathe") } }
    }
}

/** What the lists hand to each other: the list a screen is showing. */
internal object Listen {
    var title: String = ""
    var tracks: List<Track> = emptyList()
    var show: Show? = null
}

@Composable
internal fun ListenScreen(go: (String) -> Unit) {
    val c = LocalContext.current
    val picks by WatchStore.picks.collectAsState()
    val shows by WatchStore.shows.collectAsState()
    val saved by Saved.items.collectAsState()
    LaunchedEffect(Unit) { Saved.load(c); WatchPlayer.attach(c) }
    // Android asks once whether the player may show its controls as a notification.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) runCatching { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }
    ListPage("Listen") {
        item { Card("Today's picks", if (picks.isEmpty()) "Open the phone app once" else "${picks.size} for today", icon = "\u2605", color = AwOrange) { Listen.title = "Today's picks"; Listen.tracks = picks; Listen.show = null; go("tracks") } }
        item { Card("Talks", icon = "\u25b6", color = AwBlue) { Listen.title = "Talks"; Listen.tracks = emptyList(); Listen.show = null; go("talks") } }
        item { Card("Podcasts", if (shows.isEmpty()) "Open the phone app once" else "${shows.size} shows", icon = "\u266a", color = AwPurple) { go("shows") } }
        item { Card("Saved on watch", if (saved.isEmpty()) "Nothing yet" else "${saved.size} \u00b7 ${Saved.totalBytes() / 1_000_000} MB", icon = "\u2913", color = AwGreen) { Listen.title = "Saved on watch"; Listen.tracks = saved.map { it.track }; Listen.show = null; go("tracks") } }
        item { Note("Plays on the watch itself, over Wi-Fi or its own mobile connection.") }
    }
}

@Composable
internal fun ShowsScreen(go: (String) -> Unit) {
    val shows by WatchStore.shows.collectAsState()
    ListPage("Podcasts") {
        if (shows.isEmpty()) item { Note("Open the phone app once with the watch nearby. Your podcasts will be listed here, and stay here.") }
        shows.forEach { s -> item { Card(s.title, image = s.image ?: WatchCatalog.cover(s.feed)) { Listen.title = s.title; Listen.tracks = emptyList(); Listen.show = s; go("episodes") } } }
    }
}

/** A list of things to play. [load] fetches it when it is not already in hand (the talks, or a show's episodes). */
@Composable
internal fun TracksScreen(load: (suspend (Context) -> List<Track>)?, go: (String) -> Unit) {
    val c = LocalContext.current
    var tracks by remember { mutableStateOf(if (load == null) Listen.tracks else emptyList()) }
    var loading by remember { mutableStateOf(load != null) }
    val title = remember { Listen.title }
    LaunchedEffect(Unit) {
        if (load != null) { tracks = load(c); loading = false }
    }
    ListPage(title) {
        if (loading) item { Note("Loading\u2026") }
        else if (tracks.isEmpty()) item { Note(if (load != null) "Could not load this. Check the watch's connection." else "Nothing here yet.") }
        tracks.forEachIndexed { i, t ->
            item { Card(t.title, t.sub.ifBlank { null }, image = t.image ?: WatchCatalog.cover(t.url)) { WatchPlayer.play(c, tracks, i); go("wplayer") } }
        }
    }
}

private fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

/** The watch's own player: the cover behind, a big pause button, and the bezel skips back and forward. */
@Composable
internal fun WatchPlayerScreen() {
    val c = LocalContext.current
    val now by WatchPlayer.now.collectAsState()
    val saved by Saved.items.collectAsState()
    val busy by Saved.busy.collectAsState()
    var position by remember { mutableLongStateOf(0L) }
    var length by remember { mutableLongStateOf(0L) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        WatchPlayer.attach(c)
        runCatching { focus.requestFocus() }
        while (true) { position = WatchPlayer.position(); length = WatchPlayer.duration(); delay(500) }
    }
    var turned by remember { mutableStateOf(0f) }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onRotaryScrollEvent { e ->
                // A good turn of the bezel is one skip.
                turned += e.verticalScrollPixels
                if (turned > 60f) { WatchPlayer.seekBy(15_000); turned = 0f } else if (turned < -60f) { WatchPlayer.seekBy(-15_000); turned = 0f }
                true
            }.focusRequester(focus).focusable(),
        contentAlignment = Alignment.Center,
    ) {
        if (now.url.isEmpty()) { Note("Nothing playing on the watch."); return@Box }
        AsyncImage(model = now.image ?: WatchCatalog.cover(now.url), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), alpha = 0.5f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
        if (length > 0) CircularProgressIndicator(
            progress = (position.toFloat() / length).coerceIn(0f, 1f), modifier = Modifier.fillMaxSize().padding(3.dp),
            startAngle = 300f, endAngle = 60f, indicatorColor = Color.White, trackColor = Color.White.copy(alpha = 0.25f), strokeWidth = 4.dp,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
            Text(now.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, lineHeight = 15.sp)
            if (now.sub.isNotEmpty()) Text(now.sub, color = Color(0xFFD5D8DE), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Round("\u221215", 36, Color.White.copy(alpha = 0.16f), Color.White) { WatchPlayer.seekBy(-15_000) }
                Round(if (now.loading) "\u2026" else if (now.playing) "\u275a\u275a" else "\u25b6", 52, Color.White, Color.Black) { WatchPlayer.toggle() }
                Round("+30", 36, Color.White.copy(alpha = 0.16f), Color.White) { WatchPlayer.seekBy(30_000) }
            }
            Spacer(Modifier.height(4.dp))
            val error = now.error
            if (error != null) Text(error, color = Color(0xFFFFB4AB), fontSize = 10.sp, textAlign = TextAlign.Center)
            else Text(if (length > 0) clock(position) + " / " + clock(length) else if (now.loading) "Loading\u2026" else clock(position), color = Color(0xFFD5D8DE), fontSize = 10.sp)
            val isSaved = saved.any { it.track.url == now.url }
            val saving = busy?.takeIf { it.first == now.url }
            Text(
                when { isSaved -> "\u2713 Saved on watch"; saving != null -> "Saving ${(saving.second * 100).toInt()}%"; busy != null -> "Saving another\u2026"; else -> "\u2913 Save on watch" },
                color = if (isSaved) AwGreen else Color.White, fontSize = 10.sp,
                modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(10.dp)).clickable {
                    if (isSaved) Saved.remove(c, now.url) else Saved.save(c, Track(now.title, now.sub, now.url, now.image))
                }.padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun Round(label: String, size: Int, fill: Color, ink: Color, onClick: () -> Unit) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(fill).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = ink, fontSize = if (size > 40) 15.sp else 11.sp, fontWeight = FontWeight.Medium)
    }
}
