package com.prism.music.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.music.data.anchorwave.MeetingsRepo
import com.prism.music.data.anchorwave.Occurrence
import com.prism.music.data.anchorwave.PhoneMeeting
import com.prism.music.data.anchorwave.Reminders
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** A bell, for reminders (Prism's icon set has none). */
private val BELL: androidx.compose.ui.graphics.vector.ImageVector = androidx.compose.ui.graphics.vector.ImageVector.Builder("Bell", 24.dp, 24.dp, 24f, 24f).addPath(
    androidx.compose.ui.graphics.vector.addPathNodes("M12 22c1.1 0 2-.9 2-2h-4c0 1.1.9 2 2 2zm6-6v-5c0-3.07-1.63-5.64-4.5-6.32V4c0-.83-.67-1.5-1.5-1.5s-1.5.67-1.5 1.5v.68C7.64 5.36 6 7.92 6 11v5l-2 2v1h16v-1l-2-2z"),
    fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black),
).build()

private val TIME_FORMAT: DateTimeFormatter get() = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

/** "in 18 min", "in 2 hr 5 min", or null when it is further away than that. */
private fun soonLabel(start: ZonedDateTime, now: ZonedDateTime): String? {
    val min = Duration.between(now, start).toMinutes()
    return when { min <= 0 -> "starting now"; min < 60 -> "in $min min"; min < 6 * 60 -> "in ${min / 60} hr" + (if (min % 60 != 0L) " ${min % 60} min" else ""); else -> null }
}

private fun dayHeading(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    else -> day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
}

private fun callIn(context: android.content.Context, m: PhoneMeeting) {
    // The phone's own dialer opens with the number and PIN ready, so the app needs no phone permission.
    context.startActivity(Intent(Intent.ACTION_DIAL, MeetingsRepo.dialUri(m)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** The "Next meeting" card on Today. */
@Composable
fun NextMeetingCard() {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val list by c.meetings.meetings.collectAsState()
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = ZonedDateTime.now(); delay(30_000) } }
    val next = remember(list, now) { MeetingsRepo.upcoming(list, now.minusMinutes(5)).firstOrNull() } ?: return
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text(("NEXT MEETING" + (soonLabel(next.start, now)?.let { " · $it" } ?: "")), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.2.sp)
            Text(next.meeting.title, style = MaterialTheme.typography.titleLarge)
            Text(next.start.format(TIME_FORMAT) + ", your time", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { callIn(context, next.meeting) }) { Text("Call In") }
                OutlinedButton(onClick = { nav.go("aw-meetings") }) { Text("All meetings") }
            }
        }
    }
}

/** Phone meetings in your own time zone, by day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnchorwaveMeetingsScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val list by c.meetings.meetings.collectAsState()
    var tab by rememberSaveable { mutableStateOf("Phone") }
    var filter by rememberSaveable { mutableStateOf(if (com.prism.music.data.anchorwave.WomenInSa.openMeetingsOnWomen) "Women’s" else "All") }
    LaunchedEffect(Unit) { com.prism.music.data.anchorwave.WomenInSa.openMeetingsOnWomen = false }
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    var open by remember { mutableStateOf<Occurrence?>(null) }
    var picked by remember { mutableStateOf(Reminders.settings(context).picked) }
    LaunchedEffect(Unit) { while (true) { now = ZonedDateTime.now(); delay(30_000) } }
    val today = now.toLocalDate()
    val shown = remember(list, now, filter) {
        MeetingsRepo.upcoming(list, now.minusMinutes(5)).filter {
            when (filter) {
                "Today" -> it.start.toLocalDate() == today
                "Men’s" -> it.meeting.men
                "Women’s" -> it.meeting.women
                "Study" -> it.meeting.kind == "study"
                else -> true
            }
        }
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun toggle(m: PhoneMeeting) {
        if (Build.VERSION.SDK_INT >= 33 && m.id !in picked) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        Reminders.togglePicked(context, m.id)
        picked = Reminders.settings(context).picked
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Text("Meetings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
        }
        androidx.compose.material3.SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            listOf("Phone", "My group").forEachIndexed { i, t ->
                SegmentedButton(selected = tab == t, onClick = { tab = t }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(t) }
            }
        }
        if (tab == "My group") { GroupTab(bottomPadding); return@Column }
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Today", "Men’s", "Women’s", "Study").forEach { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f) }) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = bottomPadding + 16.dp)) {
            item(key = "meetingroom") { MeetingRoomCard() }
            if (filter == "Women’s" && shown.isEmpty()) item(key = "women-note") {
                androidx.compose.material3.Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("No women’s phone meetings listed yet", style = MaterialTheme.typography.titleMedium)
                        Text("Women’s meetings do exist in SA. SA’s women’s contact line can connect you with one and with other women in the fellowship.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        androidx.compose.material3.Button(onClick = { context.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:18664248777"))) }, modifier = Modifier.fillMaxWidth()) { Text("Call 1-866-424-8777") }
                        androidx.compose.material3.TextButton(onClick = { nav.go("aw-women") }, modifier = Modifier.fillMaxWidth()) { Text("Open Women in SA") }
                    }
                }
            }
            var last: LocalDate? = null
            shown.forEach { occ ->
                val day = occ.start.toLocalDate()
                if (day != last) { last = day; item(key = "h$day") { Text(dayHeading(day, today).uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp)) } }
                item(key = occ.meeting.id + occ.start.toString()) {
                    Row(Modifier.fillMaxWidth().clickable { open = occ }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.padding(end = 16.dp).width(78.dp)) {
                            Text(occ.start.format(TIME_FORMAT), style = MaterialTheme.typography.titleSmall, color = if (soonLabel(occ.start, now) != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            soonLabel(occ.start, now)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(occ.meeting.title, style = MaterialTheme.typography.bodyLarge)
                            Text(daysText(occ.meeting.days) + (if (occ.meeting.men) " · men" else "") + (if (occ.meeting.women) " · women" else ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { toggle(occ.meeting) }) {
                            androidx.compose.material3.Icon(BELL, if (occ.meeting.id in picked) "Remove reminder" else "Remind me", tint = if (occ.meeting.id in picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    open?.let { occ ->
        ModalBottomSheet(onDismissRequest = { open = null }) {
            val m = occ.meeting
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 28.dp)) {
                Text(m.title, style = MaterialTheme.typography.headlineSmall)
                Text(daysText(m.days) + " · " + occ.start.format(TIME_FORMAT) + " your time", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (m.note.isNotBlank()) Text(m.note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.padding(vertical = 14.dp).fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Number", color = MaterialTheme.colorScheme.onSurfaceVariant); Text(m.number, fontWeight = FontWeight.SemiBold) }
                        if (m.pin.isNotBlank()) Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text("PIN", color = MaterialTheme.colorScheme.onSurfaceVariant); Text(m.pin, fontWeight = FontWeight.SemiBold) }
                    }
                }
                Button(onClick = { callIn(context, m) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Call In") }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (c.meetings.script(m.script) != null) OutlinedButton(onClick = { open = null; nav.go("aw-script/" + m.script) }, modifier = Modifier.weight(1f)) { Text("Read the script") }
                    OutlinedButton(onClick = { toggle(m) }, modifier = Modifier.weight(1f)) { Text(if (m.id in picked) "Reminder on" else "Remind me") }
                }
                Text("Call In opens your phone’s dialer with the number and PIN ready. Please press call yourself.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

private fun daysText(days: List<Int>): String {
    if (days.size == 7) return "Every day"
    val names = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    return days.sorted().joinToString(", ") { names[it] }
}

/** A meeting's script to read from, with text you can make bigger and the screen kept on. */
@Composable
fun AnchorwaveScriptScreen(scriptId: String) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val script = c.meetings.script(scriptId)
    var size by rememberSaveable { mutableStateOf(16) }
    var awake by rememberSaveable { mutableStateOf(true) }
    val view = LocalView.current
    DisposableEffect(awake) {
        val window = (view.context as? android.app.Activity)?.window
        if (awake) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text(script?.title ?: "Script", style = MaterialTheme.typography.titleLarge, maxLines = 1)
                if (!script?.subtitle.isNullOrBlank()) Text(script!!.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            script?.sections?.forEach { s ->
                Text(s.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                s.body.forEach { p -> Text(p, fontSize = size.sp, lineHeight = (size * 1.5f).sp, modifier = Modifier.padding(bottom = 8.dp)) }
            }
            Spacer(Modifier.height(24.dp))
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { size = (size - 2).coerceAtLeast(12) }) { Text("A−") }
            OutlinedButton(onClick = { size = (size + 2).coerceAtMost(30) }) { Text("A+") }
            Spacer(Modifier.weight(1f))
            Text("Keep screen on", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = awake, onCheckedChange = { awake = it })
        }
    }
}

/** Settings → Reminders. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnchorwaveRemindersScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    var s by remember { mutableStateOf(Reminders.settings(context)) }
    var picking by remember { mutableStateOf(false) }
    val meetings by c.meetings.meetings.collectAsState()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun needPermission() { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
    fun refresh() { s = Reminders.settings(context) }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Text("Reminders", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
        }
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.padding(16.dp).fillMaxWidth()) {
            Column {
                Row(Modifier.fillMaxWidth().clickable { picking = true }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Daily check-in", style = MaterialTheme.typography.titleMedium)
                        Text("%d:%02d  ·  tap to change the time".format(if (s.hour % 12 == 0) 12 else s.hour % 12, s.minute) + if (s.hour < 12) " AM" else " PM", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = s.dailyOn, onCheckedChange = { on -> if (on) needPermission(); Reminders.setDaily(context, on); refresh() })
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Meeting reminders", style = MaterialTheme.typography.titleMedium)
                        Text("10 minutes before the meetings you pick", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = s.meetingsOn, onCheckedChange = { on -> if (on) needPermission(); Reminders.setMeetingsOn(context, on); refresh() })
                }
            }
        }
        // Phone meetings and the group's own, so a reminder on either can be seen and removed.
        val mine = com.prism.music.ui.theme.LocalContainer.current.meetings.reminderList().filter { it.id in s.picked }
        Text("MEETINGS YOU ASKED FOR", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 24.dp, bottom = 6.dp))
        if (mine.isEmpty()) Text("Tap the bell on a meeting to add it here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp))
        mine.forEach { m ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(m.title, style = MaterialTheme.typography.bodyLarge); Text(daysText(m.days), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                TextButton(onClick = { Reminders.togglePicked(context, m.id); refresh() }) { Text("Remove") }
            }
        }
        Text("Reminders are set on this phone. They arrive within a minute or two of the time, never exactly on it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
        Spacer(Modifier.height(bottomPadding))
    }
    if (picking) {
        val state = rememberTimePickerState(initialHour = s.hour, initialMinute = s.minute, is24Hour = false)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Daily check-in time") },
            text = { TimePicker(state = state) },
            confirmButton = { TextButton(onClick = { needPermission(); Reminders.setDaily(context, true, state.hour, state.minute); refresh(); picking = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        )
    }
}


private fun openLink(context: android.content.Context, link: String) {
    // Only https links are opened, in the browser or the Zoom app.
    if (!link.startsWith("https://", ignoreCase = true)) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun clock(time: String): String = runCatching { java.time.LocalTime.parse(time).format(TIME_FORMAT) }.getOrDefault(time)

/** "My group": the schedule behind your group's code. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupTab(bottomPadding: Dp) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val group by c.meetings.group.collectAsState()
    var code by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val g = group
    if (g == null) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(16.dp))
            Text("Your group’s schedule", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Light)
            Text("Enter the code your group gave you. It is kept on this phone, and nothing else about you is sent.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(vertical = 12.dp))
            androidx.compose.material3.OutlinedTextField(
                value = code, onValueChange = { code = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(12); message = null }, singleLine = true,
                label = { Text("Group code") }, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters),
            )
            message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
            Button(
                onClick = { busy = true; scope.launch { message = when (c.meetings.unlock(code)) { "wrong" -> "That code isn’t right."; "offline" -> "Couldn’t reach the server. Try again with a connection."; else -> null }; busy = false } },
                enabled = code.length >= 3 && !busy, modifier = Modifier.padding(top = 16.dp).fillMaxWidth().height(52.dp),
            ) { Text(if (busy) "Checking…" else "Show my group") }
        }
        return
    }
    var day by rememberSaveable { mutableStateOf(java.time.LocalDate.now().let { if (it.dayOfWeek == java.time.DayOfWeek.SUNDAY) 0 else it.dayOfWeek.value }) }
    var open by remember { mutableStateOf<com.prism.music.data.anchorwave.GroupMeeting?>(null) }
    var picked by remember { mutableStateOf(Reminders.settings(context).picked) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val letters = listOf("S", "M", "T", "W", "T", "F", "S")
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
            Text(g.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (g.updated.isNotBlank()) Text("Updated ${g.updated}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            letters.forEachIndexed { d, l ->
                val on = day == d
                Surface(shape = RoundedCornerShape(16.dp), color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.clickable { day = d }) {
                    Column(Modifier.padding(horizontal = 11.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(l, fontWeight = FontWeight.Bold, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        Text(g.meetings.count { it.day == d }.toString(), style = MaterialTheme.typography.labelSmall, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        g.notes[day.toString()]?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
        val today = remember(g, day) { g.meetings.filter { it.day == day }.sortedBy { it.time } }
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = bottomPadding + 8.dp)) {
            if (today.isEmpty()) item { Text("No meetings listed for this day.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp)) }
            items(today, key = { it.id }) { m ->
                Row(Modifier.fillMaxWidth().clickable { open = m }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(clock(m.time), style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(78.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(m.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f, fill = false))
                            if (m.men) Text("  MEN", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            if (m.women) Text("  WOMEN", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(m.place + if (m.note.isNotBlank()) " · ${m.note}" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (m.link != null && m.link.startsWith("https://", true)) Button(onClick = { openLink(context, m.link) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) { Text("Join") }
                }
            }
            item { TextButton(onClick = { c.meetings.forgetGroup() }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("Use a different code") } }
        }
    }
    open?.let { m ->
        ModalBottomSheet(onDismissRequest = { open = null }) {
            val id = "grp:" + m.id
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 28.dp)) {
                Text(m.title, style = MaterialTheme.typography.headlineSmall)
                Text(listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")[m.day] + " · " + clock(m.time), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.padding(vertical = 14.dp).fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Where", color = MaterialTheme.colorScheme.onSurfaceVariant); Text(m.place, fontWeight = FontWeight.SemiBold) }
                        if (m.note.isNotBlank()) Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text("Note", color = MaterialTheme.colorScheme.onSurfaceVariant); Text(m.note, fontWeight = FontWeight.SemiBold) }
                    }
                }
                if (m.link != null && m.link.startsWith("https://", true)) Button(onClick = { openLink(context, m.link) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Join online") }
                OutlinedButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= 33 && id !in picked) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        Reminders.togglePicked(context, id); picked = Reminders.settings(context).picked
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) { Text(if (id in picked) "Reminder on" else "Remind me") }
                Text("Join opens the meeting’s link in your browser or Zoom. Only links starting with https are opened.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}
