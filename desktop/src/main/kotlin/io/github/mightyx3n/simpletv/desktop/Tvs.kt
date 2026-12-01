package io.github.mightyx3n.simpletv.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.flyfishxu.kadb.Kadb
import com.flyfishxu.kadb.cert.KadbCert
import com.flyfishxu.kadb.cert.KadbCertPolicy
import com.flyfishxu.kadb.cert.OkioFilePrivateKeyStore
import io.github.mightyx3n.simpletv.core.Debloat
import io.github.mightyx3n.simpletv.core.Inventory
import io.github.mightyx3n.simpletv.core.MakerScreen
import io.github.mightyx3n.simpletv.core.SetupConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.Path.Companion.toOkioPath
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL
import java.util.Base64

const val PKG = "io.github.mightyx3n.simpletv"
const val HOME = "$PKG/.home.HomeActivity"
const val REPO = "MightyX3N/SimpleTV"

val dataDir: File = File(System.getProperty("user.home"), ".simpletv").apply { mkdirs() }

object AdbKey {
    private var done = false
    @Synchronized fun init() {
        if (done) return
        KadbCert.configure(store = OkioFilePrivateKeyStore(File(dataDir, "adbkey.pem").toOkioPath()), policy = KadbCertPolicy(), additionalPrivateKeysPem = emptyList())
        done = true
    }
}

/** SimpleTV's state on a TV, read from the app's own status. */
data class AppStatus(val version: String, val versionCode: Int, val setupDone: Boolean, val disabled: List<String>)

/** One TV the installer talks to. */
class Tv(val host: String, var port: Int = 5555) {
    var name by mutableStateOf(host)
    var status by mutableStateOf("Found")
    var ready by mutableStateOf(false)
    var waiting by mutableStateOf(false)
    var selected by mutableStateOf(false)
    var app by mutableStateOf<AppStatus?>(null)
    var inventory by mutableStateOf<Inventory?>(null)
    var screens by mutableStateOf<List<MakerScreen>>(emptyList())
    var shown by mutableStateOf<Set<String>>(emptySet())
    var progress by mutableStateOf(0f)
    var lines by mutableStateOf<List<String>>(emptyList())
    var done by mutableStateOf(false)
    var config by mutableStateOf<SetupConfig?>(null) // per-TV choices when not "same for all"
    /** The name the TV announces on the network (e.g. "Living room"), and its model. */
    var friendly by mutableStateOf<String?>(null)
    var model by mutableStateOf<String?>(null)
    /** Whether debugging answered on the network; a TV found only by name has it turned off. */
    var debugging by mutableStateOf(false)

    fun update(f: Discovery.Found) {
        if (f.port != null) { if (!ready) port = f.port; debugging = true }
        f.name?.let { friendly = it }
        f.model?.let { if (model == null) model = it }
        if (!ready) {
            name = friendly ?: model ?: host
            if (!waiting) status = if (debugging) "Found · tick to connect" else "USB debugging is off"
        }
    }
    private var kadb: Kadb? = null

    val address get() = "$host:$port"
    val maker get() = Debloat.makerName(inventory?.manufacturer ?: "")

    /** Connects; blocks while the person presses Allow on the TV. */
    suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        AdbKey.init()
        waiting = true
        status = "Press Allow on the TV"
        // Waits up to two minutes for Allow; if it's missed or Cancel is pressed, ticking the TV again tries again
        val attempt = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r).apply { isDaemon = true } }
        val k = runCatching { attempt.submit<Kadb> { Kadb.tryConnection(host, port) }.get(120, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull()
        attempt.shutdown()
        waiting = false
        if (k == null) { selected = false; status = "No answer · tick to try again, then press Allow on the TV"; ready = false; return@withContext false }
        kadb = k
        status = "Reading the TV…"
        val man = sh("getprop ro.product.manufacturer").trim()
        val model = sh("getprop ro.product.model").trim()
        val full = if (model.startsWith(man, true)) model else "${man.replaceFirstChar(Char::uppercaseChar)} $model".trim()
        this@Tv.model = full
        name = friendly ?: full
        refreshApp()
        ready = true
        status = when {
            app == null -> "Ready"
            app!!.setupDone -> "Ready · SimpleTV ${app!!.version}"
            else -> "Ready · SimpleTV ${app!!.version}, setup not finished"
        }
        true
    }

    fun sh(cmd: String): String = kadb?.shell(cmd)?.allOutput ?: ""
    fun shCode(cmd: String): Pair<Int, String> = kadb?.shell(cmd)?.let { it.exitCode to it.allOutput } ?: (-1 to "not connected")

    /** Reads a row from SimpleTV's InventoryProvider (base64 JSON). */
    private fun query(path: String): String? {
        val out = sh("content query --uri content://$PKG.setup/$path")
        val b64 = Regex("json=([A-Za-z0-9+/=]+)").find(out)?.groupValues?.get(1) ?: return null
        return String(Base64.getDecoder().decode(b64))
    }

    fun refreshApp() {
        app = runCatching {
            val o = Json.parseToJsonElement(query("status") ?: return@runCatching null).jsonObject
            AppStatus(
                o["version"]!!.jsonPrimitive.content, o["versionCode"]!!.jsonPrimitive.int, o["setupDone"]!!.jsonPrimitive.boolean,
                o["disabled"]!!.jsonPrimitive.content.split(',').filter { it.isNotBlank() },
            )
        }.getOrNull()
    }

    /** Copies the APK to the TV and installs it with pm (Kadb's streaming install can wait forever on some TVs). */
    fun install(apk: File) {
        val tmp = "/data/local/tmp/simpletv-install.apk"
        kadb!!.push(apk, tmp, 420 /* 0644 */, System.currentTimeMillis())
        val (code, out) = shCode("pm install -r $tmp")
        sh("rm -f $tmp")
        if (code != 0 || !out.contains("Success")) error("Install failed: ${out.trim().lines().lastOrNull().orEmpty()}")
        refreshApp()
    }

    fun loadInventory() {
        val inv = Json { ignoreUnknownKeys = true }.decodeFromString(Inventory.serializer(), query("inventory") ?: error("SimpleTV didn't answer"))
        inventory = inv
        val s = Debloat.findMakerScreens(inv)
        screens = s
        shown = s.filter { it.recognised }.map { it.component }.toSet()
    }

    /**
     * Lets SimpleTV on the TV connect to its own debugging (port 5555) for setup on the TV.
     * Switching restarts the TV's debugging service, which drops this connection, so it only happens when
     * 5555 isn't open yet, and then reconnects on 5555.
     */
    suspend fun ensureTcpip() {
        if (sh("getprop service.adb.tcp.port").trim() == "5555") return
        runCatching { kadb?.open("tcpip:5555")?.close() }
        close()
        kotlinx.coroutines.delay(4000)
        port = 5555
        if (!connect()) error("The TV didn't come back after turning on network debugging")
    }

    fun close() { runCatching { kadb?.close() }; kadb = null }
}

object Discovery {
    /** What the network says about one address: debugging open, and the TV's own name when it announces one. */
    data class Found(val host: String, val port: Int? = null, val name: String? = null, val model: String? = null)

    /** Adapters that are never where a TV is: virtual machines, WSL, VPNs and the like. */
    private val virtualNames = Regex("(?i)vethernet|virtualbox|vmware|hyper-v|wsl|docker|vpn|tap-|tun|loopback|bluetooth|npcap|zerotier|hamachi|tailscale")

    private fun lanAddresses(): List<Pair<NetworkInterface, Inet4Address>> =
        runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
            .filter { runCatching { it.isUp && !it.isLoopback && !it.isVirtual }.getOrDefault(false) && !virtualNames.containsMatchIn(it.displayName + " " + it.name) }
            .flatMap { ni -> ni.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { !it.isLinkLocalAddress && !it.isLoopbackAddress }.map { ni to it } }

    /** Local IPv4 /24 networks of this PC. */
    fun subnets(): List<String> = lanAddresses().map { it.second.hostAddress.substringBeforeLast('.') }.distinct()

    /**
     * Looks for TVs and reports each one through [onFound] the moment it answers, instead of after the whole search:
     * every address on the network is tried at once (port 5555, a third of a second each), and at the same time the
     * network is asked over mDNS for Google TV / Android TV names (Cast and Remote services) and for wireless debugging.
     */
    suspend fun scan(onFound: (Found) -> Unit = {}): List<Found> = coroutineScope {
        val out = java.util.concurrent.ConcurrentHashMap<String, Found>()
        fun report(f: Found) {
            val merged = out.merge(f.host, f) { a, b -> Found(a.host, a.port ?: b.port, a.name ?: b.name, a.model ?: b.model) }!!
            onFound(merged)
        }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(128) { r -> Thread(r).apply { isDaemon = true } }
        val ports = async(Dispatchers.IO) {
            val jobs = subnets().flatMap { net -> (1..254).map { "$net.$it" } }.map { ip ->
                pool.submit { if (runCatching { Socket().use { s -> s.connect(InetSocketAddress(ip, 5555), 350) } }.isSuccess) report(Found(ip, 5555)) }
            }
            jobs.forEach { runCatching { it.get() } }
            pool.shutdown()
        }
        val mdns = lanAddresses().map { (_, addr) ->
            async(Dispatchers.IO) {
                runCatching {
                    javax.jmdns.JmDNS.create(addr).use { j ->
                        val types = listOf("_googlecast._tcp.local.", "_androidtvremote2._tcp.local.", "_adb-tls-connect._tcp.local.")
                        val lists = types.map { t -> async(Dispatchers.IO) { t to runCatching { j.list(t, 3000).toList() }.getOrDefault(emptyList()) } }.awaitAll()
                        lists.forEach { (t, infos) ->
                            infos.forEach { info ->
                                val ip = info.inet4Addresses.firstOrNull()?.hostAddress ?: return@forEach
                                when {
                                    t.startsWith("_adb") -> report(Found(ip, info.port))
                                    t.startsWith("_googlecast") -> report(Found(ip, name = info.getPropertyString("fn")?.takeIf { it.isNotBlank() }, model = info.getPropertyString("md")?.takeIf { it.isNotBlank() }))
                                    else -> report(Found(ip, name = info.name?.takeIf { it.isNotBlank() }))
                                }
                            }
                        }
                    }
                }
            }
        }
        ports.await(); mdns.awaitAll()
        out.values.toList()
    }
}

object Net {
    fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "SimpleTV-Installer")
        c.connectTimeout = 15000; c.readTimeout = 60000
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    fun download(url: String, to: File): File {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "SimpleTV-Installer")
        c.inputStream.use { i -> to.outputStream().use { o -> i.copyTo(o) } }
        return to
    }
}

/** The SimpleTV app to install: shipped next to the installer, or the newest release from GitHub. */
object Apk {
    fun get(): File {
        val bundled = Apk::class.java.getResourceAsStream("/SimpleTV.apk")
        val f = File(dataDir, "SimpleTV.apk")
        if (bundled != null) { bundled.use { i -> f.outputStream().use { o -> i.copyTo(o) } }; return f }
        val rel = Json.parseToJsonElement(Net.get("https://api.github.com/repos/$REPO/releases/latest")).jsonObject
        val url = rel["assets"].toString().let { Regex("\"browser_download_url\"\\s*:\\s*\"([^\"]+\\.apk)\"").find(it)?.groupValues?.get(1) }
            ?: error("No APK in the latest SimpleTV release")
        return Net.download(url, f)
    }
}

object Profiles {
    private val dir = File(dataDir, "profiles").apply { mkdirs() }
    fun list(): List<String> = dir.listFiles { f -> f.extension == "json" }?.sortedByDescending { it.lastModified() }?.map { it.nameWithoutExtension } ?: emptyList()
    fun load(name: String): SetupConfig? = runCatching { SetupConfig.fromJson(File(dir, "$name.json").readText()) }.getOrNull()
    fun save(name: String, c: SetupConfig) = File(dir, "${name.replace(Regex("[^A-Za-z0-9 _-]"), "_")}.json").writeText(c.copy(shownMakerScreens = emptyList()).toJson())
    fun savedOn(name: String): Long = File(dir, "$name.json").lastModified()
}
