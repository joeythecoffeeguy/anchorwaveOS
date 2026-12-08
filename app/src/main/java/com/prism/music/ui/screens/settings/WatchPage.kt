package com.prism.music.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.music.data.anchorwave.WatchAppStatus
import com.prism.music.data.anchorwave.WatchEntry
import com.prism.music.data.anchorwave.WatchInstaller
import com.prism.music.data.anchorwave.WatchPairingState
import com.prism.music.data.anchorwave.WatchUpdateState
import com.prism.music.data.prefs.AppSettings
import com.prism.music.ui.screens.SettingEntry

private val page = SettingsPageId.WATCH
private const val WATCHES = "Your watch"
private const val FIRST = "Install with Wireless debugging"

/** A watch, drawn in the line style of the other root icons. */
val WatchIcon: ImageVector by lazy {
    ImageVector.Builder("Watch", 24.dp, 24.dp, 24f, 24f).apply {
        val ink = SolidColor(Color.Black)
        fun line(build: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) =
            path(stroke = ink, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = build)
        // The case.
        line {
            moveTo(9f, 6.5f); horizontalLineTo(15f)
            arcTo(2.5f, 2.5f, 0f, false, true, 17.5f, 9f); verticalLineTo(15f)
            arcTo(2.5f, 2.5f, 0f, false, true, 15f, 17.5f); horizontalLineTo(9f)
            arcTo(2.5f, 2.5f, 0f, false, true, 6.5f, 15f); verticalLineTo(9f)
            arcTo(2.5f, 2.5f, 0f, false, true, 9f, 6.5f); close()
        }
        // The straps.
        line { moveTo(9f, 6.5f); lineTo(9.6f, 3f); horizontalLineTo(14.4f); lineTo(15f, 6.5f) }
        line { moveTo(9f, 17.5f); lineTo(9.6f, 21f); horizontalLineTo(14.4f); lineTo(15f, 17.5f) }
        // The hands.
        line { moveTo(12f, 10f); verticalLineTo(12.3f); lineTo(13.6f, 13.3f) }
    }.build()
}

private fun lineIcon(name: String, draw: androidx.compose.ui.graphics.vector.ImageVector.Builder.((androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) -> Unit) -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        val ink = SolidColor(Color.Black)
        draw { build -> path(stroke = ink, strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = build) }
    }.build()

/** The Anchorwave group's icons on the Settings root: a bell, an alarm clock, and an arrow into a circle. */
val AwBellIcon: ImageVector by lazy {
    lineIcon("AwBell") { line ->
        line { moveTo(6f, 16.5f); verticalLineTo(11f); arcTo(6f, 6f, 0f, false, true, 18f, 11f); verticalLineTo(16.5f); lineTo(19.5f, 18.5f); horizontalLineTo(4.5f); close() }
        line { moveTo(10f, 20.5f); arcTo(2f, 2f, 0f, false, false, 14f, 20.5f) }
    }
}
val AwAlarmIcon: ImageVector by lazy {
    lineIcon("AwAlarm") { line ->
        line { moveTo(19f, 13f); arcTo(7f, 7f, 0f, true, true, 5f, 13f); arcTo(7f, 7f, 0f, true, true, 19f, 13f); close() }
        line { moveTo(12f, 9.5f); verticalLineTo(13f); lineTo(14.3f, 14.6f) }
        line { moveTo(4.5f, 5.5f); lineTo(7f, 3.5f) }
        line { moveTo(19.5f, 5.5f); lineTo(17f, 3.5f) }
    }
}
val AwUpdateIcon: ImageVector by lazy {
    lineIcon("AwUpdate") { line ->
        line { moveTo(20.5f, 12f); arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f); arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 12f); close() }
        line { moveTo(12f, 7.5f); verticalLineTo(15.5f) }
        line { moveTo(8.5f, 12.5f); lineTo(12f, 16f); lineTo(15.5f, 12.5f) }
    }
}

private fun statusLine(w: WatchEntry): String = when (w.status) {
    WatchAppStatus.CHECKING -> "Checking…"
    WatchAppStatus.UP_TO_DATE -> "Up to date" + (w.versionName?.let { " · $it" } ?: "")
    WatchAppStatus.UPDATE_AVAILABLE -> "Update available" + (w.versionName?.let { " · has $it" } ?: "")
    WatchAppStatus.NOT_INSTALLED -> "Not installed, or an older version that can’t answer"
}

/**
 * Settings → Anchorwave for Wear OS: the watches paired with this phone, whether each has this phone's build of the
 * watch app, a one-tap update for one that has it, and the first install over the watch's Wireless debugging.
 */
@Composable
fun WatchPage(bottomPadding: Dp, find: String? = null, showBack: Boolean = true, onSearch: (() -> Unit)? = null) {
    val context = LocalContext.current
    val watches by WatchInstaller.watches.collectAsState()
    val update by WatchInstaller.update.collectAsState()
    val pairing by WatchInstaller.pairing.collectAsState()
    var code by rememberSaveable { mutableStateOf("") }
    val carried = WatchInstaller.available(context)
    LaunchedEffect(Unit) { WatchInstaller.refresh(context) }
    DisposableEffect(Unit) { onDispose { WatchInstaller.stopPairing() } }
    val list = watches

    SettingsPageScaffold(page.title, bottomPadding, showBack = showBack, onSearch = onSearch, find = find) {
        group(WATCHES) {
            when {
                !carried -> Note("This build has no watch app inside it.")
                list == null -> Note("Looking for your watch…")
                list.isEmpty() -> Note("No watch is connected to this phone right now. Check that it is paired and Bluetooth is on.")
                else -> list.forEach { w ->
                    LinkRow(w.name, value = statusLine(w), action = true) { WatchInstaller.refresh(context) }
                    if (w.status == WatchAppStatus.UPDATE_AVAILABLE) {
                        val mine = (update as? WatchUpdateState.Sending)?.nodeId == w.nodeId
                        LinkRow(
                            if (mine) "Sending to the watch…" else "Update the watch app",
                            value = if (mine) "A few minutes over Bluetooth. Keep the watch close." else "Sends this phone’s version over Bluetooth",
                            enabled = update !is WatchUpdateState.Sending, action = true,
                        ) { WatchInstaller.sendUpdate(context, w.nodeId) }
                    }
                    when (val u = update) {
                        is WatchUpdateState.Sent -> if (u.nodeId == w.nodeId) Note("Sent. If the watch asks, tap Install (or Update) on it.")
                        is WatchUpdateState.Failed -> if (u.nodeId == w.nodeId) Note("It didn’t go through: ${u.reason}. Try again with the watch close.")
                        else -> Unit
                    }
                }
            }
        }
        if (carried) group(FIRST) {
            Note(
                "For the first time, or when the update above isn’t offered. Phone and watch on the same Wi-Fi.\n\n" +
                    "On the watch:\n" +
                    "1. Settings → About watch → Software information → tap Software version 7 times.\n" +
                    "2. Settings → Developer options → turn on ADB debugging, then Wireless debugging.\n" +
                    "3. In Wireless debugging, tap Pair new device. A 6-digit code shows. Keep that screen open.",
            )
            when (val p = pairing) {
                WatchPairingState.Idle -> LinkRow("Find my watch", value = "Do this once the code is showing", action = true) { WatchInstaller.startPairing(context) }
                WatchPairingState.Searching -> LinkRow("Looking for the watch…", value = "Keep the code showing on the watch. Tap to stop.", action = true) { WatchInstaller.stopPairing() }
                is WatchPairingState.Found -> {
                    Note("Watch found. Type the 6-digit code it shows.")
                    CodeField(code) { code = it }
                    LinkRow("Install on the watch", enabled = code.length == 6, action = true) {
                        WatchInstaller.pairAndInstall(context, list?.singleOrNull()?.nodeId, code)
                    }
                }
                WatchPairingState.Pairing -> Note("Pairing…")
                WatchPairingState.Installing -> Note("Installing on the watch… about a minute. Keep both screens on.")
                WatchPairingState.Installed -> Note("Installed. Anchorwave opened on the watch. You can turn Wireless debugging off again.")
                is WatchPairingState.Failed -> {
                    Note("It didn’t work: ${p.reason}")
                    LinkRow("Try again", value = "Get a new code on the watch first (Pair new device)", action = true) {
                        code = ""
                        WatchInstaller.startPairing(context)
                    }
                }
            }
        }
    }
}

/** A few plain lines inside a settings card. */
@Composable
private fun Note(text: String) {
    Text(
        text, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
    )
}

/** The six digits the watch shows. */
@Composable
private fun CodeField(code: String, onChange: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(scheme.onSurface.copy(alpha = 0.08f)).padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (code.isEmpty()) Text("000000", style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 8.sp), color = scheme.onSurface.copy(alpha = 0.25f))
            BasicTextField(
                code, { v -> onChange(v.filter(Char::isDigit).take(6)) },
                Modifier.fillMaxWidth(), singleLine = true,
                textStyle = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 8.sp, color = scheme.onSurface, textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                cursorBrush = SolidColor(scheme.primary),
            )
        }
    }
}

/** The root's line for the watch: what is known of the watch app, once looked for. */
fun watchValue(s: AppSettings, dark: Boolean): String {
    val w = WatchInstaller.watches.value?.firstOrNull() ?: return "Install or update the watch app"
    return when (w.status) {
        WatchAppStatus.UP_TO_DATE -> "Up to date"
        WatchAppStatus.UPDATE_AVAILABLE -> "Update available"
        WatchAppStatus.CHECKING -> "Checking…"
        WatchAppStatus.NOT_INSTALLED -> "Install on your watch"
    }
}

val watchLookKeys: List<String> = emptyList()
val watchOldGroups: Map<String, String> = emptyMap()
val watchIndex: List<SettingEntry> by lazy {
    listOf(
        SettingEntry(page, WATCHES, "Update the watch app", "wear os galaxy watch smartwatch install update"),
        SettingEntry(page, FIRST, "Install on the watch", "wear os galaxy watch wireless debugging adb pair code"),
    )
}
