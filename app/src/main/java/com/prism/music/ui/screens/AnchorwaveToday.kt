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

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())).uppercase(), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 20.dp))
        Text(greeting, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light, modifier = Modifier.padding(start = 4.dp, bottom = 14.dp))

        UpdateNotice()
        Spacer(Modifier.height(10.dp))
        // The day counter
        val start = since
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF19B3A1), Color(0xFF3E7BD6), Color(0xFF8E55C8))))
                .clickable { pickingDate = true }.padding(22.dp),
        ) {
            if (start == null) {
                Column {
                    Text("Add your sobriety date", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Text("Optional. It is used for your day counter and stays on this phone.", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.25f)) { Text("Choose a date", color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                }
            } else {
                val days = TodayStore.daysSince(start, today)
                val (y, m, d) = TodayStore.breakdown(start, today)
                val (reached, next) = TodayStore.milestones(start, today)
                Column {
                    Text("SOBER FOR", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelMedium, letterSpacing = 1.4.sp)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("%,d".format(days), color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Light)
                        Text(if (days == 1) "  day" else "  days", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 12.dp))
                    }
                    Text(
                        listOfNotNull(y.takeIf { it > 0 }?.let { if (it == 1) "1 year" else "$it years" }, m.takeIf { it > 0 }?.let { if (it == 1) "1 month" else "$it months" }, "$d ${if (d == 1) "day" else "days"}").joinToString(" · "),
                        color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(10.dp))
                    Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.22f)) {
                        Text(
                            if (reached != null) "Today: $reached" else "${next.first} in ${next.second} ${if (next.second == 1) "day" else "days"}",
                            color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        // The next meeting
        Spacer(Modifier.height(12.dp))
        NextMeetingCard()

        // The check-in
        Spacer(Modifier.height(12.dp))
        val done = checkIns.keys
        val doneToday = today in done
        Surface(shape = RoundedCornerShape(24.dp), color = scheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Daily check-in", style = MaterialTheme.typography.titleMedium)
                        val streak = store.streak(today)
                        Text((if (streak > 0) "$streak-day streak · " else "") + "stays on this phone", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                    Button(onClick = { checkingIn = true }) { Text(if (doneToday) "Edit" else "Start") }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    (6 downTo 0).map { today.minusDays(it.toLong()) }.forEach { day ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            val on = day in done
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).background(if (on) scheme.primary else Color.Transparent)
                                    .border(2.dp, if (day == today && !on) Color(0xFFC98A1B) else if (on) scheme.primary else scheme.outlineVariant, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { if (on) Text("✓", color = scheme.onPrimary, fontSize = 14.sp) }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        val nav = com.prism.music.ui.LocalNavigator.current
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFFBC56B), Color(0xFFF28A3C))))
                .clickable { nav.go("aw-struggle") }.padding(18.dp),
        ) {
            Column {
                Text("I’m struggling", style = MaterialTheme.typography.titleMedium, color = Color(0xFF3A1E00), fontWeight = FontWeight.Bold)
                Text("Help for right now", style = MaterialTheme.typography.bodySmall, color = Color(0xFF5B3300))
            }
        }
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

private fun LocalDate.coerceAtMost(max: LocalDate): LocalDate = if (isAfter(max)) max else this
