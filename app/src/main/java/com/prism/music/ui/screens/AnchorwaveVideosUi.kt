package com.prism.music.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.viewinterop.AndroidView
import com.prism.music.data.anchorwave.VideoItem
import com.prism.music.playback.QueueKind
import com.prism.music.playback.QueueSource
import com.prism.music.ui.LocalNavigator
import com.prism.music.ui.components.Artwork
import com.prism.music.ui.theme.LocalContainer
import com.prism.music.ui.theme.PrismIcons

private val BLOCKED_HOSTS = listOf("doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com", "googletagmanager.com", "googletagservices.com", "adservice.google")

private fun clock(sec: Int): String = if (sec <= 0) "" else if (sec >= 3600) "${sec / 3600}:${(sec % 3600 / 60).toString().padStart(2, '0')}:${(sec % 60).toString().padStart(2, '0')}" else "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"

/** One video: a picture with its length, the title, and the channel with how long ago. */
@Composable
fun VideoRow(v: VideoItem, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.width(128.dp)) {
            Artwork(v.thumbnail, Modifier.fillMaxWidth().aspectRatio(16f / 9f), RoundedCornerShape(10.dp))
            if (v.seconds > 0) Text(clock(v.seconds), color = Color.White, fontSize = 10.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(v.title, style = MaterialTheme.typography.bodyMedium, maxLines = 3, lineHeight = 18.sp)
            Text(listOfNotNull(v.channel, v.ago).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Videos from the speakers' YouTube channels, with a channel filter and a search box. */
@Composable
fun AnchorwaveVideosScreen(bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val all by c.videos.items.collectAsState()
    val loading by c.videos.loading.collectAsState()
    var channel by rememberSaveable { mutableStateOf("All") }
    var query by rememberSaveable { mutableStateOf("") }
    val words = remember(query) { query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() } }
    val shown = remember(all, channel, words) {
        all.filter { (channel == "All" || it.channel == channel) && words.all { w -> (it.title + " " + it.channel).lowercase().contains(w) } }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
            Text("Videos", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Light)
        }
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf("All") + c.videos.channels.map { it.name }).forEach { n -> FilterChip(selected = channel == n, onClick = { channel = n }, label = { Text(n, maxLines = 1) }) }
        }
        OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search videos") }, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        Text(
            if (loading) "${shown.size} videos so far… finding the rest of the channels" else "${shown.size} videos",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
            items(shown.size, key = { shown[it].id }) { i -> VideoRow(shown[i]) { nav.go("aw-watch/${shown[i].id}") } }
        }
    }
}

/** YouTube's own embedded player, in a web view (nothing else of YouTube's page). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeEmbed(id: String, modifier: Modifier) {
    val ctx = LocalContext.current
    val web = remember {
        WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.setSupportMultipleWindows(false)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            webChromeClient = WebChromeClient()
            // The player may load only what it needs: advertising and tracking addresses get an empty answer.
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val host = request.url.host.orEmpty()
                    return if (BLOCKED_HOSTS.any { host.contains(it) }) WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0))) else null
                }
            }
            setBackgroundColor(android.graphics.Color.BLACK)
        }
    }
    // Paused with the screen, and taken off its parent before it is destroyed.
    DisposableEffect(web) {
        val lifecycle = (ctx as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) web.onPause() else if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) web.onResume()
        }
        lifecycle?.addObserver(observer)
        onDispose {
            lifecycle?.removeObserver(observer)
            web.stopLoading(); web.loadUrl("about:blank")
            (web.parent as? android.view.ViewGroup)?.removeView(web)
            web.destroy()
        }
    }
    AndroidView(factory = { web }, modifier = modifier, update = {
        if (it.tag != id) {
            it.tag = id
            val html = "<html><body style='margin:0;background:#000'><iframe width='100%' height='100%' src='https://www.youtube-nocookie.com/embed/$id?playsinline=1&rel=0' frameborder='0' allow='autoplay; encrypted-media; picture-in-picture' referrerpolicy='strict-origin-when-cross-origin' style='position:absolute;inset:0;border:0'></iframe></body></html>"
            it.loadDataWithBaseURL("https://anchorwave.app", html, "text/html", "utf-8", null)
        }
    })
}

/** Watching one video (YouTube's player), or Listen (just the sound, so it carries on with the screen off). */
@Composable
fun AnchorwaveWatchScreen(id: String, bottomPadding: Dp) {
    val c = LocalContainer.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val all by c.videos.items.collectAsState()
    val video = remember(all, id) { all.firstOrNull { it.id == id } ?: VideoItem(id, "Video", "") }
    var listening by remember { mutableStateOf(false) }
    // Opening a video pauses whatever was playing, so two voices never talk at once.
    androidx.compose.runtime.LaunchedEffect(Unit) { if (c.player.isPlaying.value) c.player.togglePlay() }
    val upNext = remember(all, id) { all.filter { it.channel == video.channel && it.id != id }.take(15) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { nav.back() }) { androidx.compose.material3.Icon(PrismIcons.ArrowBack, "Back") }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
            // The picture scrolls with the rest, so in landscape the title and buttons are still reachable.
            item {
                if (listening) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black), contentAlignment = Alignment.Center) {
                        Text("Listening (audio only)", color = Color.White)
                    }
                } else {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) { YouTubeEmbed(id, Modifier.fillMaxSize()) }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(video.title, style = MaterialTheme.typography.titleMedium, lineHeight = 22.sp)
                    Text(listOfNotNull(video.channel.ifBlank { null }, video.ago).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!listening) Button(onClick = { listening = true; c.player.playTapped(listOf(video.song()), 0, QueueSource(QueueKind.LIBRARY, video.channel.ifBlank { "Videos" })) }, modifier = Modifier.weight(1f)) { Text("Listen (audio only)", maxLines = 1) }
                        else Button(onClick = { if (c.player.isPlaying.value) c.player.togglePlay(); listening = false }, modifier = Modifier.weight(1f)) { Text("Watch instead") }
                        OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, modifier = Modifier.weight(1f)) { Text("Open in YouTube", maxLines = 1) }
                    }
                    Text(if (listening) "Playing as sound only, so it keeps going with the screen off." else "Listen plays just the sound, so it keeps going with the screen off.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Watching contacts YouTube (its own player, with advertising and tracking blocked). Other people’s uploads, linked as they are. Not part of AA, NA or SA.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (upNext.isNotEmpty()) Text("Up next", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            items(upNext.size, key = { upNext[it].id }) { i -> VideoRow(upNext[i]) { nav.go("aw-watch/${upNext[i].id}") } }
        }
    }
}
