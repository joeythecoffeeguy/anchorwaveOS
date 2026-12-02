package com.prism.music.ui.screens

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.music.data.anchorwave.RoomPerson
import com.prism.music.data.anchorwave.RoomQuestion
import com.prism.music.data.anchorwave.RoomState
import com.prism.music.data.anchorwave.RoomStatus
import com.prism.music.data.anchorwave.MeetingRoomClient
import com.prism.music.data.anchorwave.clockText
import com.prism.music.data.anchorwave.ordinalText
import com.prism.music.data.anchorwave.placeInLine
import com.prism.music.data.anchorwave.questions
import com.prism.music.data.anchorwave.secondsLeft
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Blue = Color(0xFF2F5FD0)
private val BlueSoft = Color(0xFFDCE6FF)
private val OnBlueSoft = Color(0xFF001B50)
private val Amber = Color(0xFFFFB74D)
private val OnAmber = Color(0xFF2B1A00)
private val Danger = Color(0xFFD0342C)
private val LIMITS = listOf(60, 75, 120, 180)
private val AvatarColours = listOf(Color(0xFF3E7BD6), Color(0xFF8E55C8), Color(0xFFD98A2B), Color(0xFFC75A7A), Color(0xFF5B6770))

/** The Meeting Room card at the top of Meetings → Phone. */
@Composable
fun MeetingRoomCard() {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val store by c.room.store.collectAsState()
    LaunchedEffect(Unit) { c.room.resume() }
    val inRoom = store.session != null
    Surface(shape = RoundedCornerShape(24.dp), color = BlueSoft, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable { nav.go("aw-room") }) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(44.dp).background(Blue, CircleShape), contentAlignment = Alignment.Center) { Text("◔", color = Color.White, fontSize = 22.sp, modifier = Modifier.semantics { contentDescription = "Timer" }) }
            Column(Modifier.weight(1f)) {
                Text(if (inRoom) "Open your room" else "Meeting Room", color = OnBlueSoft, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(if (inRoom) "Room ${store.session?.code}" else "Whose turn it is and the time left, while your meeting runs", color = OnBlueSoft.copy(alpha = .75f), fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
}

@Composable
private fun Ring(progress: Float, track: Color, bar: Color, size: Dp, content: @Composable () -> Unit) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = 10.dp.toPx()
            val box = Size(this.size.width - s, this.size.height - s)
            drawArc(track, 0f, 360f, false, topLeft = Offset(s / 2, s / 2), size = box, style = Stroke(s))
            drawArc(bar, -90f, 360f * progress.coerceIn(0f, 1f), false, topLeft = Offset(s / 2, s / 2), size = box, style = Stroke(s, cap = StrokeCap.Round))
        }
        content()
    }
}

@Composable
private fun Avatar(name: String, index: Int, size: Dp = 38.dp) {
    val col = AvatarColours[index % AvatarColours.size]
    Box(Modifier.size(size).background(col.copy(alpha = .15f), CircleShape), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = col, fontWeight = FontWeight.SemiBold, fontSize = (size.value * .4f).sp)
    }
}

@Composable
private fun BigButton(text: String, modifier: Modifier = Modifier, filled: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    if (filled) Button(onClick, modifier.height(50.dp), enabled = enabled, shape = RoundedCornerShape(25.dp), colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White)) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1) }
    else FilledTonalButton(onClick, modifier.height(50.dp), enabled = enabled, shape = RoundedCornerShape(25.dp)) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1) }
}

private fun share(context: android.content.Context, state: RoomState) {
    val text = "Join ${state.title} on Anchorwave: https://anchorwave.app/r/${state.code}\nRoom code ${state.code}. Works in any browser, or in the Anchorwave app."
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share the join link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
private fun TopBar(title: String, sub: String? = null, onBack: () -> Unit, menu: (@Composable (close: () -> Unit) -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (menu != null) {
            Box {
                IconButton(onClick = { open = true }) { Text("⋮", fontSize = 22.sp, modifier = Modifier.semantics { contentDescription = "More" }) }
                DropdownMenu(open, { open = false }) { menu { open = false } }
            }
        }
    }
}

/** The Meeting Room: join with a code, start a room as moderator, and follow the turns. */
@Composable
fun AnchorwaveRoomScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val store by c.room.store.collectAsState()
    LaunchedEffect(Unit) { c.room.resume() }
    var starting by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        val session = store.session
        val state = store.state
        when {
            session == null && store.status == RoomStatus.ENDED -> {
                TopBar("Meeting Room", onBack = { c.room.clearNotice(); nav.back() })
                Column(Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("The meeting has ended", style = MaterialTheme.typography.headlineSmall)
                    Text("The room is gone and nothing from it was kept.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BigButton("Done", Modifier.fillMaxWidth()) { c.room.clearNotice(); nav.back() }
                }
            }
            session == null -> {
                TopBar("Meeting Room", onBack = { nav.back() })
                if (starting) StartForm(c.room, onSwitch = { starting = false }) else JoinForm(c.room, store.status, onSwitch = { starting = true })
            }
            state == null -> {
                TopBar("Meeting Room", "Room ${session.code}", onBack = { nav.back() })
                Column(Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (store.status == RoomStatus.OFFLINE) "Reconnecting…" else "Connecting to the room…", style = MaterialTheme.typography.titleMedium)
                    BigButton("Cancel", Modifier.fillMaxWidth(), filled = false) { c.room.leave() }
                }
            }
            else -> RoomView(c.room, state, store.skew, store.status == RoomStatus.OFFLINE, bottomPadding, onBack = { nav.back() })
        }
    }
}

@Composable
private fun JoinForm(room: MeetingRoomClient, status: RoomStatus, onSwitch: () -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf(room.savedName) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = RoundedCornerShape(24.dp), color = BlueSoft) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Join a meeting", color = OnBlueSoft, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("Enter the four-digit code, or tap your group’s link", color = OnBlueSoft.copy(alpha = .75f), fontSize = 13.sp)
                BasicTextField(
                    modifier = Modifier.semantics { contentDescription = "Four-digit room code" },
                    value = code, onValueChange = { code = it.filter(Char::isDigit).take(4) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.Transparent),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.Transparent),
                    decorationBox = { inner ->
                      Box {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (i in 0 until 4) {
                                Box(Modifier.weight(1f).height(56.dp).background(Color.White, RoundedCornerShape(12.dp)).border(2.dp, if (i == code.length) Blue else Color.Transparent, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                    Text(code.getOrNull(i)?.toString() ?: "", fontSize = 26.sp, color = Color(0xFF16181C))
                                }
                            }
                        }
                        Box(Modifier.matchParentSize()) { inner() }
                      }
                    },
                )
                OutlinedTextField(name, { name = it.take(24) }, label = { Text("Your first name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedTextColor = Color(0xFF16181C), unfocusedTextColor = Color(0xFF16181C), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, focusedLabelColor = Blue, unfocusedLabelColor = Color(0xFF5E6368), focusedBorderColor = Blue, unfocusedBorderColor = Color.Transparent))
                val problem = when (status) {
                    RoomStatus.MISSING -> "There’s no room with that code. Check it with the moderator."
                    RoomStatus.LOCKED -> "The moderator has locked this room."
                    RoomStatus.FULL -> "This room is full."
                    else -> null
                }
                if (problem != null) Text(problem, color = Danger, fontSize = 13.sp)
                BigButton("Join", Modifier.fillMaxWidth(), enabled = code.length == 4 && name.isNotBlank()) { room.join(code, name) }
                if (name.isBlank()) Text("Type your first name so the moderator knows who you are.", color = OnBlueSoft.copy(alpha = .75f), fontSize = 12.sp)
            }
        }
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Lead a meeting", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("Start a room, share the code, keep the order of turns", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BigButton("Start a room", Modifier.fillMaxWidth(), filled = false, onClick = onSwitch)
            }
        }
        Text("First names only, and only while the meeting runs. Nothing is recorded, and the room disappears when the moderator ends it.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
private fun StartForm(room: MeetingRoomClient, onSwitch: () -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable { mutableStateOf(120) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Start a room", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(title, { title = it.take(40) }, label = { Text("Meeting name") }, placeholder = { Text("For example, Men’s DSR") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("TIME FOR EACH PERSON", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { LIMITS.forEach { s -> FilterChip(selected = limit == s, onClick = { limit = s }, label = { Text(clockText(s)) }) } }
        problem?.let { Text(it, color = Danger, fontSize = 13.sp) }
        BigButton(if (busy) "Starting…" else "Start room", Modifier.fillMaxWidth(), enabled = !busy) {
            busy = true; problem = null
            scope.launch {
                val code = room.start(title.trim().ifBlank { "Meeting" }, limit)
                busy = false
                if (code == null) problem = if (room.lastError == "offline") "Couldn’t reach the server. Check your connection." else "The server is busy. Try again in a moment."
            }
        }
        TextButton(onClick = onSwitch) { Text("I have a code instead") }
    }
}

@Composable
private fun RoomView(room: MeetingRoomClient, state: RoomState, skew: Long, offline: Boolean, bottomPadding: Dp, onBack: () -> Unit) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    val server = now + skew
    val mod = state.mod
    val me = state.you
    val sharing = state.current
    val myTurn = !mod && sharing != null && sharing.pid == me
    var confirm by remember { mutableStateOf<String?>(null) }
    TopBar(state.title.ifBlank { "Meeting Room" }, "Room ${state.code} · ${state.here} here" + if (offline) " · reconnecting" else "", onBack, menu = { close ->
        DropdownMenuItem(text = { Text("Share join link") }, onClick = { close(); share(context, state) })
        DropdownMenuItem(text = { Text(if (mod) "End meeting" else "Leave", color = Danger) }, onClick = { close(); confirm = if (mod) "end" else "leave" })
    })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomPadding + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (offline) item { Text("Reconnecting… the buttons will work again when you are back online.", color = Danger, fontSize = 13.sp) }
        item { SpeakerCard(state, server, myTurn) }
        state.question?.let { q ->
            item {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("QUESTION ${q.n} OF ${q.total}", style = MaterialTheme.typography.labelSmall, letterSpacing = 1.2.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(q.text, fontSize = 17.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        if (myTurn) {
            item { BigButton("I’m finished", Modifier.fillMaxWidth(), onClick = room::done) }
            item { Text("Say your name and where you’re calling from, as your meeting does.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        }
        if (!mod && !myTurn) {
            val place = state.placeInLine()
            val passing = state.queue.firstOrNull { it.pid == me }?.passing == true
            item {
                Surface(shape = RoundedCornerShape(22.dp), color = BlueSoft, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Your place", color = OnBlueSoft.copy(alpha = .7f), fontSize = 12.sp)
                            Text(if (passing) "Passing for now" else if (place != null) "You’re ${ordinalText(place)} in line" else "Not in line", color = OnBlueSoft, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Button(onClick = { room.pass(!passing) }, shape = RoundedCornerShape(22.dp), colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White)) { Text(if (passing) "Back in line" else "Pass") }
                    }
                }
            }
        }
        if (mod) item { ModControls(room, state) }
        item { Text(if (mod) "ORDER" else "WAITING", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) }
        val next = state.queue.firstOrNull { !it.passing }
        if (state.queue.isEmpty()) item { Text(if (state.started) "Everyone waiting has had a turn." else "Nobody has joined yet. Share the link from the menu (⋮), or tell callers the code.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp)) }
        items(state.queue.size, key = { state.queue[it].pid }) { i -> PersonRow(room, state.queue[i], i, state.queue.size, mine = state.queue[i].pid == me, next = next?.pid == state.queue[i].pid, mod = mod) }
    }
    confirm?.let { which ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (which == "end") "End the meeting?" else "Leave the room?") },
            text = { Text(if (which == "end") "The room is deleted for everyone." else "You can join again with the code.") },
            confirmButton = { TextButton(onClick = { confirm = null; if (which == "end") room.end() else { room.leave(); onBack() } }) { Text(if (which == "end") "End meeting" else "Leave", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SpeakerCard(state: RoomState, server: Long, myTurn: Boolean) {
    val sharing = state.current
    val left = state.secondsLeft(server)
    val bg = if (myTurn) Amber else Blue
    val fg = if (myTurn) OnAmber else Color.White
    Surface(shape = RoundedCornerShape(28.dp), color = bg, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (sharing != null) {
                val progress = if (sharing.limit > 0) left / sharing.limit.toFloat() else 0f
                Ring(progress, fg.copy(alpha = .22f), fg, 132.dp) { Text(clockText(left), color = fg, fontSize = 29.sp, fontWeight = FontWeight.Normal) }
                Column(Modifier.weight(1f)) {
                    Text(if (myTurn) "YOU’RE UP" else "NOW SHARING", color = fg.copy(alpha = .8f), fontSize = 11.sp, letterSpacing = 1.2.sp)
                    Text(if (myTurn) "Your turn" else sharing.name, color = fg, fontSize = 26.sp, maxLines = 2)
                    if (myTurn) Text("About ${(sharing.limit + 30) / 60} min", color = fg.copy(alpha = .8f), fontSize = 12.sp)
                }
            } else {
                Ring(1f, fg.copy(alpha = .22f), fg.copy(alpha = .22f), 132.dp) { Text(clockText(state.limit), color = fg, fontSize = 29.sp) }
                Column(Modifier.weight(1f)) {
                    Text(if (state.started) "BETWEEN TURNS" else "NOT STARTED", color = fg.copy(alpha = .8f), fontSize = 11.sp, letterSpacing = 1.2.sp)
                    Text(if (state.started) "Waiting for the next person" else "Waiting for the moderator to start", color = fg, fontSize = 18.sp, lineHeight = 24.sp)
                }
            }
        }
    }
}

@Composable
private fun PersonRow(room: MeetingRoomClient, p: RoomPerson, index: Int, count: Int, mine: Boolean, next: Boolean, mod: Boolean) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().background(if (mine) BlueSoft.copy(alpha = .55f) else Color.Transparent, RoundedCornerShape(16.dp)).then(if (mod) Modifier.clickable { open = true } else Modifier).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(p.name, index)
        Column(Modifier.weight(1f)) {
            Text(p.name + if (mine) " (you)" else "", fontSize = 16.sp, fontWeight = if (mine) FontWeight.SemiBold else FontWeight.Medium, color = if (mine) OnBlueSoft else MaterialTheme.colorScheme.onSurface)
            val sub = listOfNotNull(if (next) "Next" else null, if (p.passing) "Passing" else null, if (p.late) "Joined late" else null).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, fontSize = 12.sp, color = if (mine) OnBlueSoft.copy(alpha = .7f) else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (mod) Box {
            Text("⋮", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { contentDescription = "Options for ${p.name}" })
            DropdownMenu(open, { open = false }) {
                if (index > 0) DropdownMenuItem(text = { Text("Move to top") }, onClick = { open = false; room.move(p.pid, 0) })
                if (index < count - 1) DropdownMenuItem(text = { Text("Move down") }, onClick = { open = false; room.move(p.pid, index + 1) })
                DropdownMenuItem(text = { Text("Send to the end") }, onClick = { open = false; room.skip(p.pid) })
                DropdownMenuItem(text = { Text("Remove from room", color = Danger) }, onClick = { open = false; room.remove(p.pid) })
            }
        }
    }
}

@Composable
private fun ModControls(room: MeetingRoomClient, state: RoomState) {
    val c = LocalContainer.current
    val scripts = remember { c.meetings.scripts.filter { it.questions().isNotEmpty() } }
    var scriptId by remember { mutableStateOf(scripts.firstOrNull()?.id) }
    val questions = remember(scriptId) { scripts.firstOrNull { it.id == scriptId }?.questions().orEmpty() }
    var adding by remember { mutableStateOf("") }
    val next = state.queue.firstOrNull { !it.passing }
    val sharing = state.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton(if (sharing != null) (if (next != null) "Next: ${next.name}" else "Finish this turn") else if (next != null) "Start with ${next.name}" else "No one waiting", Modifier.weight(1f), enabled = sharing != null || next != null, onClick = room::next)
            if (sharing != null) BigButton("+30 s", filled = false) { room.extend(30) }
        }
        if (scripts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("QUESTION SHOWN TO EVERYONE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (scripts.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { scripts.forEach { s -> FilterChip(selected = scriptId == s.id, onClick = { scriptId = s.id; room.question(null) }, label = { Text(s.title, maxLines = 1) }) } }
                Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = state.question == null, onClick = { room.question(null) }, label = { Text("None") })
                    questions.forEachIndexed { i, q -> FilterChip(selected = state.question?.n == i + 1, onClick = { room.question(RoomQuestion(i + 1, questions.size, q)) }, label = { Text("${i + 1}") }) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Lock the room", fontSize = 16.sp); Text("No one new can join. People already in can reconnect.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Switch(state.locked, room::lock)
        }
        Text("TIME FOR EACH PERSON", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { LIMITS.forEach { s -> FilterChip(selected = state.limit == s, onClick = { room.limit(s) }, label = { Text(clockText(s)) }) } }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(adding, { adding = it.take(24) }, placeholder = { Text("Add a caller by name") }, singleLine = true, modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = { if (adding.isNotBlank()) { room.add(adding.trim()); adding = "" } }) { Text("Add") }
        }
    }
}
