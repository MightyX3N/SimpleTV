package io.github.mightyx3n.simpletv.iptv

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Xml
import io.github.mightyx3n.simpletv.core.M3u
import io.github.mightyx3n.simpletv.core.Programme
import io.github.mightyx3n.simpletv.core.Xmltv
import io.github.mightyx3n.simpletv.data.Prefs
import io.github.mightyx3n.simpletv.data.Source
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream
import kotlin.concurrent.thread

data class ChannelRow(
    val id: String,
    val source: String,
    val number: Int,
    val name: String,
    val url: String,
    val tvgId: String,
    val logo: String,
    val group: String,
    val userAgent: String,
    val referrer: String,
)

private class Db(ctx: Context) : SQLiteOpenHelper(ctx, "channels.db", null, 1) {
    // Write-ahead logging: reading channels never waits for a guide update that is writing
    override fun onConfigure(db: SQLiteDatabase) { db.enableWriteAheadLogging() }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE channels(id TEXT PRIMARY KEY, source TEXT, sort INTEGER, name TEXT, url TEXT, tvg_id TEXT, logo TEXT, grp TEXT, ua TEXT, ref TEXT, num INTEGER)")
        db.execSQL("CREATE TABLE programmes(tvg_id TEXT, start INTEGER, stop INTEGER, title TEXT, descr TEXT)")
        db.execSQL("CREATE INDEX prog_idx ON programmes(tvg_id, start)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
}

/** IPTV: playlists (M3U) and the programme guide (XMLTV), stored in a small SQLite database. */
object Iptv {
    @Volatile private var db: Db? = null
    private fun db(ctx: Context) = db ?: synchronized(this) { db ?: Db(ctx.applicationContext).also { db = it } }

    const val UA = "SimpleTV/1.0 (Android TV)"

    fun open(url: String): InputStream {
        if (url.startsWith("file://")) { // playlist copied from a USB drive
            val f = java.io.File(url.removePrefix("file://"))
            val raw = f.inputStream()
            return if (f.name.endsWith(".gz")) java.util.zip.GZIPInputStream(raw) else raw
        }
        var u = URL(url)
        repeat(5) {
            val c = u.openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept-Encoding", "gzip")
            val code = c.responseCode
            if (code in 300..399) {
                u = URL(u, c.getHeaderField("Location")); c.disconnect(); return@repeat
            }
            if (code !in 200..299) throw java.io.IOException("HTTP $code for $url")
            val raw = BufferedInputStream(c.inputStream)
            return if (c.contentEncoding == "gzip") GZIPInputStream(raw) else ungzipIfNeeded(raw)
        }
        throw java.io.IOException("Too many redirects for $url")
    }

    /** Guide files are often served as .gz without a gzip header; sniff the magic bytes. */
    private fun ungzipIfNeeded(s: BufferedInputStream): InputStream {
        s.mark(2)
        val a = s.read(); val b = s.read()
        s.reset()
        return if (a == 0x1f && b == 0x8b) GZIPInputStream(s) else s
    }

    fun fetchText(url: String) = open(url).bufferedReader().use { it.readText() }

    fun channelCount(ctx: Context): Int = runCatching {
        db(ctx).readableDatabase.rawQuery("SELECT COUNT(*) FROM channels", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }.getOrDefault(0)

    /** All channels, numbered 1..n in list order: free channels first (their own numbering), then own playlists. */
    fun channels(ctx: Context, includeHidden: Boolean = false): List<ChannelRow> {
        val hidden = if (includeHidden) emptySet() else Prefs.of(ctx).hiddenChannels
        val out = ArrayList<ChannelRow>()
        db(ctx).readableDatabase.rawQuery("SELECT id, source, name, url, tvg_id, logo, grp, ua, ref FROM channels ORDER BY sort", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                if (id in hidden) continue
                out += ChannelRow(id, c.getString(1), out.size + 1, c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getString(6), c.getString(7), c.getString(8))
            }
        }
        return out
    }

    private val sourceOrder = listOf("own")

    /** Downloads a source's playlist and replaces its channels. Returns the updated source. */
    fun refreshSource(ctx: Context, s: Source): Source {
        val playlist = M3u.parse(fetchText(s.playlistUrl))
        val w = db(ctx).writableDatabase
        val base = (sourceOrder.indexOf(s.kind).coerceAtLeast(0) * 1_000_000) + (Prefs.of(ctx).sources.indexOfFirst { it.id == s.id }.coerceAtLeast(0) * 10_000)
        w.beginTransaction()
        try {
            w.delete("channels", "source=?", arrayOf(s.id))
            playlist.channels.sortedWith(compareBy({ it.number ?: Int.MAX_VALUE })).forEachIndexed { i, ch ->
                w.insertWithOnConflict("channels", null, ContentValues().apply {
                    put("id", s.id + ":" + (ch.tvgId.ifEmpty { ch.url.hashCode().toString() }) + ":" + i)
                    put("source", s.id); put("sort", base + i); put("name", ch.name); put("url", ch.url)
                    put("tvg_id", ch.tvgId); put("logo", ch.logo); put("grp", ch.group); put("ua", ch.userAgent); put("ref", ch.referrer)
                    put("num", ch.number ?: 0)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
        val guide = when {
            s.kind == "own" && s.guideUrl.isNotBlank() -> s.guideUrl
            else -> playlist.guideUrls.joinToString(",")
        }
        return s.copy(channelCount = playlist.channels.size, updatedAt = System.currentTimeMillis(), guideUrl = guide)
    }

    fun removeSource(ctx: Context, id: String) {
        db(ctx).writableDatabase.delete("channels", "source=?", arrayOf(id))
        Prefs.of(ctx).sources = Prefs.of(ctx).sources.filterNot { it.id == id }
    }

    fun refreshAll(ctx: Context) {
        val p = Prefs.of(ctx)
        p.sources = p.sources.map { s -> runCatching { refreshSource(ctx, s) }.getOrDefault(s) }
    }

    /**
     * Downloads each guide file to the cache first, then reads it bit by bit and keeps only this week's programmes for
     * channels in the playlists. Nothing holds the database while downloading, and rows are written in small batches,
     * so the home screen and the player are never kept waiting by a slow or huge guide file.
     */
    fun updateGuide(ctx: Context): Int {
        val p = Prefs.of(ctx)
        val wanted = channels(ctx, includeHidden = true).map { it.tvgId }.filter { it.isNotEmpty() }.toSet()
        if (wanted.isEmpty()) return 0
        val now = System.currentTimeMillis()
        val from = now - 6 * 3_600_000L
        val to = now + 7 * 86_400_000L
        val urls = p.sources.flatMap { it.guideUrl.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (urls.isEmpty()) return 0
        val files = urls.mapIndexedNotNull { i, url ->
            runCatching {
                val f = java.io.File(ctx.cacheDir, "guide-$i.xml")
                open(url).use { input -> f.outputStream().use { input.copyTo(it) } }
                f
            }.onFailure { io.github.mightyx3n.simpletv.data.ProblemLog.add("Guide didn't load: ${url.take(120)} · ${it.message}") }.getOrNull()
        }
        if (files.isEmpty()) return 0
        val w = db(ctx).writableDatabase
        var total = 0
        val batch = ArrayList<Programme>(500)
        fun flush() {
            if (batch.isEmpty()) return
            w.beginTransaction()
            try {
                batch.forEach { pr ->
                    w.insert("programmes", null, ContentValues().apply {
                        put("tvg_id", pr.channelId); put("start", pr.startMs); put("stop", pr.stopMs)
                        put("title", pr.title); put("descr", pr.description)
                    })
                }
                w.setTransactionSuccessful()
            } finally { w.endTransaction() }
            batch.clear()
        }
        w.delete("programmes", null, null)
        files.forEach { f ->
            runCatching {
                f.inputStream().buffered().let { raw -> ungzipIfNeeded(raw) }.use { input ->
                    val parser = Xml.newPullParser().apply { setInput(input, null) }
                    total += Xmltv.read(parser, wanted, from, to) { pr -> batch += pr; if (batch.size >= 500) flush() }
                    flush()
                }
            }
            f.delete()
        }
        p.guideUpdatedAt = System.currentTimeMillis()
        return total
    }

    fun programmes(ctx: Context, tvgId: String, from: Long, to: Long): List<Programme> {
        if (tvgId.isEmpty()) return emptyList()
        val out = ArrayList<Programme>()
        db(ctx).readableDatabase.rawQuery(
            "SELECT start, stop, title, descr FROM programmes WHERE tvg_id=? AND stop>? AND start<? ORDER BY start",
            arrayOf(tvgId, from.toString(), to.toString()),
        ).use { c -> while (c.moveToNext()) out += Programme(tvgId, c.getLong(0), c.getLong(1), c.getString(2), c.getString(3)) }
        return out
    }

    fun nowNext(ctx: Context, tvgId: String): Pair<Programme?, Programme?> {
        val now = System.currentTimeMillis()
        val list = programmes(ctx, tvgId, now, now + 12 * 3_600_000L)
        val cur = list.firstOrNull { it.startMs <= now && it.stopMs > now }
        val next = list.firstOrNull { it.startMs >= (cur?.stopMs ?: now) }
        return cur to next
    }

    /** 1.0.2 dropped the public Free-TV lists: sources added from them are removed, own playlists stay. */
    fun dropFreeLists(ctx: Context) {
        Prefs.of(ctx).sources.filter { it.kind == "free" }.forEach { removeSource(ctx, it.id) }
    }

    fun isYouTube(url: String) = Regex("(?i)(youtube\\.com|youtu\\.be)/").containsMatchIn(url)

    fun markBroken(ctx: Context, id: String) { Prefs.of(ctx).let { if (id !in it.brokenChannels) it.brokenChannels = it.brokenChannels + id } }
    fun markWorking(ctx: Context, id: String) { Prefs.of(ctx).let { if (id in it.brokenChannels) it.brokenChannels = it.brokenChannels - id } }

    fun addOwn(ctx: Context, url: String, guide: String, name: String = "My playlist"): Source {
        val s = Source("own-" + Integer.toHexString(url.hashCode()), "own", name, url.trim(), guide.trim())
        val p = Prefs.of(ctx)
        p.sources = p.sources.filterNot { it.id == s.id } + s
        return s
    }

    /** True while playlists are being downloaded (the home screen says "loading…" only then). */
    @Volatile var refreshing = false
        private set

    /** Called (on a background thread) when playlists finish updating, so a screen showing the count can update. */
    @Volatile var onPlaylistsUpdated: (() -> Unit)? = null

    /** Refreshes playlists and the guide in the background, then calls [done] on a background thread. */
    fun refreshInBackground(ctx: Context, done: (() -> Unit)? = null) {
        val app = ctx.applicationContext
        refreshing = true
        thread(name = "iptv-refresh") {
            try { refreshAll(app) } finally { refreshing = false }
            onPlaylistsUpdated?.invoke()
            runCatching { updateGuide(app) }
            done?.invoke()
        }
    }

    fun scheduleDaily(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        js.schedule(
            JobInfo.Builder(42, ComponentName(ctx, GuideJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(24 * 3_600_000L)
                .setPersisted(true)
                .build(),
        )
    }
}

/** Daily background update of playlists and the guide. */
class GuideJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Iptv.refreshInBackground(this) { jobFinished(params, false) }
        return true
    }
    override fun onStopJob(params: JobParameters) = true
}

/** Moves a channel one place earlier or later in the list. */
fun Iptv.move(ctx: Context, id: String, earlier: Boolean) {
    val list = channels(ctx, includeHidden = true)
    val i = list.indexOfFirst { it.id == id }
    val j = if (earlier) i - 1 else i + 1
    if (i < 0 || j !in list.indices) return
    val w = ctx.openOrCreateDatabase("channels.db", Context.MODE_PRIVATE, null)
    val sorts = HashMap<String, Long>()
    w.rawQuery("SELECT id, sort FROM channels WHERE id IN (?, ?)", arrayOf(list[i].id, list[j].id)).use { c -> while (c.moveToNext()) sorts[c.getString(0)] = c.getLong(1) }
    w.execSQL("UPDATE channels SET sort=? WHERE id=?", arrayOf<Any?>(sorts[list[j].id], list[i].id))
    w.execSQL("UPDATE channels SET sort=? WHERE id=?", arrayOf<Any?>(sorts[list[i].id], list[j].id))
}
