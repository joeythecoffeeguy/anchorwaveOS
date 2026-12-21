package com.prism.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.music.BuildConfig
import com.prism.music.data.UpdateProgress
import com.prism.music.data.anchorwave.AutoUpdate
import com.prism.music.data.anchorwave.WhatsNew
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.components.pane
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons
import kotlinx.coroutines.launch

/** The banner on Today when a newer version exists. */
@Composable
fun UpdateNotice() {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val update by c.updates.available.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { c.updates.check() }
    val u = update ?: return
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth().clickable { nav.go("aw-update") }) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Update ready: version ${u.version}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("See what’s new", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
            }
            androidx.compose.material3.Icon(PrismIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/** What changed in the new version, then Download and install. */
@Composable
fun AnchorwaveUpdateScreen() {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val update by c.updates.available.collectAsState()
    val progress by c.updates.progress.collectAsState()
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Text("Update", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
        }
        val u = update
        if (u == null) {
            Text("Anchorwave is up to date.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(24.dp))
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
            Text("VERSION ${u.version}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.2.sp)
            Text("What’s new", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            NoteLines(u.notes.ifBlank { "A new version of Anchorwave." })
            Text("Your date, check-ins and contacts stay.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
        }
        Column(Modifier.padding(16.dp)) {
            when (val p = progress) {
                is UpdateProgress.Downloading -> {
                    if (p.fraction != null) LinearProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth()) else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Downloading… " + ((p.fraction ?: 0f) * 100).toInt() + "%") }
                }
                UpdateProgress.Installing -> Button(onClick = { c.updates.install(u) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Waiting for Android… tap to reopen") }
                UpdateProgress.NeedsPermission -> {
                    Text("To install updates, Android needs your OK once. Tap below, switch “Allow from this source” on, then come back and tap Update.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 10.dp))
                    Button(onClick = { context.startActivity(c.updates.permissionIntent().addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Allow installing updates") }
                    OutlinedButton(onClick = { c.updates.install(u) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Update") }
                }
                is UpdateProgress.Failed -> {
                    Text(p.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
                    Button(onClick = { c.updates.install(u) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Try again") }
                }
                else -> {
                    Button(onClick = { c.updates.install(u) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Download and update") }
                    Text("When it finishes, Android asks you to tap Update once.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
                }
            }
        }
    }
}

@Composable
private fun NoteLines(notes: String) {
    notes.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { it.removePrefix("- ").removePrefix("* ") }.forEach {
        Row(Modifier.padding(bottom = 8.dp)) { Text("•  ", color = MaterialTheme.colorScheme.primary); Text(it, style = MaterialTheme.typography.bodyLarge) }
    }
}

/** Settings → Updates. */
@Composable
fun AnchorwaveUpdatesSettingsScreen() {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val update by c.updates.available.collectAsState()
    var auto by remember { mutableStateOf(AutoUpdate.isOn(context)) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Text("Updates", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
        }
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.padding(16.dp).fillMaxWidth()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                        Text(status ?: if (update != null) "Version ${update!!.version} is ready" else "Up to date", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(enabled = !busy, onClick = {
                        busy = true; status = "Checking…"
                        scope.launch { status = runCatching { c.updates.checkNow() }.fold({ v -> if (v != null) "Version $v is ready" else "Up to date" }, { "Couldn’t reach the update page" }); busy = false }
                    }) { Text("Check now") }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Check for updates by itself", style = MaterialTheme.typography.titleMedium)
                        Text("About once a day, on Wi-Fi", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = auto, onCheckedChange = { auto = it; AutoUpdate.setOn(context, it) })
                }
            }
        }
        update?.let { Button(onClick = { nav.go("aw-update") }, modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(52.dp)) { Text("See version ${it.version}") } }
        Text(
            "Anchorwave asks GitHub, where its open-source code lives, if there is a newer version. Nothing about you is sent. An update is never installed without your tap.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp),
        )
    }
}

/** Shown once after the app is updated: what is new, as picture cards. Back and Continue both count as seen. */
@Composable
fun AnchorwaveWhatsNewScreen(onDone: () -> Unit) {
    val nav = LocalNavigator.current
    val hue = com.prism.music.ui.theme.PrismTokens::hue
    // Back counts as Continue, so the page does not come back on every launch.
    androidx.activity.compose.BackHandler(onBack = onDone)
    fun open(route: String) { onDone(); nav.go(route) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(60.dp)) {
            com.prism.music.ui.components.RoundAction(PrismIcons.ArrowBack, "Back", Modifier.align(Alignment.CenterStart).padding(start = 12.dp), glass = true, onClick = onDone)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.padding(start = 4.dp, bottom = 2.dp)) {
                Text("What\u2019s new", style = com.prism.music.ui.components.pageTitleStyle())
                com.prism.music.ui.components.Eyebrow("Version ${BuildConfig.VERSION_NAME}", Modifier.padding(top = 10.dp))
            }
            NewCard(PrismIcons.Journal, 5, "Journal", "A place of its own to write about your day.", 136.dp, Modifier.fillMaxWidth()) { open("aw-journal") }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NewCard(PrismIcons.Flame, 0, "My Motivations", "Your reasons, ready to read.", 96.dp, Modifier.weight(1f)) { open("aw-motivations") }
                NewCard(PrismIcons.Voice, 3, "Voice", "Say it instead of typing.", 96.dp, Modifier.weight(1f)) { open("aw-journal") }
            }
            Spacer(Modifier.height(4.dp))
            Group("Also new") {
                NavRow(PrismIcons.Note, "Notes on every talk", "Come back to the exact moment", hue = hue(2)) { open("aw-journal-list/talks") }
                NavRow(PrismIcons.Headphones, "Link a talk", "Tie an entry to what you heard", hue = hue(3)) { open("aw-journal") }
                NavRow(PrismIcons.Mood, "How the day felt", "A face for each day", hue = hue(1)) { open("aw-journal-calendar") }
                NavRow(PrismIcons.Sparkle, "Proper icons everywhere", "The old symbols are gone", hue = hue(6)) { onDone() }
            }
            Spacer(Modifier.height(4.dp))
        }
        com.prism.music.ui.components.PrismButton(onDone, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp).height(54.dp)) { Text("Continue") }
    }
}

/** A picture card on What's new: the split light on top with a large white icon, a title and one line under it. */
@Composable
private fun NewCard(icon: androidx.compose.ui.graphics.vector.ImageVector, hue: Int, title: String, line: String, picture: androidx.compose.ui.unit.Dp, modifier: Modifier, onClick: () -> Unit) {
    val ui = com.prism.music.ui.theme.LocalUi.current
    run {
        Column(modifier.pane(ui.card).clickable(onClickLabel = "Open $title", onClick = onClick)) {
            Box(Modifier.fillMaxWidth().height(picture).background(spectrumCard(hue)), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(icon, null, Modifier.height(picture * 0.42f).fillMaxWidth(), tint = Color.White)
            }
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 2)
            }
        }
    }
}
