package app.anchorwave.wear

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

// Listening on the watch itself: talks and podcast episodes play over the watch's own connection (Wi-Fi or its SIM),
// straight from where they are published. Nothing about what is played is sent anywhere.

/** One thing to listen to. [url] is where its audio is; [image] its cover, when it has one. */
@Serializable data class Track(val title: String, val sub: String = "", val url: String, val image: String? = null)

/** What the watch's own player is doing. */
data class Playing(val title: String = "", val sub: String = "", val image: String? = null, val url: String = "", val playing: Boolean = false, val loading: Boolean = false, val error: String? = null)

/**
 * A few talks (Roy K.'s and the SA archive) are kept on MediaFire, whose file page hands out an address that only lasts
 * a while. Their feeds name them as `anchorwave.app/api/mf/<key>.mp3`; the watch reads the file's page itself.
 */
object MediaFire {
    private val feedLink = Regex("""^https://anchorwave\.app/api/mf/([a-z0-9]{8,24})(?:\.mp3)?$""")
    private val download = Regex("""https://download\d*\.mediafire\.com/[^"'\s<>]+""")
    private const val BROWSER = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"

    fun resolve(link: String): String {
        val key = feedLink.find(link)?.groupValues?.get(1) ?: return link
        val c = (URL("https://www.mediafire.com/file/$key/file").openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", BROWSER)
        }
        try {
            val code = c.responseCode
            if (code in 300..399) return c.getHeaderField("Location")?.takeIf { download.matches(it) } ?: error("This talk can't be reached right now")
            if (code != 200) error("This talk can't be reached right now ($code)")
            val page = c.inputStream.bufferedReader().use { r -> CharArray(1_500_000).let { buf -> var n = 0; while (n < buf.size) { val k = r.read(buf, n, buf.size - n); if (k < 0) break; n += k }; String(buf, 0, n) } }
            return download.find(page)?.value ?: error("This talk can't be reached right now")
        } finally {
            c.disconnect()
        }
    }
}

/** Talks kept on the watch for places with no signal. */
object Saved {
    @Serializable data class Item(val track: Track, val file: String, val bytes: Long = 0)
    private val json = Json { ignoreUnknownKeys = true }
    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items
    /** The address being saved now, with how far it is (0..1). */
    private val _busy = MutableStateFlow<Pair<String, Float>?>(null)
    val busy: StateFlow<Pair<String, Float>?> = _busy
    private var loaded = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun dir(c: Context) = File(c.filesDir, "saved").apply { mkdirs() }
    private fun index(c: Context) = File(dir(c), "index.json")

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        runCatching { _items.value = json.decodeFromString<List<Item>>(index(c).readText()).filter { File(dir(c), it.file).exists() } }
    }

    private fun store(c: Context, list: List<Item>) {
        _items.value = list
        runCatching { index(c).writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Item.serializer()), list)) }
    }

    fun has(url: String) = _items.value.any { it.track.url == url }

    /** The saved copy's address when there is one, else [url] as it is. */
    fun local(c: Context, url: String): String =
        _items.value.firstOrNull { it.track.url == url }?.let { Uri.fromFile(File(dir(c), it.file)).toString() } ?: url

    fun remove(c: Context, url: String) {
        load(c)
        _items.value.firstOrNull { it.track.url == url }?.let { runCatching { File(dir(c), it.file).delete() } }
        store(c, _items.value.filterNot { it.track.url == url })
    }

    fun totalBytes() = _items.value.sumOf { it.bytes }

    fun save(context: Context, track: Track) {
        val c = context.applicationContext
        load(c)
        if (has(track.url) || _busy.value != null) return
        _busy.value = track.url to 0f
        scope.launch {
            val name = Integer.toHexString(track.url.hashCode()) + "-" + System.currentTimeMillis() + ".audio"
            val out = File(dir(c), name)
            try {
                var address = MediaFire.resolve(track.url)
                var hops = 0
                while (true) {
                    val h = (URL(address).openConnection() as HttpURLConnection).apply { instanceFollowRedirects = false; connectTimeout = 15_000; readTimeout = 30_000; setRequestProperty("User-Agent", "Anchorwave (Wear OS)") }
                    val code = h.responseCode
                    if (code in 300..399 && hops++ < 8) { address = URL(URL(address), h.getHeaderField("Location")).toString().replaceFirst("http://", "https://"); h.disconnect(); continue }
                    if (code != 200) { h.disconnect(); error("HTTP $code") }
                    val total = h.contentLengthLong
                    h.inputStream.use { input -> out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024); var done = 0L
                        while (true) { val n = input.read(buf); if (n < 0) break; o.write(buf, 0, n); done += n; if (total > 0) _busy.value = track.url to (done.toFloat() / total) }
                    } }
                    h.disconnect()
                    break
                }
                store(c, _items.value + Item(track, name, out.length()))
            } catch (e: Exception) {
                runCatching { out.delete() }
            } finally {
                _busy.value = null
            }
        }
    }
}

/** The week's own numbers for the rings on Home: minutes listened on the watch and meetings called into from it. */
object WeekLog {
    private fun prefs(c: Context) = c.getSharedPreferences("anchorwave_week", Context.MODE_PRIVATE)
    fun addListening(c: Context, seconds: Int) { val k = "listen-" + LocalDate.now(); prefs(c).edit().putInt(k, prefs(c).getInt(k, 0) + seconds).apply() }
    fun markMeeting(c: Context) { prefs(c).edit().putBoolean("meet-" + LocalDate.now(), true).apply() }
    private fun week(): List<LocalDate> = (0L..6L).map { LocalDate.now().minusDays(it) }
    fun listeningMinutes(c: Context) = week().sumOf { prefs(c).getInt("listen-$it", 0) } / 60
    fun meetingDays(c: Context) = week().count { prefs(c).getBoolean("meet-$it", false) }
}

/** The player itself. It lives in a service so a talk keeps playing with the screen off. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var fast: android.net.ConnectivityManager.NetworkCallback? = null

    /**
     * While it is near the phone a watch sends its traffic through the phone over Bluetooth, which is too slow for
     * audio. Asking for Wi-Fi or the watch's own mobile connection, and using it while the player is alive, fixes that.
     */
    private fun askForFastNetwork() {
        runCatching {
            val cm = getSystemService(android.net.ConnectivityManager::class.java) ?: return
            val callback = object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) { runCatching { cm.bindProcessToNetwork(network) } }
                override fun onLost(network: android.net.Network) { runCatching { cm.bindProcessToNetwork(null) } }
            }
            val request = android.net.NetworkRequest.Builder()
                .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)
                .build()
            cm.requestNetwork(request, callback)
            fast = callback
        }
    }

    override fun onCreate() {
        super.onCreate()
        Saved.load(this)
        askForFastNetwork()
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setUserAgent("Anchorwave (Wear OS)").setConnectTimeoutMs(15_000).setReadTimeoutMs(30_000)
        val sources = ResolvingDataSource.Factory(DefaultDataSource.Factory(this, http)) { spec ->
            val address = spec.uri.toString()
            if (address.startsWith("https://anchorwave.app/api/mf/")) spec.buildUpon().setUri(Uri.parse(MediaFire.resolve(address))).build() else spec
        }
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(sources))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(15_000).setSeekForwardIncrementMs(30_000)
            .build()
        session = MediaSession.Builder(this, player).setCallback(object : MediaSession.Callback {
            // A controller's items arrive without their addresses; the address travels as the item's id.
            override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
                Futures.immediateFuture(mediaItems.map { it.buildUpon().setUri(Saved.local(this@PlaybackService, it.mediaId)).build() }.toMutableList())
        }).build()
        scope.launch {
            while (true) {
                delay(10_000)
                if (player.isPlaying) WeekLog.addListening(this@PlaybackService, 10)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        runCatching {
            val cm = getSystemService(android.net.ConnectivityManager::class.java)
            fast?.let { cm?.unregisterNetworkCallback(it) }
            cm?.bindProcessToNetwork(null)
        }
        scope.cancel()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}

/** The screens' handle on the player. */
object WatchPlayer {
    private val _now = MutableStateFlow(Playing())
    val now: StateFlow<Playing> = _now
    private var controller: MediaController? = null
    private var connecting: ListenableFuture<MediaController>? = null

    private fun publish(p: Player, error: String? = null) {
        val item = p.currentMediaItem
        val m = item?.mediaMetadata
        _now.value = Playing(
            title = m?.title?.toString().orEmpty(), sub = m?.artist?.toString().orEmpty(), image = m?.artworkUri?.toString(), url = item?.mediaId.orEmpty(),
            playing = p.isPlaying, loading = p.playbackState == Player.STATE_BUFFERING || (p.playWhenReady && p.playbackState == Player.STATE_IDLE && error == null && item != null),
            error = error ?: p.playerError?.let { "Could not play this. Check the watch's connection." },
        )
    }

    private fun with(c: Context, then: (MediaController) -> Unit) {
        controller?.let { then(it); return }
        val future = connecting ?: MediaController.Builder(c.applicationContext, SessionToken(c.applicationContext, ComponentName(c.applicationContext, PlaybackService::class.java))).buildAsync().also { connecting = it }
        future.addListener({
            runCatching {
                val mc = future.get()
                if (controller == null) {
                    controller = mc
                    mc.addListener(object : Player.Listener {
                        override fun onEvents(player: Player, events: Player.Events) = publish(player)
                    })
                    publish(mc)
                }
                then(mc)
            }
        }, MoreExecutors.directExecutor())
    }

    /** Connects to a player that is already going (after the app was closed and opened again). */
    fun attach(c: Context) = with(c) {}

    fun play(c: Context, list: List<Track>, index: Int) {
        Saved.load(c)
        val items = list.map { t ->
            MediaItem.Builder().setMediaId(t.url)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(t.title).setArtist(t.sub).setArtworkUri(t.image?.let(Uri::parse)).build())
                .build()
        }
        _now.value = Playing(title = list[index].title, sub = list[index].sub, image = list[index].image, url = list[index].url, loading = true)
        with(c) { mc -> mc.setMediaItems(items, index, 0L); mc.prepare(); mc.play() }
    }

    fun toggle() { controller?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() } } }
    fun seekBy(ms: Long) { controller?.let { it.seekTo((it.currentPosition + ms).coerceAtLeast(0L)) } }
    fun position(): Long = controller?.currentPosition ?: 0L
    fun duration(): Long = controller?.duration?.takeIf { it > 0 } ?: 0L
    val active: Boolean get() = _now.value.url.isNotEmpty()
}
