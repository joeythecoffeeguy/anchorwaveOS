package app.anchorwave.wear

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val Blue = Color(0xFF5B6FE0)
private val BlueDark = Color(0xFF1D2A55)
private val Soft = Color(0xFF8FA2FF)
private val Dim = Color(0xFFB9BDD6)

private fun buzz(c: Context, ms: Long) {
    runCatching { (c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) }
}

private fun dial(c: Context, number: String, pin: String = "") {
    runCatching { c.startActivity(Intent(Intent.ACTION_DIAL, WatchStore.dialUri(number, pin)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

class WatchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                val nav = rememberSwipeDismissableNavController()
                val c = LocalContext.current
                LaunchedEffect(Unit) { WatchStore.refresh(c) }
                SwipeDismissableNavHost(navController = nav, startDestination = "home") {
                    composable("home") { Home { nav.navigate(it) } }
                    composable("checkin") { CheckInScreen { nav.popBackStack() } }
                    composable("ride") { RideScreen { nav.navigate("call") } }
                    composable("breathe") { BreatheScreen() }
                    composable("call") { CallScreen() }
                    composable("meetings") { MeetingsScreen() }
                    composable("player") { PlayerScreen() }
                    composable("room") { RoomScreen() }
                }
            }
        }
    }
}

@Composable
private fun MenuChip(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Chip(
        onClick = onClick, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }, modifier = Modifier.fillMaxWidth(),
        colors = if (primary) ChipDefaults.chipColors(backgroundColor = Blue) else ChipDefaults.chipColors(backgroundColor = BlueDark),
    )
}

/** The day count and this week's check-ins, then everything else below it. */
@Composable
private fun Home(go: (String) -> Unit) {
    val state by WatchStore.state.collectAsState()
    val now by WatchStore.now.collectAsState()
    val room by WatchStore.room.collectAsState()
    val today = LocalDate.now()
    val days = WatchStore.days(state, today)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        ScalingLazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 8.dp)) {
                    Text(if (days == null) "ANCHORWAVE" else "DAY", color = Soft, fontSize = 11.sp, letterSpacing = 2.sp)
                    if (days == null) Text("Set your date in the phone app", color = Dim, fontSize = 13.sp, textAlign = TextAlign.Center)
                    else Text(days.toString(), fontSize = 52.sp, fontWeight = FontWeight.Bold)
                    Text((6 downTo 0).joinToString(" ") { if (today.minusDays(it.toLong()).toString() in state.checked) "●" else "○" }, color = Blue, fontSize = 12.sp)
                }
            }
            item { MenuChip(if (today.toString() in state.checked) "✓ Checked in today" else "✓ Check in", primary = true) { go("checkin") } }
            item { MenuChip("◔ Ride it out") { go("ride") } }
            item { MenuChip("☎ Call someone") { go("call") } }
            item { MenuChip("▦ Meetings") { go("meetings") } }
            item { MenuChip(if (room.live) (if (room.up) "Your turn" else "In a Meeting Room") else "Meeting Room", primary = room.live) { go("room") } }
            item { MenuChip("◎ Breathe") { go("breathe") } }
            item { MenuChip(if (now.title.isNotEmpty()) "▶ ${now.title}" else "▶ Player") { go("player") } }
        }
        TimeText()
    }
}

/** Today's check-in in a few taps: sober today, and how strong the urges were. It is saved on the phone. */
@Composable
private fun CheckInScreen(done: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var sober by remember { mutableStateOf<Boolean?>(null) }
    var urges by remember { mutableIntStateOf(1) }
    var message by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        ScalingLazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            item { Text("Sober today?", color = Dim, fontSize = 14.sp) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { sober = true }, colors = ButtonDefaults.buttonColors(backgroundColor = if (sober == true) Blue else BlueDark)) { Text("Yes") }
                    Button(onClick = { sober = false }, colors = ButtonDefaults.buttonColors(backgroundColor = if (sober == false) Blue else BlueDark)) { Text("No") }
                }
            }
            item { Text("Urges: $urges of 5", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp)) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { if (urges > 1) urges-- }, colors = ButtonDefaults.buttonColors(backgroundColor = BlueDark)) { Text("−") }
                    Button(onClick = { if (urges < 5) urges++ }, colors = ButtonDefaults.buttonColors(backgroundColor = BlueDark)) { Text("+") }
                }
            }
            item {
                MenuChip("Save", primary = true) {
                    scope.launch {
                        if (WatchStore.checkIn(c, sober, urges)) { buzz(c, 40); done() } else message = "Phone not reachable. Try again when it is nearby."
                    }
                }
            }
            message?.let { m -> item { Text(m, color = Color(0xFFFFB4AB), fontSize = 12.sp, textAlign = TextAlign.Center) } }
            item { Text("Feelings and gratitude can be added on the phone.", color = Dim, fontSize = 11.sp, textAlign = TextAlign.Center) }
        }
    }
}

/** Fifteen minutes to let an urge pass: a ring that empties, a buzz at the end, and a way to call someone. */
@Composable
private fun RideScreen(call: () -> Unit) {
    val c = LocalContext.current
    val total = 15 * 60
    var left by remember { mutableIntStateOf(total) }
    LaunchedEffect(Unit) {
        while (left > 0) { delay(1000); left-- }
        buzz(c, 600)
    }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(progress = left / total.toFloat(), modifier = Modifier.fillMaxSize().padding(4.dp), indicatorColor = Blue, trackColor = BlueDark, strokeWidth = 6.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("RIDE IT OUT", color = Soft, fontSize = 10.sp, letterSpacing = 2.sp)
            Text(if (left > 0) "%d:%02d".format(left / 60, left % 60) else "Done", fontSize = 40.sp, fontWeight = FontWeight.Bold)
            Text(if (left > 0) "It will pass. Breathe." else "You rode it out.", color = Dim, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Button(onClick = call, colors = ButtonDefaults.buttonColors(backgroundColor = BlueDark), modifier = Modifier.size(44.dp)) { Text("☎") }
        }
    }
}

/** In for four, hold for four, out for six, with a light tap on the wrist at each change. */
@Composable
private fun BreatheScreen() {
    val c = LocalContext.current
    val phases = listOf(Triple("Breathe in", 4, 1f), Triple("Hold", 4, 1f), Triple("Breathe out", 6, 0.45f))
    var index by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(phases[0].second) }
    LaunchedEffect(Unit) {
        while (true) {
            val p = phases[index]
            count = p.second
            buzz(c, 25)
            while (count > 0) { delay(1000); count-- }
            index = (index + 1) % phases.size
        }
    }
    val size by animateFloatAsState(phases[index].third, tween(phases[index].second * 1000), label = "breath")
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Box(Modifier.size((150 * size).dp).clip(CircleShape).background(Blue.copy(alpha = 0.55f)))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(phases[index].first, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(count.toString(), color = Dim, fontSize = 14.sp)
        }
    }
}

/** The trusted contacts set on the phone. A tap opens the dialer with the number filled in. */
@Composable
private fun CallScreen() {
    val c = LocalContext.current
    val state by WatchStore.state.collectAsState()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        ScalingLazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            item { Text("CALL SOMEONE", color = Soft, fontSize = 10.sp, letterSpacing = 2.sp) }
            if (state.people.isEmpty()) item { Text("Add people to call in the phone app.", color = Dim, fontSize = 13.sp, textAlign = TextAlign.Center) }
            state.people.forEach { p ->
                item {
                    Chip(
                        onClick = { dial(c, p.number) }, modifier = Modifier.fillMaxWidth(), colors = ChipDefaults.chipColors(backgroundColor = BlueDark),
                        label = { Text("☎ ${p.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = if (p.note.isNotBlank()) ({ Text(p.note, maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
                    )
                }
            }
        }
    }
}

/** The next phone meetings, in the watch's own time. No names are shown; a tap dials the number and enters the PIN. */
@Composable
private fun MeetingsScreen() {
    val c = LocalContext.current
    val state by WatchStore.state.collectAsState()
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = ZonedDateTime.now() } }
    val list = remember(state, now) { WatchStore.upcoming(state, now).take(12) }
    val format = remember { DateTimeFormatter.ofPattern("h:mm a") }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        ScalingLazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            item { Text("NEXT MEETINGS", color = Soft, fontSize = 10.sp, letterSpacing = 2.sp) }
            if (list.isEmpty()) item { Text("Open the phone app once to load the meetings.", color = Dim, fontSize = 13.sp, textAlign = TextAlign.Center) }
            list.forEachIndexed { i, (m, start) ->
                item {
                    Chip(
                        onClick = { dial(c, m.number, m.pin) }, modifier = Modifier.fillMaxWidth(),
                        colors = if (i == 0) ChipDefaults.chipColors(backgroundColor = Blue) else ChipDefaults.chipColors(backgroundColor = BlueDark),
                        label = { Text(start.format(format)) }, secondaryLabel = { Text(WatchStore.untilText(start, now) + " · tap to call in") },
                    )
                }
            }
        }
    }
}

/** Controls what the phone is playing. */
@Composable
private fun PlayerScreen() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val now by WatchStore.now.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }
    fun send(what: String) { scope.launch { message = if (WatchStore.send(c, "/aw/player", what)) null else "Phone not reachable" } }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 18.dp)) {
            Text(if (now.title.isEmpty()) "Nothing playing" else now.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            if (now.artist.isNotEmpty()) Text(now.artist, color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { send("back") }, colors = ButtonDefaults.buttonColors(backgroundColor = BlueDark), modifier = Modifier.size(42.dp)) { Text("−15", fontSize = 12.sp) }
                Button(onClick = { send("toggle") }, colors = ButtonDefaults.buttonColors(backgroundColor = Blue), modifier = Modifier.size(52.dp)) { Text(if (now.playing) "❚❚" else "▶") }
                Button(onClick = { send("fwd") }, colors = ButtonDefaults.buttonColors(backgroundColor = BlueDark), modifier = Modifier.size(42.dp)) { Text("+30", fontSize = 12.sp) }
            }
            Text(message ?: "Plays on your phone", color = if (message == null) Dim else Color(0xFFFFB4AB), fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** The Meeting Room the phone is in: the place in line, the turn's clock, and Pass and Done. No names are shown. */
@Composable
private fun RoomScreen() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val room by WatchStore.room.collectAsState()
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { while (true) { delay(500); nowMs = System.currentTimeMillis() } }
    fun send(what: String) { scope.launch { message = if (WatchStore.send(c, "/aw/room", what)) null else "Phone not reachable" } }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        if (!room.live) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 22.dp)) {
                Text("MEETING ROOM", color = Soft, fontSize = 10.sp, letterSpacing = 2.sp)
                Text(
                    when (room.status) { "ENDED" -> "The room has ended."; "OFFLINE", "CONNECTING" -> "Reconnecting on your phone."; else -> "Start or join a room on your phone. It shows here while you are in it." },
                    color = Dim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
                )
            }
        } else {
            val left = if (room.sharing && room.endsAt > 0) Math.ceil((room.endsAt - nowMs) / 1000.0).toInt() else 0
            val over = left < 0
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    when { room.up -> "YOUR TURN"; room.passing -> "YOU ARE PASSING"; room.place > 0 -> "YOU ARE " + ordinal(room.place); else -> "IN THE ROOM" },
                    color = if (room.up) Color(0xFFFFC857) else Soft, fontSize = 10.sp, letterSpacing = 2.sp,
                )
                Text(
                    if (!room.sharing) "-" else (if (over) "+" else "") + "%d:%02d".format(Math.abs(left) / 60, Math.abs(left) % 60),
                    fontSize = 40.sp, fontWeight = FontWeight.Bold, color = if (over) Color(0xFFFFB4AB) else Color.White,
                )
                Text(if (!room.sharing) "Waiting to start" else if (room.up) "your time" else "current speaker", color = Dim, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (room.up) Button(onClick = { send("done") }, colors = ButtonDefaults.buttonColors(backgroundColor = Blue), modifier = Modifier.size(48.dp)) { Text("Done", fontSize = 11.sp) }
                    else Button(onClick = { send(if (room.passing) "unpass" else "pass") }, colors = ButtonDefaults.buttonColors(backgroundColor = if (room.passing) Blue else BlueDark), modifier = Modifier.size(48.dp)) { Text(if (room.passing) "Back in" else "Pass", fontSize = 11.sp) }
                    if (room.mod) Button(onClick = { send("next") }, colors = ButtonDefaults.buttonColors(backgroundColor = BlueDark), modifier = Modifier.size(48.dp)) { Text("Next", fontSize = 11.sp) }
                }
                Text(message ?: "${room.waiting} waiting", color = if (message == null) Dim else Color(0xFFFFB4AB), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

private fun ordinal(n: Int): String = when {
    n % 100 in 11..13 -> "${n}TH"
    n % 10 == 1 -> "${n}ST"
    n % 10 == 2 -> "${n}ND"
    n % 10 == 3 -> "${n}RD"
    else -> "${n}TH"
}
