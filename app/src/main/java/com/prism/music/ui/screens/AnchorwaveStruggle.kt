package com.prism.music.ui.screens

import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prism.music.data.anchorwave.TrustedContacts
import com.prism.music.data.anchorwave.TrustedPerson
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val TEAL = listOf(Color(0xFF0C8F86), Color(0xFF0B3A52))
private val PURPLE = listOf(Color(0xFF5B3FA8), Color(0xFF1A1A40))

/** "I'm struggling": three things to do right now. */
@Composable
fun AnchorwaveStruggleScreen() {
    val nav = LocalNavigator.current
    val scheme = MaterialTheme.colorScheme
    var calling by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        IconButton(onClick = { nav.back() }, modifier = Modifier.padding(top = 8.dp)) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
        Text("I’m struggling", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light, modifier = Modifier.padding(start = 4.dp))
        Text("This will pass. Pick one thing to do right now.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 16.dp, top = 2.dp))
        StruggleTile("Breathe", "One slow minute", listOf(Color(0xFF19B3A1), Color(0xFF3E7BD6)), PrismIcons.Sun) { nav.go("aw-breathe") }
        StruggleTile("Ride it out", "Ten minutes, with a ring", listOf(Color(0xFF8E55C8), Color(0xFF5B3FA8)), PrismIcons.Timer) { nav.go("aw-ride") }
        StruggleTile("Call someone", "Your trusted people", listOf(Color(0xFFF28A3C), Color(0xFFE8574C)), PrismIcons.Phone) { calling = true }
    }
    if (calling) CallSheet { calling = false }
}

@Composable
private fun StruggleTile(title: String, detail: String, colours: List<Color>, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(68.dp).fillMaxHeight().defaultMinSize(minHeight = 68.dp).background(Brush.linearGradient(colours)), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A scalloped shape (a circle with eight soft bumps) that breathes. */
private fun scallop(size: Size, amp: Float = 0.07f): Path {
    val r = size.minDimension / 2f / (1f + amp)
    val c = Offset(size.width / 2f, size.height / 2f)
    return Path().apply {
        for (i in 0..180) {
            val t = (i / 180f) * 2f * PI.toFloat()
            val rr = r * (1f + amp * cos(8f * t))
            val x = c.x + rr * cos(t); val y = c.y + rr * sin(t)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

/** One slow minute of breathing: in for 4 seconds, out for 6, with a soft tap at each change. */
@Composable
fun AnchorwaveBreatheScreen() {
    val nav = LocalNavigator.current
    val view = LocalView.current
    var left by remember { mutableLongStateOf(60) }
    var inhale by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        val total = 60
        var t = 0
        while (t < total) {
            val phaseLen = if (inhale) 4 else 6
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            repeat(phaseLen) { if (t < total) { delay(1000); t++; left = (total - t).toLong() } }
            inhale = !inhale
        }
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        nav.back()
    }
    val grow by animateFloatAsState(if (inhale) 1f else 0.62f, tween(if (inhale) 4000 else 6000, easing = FastOutSlowInEasing), label = "breath")
    KeepScreenOn()
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(TEAL))) {
        IconButton(onClick = { nav.back() }, modifier = Modifier.statusBarsPadding().padding(8.dp)) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back", tint = Color.White) }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(64.dp))
            Text("BREATHE", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge, letterSpacing = 1.6.sp)
            Spacer(Modifier.height(48.dp))
            Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().scale(grow * 1.12f)) { drawPath(scallop(size), Color.White.copy(alpha = 0.18f)) }
                Canvas(Modifier.fillMaxSize().scale(grow * 0.78f)) { drawPath(scallop(size), Color.White.copy(alpha = 0.38f)) }
                Text(if (inhale) "Breathe in" else "Breathe out", color = Color.White, style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(36.dp))
            Text("0:%02d".format(left), color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Light)
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = { nav.back() },
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF006A62)),
                modifier = Modifier.padding(bottom = 32.dp),
            ) { Text("Done") }
        }
    }
}

/** Ten minutes to ride out the urge: a ring, a countdown, and the people to call within reach. */
@Composable
fun AnchorwaveRideScreen() {
    val nav = LocalNavigator.current
    val view = LocalView.current
    val total = 10 * 60 * 1000L
    // Counted from the clock, so it is right even if the phone was locked for a while.
    val end = remember { System.currentTimeMillis() + total }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var calling by remember { mutableStateOf(false) }
    var buzzed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            if (now >= end && !buzzed) { buzzed = true; view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
            delay(250)
        }
    }
    val leftMs = (end - now).coerceAtLeast(0)
    val frac = leftMs.toFloat() / total
    KeepScreenOn()
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(PURPLE))) {
        IconButton(onClick = { nav.back() }, modifier = Modifier.statusBarsPadding().padding(8.dp)) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back", tint = Color.White) }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(64.dp))
            Text("RIDE IT OUT", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge, letterSpacing = 1.6.sp)
            Spacer(Modifier.height(40.dp))
            Box(Modifier.size(250.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(8.dp)) {
                    val stroke = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(Color.White.copy(alpha = 0.2f), 0f, 360f, false, style = stroke)
                    drawArc(Color(0xFFF6C451), -90f, 360f * frac, false, style = stroke)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val secs = ((leftMs + 999) / 1000).toInt()
                    Text("%d:%02d".format(secs / 60, secs % 60), color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Light)
                    Text(if (leftMs == 0L) "You did it" else "left", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(28.dp))
            Text("Urges rise and fall. You only have to get through this one.", color = Color.White.copy(alpha = 0.9f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 36.dp))
            Spacer(Modifier.height(32.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 32.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { calling = true }, modifier = Modifier.weight(1f).height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF5B3FA8)),
                ) { Text("Call someone") }
                Button(
                    onClick = { nav.back() }, modifier = Modifier.height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.16f), contentColor = Color.White),
                ) { Text("Stop") }
            }
        }
    }
    if (calling) CallSheet { calling = false }
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? android.app.Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

/** The people you trust, in a sheet that slides up over whatever you were doing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallSheet(onDismiss: () -> Unit) {
    val store = LocalContainer.current.contacts
    val people by store.people.collectAsState()
    val context = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<TrustedPerson?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text("Call someone", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            if (people.isEmpty()) Text("Add the people you trust. They stay on this phone.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            people.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().combinedClickable(onClickLabel = "Call ${p.name}", onClick = { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", p.number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, onLongClickLabel = "Remove ${p.name}", onLongClick = { removing = p }).padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Text(p.name.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        if (p.note.isNotBlank()) Text(p.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // The phone's own dialer opens with the number ready, so nothing here needs a phone permission.
                    FilledIconButton(onClick = { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", p.number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                        androidx.compose.material3.Icon(PrismIcons.Phone, "Call ${p.name}")
                    }
                }
            }
            if (people.size < TrustedContacts.MAX) TextButton(onClick = { adding = true }, modifier = Modifier.padding(horizontal = 16.dp)) { Text("+  Add someone") }
            Text("Names and numbers stay on this phone. Tap a name to call, hold it to remove it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        }
    }
    if (adding) AddPersonDialog(onDismiss = { adding = false }) { n, note, num -> store.add(n, note, num); adding = false }
    removing?.let { p ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${p.name}?") },
            text = { Text("They are only taken off this phone's list.") },
            confirmButton = { TextButton(onClick = { store.remove(p.id); removing = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AddPersonDialog(onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add someone") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(note, { note = it }, label = { Text("Note (Sponsor, friend…)") }, singleLine = true)
                OutlinedTextField(number, { number = it }, label = { Text("Phone number") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Phone))
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank() && TrustedContacts.valid(number), onClick = { onSave(name, note, number) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
