package com.prism.music.ui.screens

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.material3.Switch
import androidx.compose.runtime.collectAsState
import com.prism.music.data.anchorwave.AwPush
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.components.rememberResumeCount
import com.prism.music.ui.theme.PrismIcons

/** What Anchorwave may do on this phone, read fresh each time the screen comes back to the front. */
object SetupState {
    fun notifications(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun exactAlarms(c: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || runCatching { (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms() }.getOrDefault(false)
    fun background(c: Context): Boolean =
        runCatching { (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName) }.getOrDefault(false)
    val samsung: Boolean get() = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    private fun prefs(c: Context) = c.getSharedPreferences("anchorwave_setup", Context.MODE_PRIVATE)
    /** Whether the setup screen should open by itself: once, and only if something is still off. */
    fun due(c: Context): Boolean = !prefs(c).getBoolean("seen", false) && (!notifications(c) || !background(c))
    fun markSeen(c: Context) = prefs(c).edit().putBoolean("seen", true).apply()
}

private class SetupItem(val mark: androidx.compose.ui.graphics.vector.ImageVector, val title: String, val detail: String, val on: Boolean, val explainTitle: String, val explain: String, val action: String, val run: () -> Unit)

/**
 * One place to switch on what Anchorwave needs: notifications, on-time reminders and running in the background. Each one is
 * explained in plain words first, then Android's own popup is shown over the app. Only Samsung's "sleeping apps" has no popup;
 * for that one the right settings page is opened.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnchorwaveSetupScreen(bottomPadding: Dp) {
    val context = LocalContext.current
    val nav = LocalNavigator.current
    val resumed = rememberResumeCount()
    var tick by remember { mutableIntStateOf(0) }
    var asking by remember { mutableStateOf<SetupItem?>(null) }
    val back = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }
    var askedAt by remember { mutableStateOf(0L) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        tick++
        // Android shows its popup only so many times. When it answers at once without showing one, open the app's notification settings instead.
        if (!granted && System.currentTimeMillis() - askedAt < 500) runCatching { back.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
    }
    fun open(intent: Intent) { runCatching { back.launch(intent) }.onFailure { runCatching { back.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))) } } }
    val appSettings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))

    val items = remember(resumed, tick) {
        SetupState.markSeen(context)
        listOfNotNull(
            SetupItem(
                PrismIcons.Bell, "Notifications", "Reminders, and your turn in a Meeting Room", SetupState.notifications(context),
                "Turn on notifications?",
                "Anchorwave uses them for:\n• your daily check-in reminder\n• the meeting reminders you picked\n• “it’s your turn” in a Meeting Room\n\nThey never show a meeting’s or a fellowship’s name on your lock screen.",
                "Continue",
            ) {
                if (Build.VERSION.SDK_INT >= 33 && !SetupState.notifications(context)) { askedAt = System.currentTimeMillis(); askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }
                else open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            },
            SetupItem(
                PrismIcons.Alarm, "On-time reminders", "Reminders ring at the exact minute", SetupState.exactAlarms(context),
                "Allow on-time reminders?",
                "Without this, Android may deliver a reminder several minutes late to save battery. With it, your meeting and check-in reminders ring at the minute you set.",
                "Open the setting",
            ) { if (Build.VERSION.SDK_INT >= 31) open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName))) },
            SetupItem(
                PrismIcons.Battery, "Keep working in the background", "So reminders and playback aren’t stopped", SetupState.background(context),
                "Let Anchorwave run in the background?",
                "Phones stop apps to save battery. That can silence a reminder or stop a long talk part-way. Allowing this keeps Anchorwave working. It uses very little battery when nothing is playing.\n\nAndroid will ask you to confirm on the next popup.",
                "Continue",
            ) { open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName))) },
            if (!SetupState.samsung) null else SetupItem(
                PrismIcons.Moon, "Samsung: never put to sleep", "One setting Samsung keeps on its own page", false,
                "One Samsung setting",
                "Samsung can put apps to sleep, which stops reminders. Android gives no popup for this one.\n\nThe next page is Anchorwave’s own settings page. Tap Battery, choose Unrestricted, then press Back to return here.",
                "Open the page",
            ) { open(appSettings) },
        )
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Text("Set up Anchorwave", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
        }
        Text(
            "Each one is optional. Tap one to see what it is for, then turn it on. You can come back here any time from Settings.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 14.dp),
        )
        items.forEach { item ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .clickable { asking = item }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(item.mark, null, modifier = Modifier.size(24.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                    Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(if (item.on) Color(0xFF1E7A3A).copy(alpha = 0.18f) else MaterialTheme.colorScheme.primary).padding(horizontal = 10.dp, vertical = 5.dp),
                ) { Text(if (item.on) "On" else if (item.title.startsWith("Samsung")) "Open" else "Turn on", color = if (item.on) Color(0xFF1E7A3A) else MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge) }
            }
        }
        InstantAlerts()
        Spacer(Modifier.height(8.dp))
        Button(onClick = { nav.back() }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        Text(
            "The permissions above stay on this phone and send nothing about you anywhere. Instant alerts are the one part that uses Google, and only if you switch them on.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 14.dp, start = 4.dp),
        )
        Spacer(Modifier.height(bottomPadding + 16.dp))
    }

    asking?.let { item ->
        ModalBottomSheet(onDismissRequest = { asking = null }) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(item.explainTitle, style = MaterialTheme.typography.headlineSmall)
                Text(item.explain, style = MaterialTheme.typography.bodyMedium)
                if (item.on) Text("This is already on.", style = MaterialTheme.typography.labelLarge, color = Color(0xFF1E7A3A))
                Button(onClick = { asking = null; item.run() }, modifier = Modifier.fillMaxWidth()) { Text(if (item.on) "Open its settings" else item.action) }
                FilledTonalButton(onClick = { asking = null }, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
            }
        }
    }
}


/** Instant alerts (push): one master switch, a switch for each kind, and a test button. Off until switched on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstantAlerts() {
    val context = LocalContext.current
    val c = LocalContainer.current
    val on by AwPush.on.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    var explain by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(PrismIcons.Bolt, null, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f).clickable { explain = true }) {
                Text("Instant alerts", style = MaterialTheme.typography.titleMedium)
                Text("Reach you even when the app is closed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = on, onCheckedChange = { if (it) explain = true else { AwPush.setOn(context, false); result = null } })
        }
        if (on) {
            key(tick) {
                AwPush.Kind.entries.forEach { kind ->
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(kind.title, style = MaterialTheme.typography.bodyLarge)
                            Text(kind.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = AwPush.wants(context, kind), onCheckedChange = { AwPush.setKind(context, kind, it); tick++ })
                    }
                }
            }
            FilledTonalButton(onClick = { result = "Sending…"; AwPush.test(context, c.http) { result = it } }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("Send me a test alert") }
            result?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)) }
            if (!SetupState.notifications(context)) Text("Notifications are off above, so alerts cannot show yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
        }
    }
    if (explain) {
        ModalBottomSheet(onDismissRequest = { explain = false }) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Turn on instant alerts?", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Without this, Anchorwave can only alert you while it is open. With it, you hear at once when:\n• it’s your turn in a Meeting Room\n• a live event starts\n• new talks are added\n\u2022 a new version of Anchorwave is ready\n\n" +
                        "How it works: alerts travel through Google’s push service, the same one almost every Android app uses. Google gives this phone a random push address. It is not your name, number or email, and Anchorwave has no account for you.\n\n" +
                        "An alert carries only its kind, such as “your turn”. It never carries a name, a room, a fellowship or a talk title. Switching this off deletes the push address.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (on) Text("This is already on.", style = MaterialTheme.typography.labelLarge, color = Color(0xFF1E7A3A))
                else Button(onClick = { explain = false; AwPush.setOn(context, true) }, modifier = Modifier.fillMaxWidth()) { Text("Turn on") }
                FilledTonalButton(onClick = { explain = false }, modifier = Modifier.fillMaxWidth()) { Text(if (on) "Close" else "Not now") }
            }
        }
    }
}
