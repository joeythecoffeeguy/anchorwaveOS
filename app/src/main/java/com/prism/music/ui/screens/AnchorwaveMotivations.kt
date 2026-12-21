package com.prism.music.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prism.music.data.anchorwave.JournalStore
import com.prism.music.data.anchorwave.Motivation
import com.prism.music.data.anchorwave.MotivationStore
import com.prism.music.data.anchorwave.Reminders
import com.prism.music.ui.components.EmptyState
import com.prism.music.ui.components.Eyebrow
import com.prism.music.ui.components.PrismButton
import com.prism.music.ui.components.PrismChip
import com.prism.music.ui.components.PrismOutlinedButton
import com.prism.music.ui.components.PrismSheet
import com.prism.music.ui.components.PrismTextButton
import com.prism.music.ui.components.PrismTextField
import com.prism.music.ui.components.RoundAction
import com.prism.music.ui.components.SubPage
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.LocalUi
import com.prism.music.ui.theme.PrismIcons
import com.prism.music.ui.theme.PrismTokens
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** "8:00" or "8:00 AM", as the phone writes the time. */
private fun timeText(minutes: Int): String =
    LocalTime.of((minutes / 60).coerceIn(0, 23), minutes % 60).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

/** My Motivations: the person's own reasons as cards to swipe through, each with a daily reminder if they want one. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AnchorwaveMotivationsScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val ui = LocalUi.current
    val scheme = MaterialTheme.colorScheme
    val store = c.motivations
    val list by store.list.collectAsState()
    var editing by remember { mutableStateOf<Motivation?>(null) }
    var timing by remember { mutableStateOf<Motivation?>(null) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun save(m: Motivation) { store.save(m); Reminders.schedule(context) }
    fun blank() = Motivation(JournalStore.newId(), "", hue = list.size, icon = MotivationStore.ICONS[list.size % MotivationStore.ICONS.size])

    SubPage(
        "My Motivations", bottomPadding, spacing = 18.dp,
        actions = { RoundAction(PrismIcons.Add, "Add a reason", glass = true) { editing = blank() } },
    ) {
        if (list.isEmpty()) item(key = "empty") {
            EmptyState(PrismIcons.Flame, "Why you are doing this", "Add your own reasons, or tap an idea below. They are here to read when a day is hard.")
        } else {
            item(key = "cards") {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list, key = { it.id }) { m ->
                        Box(Modifier.width(if (list.size == 1) 328.dp else 272.dp).height(164.dp).clip(ui.card).background(spectrumCard(m.hue)).clickable(onClickLabel = "Edit") { editing = m }.padding(18.dp)) {
                            Icon(journalIcon(m.icon), null, Modifier.size(28.dp).align(Alignment.TopStart), tint = Color.White)
                            Text(
                                m.text, Modifier.align(Alignment.BottomStart), color = Color.White,
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            item(key = "reasons") {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    Group("Your reasons") {
                        list.forEachIndexed { i, m ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 64.dp), color = scheme.onSurface.copy(alpha = 0.07f))
                            Row(
                                Modifier.fillMaxWidth().clickable(onClickLabel = "Edit") { editing = m }.padding(start = 16.dp, end = 8.dp, top = ui.gap(9.dp), bottom = ui.gap(9.dp)),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(34.dp).clip(ui.smallArt).background(PrismTokens.hue(m.hue)), contentAlignment = Alignment.Center) {
                                    Icon(journalIcon(m.icon), null, Modifier.size(20.dp), tint = Color.White)
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(m.text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val at = m.remindAt
                                    Text(
                                        if (at != null) "Every day at " + timeText(at) else "No reminder", style = MaterialTheme.typography.bodySmall,
                                        color = if (at != null) scheme.primary else scheme.onSurfaceVariant,
                                    )
                                }
                                val on = m.remindAt != null
                                Box(
                                    Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = if (on) "Change the reminder" else "Set a daily reminder") { timing = m },
                                    contentAlignment = Alignment.Center,
                                ) { Icon(PrismIcons.Bell, if (on) "Reminder on" else "Reminder off", Modifier.size(21.dp), tint = if (on) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.6f)) }
                            }
                        }
                    }
                }
            }
        }
        val ideas = MotivationStore.IDEAS.filter { idea -> list.none { it.text.equals(idea, ignoreCase = true) } }
        if (ideas.isNotEmpty()) item(key = "ideas") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Eyebrow("Ideas", Modifier.padding(start = 12.dp, bottom = 10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ideas.forEach { idea -> PrismChip(false, { save(blank().copy(text = idea)) }, idea) }
                }
            }
        }
        item(key = "private") {
            Row(Modifier.padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PrismIcons.Lock, null, Modifier.size(14.dp), tint = scheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text("A reminder only says \"A reminder from you\".", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
    }

    editing?.let { m ->
        val isNew = list.none { it.id == m.id }
        var text by remember(m.id) { mutableStateOf(m.text) }
        var hue by remember(m.id) { mutableStateOf(m.hue) }
        var icon by remember(m.id) { mutableStateOf(m.icon) }
        var deleting by remember(m.id) { mutableStateOf(false) }
        PrismSheet({ editing = null }) { close ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (isNew) "A new reason" else "Your reason", style = MaterialTheme.typography.titleLarge)
                PrismTextField(text, { text = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("In your own words") }, maxLines = 3)
                Eyebrow("Colour")
                HuePicker(hue) { hue = it }
                Eyebrow("Icon")
                IconPicker(MotivationStore.ICONS, icon, hue) { icon = it }
                Spacer(Modifier.height(2.dp))
                PrismButton({ close { save(m.copy(text = text.trim(), hue = hue, icon = icon)) } }, Modifier.fillMaxWidth(), enabled = text.isNotBlank()) { Text("Save") }
                if (!isNew) {
                    if (!deleting) PrismTextButton({ deleting = true }, Modifier.fillMaxWidth()) {
                        Icon(PrismIcons.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Delete this reason")
                    } else {
                        Text("It is removed, with its reminder.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        PrismOutlinedButton({ close { store.delete(m.id); Reminders.schedule(context) } }, Modifier.fillMaxWidth()) { Text("Delete the reason") }
                    }
                }
            }
        }
    }

    timing?.let { m ->
        val start = m.remindAt ?: (8 * 60)
        val state = rememberTimePickerState(initialHour = start / 60, initialMinute = start % 60, is24Hour = android.text.format.DateFormat.is24HourFormat(context))
        PrismSheet({ timing = null }) { close ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Remind me every day at", Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge)
                TimePicker(state)
                PrismButton({
                    close {
                        if (Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        save(m.copy(remindAt = state.hour * 60 + state.minute))
                    }
                }, Modifier.fillMaxWidth()) { Text("Set the reminder") }
                if (m.remindAt != null) PrismTextButton({ close { save(m.copy(remindAt = null)) } }, Modifier.fillMaxWidth()) { Text("No reminder") }
                else PrismTextButton({ close {} }, Modifier.fillMaxWidth()) { Text("Cancel") }
            }
        }
    }
}
