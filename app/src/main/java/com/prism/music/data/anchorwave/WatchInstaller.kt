package com.prism.music.data.anchorwave

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** A watch paired with this phone, and what is known of Anchorwave on it. */
data class WatchEntry(val nodeId: String, val name: String, val status: WatchAppStatus, val versionName: String? = null)

enum class WatchAppStatus {
    /** Asked; no answer yet. */
    CHECKING,
    /** No answer: Anchorwave isn't on the watch, or it is a build from before it could answer. */
    NOT_INSTALLED,
    /** The watch has exactly the build this phone carries. */
    UP_TO_DATE,
    /** The watch has a different build from the one this phone carries. */
    UPDATE_AVAILABLE,
}

/** Sending this phone's watch build to a watch that already has Anchorwave. */
sealed interface WatchUpdateState {
    data object Idle : WatchUpdateState
    data class Sending(val nodeId: String) : WatchUpdateState
    /** On the watch now; Android may ask for a tap there. */
    data class Sent(val nodeId: String) : WatchUpdateState
    data class Failed(val nodeId: String, val reason: String) : WatchUpdateState
}

/** The first install, which only ADB can do outside the Play Store: over the watch's Wireless debugging, on the same Wi-Fi. */
sealed interface WatchPairingState {
    data object Idle : WatchPairingState
    /** Looking on the Wi-Fi for a watch showing its pairing code. */
    data object Searching : WatchPairingState
    /** A watch's pairing screen is up; waiting for the six digits. */
    data class Found(val host: String) : WatchPairingState
    data object Pairing : WatchPairingState
    data object Installing : WatchPairingState
    data object Installed : WatchPairingState
    data class Failed(val reason: String) : WatchPairingState
}

/**
 * Settings → Watch: which watches have Anchorwave, whether it is this phone's build, and putting it there with no
 * computer. The phone app carries the watch app built with it (`assets/wear/`, see app/build.gradle.kts).
 *
 *  - **Updates** go over the direct phone-to-watch link to the watch app already there, which hands them to Android's
 *    installer (the watch's SelfUpdate).
 *  - **The first install** has nothing on the watch to receive it, and outside the Play Store only ADB can install
 *    there. So this phone is the ADB client, over the watch's Wireless debugging on the same Wi-Fi: the wearer turns
 *    that on once and types the six-digit pairing code in here. The same as `adb pair` + `adb install`.
 *
 * Nothing leaves the two devices. The method is BitChord's (GPL-3.0, github.com/kushagrasinghx/BitChord).
 */
object WatchInstaller {
    private const val TAG = "AnchorwaveWear"
    private const val APK_ASSET = "wear/AnchorwaveWatch.apk"
    private const val SHA_ASSET = "wear/AnchorwaveWatch.sha256"
    private const val INFO_ASK = "/aw/info?"
    const val INFO = "/aw/info"
    private const val APK = "/aw/apk"
    private const val PAIRING_SERVICE = "_adb-tls-pairing._tcp"
    private const val CONNECT_SERVICE = "_adb-tls-connect._tcp"
    private const val WATCH_ACTIVITY = "app.anchorwave.wear.WatchActivity"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _watches = MutableStateFlow<List<WatchEntry>?>(null)
    /** Null until first looked for. */
    val watches: StateFlow<List<WatchEntry>?> = _watches.asStateFlow()

    private val _update = MutableStateFlow<WatchUpdateState>(WatchUpdateState.Idle)
    val update: StateFlow<WatchUpdateState> = _update.asStateFlow()

    private val _pairing = MutableStateFlow<WatchPairingState>(WatchPairingState.Idle)
    val pairing: StateFlow<WatchPairingState> = _pairing.asStateFlow()

    /** Whether this build carries a watch app at all. */
    fun available(context: Context): Boolean = bundledHash(context) != null

    private var cachedHash: String? = null
    private fun bundledHash(context: Context): String? = cachedHash ?: runCatching {
        context.assets.open(SHA_ASSET).bufferedReader().use { it.readText().trim() }
    }.getOrNull()?.also { cachedHash = it }

    // ---- What is on the watches ----

    /** A watch's answers ("version\nsha"), by node, as they arrive (see `WearListener`). */
    private val answers = ConcurrentHashMap<String, CompletableDeferred<String>>()

    fun answered(nodeId: String, text: String) { answers[nodeId]?.complete(text) }

    fun refresh(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val nodes = runCatching { Tasks.await(Wearable.getNodeClient(app).connectedNodes, 10, TimeUnit.SECONDS) }.getOrElse {
                _watches.value = emptyList()
                return@launch
            }
            val known = _watches.value.orEmpty().associateBy { it.nodeId }
            _watches.value = nodes.map { node ->
                WatchEntry(
                    node.id, node.displayName,
                    known[node.id]?.status?.takeIf { it != WatchAppStatus.NOT_INSTALLED } ?: WatchAppStatus.CHECKING,
                    known[node.id]?.versionName,
                )
            }
            nodes.forEach { node -> launch { ask(app, node.id) } }
        }
    }

    /** Asks one watch what it has and waits for the answer. Only an answer proves the app is there. */
    private suspend fun ask(app: Context, nodeId: String) {
        val waiting = CompletableDeferred<String>()
        answers[nodeId] = waiting
        runCatching { Tasks.await(Wearable.getMessageClient(app).sendMessage(nodeId, INFO_ASK, ByteArray(0)), 10, TimeUnit.SECONDS) }
        val answer = withTimeoutOrNull(12_000) { waiting.await() }?.split("\n")
        answers.remove(nodeId, waiting)
        // Just put there by this phone: a first answer can take a moment while the new install settles.
        if (answer == null && System.currentTimeMillis() - (installedAt[nodeId] ?: 0L) < SETTLE_MS) return
        val status = when {
            answer == null -> WatchAppStatus.NOT_INSTALLED
            answer.getOrNull(1) == bundledHash(app) -> WatchAppStatus.UP_TO_DATE
            else -> WatchAppStatus.UPDATE_AVAILABLE
        }
        _watches.update { list -> list?.map { if (it.nodeId != nodeId) it else it.copy(status = status, versionName = answer?.getOrNull(0)?.ifBlank { null }) } }
    }

    private val installedAt = ConcurrentHashMap<String, Long>()
    private const val SETTLE_MS = 60_000L

    // ---- Updating a watch that has Anchorwave ----

    fun sendUpdate(context: Context, nodeId: String) {
        val app = context.applicationContext
        if (_update.value is WatchUpdateState.Sending) return
        _update.value = WatchUpdateState.Sending(nodeId)
        scope.launch {
            val result = runCatching {
                val apk = bundledApk(app)
                val client = Wearable.getChannelClient(app)
                val channel = Tasks.await(client.openChannel(nodeId, APK), 20, TimeUnit.SECONDS)
                val closed = CompletableDeferred<Int>()
                val callback = object : ChannelClient.ChannelCallback() {
                    override fun onOutputClosed(c: ChannelClient.Channel, closeReason: Int, appSpecificErrorCode: Int) {
                        if (c.path == channel.path) closed.complete(closeReason)
                    }
                }
                Tasks.await(client.registerChannelCallback(channel, callback), 10, TimeUnit.SECONDS)
                Tasks.await(client.sendFile(channel, Uri.fromFile(apk)), 20, TimeUnit.SECONDS)
                // Some megabytes over Bluetooth can take a few minutes.
                val reason = withTimeoutOrNull(10 * 60_000) { closed.await() }
                runCatching { client.unregisterChannelCallback(channel, callback) }
                when (reason) {
                    ChannelClient.ChannelCallback.CLOSE_REASON_NORMAL -> Unit
                    null, ChannelClient.ChannelCallback.CLOSE_REASON_CONNECTION_TIMEOUT -> error("The watch didn’t answer")
                    ChannelClient.ChannelCallback.CLOSE_REASON_DISCONNECTED -> error("The watch disconnected")
                    else -> error("The transfer stopped ($reason)")
                }
            }
            if (result.isSuccess) openOnWatch(app, nodeId)
            _update.value = result.fold(
                onSuccess = { WatchUpdateState.Sent(nodeId) },
                onFailure = {
                    Log.w(TAG, "watch update failed", it)
                    WatchUpdateState.Failed(nodeId, it.message ?: it.javaClass.simpleName)
                },
            )
            // Give the watch a moment to install, then look again.
            delay(25_000)
            refresh(app)
        }
    }

    /** Brings Anchorwave to the front on the watch, which is where Android's install question can show. */
    private fun openOnWatch(app: Context, nodeId: String) {
        val intent = Intent(Intent.ACTION_VIEW).addCategory(Intent.CATEGORY_BROWSABLE).setData(Uri.parse("anchorwave-wear://${app.packageName}/update"))
        runCatching { RemoteActivityHelper(app).startRemoteActivity(intent, nodeId).get(15, TimeUnit.SECONDS) }
            .onFailure { Log.w(TAG, "couldn't open the watch app: ${it.message}") }
    }

    /** The bundled APK, as a file. */
    private fun bundledApk(app: Context): File {
        val target = File(app.cacheDir, "wear/AnchorwaveWatch.apk")
        val hash = bundledHash(app)
        val stamp = File(target.parentFile, "AnchorwaveWatch.sha256")
        if (target.exists() && stamp.exists() && stamp.readText() == hash) return target
        target.parentFile?.mkdirs()
        app.assets.open(APK_ASSET).use { input -> target.outputStream().use { input.copyTo(it) } }
        stamp.writeText(hash.orEmpty())
        return target
    }

    // ---- The first install, over Wireless debugging ----

    private var nsd: NsdManager? = null
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()
    @Volatile private var pairingHost: String? = null
    @Volatile private var pairingPort: Int = 0
    /** host → the port its ADB server takes connections on, once paired. */
    private val connectPorts = ConcurrentHashMap<String, Int>()

    /** Starts looking on the Wi-Fi for a watch showing its pairing code. */
    fun startPairing(context: Context) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            _pairing.value = WatchPairingState.Failed("This phone’s Android is too old for this (it needs Android 11)")
            return
        }
        stopPairing()
        pairingHost = null
        _pairing.value = WatchPairingState.Searching
        val manager = app.getSystemService(NsdManager::class.java) ?: return
        nsd = manager
        discover(manager, PAIRING_SERVICE) { host, port ->
            pairingHost = host
            pairingPort = port
            if (_pairing.value is WatchPairingState.Searching) _pairing.value = WatchPairingState.Found(host)
        }
        discover(manager, CONNECT_SERVICE) { host, port -> connectPorts[host] = port }
    }

    fun stopPairing() {
        nsd?.let { manager -> listeners.forEach { runCatching { manager.stopServiceDiscovery(it) } } }
        listeners.clear()
        nsd = null
        if (_pairing.value !is WatchPairingState.Installed) _pairing.value = WatchPairingState.Idle
    }

    /** Pairs with the code the watch is showing, connects, and installs the bundled watch app. */
    fun pairAndInstall(context: Context, nodeId: String?, code: String) {
        val app = context.applicationContext
        val host = pairingHost ?: return
        val port = pairingPort
        _pairing.value = WatchPairingState.Pairing
        scope.launch {
            val manager = runCatching { Adb(app) }.getOrElse {
                _pairing.value = WatchPairingState.Failed(it.message ?: "Couldn’t start")
                return@launch
            }
            try {
                if (!manager.pair(host, port, code.trim())) error("The watch refused the code")
                // The connect service may only now be advertised for this pairing.
                val connectPort = withTimeoutOrNull(20_000) {
                    while (connectPorts[host] == null) delay(250)
                    connectPorts[host]
                } ?: error("Paired, but the watch wasn’t found afterwards. Keep Wireless debugging open and try again")
                if (!manager.connect(host, connectPort)) error("The watch refused the connection")
                _pairing.value = WatchPairingState.Installing
                val apk = bundledApk(app)
                val output = manager.openStream("exec:cmd package install -r -S ${apk.length()}").use { stream ->
                    // Written and flushed but not closed: closing the output closes the whole stream, and the
                    // installer's answer would never be read. `-S` already tells it where the APK ends.
                    val out = stream.openOutputStream()
                    apk.inputStream().use { it.copyTo(out, 64 * 1024) }
                    out.flush()
                    withTimeoutOrNull(180_000) { runInterruptible { readInstallerReply(stream.openInputStream()) } } ?: error("The watch didn’t answer")
                }
                Log.i(TAG, "watch install: ${output.trim()}")
                if (!output.contains("Success")) error(output.trim().ifEmpty { "The install failed" })
                // Opened once: a just-installed app is "stopped" until it first runs, and couldn't answer the phone.
                runCatching {
                    manager.openStream("exec:am start -n ${app.packageName}/$WATCH_ACTIVITY").use { stream ->
                        withTimeoutOrNull(10_000) { runInterruptible { stream.openInputStream().read(ByteArray(256)) } }
                    }
                }
                if (nodeId != null) {
                    installedAt[nodeId] = System.currentTimeMillis()
                    _watches.update { list -> list?.map { if (it.nodeId == nodeId) it.copy(status = WatchAppStatus.UP_TO_DATE) else it } }
                }
                _pairing.value = WatchPairingState.Installed
                stopPairing()
                delay(5_000)
                refresh(app)
            } catch (e: Exception) {
                Log.w(TAG, "watch install failed", e)
                _pairing.value = WatchPairingState.Failed(e.message ?: e.javaClass.simpleName)
            } finally {
                runCatching { manager.disconnect() }
                runCatching { manager.close() }
            }
        }
    }

    /** Reads `cmd package install`'s answer up to its verdict, not to an end of stream that may never come. */
    private fun readInstallerReply(input: java.io.InputStream): String {
        val text = StringBuilder()
        val buffer = ByteArray(1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            text.append(String(buffer, 0, read, Charsets.UTF_8))
            if ("Success" in text || "Failure" in text) break
        }
        return text.toString()
    }

    private fun discover(manager: NsdManager, type: String, onFound: (String, Int) -> Unit) {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                manager.resolveService(
                    info,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val host = info.host?.hostAddress ?: return
                            onFound(host, info.port)
                        }
                    },
                )
            }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        listeners += listener
        runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    /** The ADB client's identity: an RSA key and a self-signed certificate, made once, so a paired watch stays paired. */
    private class Adb(app: Context) : AbsAdbConnectionManager() {
        private val key: PrivateKey
        private val cert: Certificate

        init {
            setApi(Build.VERSION.SDK_INT)
            setTimeout(30, TimeUnit.SECONDS)
            val dir = File(app.noBackupFilesDir, "adb").apply { mkdirs() }
            val keyFile = File(dir, "adbkey.pk8")
            val certFile = File(dir, "adbkey.crt")
            if (keyFile.exists() && certFile.exists()) {
                key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                cert = certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
            } else {
                val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
                val name = X500Name("CN=Anchorwave")
                val now = System.currentTimeMillis()
                val holder = JcaX509v3CertificateBuilder(
                    name, BigInteger.valueOf(now), Date(now - 86_400_000L), Date(now + 30L * 365 * 86_400_000L), name, pair.public,
                ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
                key = pair.private
                cert = JcaX509CertificateConverter().getCertificate(holder)
                keyFile.writeBytes(key.encoded)
                certFile.writeBytes(cert.encoded)
            }
        }

        override fun getPrivateKey(): PrivateKey = key
        override fun getCertificate(): Certificate = cert
        override fun getDeviceName(): String = "Anchorwave"
    }
}
