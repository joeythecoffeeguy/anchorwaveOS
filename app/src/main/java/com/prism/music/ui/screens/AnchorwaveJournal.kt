package com.prism.music.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prism.music.AppContainer
import com.prism.music.data.anchorwave.JournalEntry
import com.prism.music.data.anchorwave.JournalShelf
import com.prism.music.data.anchorwave.JournalStore
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.components.EmptyState
import com.prism.music.ui.components.Eyebrow
import com.prism.music.ui.components.PrismButton
import com.prism.music.ui.components.PrismOutlinedButton
import com.prism.music.ui.components.PrismSheet
import com.prism.music.ui.components.PrismTextButton
import com.prism.music.ui.components.PrismTextField
import com.prism.music.ui.components.RoundAction
import com.prism.music.ui.components.SearchField
import com.prism.music.ui.components.SubPage
import com.prism.music.ui.components.glassFill
import com.prism.music.ui.components.pane
import com.prism.music.ui.components.spectrumRing
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.LocalUi
import com.prism.music.ui.theme.PrismIcons
import com.prism.music.ui.theme.PrismTokens
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

// ---------------------------------------------------------------- Shared pieces (journal, entry, motivations)

/** The drawn icon for a name kept with a journal or a reason ([JournalStore.ICONS]). */
internal fun journalIcon(name: String): ImageVector = when (name) {
    "Heart" -> PrismIcons.Heart
    "Star" -> PrismIcons.Star
    "Sun" -> PrismIcons.Sun
    "Moon" -> PrismIcons.Moon
    "Flame" -> PrismIcons.Flame
    "Book" -> PrismIcons.Book
    "Note" -> PrismIcons.Note
    "Person" -> PrismIcons.Person
    else -> PrismIcons.Journal
}

/** A card's fill: two neighbours in the spectrum, corner to corner. */
internal fun spectrumCard(hue: Int): Brush = Brush.linearGradient(listOf(PrismTokens.hue(hue), PrismTokens.hue(hue + 1)))

/** The name of the journal an entry sits on. */
internal fun shelfName(shelves: List<JournalShelf>, id: String): String = when (id) {
    JournalStore.MAIN -> "Journal"
    JournalStore.TALKS -> "Notes on talks"
    else -> shelves.firstOrNull { it.id == id }?.name ?: "Journal"
}

internal fun shelfIcon(shelves: List<JournalShelf>, id: String): ImageVector = when (id) {
    JournalStore.MAIN -> PrismIcons.Journal
    JournalStore.TALKS -> PrismIcons.Headphones
    else -> journalIcon(shelves.firstOrNull { it.id == id }?.icon ?: "Journal")
}

/** "12:34", or "1:02:03" past the hour. */
internal fun journalClock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** Starts a new entry (kept as the store's draft until something is written) and opens the writing screen. */
internal fun startEntry(c: AppContainer, go: (String) -> Unit, journal: String = JournalStore.MAIN, text: String = "", day: LocalDate? = null) {
    val created = if (day == null || day == LocalDate.now()) System.currentTimeMillis()
    else day.atTime(LocalTime.NOON).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val entry = JournalEntry(id = JournalStore.newId(), created = created, journal = journal, text = text)
    c.journal.draft = entry
    go("aw-entry/${entry.id}")
}

/** A face for how the day felt: 1 (very low) to 5 (very good). Drawn, so it follows the ink of either theme. */
@Composable
internal fun MoodFace(mood: Int, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface) {
    val label = JournalStore.MOODS.getOrElse(mood - 1) { "" }
    Canvas(modifier.semantics { contentDescription = label }) {
        val w = size.minDimension
        val line = w * 0.075f
        val o = Offset((size.width - w) / 2, (size.height - w) / 2)
        drawCircle(tint, w / 2 - line, Offset(o.x + w / 2, o.y + w / 2), style = Stroke(line))
        drawCircle(tint, w * 0.055f, Offset(o.x + w * 0.36f, o.y + w * 0.41f))
        drawCircle(tint, w * 0.055f, Offset(o.x + w * 0.64f, o.y + w * 0.41f))
        // The mouth bends from a frown to a smile.
        val bend = (mood.coerceIn(1, 5) - 3) / 2f
        val y = o.y + w * (0.64f - bend * 0.04f)
        val mouth = Path().apply {
            moveTo(o.x + w * 0.34f, y)
            quadraticTo(o.x + w * 0.5f, y + bend * w * 0.2f, o.x + w * 0.66f, y)
        }
        drawPath(mouth, tint, style = Stroke(line, cap = StrokeCap.Round))
    }
}

/** A colour from the spectrum, for a journal or a reason. */
@Composable
internal fun HuePicker(selected: Int, onPick: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        PrismTokens.hues.forEachIndexed { i, hue ->
            val on = i == Math.floorMod(selected, PrismTokens.hues.size)
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(hue)
                    .then(if (on) Modifier.border(2.5.dp, scheme.onSurface, CircleShape) else Modifier)
                    .clickable(onClickLabel = "Colour ${i + 1}") { onPick(i) },
                contentAlignment = Alignment.Center,
            ) { if (on) Icon(PrismIcons.Check, "Picked", Modifier.size(18.dp), tint = Color.White) }
        }
    }
}

/** One of a few icons, on a tile of the chosen colour when picked. */
@Composable
internal fun IconPicker(names: List<String>, selected: String, hue: Int, onPick: (String) -> Unit) {
    val ui = LocalUi.current
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        names.forEach { name ->
            val on = name == selected
            Box(
                Modifier.size(46.dp).clip(ui.smallArt).background(if (on) PrismTokens.hue(hue) else glassFill(1.4f))
                    .clickable(onClickLabel = name) { onPick(name) },
                contentAlignment = Alignment.Center,
            ) { Icon(journalIcon(name), name, Modifier.size(22.dp), tint = if (on) Color.White else scheme.onSurfaceVariant) }
        }
    }
}

/** Asks before something is removed for good. */
@Composable
internal fun ConfirmSheet(title: String, body: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    PrismSheet(onDismiss) { close ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            PrismButton({ close(onConfirm) }, Modifier.fillMaxWidth()) { Text(confirm) }
            PrismTextButton({ close {} }, Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }
}

/** A row inside a group: a colour tile with an icon, a name, a count and a chevron (and a pencil for the person's own). */
@Composable
private fun ShelfRow(icon: ImageVector, hue: Color, title: String, count: Int, onEdit: (() -> Unit)? = null, onClick: () -> Unit) {
    val ui = LocalUi.current
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 16.dp, top = ui.gap(11.dp), bottom = ui.gap(11.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(ui.smallArt).background(hue), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(20.dp), tint = Color.White) }
        Spacer(Modifier.width(14.dp))
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onEdit != null) Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClickLabel = "Edit $title", onClick = onEdit), contentAlignment = Alignment.Center) {
            Icon(PrismIcons.Edit, "Edit $title", Modifier.size(17.dp), tint = scheme.onSurfaceVariant)
        }
        Text("$count", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 10.dp))
        Icon(PrismIcons.ChevronRight, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------- Journal home

/** The journal: how much has been written, a question for today, the journals, and the way to the calendar and My Motivations. */
@Composable
fun AnchorwaveJournalScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val ui = LocalUi.current
    val scheme = MaterialTheme.colorScheme
    val entries by c.journal.entries.collectAsState()
    val shelves by c.journal.shelves.collectAsState()
    val today = LocalDate.now()
    val question = JournalStore.promptFor(today)
    var editing by remember { mutableStateOf<JournalShelf?>(null) }

    SubPage("Journal", bottomPadding, horizontalPadding = 16.dp, spacing = 14.dp) {
        item(key = "stats") {
            val thisYear = entries.filter { it.day.year == today.year }
            Row(Modifier.fillMaxWidth().pane(ui.card).padding(vertical = 18.dp)) {
                Stat("${thisYear.size}", "entries this year", Modifier.weight(1f))
                Stat("${thisYear.map { it.day }.toSet().size}", "days written", Modifier.weight(1f))
                Stat("${c.journal.streak(today)}", "days in a row", Modifier.weight(1f))
            }
        }
        item(key = "new") {
            PrismButton({ startEntry(c, nav::go) }, Modifier.fillMaxWidth().height(52.dp)) {
                Icon(PrismIcons.Add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("New entry")
            }
        }
        item(key = "question") {
            Column(Modifier.fillMaxWidth().pane(ui.card).clickable(onClickLabel = "Write about it") { startEntry(c, nav::go, text = question + "\n\n") }.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(PrismIcons.Sparkle, null, Modifier.size(15.dp), tint = PrismTokens.hue(2))
                    Spacer(Modifier.width(7.dp))
                    Eyebrow("Today's question", color = PrismTokens.hue(2))
                }
                Spacer(Modifier.height(6.dp))
                Text(question, style = MaterialTheme.typography.titleMedium)
            }
        }
        item(key = "journals") {
            Group("Journals") {
                ShelfRow(PrismIcons.Rows, PrismTokens.hue(4), "All entries", entries.size) { nav.go("aw-journal-list/all") }
                ShelfRow(PrismIcons.Journal, PrismTokens.hue(5), "Journal", entries.count { it.journal == JournalStore.MAIN }) { nav.go("aw-journal-list/main") }
                shelves.forEach { shelf ->
                    ShelfRow(journalIcon(shelf.icon), PrismTokens.hue(shelf.hue), shelf.name, entries.count { it.journal == shelf.id }, onEdit = { editing = shelf }) { nav.go("aw-journal-list/${shelf.id}") }
                }
                ShelfRow(PrismIcons.Headphones, PrismTokens.hue(3), "Notes on talks", entries.count { it.journal == JournalStore.TALKS }) { nav.go("aw-journal-list/talks") }
                HorizontalDivider(Modifier.padding(start = 64.dp), color = scheme.onSurface.copy(alpha = 0.07f))
                Row(
                    Modifier.fillMaxWidth().clickable { editing = JournalShelf(JournalStore.newId(), "", hue = shelves.size, icon = "Heart") }.padding(horizontal = 16.dp, vertical = ui.gap(11.dp)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(34.dp).clip(ui.smallArt).background(glassFill(1.6f)), contentAlignment = Alignment.Center) { Icon(PrismIcons.Add, null, Modifier.size(20.dp), tint = scheme.onSurface) }
                    Spacer(Modifier.width(14.dp))
                    Text("New journal", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        item(key = "more") {
            Group("More") {
                NavRow(PrismIcons.Calendar, "Calendar", "The days you wrote", hue = PrismTokens.hue(1)) { nav.go("aw-journal-calendar") }
                NavRow(PrismIcons.Flame, "My Motivations", "Your reasons", hue = PrismTokens.hue(0)) { nav.go("aw-motivations") }
            }
        }
        item(key = "private") {
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PrismIcons.Lock, null, Modifier.size(14.dp), tint = scheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text("What you write stays on this phone.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
    }

    editing?.let { shelf -> ShelfSheet(shelf, isNew = shelves.none { it.id == shelf.id }, onDismiss = { editing = null }) }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Add, rename or delete one of the person's own journals. */
@Composable
private fun ShelfSheet(shelf: JournalShelf, isNew: Boolean, onDismiss: () -> Unit) {
    val store = LocalContainer.current.journal
    var name by remember { mutableStateOf(shelf.name) }
    var hue by remember { mutableStateOf(shelf.hue) }
    var icon by remember { mutableStateOf(shelf.icon) }
    var deleting by remember { mutableStateOf(false) }
    PrismSheet(onDismiss) { close ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (isNew) "New journal" else "Edit journal", style = MaterialTheme.typography.titleLarge)
            PrismTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            Eyebrow("Colour")
            HuePicker(hue) { hue = it }
            Eyebrow("Icon")
            IconPicker(JournalStore.ICONS, icon, hue) { icon = it }
            Spacer(Modifier.height(2.dp))
            PrismButton({ close { store.saveShelf(shelf.copy(name = name.trim(), hue = hue, icon = icon)) } }, Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { Text("Save") }
            if (!isNew) {
                if (!deleting) PrismTextButton({ deleting = true }, Modifier.fillMaxWidth()) {
                    Icon(PrismIcons.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Delete this journal")
                } else {
                    Text("Its entries are kept. They move to Journal.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PrismOutlinedButton({ close { store.deleteShelf(shelf.id) } }, Modifier.fillMaxWidth()) { Text("Delete the journal") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Entries of one journal

private val DAY_TIME = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())

/** One entry in a list: its title or first line, the day, and small marks for what is kept with it. */
@Composable
internal fun JournalEntryRow(entry: JournalEntry, onClick: () -> Unit) {
    val ui = LocalUi.current
    val scheme = MaterialTheme.colorScheme
    val firstLine = entry.text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    val heading = entry.title.ifBlank { firstLine }.ifBlank { if (entry.voices.isNotEmpty()) "Voice note" else if (entry.photos.isNotEmpty()) "Picture" else "Entry" }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = ui.gap(12.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(heading, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (entry.title.isNotBlank() && firstLine.isNotBlank()) Text(firstLine, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(entry.day.format(DAY_TIME), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
                if (entry.photos.isNotEmpty()) Icon(PrismIcons.Photo, "Has a picture", Modifier.size(13.dp), tint = scheme.onSurfaceVariant)
                if (entry.voices.isNotEmpty()) Icon(PrismIcons.Voice, "Has a voice note", Modifier.size(13.dp), tint = scheme.onSurfaceVariant)
                if (entry.talkId != null) {
                    Icon(PrismIcons.Headphones, "Linked talk", Modifier.size(13.dp), tint = scheme.onSurfaceVariant)
                    Text(
                        entry.talkTitle + (entry.positionMs?.let { " · " + journalClock(it) } ?: ""), Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        entry.mood?.let { Spacer(Modifier.width(10.dp)); MoodFace(it, Modifier.size(22.dp), scheme.onSurfaceVariant) }
        Spacer(Modifier.width(8.dp))
        Icon(PrismIcons.ChevronRight, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
    }
}

/** The entries of one journal ([shelf]: all, main, talks or a journal's id), by month, with a search field. */
@Composable
fun AnchorwaveJournalListScreen(shelf: String, bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val scheme = MaterialTheme.colorScheme
    val entries by c.journal.entries.collectAsState()
    val shelves by c.journal.shelves.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val title = if (shelf == "all") "All entries" else shelfName(shelves, shelf)
    val mine = remember(entries, shelf) { if (shelf == "all") entries else entries.filter { it.journal == shelf } }
    val found = remember(mine, query) {
        val q = query.trim()
        if (q.isEmpty()) mine else mine.filter { e ->
            e.title.contains(q, true) || e.text.contains(q, true) || e.talkTitle.contains(q, true) || e.talkArtist.contains(q, true) || e.feelings.any { it.contains(q, true) }
        }
    }
    val months = remember(found) { found.groupBy { YearMonth.from(it.day) }.toList() }
    val canAdd = shelf != JournalStore.TALKS

    SubPage(
        title, bottomPadding, horizontalPadding = 16.dp, spacing = 16.dp,
        actions = { if (canAdd) RoundAction(PrismIcons.Add, "New entry", glass = true) { startEntry(c, nav::go, journal = if (shelf == "all") JournalStore.MAIN else shelf) } },
    ) {
        if (mine.isNotEmpty()) item(key = "search") { SearchField(query, "Search your entries", { query = it }) }
        when {
            mine.isEmpty() -> item(key = "empty") {
                if (shelf == JournalStore.TALKS) EmptyState(PrismIcons.Headphones, "No notes on talks yet", "While a talk plays, tap Notes in the player to write at that moment.")
                else EmptyState(PrismIcons.Journal, "Nothing written yet", "Tap the plus to write your first entry. It stays on this phone.")
            }
            found.isEmpty() -> item(key = "none") { EmptyState(PrismIcons.Search, "Nothing found", "Try another word.") }
            else -> months.forEach { (month, list) ->
                item(key = "m:$month") {
                    Group(month.format(MONTH)) {
                        list.forEachIndexed { i, e ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = scheme.onSurface.copy(alpha = 0.07f))
                            JournalEntryRow(e) { nav.go("aw-entry/${e.id}") }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Calendar

private val START_MONTH: YearMonth = YearMonth.of(2000, 1)
private const val MONTHS = 12 * 200
private val DAY_LONG = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())

/** A month at a time: a dot on the days with something written, a ring on the days with a check-in. Tap a day to read it. */
@Composable
fun AnchorwaveJournalCalendarScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val ui = LocalUi.current
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val entries by c.journal.entries.collectAsState()
    val checkIns by c.today.checkIns.collectAsState()
    val today = LocalDate.now()
    val byDay = remember(entries) { entries.groupBy { it.day } }
    var picked by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<LocalDate, String>({ it.toString() }, { LocalDate.parse(it) })) { mutableStateOf(today) }
    val startPage = (today.year - START_MONTH.year) * 12 + today.monthValue - 1
    val pager = rememberPagerState(initialPage = startPage) { MONTHS }
    val showing = START_MONTH.plusMonths(pager.currentPage.toLong())
    val firstDay = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }

    SubPage("Calendar", bottomPadding, horizontalPadding = 16.dp, spacing = 16.dp) {
        item(key = "month") {
            Column(Modifier.fillMaxWidth().pane(ui.card).padding(vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    // The back arrow doubles as "earlier"; the chevron is "later".
                    RoundAction(PrismIcons.ArrowBack, "Earlier month") { scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) } }
                    Text(showing.format(MONTH), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    RoundAction(PrismIcons.ChevronRight, "Later month") { scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(MONTHS - 1)) } }
                }
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
                    (0 until 7).forEach { i ->
                        Text(
                            firstDay.plus(i.toLong()).getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f),
                            style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        )
                    }
                }
                HorizontalPager(pager, Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
                    val month = START_MONTH.plusMonths(page.toLong())
                    val lead = Math.floorMod(month.atDay(1).dayOfWeek.value - firstDay.value, 7)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                        // Always six weeks, so the card keeps its height from month to month.
                        (0 until 6).forEach { week ->
                            Row(Modifier.fillMaxWidth()) {
                                (0 until 7).forEach { col ->
                                    val n = week * 7 + col - lead + 1
                                    if (n < 1 || n > month.lengthOfMonth()) Spacer(Modifier.weight(1f).aspectRatio(1f))
                                    else {
                                        val day = month.atDay(n)
                                        DayCell(n, day == picked, day == today, wrote = day in byDay, checkedIn = day in checkIns, modifier = Modifier.weight(1f)) { picked = day }
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(scheme.onSurface))
                    Text("Wrote", Modifier.padding(start = 6.dp, end = 18.dp), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    Box(Modifier.size(7.dp).border(1.5.dp, PrismTokens.hue(3), CircleShape))
                    Text("Checked in", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                }
            }
        }
        item(key = "day") {
            val list = byDay[picked].orEmpty()
            val checkIn = checkIns[picked]
            Group(picked.format(DAY_LONG)) {
                if (checkIn != null) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(PrismIcons.Check, null, Modifier.size(18.dp), tint = PrismTokens.hue(3))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Checked in", style = MaterialTheme.typography.bodyLarge)
                            val felt = checkIn.feelings.joinToString(", ")
                            if (felt.isNotBlank()) Text(felt, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                    }
                }
                list.forEachIndexed { i, e ->
                    if (i > 0 || checkIn != null) HorizontalDivider(Modifier.padding(start = 16.dp), color = scheme.onSurface.copy(alpha = 0.07f))
                    JournalEntryRow(e) { nav.go("aw-entry/${e.id}") }
                }
                if (list.isEmpty() && checkIn == null) Note("Nothing written on this day.")
                if (!picked.isAfter(today)) Row(
                    Modifier.fillMaxWidth().clickable { startEntry(c, nav::go, day = picked) }.padding(horizontal = 16.dp, vertical = ui.gap(12.dp)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(PrismIcons.Add, null, Modifier.size(20.dp), tint = scheme.onSurface)
                    Spacer(Modifier.width(12.dp))
                    Text(if (picked == today) "Write for today" else "Write for this day", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun DayCell(n: Int, picked: Boolean, today: Boolean, wrote: Boolean, checkedIn: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape)
                .then(if (picked) Modifier.background(glassFill(2.4f)).spectrumRing(CircleShape) else Modifier)
                .clickable(onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text(
                "$n", style = MaterialTheme.typography.bodyMedium, fontWeight = if (today) FontWeight.Bold else FontWeight.Normal,
                color = if (today || picked) scheme.onSurface else scheme.onSurface.copy(alpha = 0.8f),
            )
            Row(Modifier.height(8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (wrote) Box(Modifier.size(5.dp).clip(CircleShape).background(scheme.onSurface))
                if (checkedIn) Box(Modifier.size(6.dp).border(1.5.dp, PrismTokens.hue(3), CircleShape))
            }
        }
    }
}
