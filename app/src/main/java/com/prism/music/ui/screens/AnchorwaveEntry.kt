package com.prism.music.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import com.prism.music.data.anchorwave.JournalBlock
import com.prism.music.data.anchorwave.JournalBlocks
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil3.compose.AsyncImage
import com.prism.music.AppContainer
import com.prism.music.data.anchorwave.AnchorwaveTalks
import com.prism.music.data.anchorwave.JournalEntry
import com.prism.music.data.anchorwave.JournalStore
import com.prism.music.data.anchorwave.JournalVoice
import com.prism.music.data.model.Song
import com.prism.music.playback.QueueKind
import com.prism.music.playback.QueueSource
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.components.ActionGroup
import com.prism.music.ui.components.ActionItem
import com.prism.music.ui.components.ActionSheet
import com.prism.music.ui.components.Eyebrow
import com.prism.music.ui.components.PrismButton
import com.prism.music.ui.components.PrismChip
import com.prism.music.ui.components.PrismSheet
import com.prism.music.ui.components.PrismTextButton
import com.prism.music.ui.components.RoundAction
import com.prism.music.ui.components.SearchField
import com.prism.music.ui.components.glassEdge
import com.prism.music.ui.components.glassFill
import com.prism.music.ui.components.pane
import com.prism.music.ui.components.runAction
import com.prism.music.ui.components.spectrumRing
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.LocalUi
import com.prism.music.ui.theme.PrismIcons
import com.prism.music.ui.theme.PrismTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CHIP_DAY = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())
private const val PREFS = "anchorwave_journal"
private const val STYLES_BAR = "styles_bar"
private const val MARKER = "marker"

/** The talk with this id, if it is among the loaded talks or the ones played lately. */
private fun findTalk(c: AppContainer, id: String): Song? =
    c.player.currentSong.value?.takeIf { it.id == id }
        ?: c.anchorwave.songs.value.firstOrNull { it.id == id }
        ?: c.library.recent.value.firstOrNull { it.id == id }

/** Plays the entry's talk from the moment the entry was linked at. */
internal fun listenFromEntry(c: AppContainer, context: Context, entry: JournalEntry) {
    val id = entry.talkId ?: return
    val ms = entry.positionMs ?: 0L
    if (c.player.currentSong.value?.id == id) {
        c.player.seekTo(ms)
        if (!c.player.isPlaying.value) c.player.togglePlay()
        return
    }
    val song = findTalk(c, id)
    if (song == null) { Toast.makeText(context, "This talk is not in your list right now.", Toast.LENGTH_SHORT).show(); return }
    c.player.playTapped(listOf(song), 0, QueueSource(QueueKind.LIBRARY, "Journal"))
    // The talk has to be the one playing before it can be moved to the moment.
    if (ms > 0) c.scope.launch(Dispatchers.Main) {
        withTimeoutOrNull(8000) { c.player.currentSong.first { it?.id == id } } ?: return@launch
        delay(500)
        c.player.seekTo(ms)
    }
}

/** Records one voice note at a time into the journal's own folder. */
private class VoiceRecorder(private val context: Context, private val dir: File) {
    private var recorder: MediaRecorder? = null
    private var startedAt = 0L
    var file by mutableStateOf<String?>(null)
        private set
    val recording get() = file != null
    val elapsedMs get() = if (recording) System.currentTimeMillis() - startedAt else 0L

    fun start(): Boolean {
        if (recording) return true
        val name = "v_${JournalStore.newId()}.m4a"
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        return runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(File(dir, name).absolutePath)
            r.prepare()
            r.start()
            recorder = r; startedAt = System.currentTimeMillis(); file = name
        }.onFailure { runCatching { r.release() }; File(dir, name).delete() }.isSuccess
    }

    /** Ends the recording. Gives the note to keep, or null when it was cancelled or too short to be a file. */
    fun stop(keep: Boolean): JournalVoice? {
        val name = file ?: return null
        val seconds = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
        val ok = runCatching { recorder?.stop() }.isSuccess
        runCatching { recorder?.release() }
        recorder = null; file = null
        if (!keep || !ok || seconds < 1) { File(dir, name).delete(); return null }
        return JournalVoice(name, seconds)
    }
}

/** Plays one voice note at a time. */
private class VoicePlayer(private val dir: File) {
    private var player: MediaPlayer? = null
    var playing by mutableStateOf<String?>(null)
        private set
    /** How far through the playing note, 0 to 1. */
    val fraction: Float get() = player?.let { p -> runCatching { if (p.duration > 0) p.currentPosition.toFloat() / p.duration else 0f }.getOrDefault(0f) } ?: 0f

    fun toggle(name: String) {
        val was = playing
        stop()
        if (was == name) return
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(File(dir, name).absolutePath)
                setOnCompletionListener { stop() }
                prepare()
                start()
            }
            playing = name
        }.onFailure { stop() }
    }

    fun stop() {
        runCatching { player?.release() }
        player = null; playing = null
    }
}

/** A line's text with its looks drawn: bold, italic, underlined, and the marker's colour behind highlighted words. */
private fun styledLine(block: JournalBlock, markers: List<Color>, markInk: Color, struck: Boolean): AnnotatedString = buildAnnotatedString {
    append(block.text)
    JournalBlocks.runs(block).forEach { r ->
        if (r.mask != 0) addStyle(
            SpanStyle(
                fontWeight = if (r.mask and JournalBlocks.BOLD != 0) FontWeight.Bold else null,
                fontStyle = if (r.mask and JournalBlocks.ITALIC != 0) FontStyle.Italic else null,
                textDecoration = if (r.mask and JournalBlocks.UNDERLINE != 0) (if (struck) TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough)) else TextDecoration.Underline) else null,
                background = if (r.mask and JournalBlocks.MARK != 0) markers[JournalBlocks.colorOf(r.mask).coerceIn(0, markers.size - 1)] else Color.Unspecified,
                // On the marker the words are dark in both themes, as ink under a real highlighter.
                color = if (r.mask and JournalBlocks.MARK != 0) markInk else Color.Unspecified,
            ),
            r.start, r.end,
        )
    }
}

/**
 * Writing an entry, or a note on a talk: lines with their own looks (bold, italic, underline, highlight) and kinds
 * (heading, bullet, tick-box, quote), with pictures, recordings and words from the transcript in between. It saves by
 * itself: on Back, on the tick, and when the app goes to the background. An entry with nothing in it is not kept.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun AnchorwaveEntryScreen(id: String, bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val ui = LocalUi.current
    val store = c.journal
    val shelves by store.shelves.collectAsState()
    val current by c.player.currentSong.collectAsState()

    var entry by remember(id) {
        val kept = store.entry(id) ?: store.draft?.takeIf { it.id == id } ?: JournalEntry(id = id, created = System.currentTimeMillis())
        mutableStateOf(kept.copy(blocks = JournalBlocks.open(kept.text, kept.blocks, kept.photos, kept.voices)))
    }
    var deleted by remember(id) { mutableStateOf(false) }
    // Nothing is saved until something is changed here: reading an old entry does not mark it as edited, and a new one
    // that is still empty, or holds only the question it began with, is not kept.
    var touched by remember(id) { mutableStateOf(false) }
    fun nothingNew(e: JournalEntry) = !touched || (store.entry(id) == null && e.isBlank)
    val isNote = entry.journal == JournalStore.TALKS
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    var stylesOn by remember { mutableStateOf(prefs.getBoolean(STYLES_BAR, true)) }
    // The highlighter in use (an index into JournalBlocks.MARKERS): yellow until another is picked, then the last one used.
    var markColor by remember { mutableStateOf(prefs.getInt(MARKER, 0).coerceIn(0, JournalBlocks.MARKERS.size - 1)) }

    val recorder = remember { VoiceRecorder(context.applicationContext, store.files) }
    val voicePlayer = remember { VoicePlayer(store.files) }
    var recordedMs by remember { mutableStateOf(0L) }

    // ---- The lines: where the cursor is in each, which one is being written, and where the cursor should go next.
    val fields = remember(id) { mutableStateMapOf<String, TextFieldValue>() }
    val focusers = remember(id) { HashMap<String, FocusRequester>() }
    var focusedId by remember(id) { mutableStateOf<String?>(null) }
    var wantFocus by remember(id) { mutableStateOf<Pair<String, Int>?>(null) }
    // Looks chosen on an empty line, for what is typed next: the line's id and the looks.
    var pending by remember(id) { mutableStateOf<Pair<String, Int>?>(null) }

    fun saveNow() {
        if (deleted || nothingNew(entry)) return
        if (store.entry(id)?.copy(updated = 0) != entry.copy(updated = 0)) store.save(entry)
    }
    fun change(next: JournalEntry, save: Boolean = false) { touched = true; entry = next; if (save && !deleted && !nothingNew(next)) store.save(next) }
    /** The entry with these blocks: its plain text and its lists of files follow them. */
    fun withBlocks(e: JournalEntry, next: List<JournalBlock>) = e.copy(blocks = next, text = JournalBlocks.mirror(next), photos = JournalBlocks.photos(next), voices = JournalBlocks.voices(next))
    fun setBlocks(next: List<JournalBlock>, save: Boolean = false) = change(withBlocks(entry, next), save)
    fun replace(block: JournalBlock) = setBlocks(entry.blocks.map { if (it.id == block.id) block else it })
    /** Where new things go: after the line being written, else at the end. */
    fun insert(made: List<JournalBlock>, save: Boolean = true) = setBlocks(JournalBlocks.insertAfter(entry.blocks, focusedId?.takeIf { f -> entry.blocks.any { it.id == f } }, made), save)
    fun voiceBlock(v: JournalVoice) = JournalBlock(JournalBlocks.newId(), JournalBlocks.VOICE, file = v.file, seconds = v.seconds)
    fun finishRecording(keep: Boolean) { recorder.stop(keep)?.let { insert(listOf(voiceBlock(it))) } }
    fun leave() { nav.back() }

    // Back (the button, the tick or the system's), another page, or the app going to the background: it is saved.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                finishRecording(true)
                voicePlayer.stop()
                saveNow()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            voicePlayer.stop()
            val voice = recorder.stop(!deleted)
            if (!deleted) {
                if (voice != null) { touched = true; entry = withBlocks(entry, JournalBlocks.insertAfter(entry.blocks, null, listOf(voiceBlock(voice)))) }
                saveNow()
            }
            if (store.draft?.id == id) store.draft = null
        }
    }
    LaunchedEffect(recorder.file) { while (recorder.recording) { recordedMs = recorder.elapsedMs; delay(200) } }
    LaunchedEffect(wantFocus) {
        val (blockId, at) = wantFocus ?: return@LaunchedEffect
        fields[blockId] = TextFieldValue(selection = TextRange(at))
        // A new line has to be on screen before it can take the cursor.
        withFrameNanos { }
        runCatching { focusers[blockId]?.requestFocus() }
        wantFocus = null
    }

    // ---- Writing styles
    val active = entry.blocks.firstOrNull { it.id == focusedId && it.isText }
    /** The line the styles act on: the one with the cursor, else the last written line. */
    fun target(): JournalBlock? = active ?: entry.blocks.lastOrNull { it.isText }
    /** The characters a look applies to: the selected words, or the whole line when nothing is selected. */
    fun reach(t: JournalBlock): Pair<Int, Int> {
        val sel = fields[t.id]?.selection
        return if (sel != null && !sel.collapsed) sel.min.coerceIn(0, t.text.length) to sel.max.coerceIn(0, t.text.length) else 0 to t.text.length
    }
    fun pendingFor(t: JournalBlock) = pending?.takeIf { it.first == t.id }?.second ?: 0
    fun lookOn(flag: Int): Boolean {
        val t = active ?: return false
        if (t.text.isEmpty()) return pendingFor(t) and flag != 0
        val (a, b) = reach(t)
        return JournalBlocks.hasLook(t, a, b, flag)
    }
    fun flip(flag: Int) {
        val t = target() ?: return
        if (t.text.isEmpty()) pending = t.id to JournalBlocks.look(pendingFor(t) xor flag, markColor)
        else { val (a, b) = reach(t); replace(JournalBlocks.toggleLook(t, a, b, flag, markColor)) }
        if (focusedId != t.id) wantFocus = t.id to t.text.length
    }
    /** Another highlighter: it becomes the one in use, and the selected words (or the line) are marked with it at once. */
    fun pickMarker(color: Int) {
        markColor = color
        prefs.edit().putInt(MARKER, color).apply()
        val t = active ?: return
        if (t.text.isEmpty()) pending = t.id to JournalBlocks.look(pendingFor(t) or JournalBlocks.MARK, color)
        else { val (a, b) = reach(t); if (!JournalBlocks.hasLook(t, a, b, JournalBlocks.MARK, color)) replace(JournalBlocks.toggleLook(t, a, b, JournalBlocks.MARK, color)) }
    }
    fun setKind(kind: String) {
        val t = target() ?: return
        replace(JournalBlocks.toggleKind(t, kind))
        if (focusedId != t.id) wantFocus = t.id to t.text.length
    }

    /** What the keyboard did to one line: typing and deleting move its looks with the text; Enter starts another line. */
    fun lineChanged(block: JournalBlock, value: TextFieldValue) {
        if ('\n' !in value.text) {
            fields[block.id] = value
            if (value.text != block.text) {
                replace(JournalBlocks.retext(block, value.text, if (block.text.isEmpty()) pendingFor(block).takeIf { it != 0 } else null))
                if (pending?.first == block.id) pending = null
            }
            return
        }
        val list = block.kind == JournalBlocks.BULLET || block.kind == JournalBlocks.CHECK
        // Enter on an empty bullet or tick-box ends the list instead of adding another.
        if (list && block.text.isBlank() && value.text.isBlank()) { replace(block.copy(kind = JournalBlocks.TEXT, done = false)); return }
        // One Enter, or pasted lines: each becomes a line of its own.
        val parts = value.text.split('\n')
        var rest = JournalBlocks.retext(block, parts.joinToString(""))
        val made = ArrayList<JournalBlock>()
        for (i in 0 until parts.size - 1) { val (first, second) = JournalBlocks.split(rest, parts[i].length); made += first; rest = second }
        made += rest
        fields[block.id] = TextFieldValue(selection = TextRange(made.first().text.length))
        setBlocks(entry.blocks.flatMap { if (it.id == block.id) made else listOf(it) })
        wantFocus = rest.id to (value.selection.start - value.text.lastIndexOf('\n') - 1).coerceIn(0, rest.text.length)
    }
    /** Backspace at the very start of a line: a styled line turns plain; a plain one joins the line above. */
    fun backspaceAtStart(block: JournalBlock): Boolean {
        if (block.kind != JournalBlocks.TEXT) { replace(block.copy(kind = JournalBlocks.TEXT, done = false)); return true }
        val index = entry.blocks.indexOfFirst { it.id == block.id }
        val above = entry.blocks.getOrNull(index - 1)?.takeIf { it.isText } ?: return false
        setBlocks(entry.blocks.filterNot { it.id == block.id }.map { if (it.id == above.id) JournalBlocks.merge(above, block) else it })
        wantFocus = above.id to above.text.length
        return true
    }

    // ---- Sheets
    var menu by remember { mutableStateOf(false) }
    var pickingShelf by remember { mutableStateOf(false) }
    var pickingMood by remember { mutableStateOf(false) }
    var pickingTalk by remember { mutableStateOf(false) }
    var pickingPrompt by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    var pickingSaid by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<JournalBlock?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }

    // ---- Pictures
    fun photoBlock(name: String) = JournalBlock(JournalBlocks.newId(), JournalBlocks.PHOTO, file = name)
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val name = "p_${JournalStore.newId()}.jpg"
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.use { input -> File(store.files, name).outputStream().use { input.copyTo(it) } } }
                    .onFailure { File(store.files, name).delete() }.isSuccess
            }
            if (ok) insert(listOf(photoBlock(name)))
            else Toast.makeText(context, "That picture could not be added.", Toast.LENGTH_SHORT).show()
        }
    }
    var cameraFile by rememberSaveable { mutableStateOf<String?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val name = cameraFile
        cameraFile = null
        if (name != null) {
            val file = File(store.files, name)
            if (taken && file.length() > 0) insert(listOf(photoBlock(name))) else file.delete()
        }
    }
    fun openCamera() {
        val name = "p_${JournalStore.newId()}.jpg"
        runCatching {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".share", File(store.files, name))
            cameraFile = name
            takePhoto.launch(uri)
        }.onFailure { cameraFile = null; Toast.makeText(context, "The camera could not be opened.", Toast.LENGTH_SHORT).show() }
    }

    // ---- Voice
    fun startRecording() {
        voicePlayer.stop()
        // A talk would be recorded too: it waits.
        if (c.player.isPlaying.value) c.player.togglePlay()
        if (!recorder.start()) Toast.makeText(context, "Recording could not start.", Toast.LENGTH_SHORT).show()
    }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else Toast.makeText(context, "Anchorwave needs the microphone to record your voice.", Toast.LENGTH_LONG).show()
    }
    fun voiceTapped() {
        if (recorder.recording) finishRecording(true)
        else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
        else askMic.launch(Manifest.permission.RECORD_AUDIO)
    }

    /** A question to write about: a line of its own, with the cursor on the line under it. */
    fun insertPrompt(prompt: String) {
        val asked = JournalBlock(JournalBlocks.newId(), JournalBlocks.TEXT, prompt)
        var next = JournalBlocks.insertAfter(entry.blocks, focusedId?.takeIf { f -> entry.blocks.any { it.id == f } }, listOf(asked))
        val at = next.indexOfFirst { it.id == asked.id }
        var under = next.getOrNull(at + 1)
        if (under == null || !under.isText || under.text.isNotEmpty()) { under = JournalBlocks.empty(); next = next.subList(0, at + 1) + under + next.subList(at + 1, next.size) }
        setBlocks(next)
        wantFocus = under.id to 0
    }

    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val bottom = if (keyboard > bottomPadding) keyboard else bottomPadding
    val bodyStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface, fontSize = 17.sp, lineHeight = 1.5.em)
    // Real highlighter colours, drawn solid with dark words on them, so they read the same on a light and a dark page.
    val markers = remember { JournalBlocks.MARKERS.map { Color(it.second) } }
    val markInk = Color(0xFF1B1B1F)
    val accent = PrismTokens.hue(4)
    val onlyLine = entry.blocks.size == 1

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(bottom = bottom)) {
            // The bar: back, then writing styles, more and the tick.
            Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundAction(PrismIcons.ArrowBack, "Save and go back", glass = true) { leave() }
                if (isNote) Text("Note", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.height(42.dp).clip(CircleShape).background(glassFill(if (stylesOn) 2.6f else 1.4f))
                        .then(if (stylesOn) Modifier.spectrumRing(CircleShape) else Modifier.border(1.dp, glassEdge(), CircleShape))
                        .semantics { contentDescription = "Writing styles"; stateDescription = if (stylesOn) "Shown" else "Hidden" }
                        .clickable(onClickLabel = if (stylesOn) "Hide writing styles" else "Show writing styles") { stylesOn = !stylesOn; prefs.edit().putBoolean(STYLES_BAR, stylesOn).apply() }
                        .padding(horizontal = 15.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Aa", style = MaterialTheme.typography.titleMedium) }
                RoundAction(PrismIcons.More, "More") { menu = true }
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(scheme.onSurface).clickable(onClickLabel = "Save") { leave() },
                    contentAlignment = Alignment.Center,
                ) { Icon(PrismIcons.Check, "Save", Modifier.size(22.dp), tint = scheme.surface) }
            }

            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                // Where it sits, the day, and how it felt.
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrismChip(false, { pickingShelf = true }, shelfName(shelves, entry.journal), icon = shelfIcon(shelves, entry.journal))
                    PrismChip(false, { pickingDate = true }, entry.day.format(CHIP_DAY))
                    val felt = (listOfNotNull(entry.mood?.let { JournalStore.MOODS.getOrNull(it - 1) }) + entry.feelings.take(2)).joinToString(" · ")
                    PrismChip(felt.isNotEmpty(), { pickingMood = true }, felt.ifEmpty { "How it felt" }, icon = PrismIcons.Mood)
                }

                if (!isNote) BasicTextField(
                    entry.title, { change(entry.copy(title = it.replace("\n", " ").take(120))) },
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 8.dp),
                    textStyle = MaterialTheme.typography.headlineMedium.copy(color = scheme.onSurface, fontWeight = FontWeight.Light),
                    cursorBrush = SolidColor(scheme.onSurface),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                    decorationBox = { inner ->
                        if (entry.title.isEmpty()) Text("Title", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light, color = scheme.onSurfaceVariant.copy(alpha = 0.6f))
                        inner()
                    },
                )

                // The entry, piece by piece, in the order it was written.
                entry.blocks.forEach { block ->
                    key(block.id) {
                        when {
                            block.isText -> {
                                val done = block.kind == JournalBlocks.CHECK && block.done
                                val style = when (block.kind) {
                                    JournalBlocks.HEADING -> bodyStyle.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, lineHeight = 1.3.em)
                                    JournalBlocks.QUOTE -> bodyStyle.copy(fontStyle = FontStyle.Italic)
                                    else -> if (done) bodyStyle.copy(color = scheme.onSurfaceVariant.copy(alpha = 0.7f), textDecoration = TextDecoration.LineThrough) else bodyStyle
                                }
                                val kept = fields[block.id]
                                val length = block.text.length
                                val value = TextFieldValue(
                                    styledLine(block, markers, markInk, done),
                                    kept?.selection?.let { TextRange(it.start.coerceIn(0, length), it.end.coerceIn(0, length)) } ?: TextRange(length),
                                    kept?.composition?.takeIf { it.max <= length },
                                )
                                val requester = remember(block.id) { FocusRequester().also { focusers[block.id] = it } }
                                DisposableEffect(block.id) { onDispose { focusers.remove(block.id); fields.remove(block.id) } }
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (block.kind == JournalBlocks.HEADING) 6.dp else 2.dp)
                                        .then(
                                            if (block.kind == JournalBlocks.QUOTE) Modifier.drawBehind { drawRoundRect(accent, Offset.Zero, Size(3.dp.toPx(), size.height), CornerRadius(1.5.dp.toPx())) }.padding(start = 14.dp)
                                            else Modifier,
                                        ),
                                ) {
                                    if (block.kind == JournalBlocks.BULLET) Box(Modifier.padding(top = 10.dp, start = 4.dp, end = 12.dp).size(6.dp).clip(CircleShape).background(scheme.onSurface))
                                    if (block.kind == JournalBlocks.CHECK) Box(
                                        Modifier.padding(top = 2.dp, end = 10.dp).size(22.dp).clip(RoundedCornerShape(7.dp))
                                            .then(if (done) Modifier.background(scheme.onSurface) else Modifier.border(1.5.dp, scheme.onSurfaceVariant, RoundedCornerShape(7.dp)))
                                            .semantics { contentDescription = if (done) "Ticked" else "Not ticked" }
                                            .clickable(onClickLabel = if (done) "Clear the tick" else "Tick") { replace(block.copy(done = !block.done)) },
                                        contentAlignment = Alignment.Center,
                                    ) { if (done) Icon(PrismIcons.Check, null, Modifier.size(15.dp), tint = scheme.surface) }
                                    BasicTextField(
                                        value, { lineChanged(block, it) },
                                        Modifier.weight(1f).focusRequester(requester)
                                            .onFocusChanged { if (it.isFocused) focusedId = block.id }
                                            .onPreviewKeyEvent { e ->
                                                val sel = fields[block.id]?.selection ?: TextRange(block.text.length)
                                                if (e.key == Key.Backspace && sel.collapsed && sel.start == 0) { if (e.type == KeyEventType.KeyDown) backspaceAtStart(block) else false } else false
                                            },
                                        textStyle = style,
                                        cursorBrush = SolidColor(scheme.onSurface),
                                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                        decorationBox = { inner ->
                                            if (block.text.isEmpty()) {
                                                val hint = when {
                                                    block.kind == JournalBlocks.HEADING -> "Heading"
                                                    block.kind == JournalBlocks.BULLET || block.kind == JournalBlocks.CHECK -> "List item"
                                                    block.kind == JournalBlocks.QUOTE -> "Quote"
                                                    onlyLine -> if (isNote) "What did you hear?" else "Write here"
                                                    else -> ""
                                                }
                                                if (hint.isNotEmpty()) Text(hint, style = style, color = scheme.onSurfaceVariant.copy(alpha = 0.6f))
                                            }
                                            inner()
                                        },
                                    )
                                }
                            }
                            block.kind == JournalBlocks.PHOTO -> Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                                AsyncImage(
                                    File(store.files, block.file), "Picture", contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 300.dp).clip(ui.art).background(glassFill(1.4f))
                                        .combinedClickable(onClickLabel = "Open", onLongClickLabel = "Remove", onLongClick = { removing = block }) { viewing = block.file },
                                )
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(7.dp).size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).clickable(onClickLabel = "Remove picture") { removing = block },
                                    contentAlignment = Alignment.Center,
                                ) { Icon(PrismIcons.Close, "Remove picture", Modifier.size(15.dp), tint = Color.White) }
                            }
                            block.kind == JournalBlocks.VOICE -> VoiceCard(
                                JournalVoice(block.file, block.seconds), playing = voicePlayer.playing == block.file, fraction = { voicePlayer.fraction },
                                onPlay = { voicePlayer.toggle(block.file) }, onRemove = { removing = block },
                            )
                            block.kind == JournalBlocks.SAID -> Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).pane(ui.tile).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Eyebrow("From the transcript · " + journalClock(block.at), Modifier.weight(1f))
                                    Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClickLabel = "Remove these words") { removing = block }, contentAlignment = Alignment.Center) {
                                        Icon(PrismIcons.Close, "Remove these words", Modifier.size(15.dp), tint = scheme.onSurfaceVariant)
                                    }
                                }
                                FlowRow(Modifier.padding(end = 8.dp)) {
                                    block.words.forEachIndexed { i, word ->
                                        val wordColor = JournalBlocks.wordColor(block, i)
                                        val on = wordColor != null
                                        Text(
                                            word, style = bodyStyle, color = if (on) markInk else scheme.onSurface,
                                            modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(if (wordColor != null) markers[wordColor.coerceIn(0, markers.size - 1)] else Color.Transparent)
                                                .semantics { stateDescription = if (on) "Highlighted" else "Not highlighted" }
                                                .clickable(onClickLabel = if (on) "Clear the highlight" else "Highlight") { replace(JournalBlocks.toggleWord(block, i, markColor)) }
                                                .padding(horizontal = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (entry.talkId != null) Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    PrismChip(
                        true, { listenFromEntry(c, context, entry) },
                        entry.talkTitle.ifBlank { "Linked talk" } + (entry.positionMs?.let { " · " + journalClock(it) } ?: ""),
                        icon = PrismIcons.Headphones, onLongClick = { pickingTalk = true }, onLongClickLabel = "Change the talk",
                    )
                }
                // The rest of the page is the page: a tap there puts the cursor on the last line.
                Box(
                    Modifier.fillMaxWidth().height(if (recorder.recording) 260.dp else 200.dp).clickable(interactionSource = null, indication = null) {
                        entry.blocks.lastOrNull { it.isText }?.let { wantFocus = it.id to it.text.length }
                    },
                )
            }
        }

        // The tools, floating above the keyboard: the writing styles over the things to add.
        Column(Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = bottom + 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (recorder.recording) Row(
                Modifier.clip(CircleShape).background(scheme.surfaceContainerHigh).border(1.dp, glassEdge(), CircleShape).padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(scheme.error))
                Spacer(Modifier.width(9.dp))
                Text("Recording  " + journalClock(recordedMs), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(8.dp))
                PrismTextButton({ finishRecording(false) }) { Text("Cancel") }
                PrismButton({ finishRecording(true) }, Modifier.height(40.dp)) { Text("Stop") }
            }
            if (stylesOn) Row(
                Modifier.clip(CircleShape).background(scheme.surfaceContainerHigh.copy(alpha = 0.94f)).border(1.dp, glassEdge(), CircleShape)
                    .horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookLetter("B", "Bold", lookOn(JournalBlocks.BOLD), bodyStyle.copy(fontWeight = FontWeight.Bold)) { flip(JournalBlocks.BOLD) }
                LookLetter("I", "Italic", lookOn(JournalBlocks.ITALIC), bodyStyle.copy(fontStyle = FontStyle.Italic, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif)) { flip(JournalBlocks.ITALIC) }
                LookLetter("U", "Underline", lookOn(JournalBlocks.UNDERLINE), bodyStyle.copy(textDecoration = TextDecoration.Underline)) { flip(JournalBlocks.UNDERLINE) }
                Box(contentAlignment = Alignment.BottomCenter) {
                    Tool(PrismIcons.Highlighter, "Highlight in " + JournalBlocks.MARKERS[markColor].first.lowercase(), on = lookOn(JournalBlocks.MARK)) { flip(JournalBlocks.MARK) }
                    // The colour it will draw with.
                    Box(Modifier.padding(bottom = 5.dp).width(16.dp).height(3.dp).clip(CircleShape).background(markers[markColor]))
                }
                JournalBlocks.MARKERS.forEachIndexed { i, (name, _) ->
                    val on = i == markColor
                    Box(
                        Modifier.size(34.dp).clip(CircleShape)
                            .semantics { contentDescription = "$name highlighter"; stateDescription = if (on) "In use" else "Not in use" }
                            .clickable(onClickLabel = "Use the ${name.lowercase()} highlighter") { pickMarker(i) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(if (on) 24.dp else 20.dp).clip(CircleShape).background(markers[i])
                                .then(if (on) Modifier.border(2.dp, scheme.surfaceContainerHigh, CircleShape).spectrumRing(CircleShape) else Modifier.border(1.dp, scheme.onSurface.copy(alpha = 0.18f), CircleShape)),
                        )
                    }
                }
                Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(22.dp).background(scheme.onSurface.copy(alpha = 0.14f)))
                Tool(PrismIcons.Heading, "Heading", on = active?.kind == JournalBlocks.HEADING) { setKind(JournalBlocks.HEADING) }
                Tool(PrismIcons.BulletList, "Bullet list", on = active?.kind == JournalBlocks.BULLET) { setKind(JournalBlocks.BULLET) }
                Tool(PrismIcons.TickList, "Tick-box list", on = active?.kind == JournalBlocks.CHECK) { setKind(JournalBlocks.CHECK) }
                Tool(PrismIcons.Quote, "Quote", on = active?.kind == JournalBlocks.QUOTE) { setKind(JournalBlocks.QUOTE) }
            }
            Row(
                Modifier.clip(CircleShape).background(scheme.surfaceContainerHigh.copy(alpha = 0.94f)).border(1.dp, glassEdge(), CircleShape).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tool(PrismIcons.Sparkle, "A question to write about") { pickingPrompt = true }
                Tool(PrismIcons.Photo, "Add a picture") { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                Tool(PrismIcons.Camera, "Take a picture") { openCamera() }
                Tool(PrismIcons.Voice, if (recorder.recording) "Stop recording" else "Record your voice", on = recorder.recording) { voiceTapped() }
                Tool(PrismIcons.Mood, "How it felt", on = entry.mood != null || entry.feelings.isNotEmpty()) { pickingMood = true }
                Tool(PrismIcons.Headphones, if (entry.talkId == null) "Link a talk" else "Linked talk", on = entry.talkId != null) { pickingTalk = true }
            }
        }
    }

    // ---------------------------------------------------------------- Sheets and dialogs

    if (menu) ActionSheet(null, { menu = false }) { close ->
        val items = buildList {
            add(ActionItem(shelfIcon(shelves, entry.journal), "Change journal", value = shelfName(shelves, entry.journal)) { pickingShelf = true })
            add(ActionItem(PrismIcons.Link, if (entry.talkId == null) "Link a talk" else "Linked talk", value = entry.talkTitle.take(22).ifBlank { null }) { pickingTalk = true })
            if (entry.talkId != null) add(ActionItem(PrismIcons.Play, "Listen from this moment", value = entry.positionMs?.let { journalClock(it) }) { listenFromEntry(c, context, entry) })
            if (entry.talkId != null) add(ActionItem(PrismIcons.Quote, "Add what was just said") { pickingSaid = true })
            add(ActionItem(PrismIcons.Delete, "Delete", danger = true) { confirmDelete = true })
        }
        ActionGroup(null, items) { a -> runAction(a, close) }
        Spacer(Modifier.height(18.dp))
    }

    if (pickingSaid) SaidSheet(entry, current, onAdd = { parts -> insert(parts.map { JournalBlocks.said(it) }) }, onDismiss = { pickingSaid = false })

    if (pickingShelf) ActionSheet(null, { pickingShelf = false }) { close ->
        val items = buildList {
            add(ActionItem(PrismIcons.Journal, "Journal", active = entry.journal == JournalStore.MAIN) { change(entry.copy(journal = JournalStore.MAIN), save = true) })
            shelves.forEach { s -> add(ActionItem(journalIcon(s.icon), s.name, active = entry.journal == s.id) { change(entry.copy(journal = s.id), save = true) }) }
            if (entry.talkId != null) add(ActionItem(PrismIcons.Headphones, "Notes on talks", active = isNote) { change(entry.copy(journal = JournalStore.TALKS, title = ""), save = true) })
        }
        ActionGroup("Keep it in", items) { a -> runAction(a, close) }
        Spacer(Modifier.height(18.dp))
    }

    if (pickingPrompt) ActionSheet(null, { pickingPrompt = false }) { close ->
        val today = JournalStore.promptFor(LocalDate.now())
        ActionGroup("Today's question", listOf(ActionItem(PrismIcons.Sparkle, today) { insertPrompt(today) })) { a -> runAction(a, close) }
        ActionGroup("More questions", JournalStore.PROMPTS.filter { it != today }.map { p -> ActionItem(PrismIcons.Sparkle, p) { insertPrompt(p) } }) { a -> runAction(a, close) }
        Spacer(Modifier.height(18.dp))
    }

    if (pickingMood) PrismSheet({ pickingMood = false; saveNow() }) { close ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("How did the day feel?", style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                JournalStore.MOODS.forEachIndexed { i, label ->
                    val mood = i + 1
                    val on = entry.mood == mood
                    Column(
                        Modifier.width(62.dp).clip(ui.tile).clickable(onClickLabel = label) { change(entry.copy(mood = if (on) null else mood)) }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(52.dp).clip(CircleShape).background(glassFill(if (on) 2.6f else 1.2f))
                                .then(if (on) Modifier.spectrumRing(CircleShape) else Modifier.border(1.dp, glassEdge(), CircleShape)),
                            contentAlignment = Alignment.Center,
                        ) { MoodFace(mood, Modifier.size(30.dp), if (on) scheme.onSurface else scheme.onSurfaceVariant) }
                        Text(label, Modifier.padding(top = 5.dp), style = MaterialTheme.typography.labelSmall, color = if (on) scheme.onSurface else scheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            Eyebrow("Feelings", Modifier.padding(top = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                JournalStore.FEELINGS.forEach { f ->
                    val on = f in entry.feelings
                    PrismChip(on, { change(entry.copy(feelings = if (on) entry.feelings - f else entry.feelings + f)) }, f)
                }
            }
            Spacer(Modifier.height(2.dp))
            PrismButton({ close {} }, Modifier.fillMaxWidth()) { Text("Done") }
            if (entry.mood != null || entry.feelings.isNotEmpty()) PrismTextButton({ change(entry.copy(mood = null, feelings = emptyList())) }, Modifier.fillMaxWidth()) { Text("Clear") }
        }
    }

    if (pickingTalk) TalkLinkSheet(
        entry, current,
        onPick = { song, ms -> change(entry.copy(talkId = song.id, talkTitle = song.title, talkArtist = song.artistText, positionMs = ms), save = true) },
        onUnlink = { change(entry.copy(talkId = null, talkTitle = "", talkArtist = "", positionMs = null, journal = if (isNote) JournalStore.MAIN else entry.journal), save = true) },
        onDismiss = { pickingTalk = false },
    )

    if (pickingDate) {
        val zone = ZoneId.systemDefault()
        val state = rememberDatePickerState(initialSelectedDateMillis = entry.day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                PrismTextButton({
                    state.selectedDateMillis?.let { ms ->
                        val day = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().let { if (it.isAfter(LocalDate.now())) LocalDate.now() else it }
                        // The day changes; the time of day it was written at stays.
                        val time = Instant.ofEpochMilli(entry.created).atZone(zone).toLocalTime()
                        change(entry.copy(created = day.atTime(time).atZone(zone).toInstant().toEpochMilli()), save = true)
                    }
                    pickingDate = false
                }) { Text("Save") }
            },
            dismissButton = { PrismTextButton({ pickingDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }

    if (confirmDelete) ConfirmSheet(
        if (isNote) "Delete this note?" else "Delete this entry?",
        "Its words, pictures and voice notes are removed from this phone. This cannot be undone.", "Delete",
        onDismiss = { confirmDelete = false },
    ) {
        recorder.stop(false)
        voicePlayer.stop()
        deleted = true
        // An entry never saved has its files only here.
        (entry.photos + entry.voices.map { it.file }).forEach { File(store.files, it).delete() }
        store.delete(id)
        nav.back()
    }
    removing?.let { block ->
        val (title, body) = when (block.kind) {
            JournalBlocks.PHOTO -> "Remove this picture?" to "It is removed from this entry. The one in your gallery, if any, stays."
            JournalBlocks.VOICE -> "Remove this voice note?" to "The recording is deleted from this phone."
            else -> "Remove these words?" to "The words from the transcript are taken out of this entry."
        }
        ConfirmSheet(title, body, "Remove", onDismiss = { removing = null }) {
            if (voicePlayer.playing == block.file) voicePlayer.stop()
            if (block.file.isNotEmpty()) File(store.files, block.file).delete()
            setBlocks(JournalBlocks.remove(entry.blocks, block.id), save = true)
        }
    }
    viewing?.let { name ->
        Dialog({ viewing = null }, DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable(interactionSource = null, indication = null) { viewing = null }) {
                AsyncImage(File(store.files, name), "Picture", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                RoundAction(PrismIcons.Close, "Close", Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp), glass = true) { viewing = null }
            }
        }
    }
}

/** One of the looks in the styles bar, as the letter itself drawn in the look it gives. */
@Composable
private fun LookLetter(letter: String, description: String, on: Boolean, style: androidx.compose.ui.text.TextStyle, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(CircleShape).then(if (on) Modifier.background(glassFill(2.6f)).spectrumRing(CircleShape) else Modifier)
            .semantics { contentDescription = description; stateDescription = if (on) "On" else "Off" }
            .clickable(onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(letter, Modifier.clearAndSetSemantics { }, style = style.copy(fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface)) }
}

/**
 * "Add what was just said": the parts of the talk's transcript from the minute or so before the linked moment, to
 * choose from. Says plainly when there is no transcript, or no moment to go by.
 */
@Composable
private fun SaidSheet(entry: JournalEntry, current: Song?, onAdd: (List<JournalBlocks.Spoken>) -> Unit, onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val scheme = MaterialTheme.colorScheme
    val ui = LocalUi.current
    val talkId = entry.talkId.orEmpty()
    val isTalk = AnchorwaveTalks.isTalk(talkId)
    // The linked moment, or where the talk is now if it is the one playing.
    val position = remember(entry.positionMs, current?.id) { entry.positionMs ?: if (current?.id == talkId) c.player.position else null }
    var parts by remember { mutableStateOf<List<JournalBlocks.Spoken>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(talkId) {
        if (!isTalk || position == null) return@LaunchedEffect
        val text = c.anchorwave.text(talkId.removePrefix(AnchorwaveTalks.PREFIX))
        if (text == null) { failed = true; return@LaunchedEffect }
        val starts = text.segments.mapNotNull { a -> runCatching { Triple((a[0].jsonPrimitive.double * 1000).toLong(), a.getOrNull(1)?.jsonPrimitive?.doubleOrNull?.let { (it * 1000).toLong() }, a[2].jsonPrimitive.content) }.getOrNull() }
        parts = starts.mapIndexed { i, (start, end, words) -> JournalBlocks.Spoken(start, end?.takeIf { it > start } ?: starts.getOrNull(i + 1)?.first ?: (start + 5000), words.trim()) }
    }
    val near = remember(parts, position) { parts?.let { JournalBlocks.justSaid(it, position ?: 0) }.orEmpty() }
    var chosen by remember { mutableStateOf(setOf<Long>()) }
    PrismSheet(onDismiss) { close ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 22.dp)) {
            Text("What was just said", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.titleLarge)
            val line = when {
                !isTalk -> "There is no transcript for this one. Transcripts are made for Anchorwave's talks, not for podcasts."
                position == null -> "This entry is linked to the talk, not to a moment in it. Link it again while the talk plays, and the words from just before that moment can be added."
                failed -> "There is no transcript for this talk yet. They are being made a few at a time."
                parts == null -> "Looking for the transcript."
                near.isEmpty() -> "Nothing was said in the minute before " + journalClock(position) + "."
                else -> "From the transcript, just before " + journalClock(position) + ". Tap the parts you want to keep."
            }
            Text(line, Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            if (near.isNotEmpty()) {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp).pane(ui.card)) {
                    items(near, key = { it.startMs }) { part ->
                        val on = part.startMs in chosen
                        Row(
                            Modifier.fillMaxWidth().semantics { stateDescription = if (on) "Chosen" else "Not chosen" }
                                .clickable { chosen = if (on) chosen - part.startMs else chosen + part.startMs }.padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(journalClock(part.startMs), Modifier.width(48.dp).padding(top = 2.dp), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                            Text(part.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Box(
                                Modifier.padding(start = 10.dp).size(24.dp).clip(CircleShape)
                                    .then(if (on) Modifier.background(scheme.onSurface) else Modifier.border(1.5.dp, scheme.onSurfaceVariant.copy(alpha = 0.6f), CircleShape)),
                                contentAlignment = Alignment.Center,
                            ) { if (on) Icon(PrismIcons.Check, null, Modifier.size(15.dp), tint = scheme.surface) }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                PrismButton({ close { onAdd(near.filter { it.startMs in chosen }) } }, Modifier.fillMaxWidth(), enabled = chosen.isNotEmpty()) { Text("Add to the entry") }
            } else PrismButton({ close {} }, Modifier.fillMaxWidth()) { Text("OK") }
        }
    }
}

/** One of the tools in the floating pill. */
@Composable
private fun Tool(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, on: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.size(42.dp).clip(CircleShape).then(if (on) Modifier.background(glassFill(2.6f)).spectrumRing(CircleShape) else Modifier)
            .semantics { stateDescription = if (on) "On" else "Off" }
            .clickable(onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, Modifier.size(22.dp), tint = scheme.onSurface) }
}

/** A voice note: play or pause, its shape, its length, and a way to remove it. */
@Composable
private fun VoiceCard(voice: JournalVoice, playing: Boolean, fraction: () -> Float, onPlay: () -> Unit, onRemove: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var at by remember { mutableStateOf(0f) }
    LaunchedEffect(playing) { if (playing) while (true) { at = fraction(); delay(80) } else at = 0f }
    // The bars are the same every time for one recording (from its name), not its real sound.
    val bars = remember(voice.file) { val r = java.util.Random(voice.file.hashCode().toLong()); List(34) { 0.25f + r.nextFloat() * 0.75f } }
    val lit = PrismTokens.hue(4)
    val quiet = scheme.onSurface.copy(alpha = 0.28f)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).pane(CircleShape).padding(start = 7.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(scheme.onSurface).clickable(onClickLabel = if (playing) "Pause" else "Play", onClick = onPlay), contentAlignment = Alignment.Center) {
            Icon(if (playing) PrismIcons.Pause else PrismIcons.Play, if (playing) "Pause" else "Play", Modifier.size(20.dp), tint = scheme.surface)
        }
        Canvas(Modifier.weight(1f).height(30.dp).padding(horizontal = 12.dp)) {
            val step = size.width / bars.size
            bars.forEachIndexed { i, h ->
                val barH = size.height * h
                drawRoundRect(
                    if (playing && (i + 0.5f) / bars.size <= at) lit else if (playing) quiet else lit.copy(alpha = 0.75f),
                    Offset(i * step + step * 0.2f, (size.height - barH) / 2), Size(step * 0.6f, barH), CornerRadius(step * 0.3f),
                )
            }
        }
        Text(journalClock(voice.seconds * 1000L), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        Box(Modifier.padding(start = 4.dp).size(36.dp).clip(CircleShape).clickable(onClickLabel = "Remove voice note", onClick = onRemove), contentAlignment = Alignment.Center) {
            Icon(PrismIcons.Close, "Remove voice note", Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
        }
    }
}

/** Tie the entry to a talk: the one playing (at this moment), one played lately, or one found by name. */
@Composable
private fun TalkLinkSheet(entry: JournalEntry, current: Song?, onPick: (Song, Long?) -> Unit, onUnlink: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val scheme = MaterialTheme.colorScheme
    val ui = LocalUi.current
    val talks by c.anchorwave.songs.collectAsState()
    val recent by c.library.recent.collectAsState()
    var query by remember { mutableStateOf("") }
    val nowMs = remember(current?.id) { c.player.position }
    val lately = remember(recent, current?.id) { recent.filter { (it.isRss || AnchorwaveTalks.isTalk(it.id)) && it.id != current?.id }.distinctBy { it.id }.take(8) }
    val found = remember(query, talks) {
        val q = query.trim()
        if (q.length < 2) emptyList() else talks.filter { it.title.contains(q, true) || it.artistText.contains(q, true) }.take(40)
    }
    PrismSheet(onDismiss) { close ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text("Link a talk", Modifier.padding(start = 6.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
            SearchField(query, "Search the talks", { query = it })
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 430.dp).padding(top = 6.dp)) {
                if (query.trim().length < 2) {
                    if (entry.talkId != null) item(key = "linked") {
                        Eyebrow("Linked now", Modifier.padding(start = 8.dp, top = 12.dp, bottom = 8.dp))
                        Column(Modifier.fillMaxWidth().pane(ui.card)) {
                            TalkRow(PrismIcons.Headphones, entry.talkTitle.ifBlank { "A talk" }, listOfNotNull(entry.talkArtist.ifBlank { null }, entry.positionMs?.let { "at " + journalClock(it) }).joinToString(" · "), on = true) { close {} }
                            HorizontalDivider(Modifier.padding(start = 54.dp), color = scheme.onSurface.copy(alpha = 0.07f))
                            TalkRow(PrismIcons.Close, "Remove the link", null) { close(onUnlink) }
                        }
                    }
                    if (current != null) item(key = "now") {
                        Eyebrow("Playing now", Modifier.padding(start = 8.dp, top = 14.dp, bottom = 8.dp))
                        Column(Modifier.fillMaxWidth().pane(ui.card)) {
                            TalkRow(PrismIcons.Play, current.title, current.artistText + " · at " + journalClock(nowMs)) { close { onPick(current, nowMs) } }
                        }
                    }
                    if (lately.isNotEmpty()) item(key = "recent") {
                        Eyebrow("Played lately", Modifier.padding(start = 8.dp, top = 14.dp, bottom = 8.dp))
                        Column(Modifier.fillMaxWidth().pane(ui.card)) {
                            lately.forEachIndexed { i, s ->
                                if (i > 0) HorizontalDivider(Modifier.padding(start = 54.dp), color = scheme.onSurface.copy(alpha = 0.07f))
                                TalkRow(PrismIcons.Headphones, s.title, s.artistText) { close { onPick(s, null) } }
                            }
                        }
                    }
                    if (current == null && lately.isEmpty() && entry.talkId == null) item(key = "hint") {
                        Text("Type a talk's name or its speaker to find it.", Modifier.padding(horizontal = 8.dp, vertical = 18.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    }
                } else if (found.isEmpty()) item(key = "none") {
                    Text("No talk found with that name.", Modifier.padding(horizontal = 8.dp, vertical = 18.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                } else items(found, key = { it.id }) { s -> TalkRow(PrismIcons.Headphones, s.title, s.artistText) { close { onPick(s, null) } } }
            }
        }
    }
}

@Composable
private fun TalkRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String?, on: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (on) scheme.onSurface else scheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (on) Icon(PrismIcons.Check, "Linked", Modifier.size(18.dp), tint = scheme.onSurface)
    }
}
