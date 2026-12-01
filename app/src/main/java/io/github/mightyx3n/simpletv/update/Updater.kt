package io.github.mightyx3n.simpletv.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import io.github.mightyx3n.simpletv.BuildConfig
import io.github.mightyx3n.simpletv.adb.SelfAdb
import io.github.mightyx3n.simpletv.data.Prefs
import io.github.mightyx3n.simpletv.iptv.Iptv
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

data class Release(val tag: String, val version: String, val notes: String, val apkUrl: String, val apkSize: Long, val prerelease: Boolean)

/**
 * Updates come from the SimpleTV releases on GitHub.
 * They are installed through SimpleTV's own ADB access when it has it (ADB installs don't need Google's
 * developer verification); otherwise through Android's normal installer, which asks to confirm.
 */
object Updater {
    private val api get() = "https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases"

    fun current() = BuildConfig.VERSION_NAME

    fun latest(ctx: Context): Release? {
        val beta = Prefs.of(ctx).updateChannel == "beta"
        val arr = Json.parseToJsonElement(Iptv.fetchText(api)).jsonArray
        Prefs.of(ctx).lastUpdateCheck = System.currentTimeMillis()
        return arr.asSequence().map { it.jsonObject }
            .filter { !(it["draft"]?.jsonPrimitive?.boolean ?: false) }
            .filter { beta || !(it["prerelease"]?.jsonPrimitive?.boolean ?: false) }
            .mapNotNull { r ->
                val apk = r["assets"]?.jsonArray?.map { it.jsonObject }?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true }
                    ?: return@mapNotNull null
                val tag = r["tag_name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                Release(
                    tag, tag.removePrefix("v"), r["body"]?.jsonPrimitive?.content.orEmpty(),
                    apk["browser_download_url"]!!.jsonPrimitive.content, apk["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                    r["prerelease"]?.jsonPrimitive?.boolean ?: false,
                )
            }.firstOrNull()
    }

    fun isNewer(remote: String, local: String = current()): Boolean {
        fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(remote); val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return local.contains('-') && !remote.contains('-')
    }

    fun download(ctx: Context, r: Release, progress: (Int) -> Unit): File {
        val f = File(ctx.cacheDir, "update.apk")
        Iptv.open(r.apkUrl).use { input ->
            f.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    if (r.apkSize > 0) progress((done * 100 / r.apkSize).toInt())
                }
            }
        }
        return f
    }

    /** Returns true when installed over ADB (the app restarts by itself); false when Android's installer was opened. */
    fun install(ctx: Context, apk: File): Boolean {
        val viaAdb = runCatching {
            SelfAdb.use(ctx) { k ->
                // Copy then pm install: Kadb's streaming install can wait forever. pm runs in the shell, so it finishes
                // even though installing replaces (and stops) SimpleTV itself.
                val tmp = "/data/local/tmp/simpletv-update.apk"
                k.push(apk, tmp, 420, System.currentTimeMillis())
                val r = k.shell("pm install -r $tmp && rm -f $tmp")
                r.exitCode == 0 && r.allOutput.contains("Success")
            } ?: false
        }.getOrDefault(false)
        if (viaAdb) return true
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            apk.inputStream().use { input -> s.openWrite("simpletv.apk", 0, apk.length()).use { out -> input.copyTo(out); s.fsync(out) } }
            val intent = Intent(ctx, InstallResultReceiver::class.java)
            val pending = PendingIntent.getBroadcast(ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            s.commit(pending.intentSender)
        }
        return false
    }
}

/** Android's installer reports back here; when it needs the person to confirm, open its confirm screen. */
class InstallResultReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
