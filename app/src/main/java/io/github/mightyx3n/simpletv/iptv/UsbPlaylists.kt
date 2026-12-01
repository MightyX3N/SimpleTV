package io.github.mightyx3n.simpletv.iptv

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.widget.Toast
import kotlin.concurrent.thread
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import io.github.mightyx3n.simpletv.adb.SelfAdb
import java.io.File

/** Playlists (.m3u / .m3u8) on plugged-in USB drives ("From USB" in the mockups). */
object UsbPlaylists {
    data class Found(val file: File, val drive: String)

    fun canRead(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Gives SimpleTV read access to USB drives through its own debugging access. Blocking; false if that isn't possible. */
    fun grantWithAdb(ctx: Context): Boolean {
        val pkg = ctx.packageName
        val cmds = if (Build.VERSION.SDK_INT >= 30) listOf("appops set $pkg MANAGE_EXTERNAL_STORAGE allow")
        else listOf("pm grant $pkg android.permission.READ_EXTERNAL_STORAGE")
        SelfAdb.use(ctx) { k -> SelfAdb.run(k, cmds) } ?: return false
        return canRead(ctx)
    }

    /** Removable drives that are plugged in, with their names. */
    private fun drives(ctx: Context): List<Pair<File, String>> {
        val sm = ctx.getSystemService(StorageManager::class.java)
        val out = ArrayList<Pair<File, String>>()
        for (v in sm.storageVolumes) {
            if (!v.isRemovable || v.state != Environment.MEDIA_MOUNTED) continue
            val dir = if (Build.VERSION.SDK_INT >= 30) v.directory else v.uuid?.let { File("/storage/$it") }
            if (dir != null) out += dir to v.getDescription(ctx)
        }
        return out
    }

    /** Playlist files on the drives, a few folders deep. */
    fun find(ctx: Context): List<Found> {
        val out = ArrayList<Found>()
        fun walk(dir: File, name: String, depth: Int) {
            val list = dir.listFiles() ?: return
            for (f in list.sortedBy { it.name.lowercase() }) {
                if (f.name.startsWith(".")) continue
                if (f.isDirectory) { if (depth < 3) walk(f, name, depth + 1) }
                else if (f.name.lowercase().let { it.endsWith(".m3u") || it.endsWith(".m3u8") }) out += Found(f, name)
            }
        }
        drives(ctx).forEach { (dir, name) -> walk(dir, name, 0) }
        return out
    }

    /** Copies the playlist into SimpleTV, so it keeps working after the drive is unplugged. Returns its file:// link. */
    fun copy(ctx: Context, found: Found): String? {
        val dir = File(ctx.filesDir, "playlists").apply { mkdirs() }
        val copy = File(dir, found.file.name)
        runCatching { found.file.copyTo(copy, overwrite = true) }.getOrElse { return null }
        return "file://" + copy.absolutePath
    }

    /** "From USB": finds playlists on USB drives, lets the person pick one with the remote, and copies it in. */
    fun pick(act: Activity, done: (url: String, name: String) -> Unit) {
        Toast.makeText(act, "Looking on USB drives…", Toast.LENGTH_SHORT).show()
        thread {
            val readable = canRead(act) || grantWithAdb(act)
            val found = if (readable) runCatching { find(act) }.getOrDefault(emptyList()) else emptyList()
            act.runOnUiThread {
                when {
                    !readable -> AlertDialog.Builder(act).setTitle("Can't read USB drives")
                        .setMessage("SimpleTV needs USB debugging on to read playlist files from a USB drive. Turn it on in Developer options and try again, or type the playlist link.")
                        .setPositiveButton("OK", null).show()
                    found.isEmpty() -> AlertDialog.Builder(act).setTitle("No playlist found")
                        .setMessage("No .m3u or .m3u8 files were found on a USB drive. Plug in the drive and try again.")
                        .setPositiveButton("OK", null).show()
                    else -> AlertDialog.Builder(act).setTitle("Playlist on USB")
                        .setItems(found.map { "${it.file.name}  ·  ${it.drive}" }.toTypedArray()) { _, w ->
                            val f = found[w]
                            val url = copy(act, f)
                            if (url == null) Toast.makeText(act, "Couldn't read ${f.file.name}", Toast.LENGTH_LONG).show()
                            else done(url, "USB · " + f.file.nameWithoutExtension)
                        }.show()
                }
            }
        }
    }
}
