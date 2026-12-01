package io.github.mightyx3n.simpletv.data

import android.content.Context
import android.content.SharedPreferences
import io.github.mightyx3n.simpletv.core.MakerScreen
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Where an app shows up: the Apps tab, the Inputs row, or nowhere. */
enum class Placement { APPS, INPUTS, HIDDEN }

/** A channel source: a playlist the person added (link or USB file). */
@Serializable
data class Source(
    val id: String,
    val kind: String, // "own" ("free" was used up to 1.0.1)
    val name: String,
    val playlistUrl: String,
    val guideUrl: String = "",
    val country: String = "",
    val channelCount: Int = 0,
    val updatedAt: Long = 0,
)

class Prefs(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("simpletv", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun <T> read(key: String, ser: KSerializer<T>, def: T): T =
        sp.getString(key, null)?.let { runCatching { json.decodeFromString(ser, it) }.getOrNull() } ?: def

    private fun <T> write(key: String, ser: KSerializer<T>, v: T) = sp.edit().putString(key, json.encodeToString(ser, v)).commit().let { }

    private val strMap = MapSerializer(String.serializer(), String.serializer())
    private val strSet = SetSerializer(String.serializer())
    private val strList = ListSerializer(String.serializer())

    // Inputs (HDMI etc.) and pinned apps, keyed by input id or "app:<package>".
    var inputNames: Map<String, String>
        get() = read("inputNames", strMap, emptyMap()); set(v) = write("inputNames", strMap, v)
    var inputIcons: Map<String, String>
        get() = read("inputIcons", strMap, emptyMap()); set(v) = write("inputIcons", strMap, v)
    var hiddenInputs: Set<String>
        get() = read("hiddenInputs", strSet, emptySet()); set(v) = write("hiddenInputs", strSet, v)
    var lastInput: String
        get() = sp.getString("lastInput", "") ?: ""; set(v) = sp.edit().putString("lastInput", v).commit().let { }

    // Apps
    var placements: Map<String, String>
        get() = read("placements", strMap, emptyMap()); set(v) = write("placements", strMap, v)
    fun placement(pkg: String) = placements[pkg]?.let { runCatching { Placement.valueOf(it) }.getOrNull() } ?: Placement.APPS
    fun setPlacement(pkg: String, p: Placement) { placements = placements + (pkg to p.name) }
    var appOrder: List<String>
        get() = read("appOrder", strList, emptyList()); set(v) = write("appOrder", strList, v)
    var showAppsTab: Boolean
        get() = sp.getBoolean("showAppsTab", true); set(v) = sp.edit().putBoolean("showAppsTab", v).commit().let { }

    // Start-up: "home" (default) or "last"; when a device turns the TV on: "input" (default) or "home".
    var startup: String
        get() = sp.getString("startup", "home") ?: "home"; set(v) = sp.edit().putString("startup", v).commit().let { }
    var cecMode: String
        get() = sp.getString("cecMode", "input") ?: "input"; set(v) = sp.edit().putString("cecMode", v).commit().let { }

    // Maker settings screens: all found by setup, and the ones shown in SimpleTV.
    private val screenList = ListSerializer(MakerScreen.serializer())
    var foundScreens: List<MakerScreen>
        get() = read("foundScreens", screenList, emptyList()); set(v) = write("foundScreens", screenList, v)
    var shownScreens: Set<String>
        get() = read("shownScreens", strSet, emptySet()); set(v) = write("shownScreens", strSet, v)
    fun visibleScreens() = foundScreens.filter { it.component in shownScreens }
    fun projectorScreens() = visibleScreens().filter { it.kind == "projector" }

    // Setup
    /** Setup has been opened at least once: after that the home screen no longer opens it by itself. */
    var setupOpened: Boolean
        get() = sp.getBoolean("setupOpened", false); set(v) = sp.edit().putBoolean("setupOpened", v).commit().let { }
    var setupDone: Boolean
        get() = sp.getBoolean("setupDone", false); set(v) = sp.edit().putBoolean("setupDone", v).commit().let { }
    var disabledPackages: List<String>
        get() = read("disabledPackages", strList, emptyList()); set(v) = write("disabledPackages", strList, v)
    var setupConfig: String
        get() = sp.getString("setupConfig", "") ?: ""; set(v) = sp.edit().putString("setupConfig", v).commit().let { }

    // TV channels
    private val sourceList = ListSerializer(Source.serializer())
    var sources: List<Source>
        get() = read("sources", sourceList, emptyList()); set(v) = write("sources", sourceList, v)
    var guideHour: Int
        get() = sp.getInt("guideHour", 5); set(v) = sp.edit().putInt("guideHour", v).commit().let { }
    var guideUpdatedAt: Long
        get() = sp.getLong("guideUpdatedAt", 0); set(v) = sp.edit().putLong("guideUpdatedAt", v).commit().let { }
    var lastChannel: String
        get() = sp.getString("lastChannel", "") ?: ""; set(v) = sp.edit().putString("lastChannel", v).commit().let { }
    /** Channels that didn't play last time they were tried (cleared when they play again). */
    var brokenChannels: Set<String>
        get() = read("brokenChannels", strSet, emptySet()); set(v) = write("brokenChannels", strSet, v)
    var favourites: Set<String>
        get() = read("favourites", strSet, emptySet()); set(v) = write("favourites", strSet, v)
    var hiddenChannels: Set<String>
        get() = read("hiddenChannels", strSet, emptySet()); set(v) = write("hiddenChannels", strSet, v)

    // Updates
    var updateChannel: String
        get() = sp.getString("updateChannel", "stable") ?: "stable"; set(v) = sp.edit().putString("updateChannel", v).commit().let { }
    var autoCheck: Boolean
        get() = sp.getBoolean("autoCheck", true); set(v) = sp.edit().putBoolean("autoCheck", v).commit().let { }
    var lastUpdateCheck: Long
        get() = sp.getLong("lastUpdateCheck", 0); set(v) = sp.edit().putLong("lastUpdateCheck", v).commit().let { }

    // Start-up time: measured from power-on to the home screen, per boot.
    var bootMsBeforeSetup: Long
        get() = sp.getLong("bootBefore", 0); set(v) = sp.edit().putLong("bootBefore", v).commit().let { }
    var bootMsLatest: Long
        get() = sp.getLong("bootLatest", 0); set(v) = sp.edit().putLong("bootLatest", v).commit().let { }
    var bootMeasuredFor: Long
        get() = sp.getLong("bootMeasuredFor", 0); set(v) = sp.edit().putLong("bootMeasuredFor", v).commit().let { }

    companion object {
        @Volatile private var instance: Prefs? = null
        fun of(ctx: Context) = instance ?: synchronized(this) { instance ?: Prefs(ctx.applicationContext).also { instance = it } }
    }
}
