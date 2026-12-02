package io.github.mightyx3n.simpletv

import android.app.Application
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.mightyx3n.simpletv.adb.SelfAdb
import io.github.mightyx3n.simpletv.data.Prefs
import io.github.mightyx3n.simpletv.data.ProblemLog
import io.github.mightyx3n.simpletv.home.HomeActivity
import io.github.mightyx3n.simpletv.iptv.Iptv

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        io.github.mightyx3n.simpletv.data.ProblemLog.init(this)
        runCatching { SelfAdb.init(this) }
        runCatching { Iptv.dropFreeLists(this) }
        Iptv.scheduleDaily(this)
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = CecWatcher.onScreenOn(c)
        }, IntentFilter(Intent.ACTION_SCREEN_ON))
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = CecWatcher.stop()
        }, IntentFilter(Intent.ACTION_SCREEN_OFF))
        // The app list (with banners) is read again only when apps actually change, not every time Home shows
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = io.github.mightyx3n.simpletv.data.HomeItems.invalidateApps()
        }, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED); addDataScheme("package")
        })
    }
}

/**
 * "When a device turns the TV on: Stay on home screen".
 * Android switches to the device's input by itself over HDMI-CEC and SimpleTV can't stop that, so after the screen
 * turns on it watches for the TV's input app and goes back home EVERY time it takes over: on a Xiaomi projector the
 * first switch comes right at wake-up and the real one about ten seconds later, once CEC has found the device.
 * Watching stops as soon as the person uses SimpleTV (a key press on its screens, or opening something from it), when
 * the screen turns off, or after a couple of minutes at most so nothing keeps polling in the background.
 */
object CecWatcher {
    private val handler = Handler(Looper.getMainLooper())
    private const val MAX_WATCH_MS = 120_000L
    private const val POLL_MS = 400L
    private var tick: Runnable? = null

    /** The person did something in SimpleTV: from now on input changes are theirs. */
    fun stop() { tick?.let { handler.removeCallbacks(it) }; tick = null }

    fun onScreenOn(ctx: Context) {
        stop()
        if (Prefs.of(ctx).cecMode != "home") return
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return
        val pm = ctx.packageManager
        // The TV's input apps, as the TV reports them: whatever opens its passthrough (HDMI) inputs, plus the input services
        val inputApps = HashSet<String>().apply {
            runCatching {
                ctx.getSystemService(android.media.tv.TvInputManager::class.java)?.tvInputList?.forEach { info ->
                    add(info.serviceInfo.packageName)
                    val view = Intent(Intent.ACTION_VIEW, android.media.tv.TvContract.buildChannelUriForPassthroughInput(info.id))
                    pm.queryIntentActivities(view, 0).forEach { add(it.activityInfo.packageName) }
                }
            }
        }
        if (inputApps.isEmpty()) return
        val started = System.currentTimeMillis()
        val until = SystemClock.uptimeMillis() + MAX_WATCH_MS
        var handledUpTo = started - 2000
        val t = object : Runnable {
            override fun run() {
                val now = System.currentTimeMillis()
                val ev = runCatching { usm.queryEvents(handledUpTo, now) }.getOrNull()
                val e = UsageEvents.Event()
                var seen = false
                while (ev != null && ev.hasNextEvent()) {
                    ev.getNextEvent(e)
                    if (e.timeStamp > handledUpTo && e.eventType == UsageEvents.Event.ACTIVITY_RESUMED && e.packageName in inputApps) {
                        seen = true; handledUpTo = e.timeStamp
                    }
                }
                if (seen) {
                    ProblemLog.add("Input switched by a device after the TV turned on: back to the home screen")
                    ctx.startActivity(Intent(ctx, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT).putExtra("fromCec", true))
                }
                if (SystemClock.uptimeMillis() < until && tick === this) handler.postDelayed(this, POLL_MS)
            }
        }
        tick = t
        handler.post(t)
    }
}
