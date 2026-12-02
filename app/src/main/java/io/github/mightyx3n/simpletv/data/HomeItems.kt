package io.github.mightyx3n.simpletv.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import io.github.mightyx3n.simpletv.R

/** Everything that can be a tile in the Inputs row. */
sealed class InputItem {
    abstract val key: String
    abstract val defaultName: String
    abstract val defaultIcon: String

    /** A passthrough input (HDMI, AV ...) or a tuner input from Android's TV input framework. */
    data class Tv(override val key: String, override val defaultName: String, val type: Int, val tuner: Boolean) : InputItem() {
        override val defaultIcon get() = if (tuner) "antenna" else if (type == TvInputInfo.TYPE_HDMI) "box" else "box"
    }

    /** IPTV channels from playlists. */
    data class Channels(val count: Int, val loading: Boolean = false) : InputItem() {
        override val key = KEY
        override val defaultName = "TV channels"
        override val defaultIcon = "antenna"
        companion object { const val KEY = "iptv" }
    }

    /** An app pinned to the Inputs row (e.g. a remote play app or another launcher). */
    data class App(val pkg: String, val appLabel: String) : InputItem() {
        override val key = "app:$pkg"
        override val defaultName = appLabel
        override val defaultIcon = "app"
    }
}

data class AppEntry(val pkg: String, val label: String, val icon: Drawable?, val launch: Intent)

object Icons {
    val all = listOf("gamepad", "monitor", "box", "disc", "speaker", "camera", "antenna", "app")
    fun res(key: String) = when (key) {
        "gamepad" -> R.drawable.ic_gamepad
        "monitor" -> R.drawable.ic_monitor
        "disc" -> R.drawable.ic_disc
        "speaker" -> R.drawable.ic_speaker
        "camera" -> R.drawable.ic_camera
        "antenna" -> R.drawable.ic_antenna
        "app" -> R.drawable.ic_app_screen
        else -> R.drawable.ic_box
    }
}

object HomeItems {
    private val passthroughTypes = setOf(
        TvInputInfo.TYPE_HDMI, TvInputInfo.TYPE_COMPONENT, TvInputInfo.TYPE_COMPOSITE, TvInputInfo.TYPE_SVIDEO,
        TvInputInfo.TYPE_SCART, TvInputInfo.TYPE_DVI, TvInputInfo.TYPE_VGA, TvInputInfo.TYPE_DISPLAY_PORT,
    )

    fun tvInputs(ctx: Context): List<InputItem.Tv> {
        val tim = ctx.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return emptyList()
        val list = runCatching { tim.tvInputList }.getOrDefault(emptyList())
        // Only top-level inputs: HDMI-CEC devices appear as child inputs of their HDMI port.
        val top = list.filter { it.parentId == null }
        var hdmi = 0
        return top.filter { it.type in passthroughTypes || it.type == TvInputInfo.TYPE_TUNER }
            .sortedWith(compareBy({ it.type == TvInputInfo.TYPE_TUNER }, { it.type != TvInputInfo.TYPE_HDMI }, { it.id }))
            .map { info ->
                val tuner = info.type == TvInputInfo.TYPE_TUNER
                val name = when {
                    tuner -> info.loadLabel(ctx).toString().ifBlank { "Antenna / cable" }
                    info.type == TvInputInfo.TYPE_HDMI -> "HDMI ${++hdmi}"
                    else -> info.loadLabel(ctx).toString().ifBlank { "Input" }
                }
                InputItem.Tv(info.id, name, info.type, tuner)
            }
    }

    /** Input state from the TV, or null when the TV doesn't report it. */
    fun signal(ctx: Context, id: String): Boolean? {
        val tim = ctx.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return null
        return runCatching {
            when (tim.getInputState(id)) {
                TvInputManager.INPUT_STATE_CONNECTED -> true
                TvInputManager.INPUT_STATE_DISCONNECTED -> false
                else -> null
            }
        }.getOrNull()
    }

    fun launchIntent(ctx: Context, item: InputItem): Intent? = when (item) {
        is InputItem.Tv -> Intent(
            Intent.ACTION_VIEW,
            if (item.tuner) TvContract.buildChannelsUriForInput(item.key) else TvContract.buildChannelUriForPassthroughInput(item.key),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        is InputItem.Channels -> Intent(ctx, io.github.mightyx3n.simpletv.iptv.WatchActivity::class.java)
        is InputItem.App -> ctx.packageManager.getLeanbackLaunchIntentForPackage(item.pkg)
            ?: ctx.packageManager.getLaunchIntentForPackage(item.pkg)
    }

    /** Apps that can be opened, minus SimpleTV itself and the TV's own settings apps. */
    /** Installed apps with their banners, kept until an app is installed, removed or changed (see [invalidateApps]). */
    @Volatile private var appsCache: List<AppEntry>? = null
    fun invalidateApps() { appsCache = null }

    fun apps(ctx: Context): List<AppEntry> {
        val all = appsCache ?: loadApps(ctx).also { appsCache = it }
        val order = Prefs.of(ctx).appOrder
        return all.sortedWith(compareBy({ order.indexOf(it.pkg).let { i -> if (i < 0) Int.MAX_VALUE else i } }, { it.label.lowercase() }))
    }

    private fun loadApps(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val seen = LinkedHashMap<String, AppEntry>()
        listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER).forEach { cat ->
            val q = Intent(Intent.ACTION_MAIN).addCategory(cat)
            pm.queryIntentActivities(q, 0).forEach { ri ->
                val pkg = ri.activityInfo.packageName
                if (pkg == ctx.packageName || pkg in seen) return@forEach
                val launch = Intent(Intent.ACTION_MAIN).addCategory(cat)
                    .setComponent(ComponentName(pkg, ri.activityInfo.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val icon = runCatching { ri.activityInfo.loadBanner(pm) ?: ri.loadIcon(pm) }.getOrNull()
                seen[pkg] = AppEntry(pkg, ri.loadLabel(pm).toString(), icon, launch)
            }
        }
        return seen.values.toList()
    }

    fun appIcon(ctx: Context, pkg: String): Drawable? = runCatching { ctx.packageManager.getApplicationIcon(pkg) }.getOrNull()

    /** Inputs row: HDMI/AV, pinned apps, then TV channels when a playlist exists. */
    fun inputs(ctx: Context): List<InputItem> {
        val p = Prefs.of(ctx)
        val out = ArrayList<InputItem>()
        out += tvInputs(ctx)
        apps(ctx).filter { p.placement(it.pkg) == Placement.INPUTS }.forEach { out += InputItem.App(it.pkg, it.label) }
        // The count saved with each playlist: the database is never read on the main thread
        if (p.sources.isNotEmpty()) out += InputItem.Channels(p.sources.sumOf { it.channelCount }, io.github.mightyx3n.simpletv.iptv.Iptv.refreshing)
        return out
    }

    fun name(ctx: Context, item: InputItem) = Prefs.of(ctx).inputNames[item.key]?.takeIf { it.isNotBlank() } ?: item.defaultName
    fun iconKey(ctx: Context, item: InputItem) = Prefs.of(ctx).inputIcons[item.key] ?: item.defaultIcon

    fun isInstalled(ctx: Context, pkg: String) = runCatching { ctx.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    @Suppress("unused")
    private fun PackageManager.safeLabel(pkg: String) = runCatching { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
}
