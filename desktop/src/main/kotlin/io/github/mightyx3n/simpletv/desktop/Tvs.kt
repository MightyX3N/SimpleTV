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
    private var kadb: Kadb? = null

    val address get() = "$host:$port"
    val maker get() = Debloat.makerName(inventory?.manufacturer ?: "")

    /** Connects; blocks while the person presses Allow on the TV. */
    suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        AdbKey.init()
        waiting = true
        status = "Press Allow on the TV"
        val k = runCatching { Kadb.tryConnection(host, port) }.getOrNull()
        waiting = false
        if (k == null) { status = "Couldn't connect · turn on USB debugging"; ready = false; return@withContext false }
        kadb = k
        status = "Reading the TV…"
        val man = sh("getprop ro.product.manufacturer").trim()
        val model = sh("getprop ro.product.model").trim()
        name = if (model.startsWith(man, true)) model else "${man.replaceFirstChar(Char::uppercaseChar)} $model".trim()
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
    /** Local IPv4 /24 networks of this PC. */
    fun subnets(): List<String> = NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && !it.isVirtual }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .map { it.hostAddress.substringBeforeLast('.') }
        .distinct()

    /** TVs with network debugging open on port 5555, plus Android 11+ wireless debugging found over mDNS. */
    suspend fun scan(): List<Pair<String, Int>> = coroutineScope {
        val port5555 = subnets().flatMap { net -> (1..254).map { "$net.$it" } }.map { ip ->
            async(Dispatchers.IO) {
                runCatching { Socket().use { s -> s.connect(InetSocketAddress(ip, 5555), 400) }; ip to 5555 }.getOrNull()
            }
        }.awaitAll().filterNotNull()
        // Android 11+ wireless debugging announces itself over mDNS as _adb-tls-connect._tcp.
        val mdns = async(Dispatchers.IO) {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .flatMap { it.inetAddresses.toList().filterIsInstance<Inet4Address>() }
                .flatMap { addr ->
                    runCatching {
                        javax.jmdns.JmDNS.create(addr).use { j ->
                            j.list("_adb-tls-connect._tcp.local.", 2500).flatMap { info -> info.inet4Addresses.map { it.hostAddress to info.port } }
                        }
                    }.getOrDefault(emptyList())
                }
        }.await()
        (port5555 + mdns).distinctBy { it.first }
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
