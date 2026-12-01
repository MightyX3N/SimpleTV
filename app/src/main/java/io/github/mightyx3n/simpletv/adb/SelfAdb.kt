package io.github.mightyx3n.simpletv.adb

import android.content.Context
import android.provider.Settings
import com.flyfishxu.kadb.Kadb
import com.flyfishxu.kadb.cert.KadbCert
import com.flyfishxu.kadb.cert.KadbCertPolicy
import com.flyfishxu.kadb.cert.OkioFilePrivateKeyStore
import okio.Path.Companion.toOkioPath
import java.io.File

/**
 * SimpleTV's own debugging connection to the TV it runs on.
 * On many Android TV / Google TV devices, turning on USB debugging also opens debugging on port 5555,
 * so the app can connect to itself; the TV then shows its normal "Allow debugging?" popup once.
 */
object SelfAdb {
    private var configured = false

    @Synchronized
    fun init(ctx: Context) {
        if (configured) return
        val key = File(ctx.filesDir, "adb/private_key.pem").apply { parentFile?.mkdirs() }
        KadbCert.configure(store = OkioFilePrivateKeyStore(key.toOkioPath()), policy = KadbCertPolicy(), additionalPrivateKeysPem = emptyList())
        configured = true
    }

    fun debuggingEnabled(ctx: Context): Boolean =
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1

    fun developerOptionsOn(ctx: Context): Boolean =
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

    private fun ports(): List<Int> {
        val tls = runCatching {
            Runtime.getRuntime().exec(arrayOf("getprop", "service.adb.tls.port")).inputStream.bufferedReader().readText().trim().toInt()
        }.getOrNull()
        return listOfNotNull(5555, tls?.takeIf { it > 0 }).distinct()
    }

    /** Opens a connection, or null. Blocks while the person answers the "Allow debugging?" popup. */
    fun connect(ctx: Context): Kadb? {
        init(ctx)
        for (port in ports()) {
            // Up to 90 s to answer the popup; after that (or "Cancel") it fails and setup offers Try again.
            val k = runCatching { Kadb.create("127.0.0.1", port, connectTimeout = 3_000, socketTimeout = 90_000) }.getOrNull() ?: continue
            val ok = runCatching { k.shell("echo success").allOutput.trim() == "success" }.getOrDefault(false)
            if (ok) return k
            runCatching { k.close() }
        }
        return null
    }

    fun <T> use(ctx: Context, block: (Kadb) -> T): T? = connect(ctx)?.use(block)

    /** Runs commands and returns (command, exit code, output) for each. */
    fun run(k: Kadb, commands: List<String>): List<Triple<String, Int, String>> =
        commands.map { c -> runCatching { k.shell(c) }.fold({ Triple(c, it.exitCode, it.allOutput.trim()) }, { Triple(c, -1, it.message ?: "error") }) }
}
