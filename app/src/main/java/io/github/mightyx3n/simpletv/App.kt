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
    }
}

/**
 * "When a device turns the TV on: Stay on home screen".
 * Android switches to the device's input by itself over HDMI-CEC and SimpleTV can't stop that,
 * so for a short while after the screen turns on it watches for the TV's input app and goes straight back home.
 */
object CecWatcher {
    private val handler = Handler(Looper.getMainLooper())
    private const val WINDOW_MS = 20_000L

    fun onScreenOn(ctx: Context) {
        if (Prefs.of(ctx).cecMode != "home") return
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return
        val start = System.currentTimeMillis()
        val until = SystemClock.uptimeMillis() + WINDOW_MS
        val inputApps = setOf("com.google.android.tv", "com.android.tv", "com.droidlogic.tvinput", "com.mediatek.wwtv.tvcenter", "com.android.tv.livetv")
        val tick = object : Runnable {
            override fun run() {
                val ev = runCatching { usm.queryEvents(start - 2000, System.currentTimeMillis()) }.getOrNull()
                val e = UsageEvents.Event()
                var seen = false
                while (ev != null && ev.hasNextEvent()) {
                    ev.getNextEvent(e)
                    if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED && (e.packageName in inputApps || e.packageName.contains("tvinput") || e.packageName.contains("livetv"))) seen = true
                }
                if (seen) {
                    ctx.startActivity(Intent(ctx, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                } else if (SystemClock.uptimeMillis() < until) {
                    handler.postDelayed(this, 400)
                }
            }
        }
        handler.post(tick)
    }
}
