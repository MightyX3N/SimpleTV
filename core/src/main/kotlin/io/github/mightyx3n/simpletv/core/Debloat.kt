package io.github.mightyx3n.simpletv.core

import kotlinx.serialization.Serializable

/** What the TV reports about itself. Collected on the TV by SimpleTV and read by setup on the TV or the desktop installer. */
@Serializable
data class PackageEntry(
    val name: String,
    val label: String = name,
    val system: Boolean = false,
    val enabled: Boolean = true,
    /** Shows up in an app launcher (TV or normal). */
    val launchable: Boolean = false,
    val home: Boolean = false,
    val tvInput: Boolean = false,
    val keyboard: Boolean = false,
)

@Serializable
data class ActivityEntry(val pkg: String, val cls: String, val label: String = "")

@Serializable
data class Inventory(
    val manufacturer: String = "",
    val model: String = "",
    val sdk: Int = 0,
    val ownPackage: String = "",
    val country: String = "",
    val packages: List<PackageEntry> = emptyList(),
    /** Exported activities of system apps that are not normal launcher entries. */
    val activities: List<ActivityEntry> = emptyList(),
    /** Apps an earlier SimpleTV setup turned off: listed again (ticked) so a redo can turn them back on. */
    val turnedOff: List<String> = emptyList(),
)

data class Category(
    val id: String,
    val title: String,
    val subtitle: String,
    /** Category is in the "keep (your choice)" group rather than "turn off". */
    val keepGroup: Boolean = false,
)

@Serializable
data class MakerScreen(
    val pkg: String,
    val cls: String,
    val title: String,
    val kind: String,
    val recognised: Boolean,
) {
    val component get() = "$pkg/$cls"
    val subtitle get() = if (recognised) "${kindTitle(kind)} · recognised" else "Not sure what it does · kept, not shown · open it to check"

    companion object {
        fun kindTitle(kind: String) = when (kind) {
            "projector" -> "Projector controls"
            "picture" -> "Picture"
            "sound" -> "Sound"
            "inputs" -> "Inputs"
            else -> "Settings"
        }
    }
}

object Debloat {
    val categories = listOf(
        Category("home", "Android TV / Google TV home", "SimpleTV takes its place"),
        Category("recommendations", "Recommendations & Play Next rows", "Suggested shows, sponsored content"),
        Category("ambient", "Ambient mode screensaver", "Replaced by a plain black screen"),
        Category("assistant", "Google Assistant & voice search", "The mic button will do nothing"),
        Category("maker", "Maker apps & promotions", "Maker's own store, tips, demo videos"),
        Category("extras", "Background extras", "Usage feedback, Chromecast built-in, Photos"),
        Category("playstore", "Google Play Store", "Keep it if you want app updates", keepGroup = true),
        Category("streaming", "Streaming apps", "Kept apps show on the Apps page", keepGroup = true),
    )
    val lightCategories = setOf("home", "recommendations", "ambient", "assistant", "maker", "extras")
    val bareMinimumCategories = lightCategories + setOf("playstore", "streaming")

    private val known = mapOf(
        "home" to listOf("com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher", "com.google.android.leanbacklauncher"),
        "recommendations" to listOf("com.google.android.tvrecommendations", "com.google.android.leanbacklauncher.recommendations", "com.google.android.apps.tv.launcherx.recommendations"),
        "ambient" to listOf("com.google.android.apps.tv.dreamx", "com.google.android.backdrop"),
        "assistant" to listOf("com.google.android.katniss", "com.google.android.googlequicksearchbox", "com.google.android.apps.googleassistant"),
        "extras" to listOf("com.google.android.feedback", "com.google.android.apps.mediashell", "com.google.android.videos", "com.google.android.play.games", "com.google.android.apps.photos", "com.google.android.apps.tv.photos"),
        "playstore" to listOf("com.android.vending"),
    )

    /** Never turned off, whatever is chosen: the TV must keep working and stay fixable. */
    private val protectedExact = setOf(
        "android", "com.android.systemui", "com.android.shell", "com.android.settings", "com.android.tv.settings",
        "com.google.android.gms", "com.google.android.gsf", "com.google.android.webview", "com.android.webview",
        "com.google.android.packageinstaller", "com.android.packageinstaller", "com.google.android.permissioncontroller",
        "com.android.permissioncontroller", "com.google.android.tv.remote.service", "com.android.bluetooth",
        "com.google.android.tungsten.setupwraith", "com.android.tv", "com.google.android.tv", "com.android.providers.tv",
        "com.google.android.leanback.ime", "com.android.inputdevices", "com.android.externalstorage", "com.android.keychain",
        "com.google.android.ext.services", "com.android.networkstack", "com.google.android.networkstack",
        "com.android.wifi.resources", "com.google.android.tv.frameworkpackagestubs", "com.android.tv.frameworkpackagestubs",
    )
    /** First-run setup and provisioning apps declare a home screen but are not launchers: never touch them. */
    private val setupWords = Regex("provision|setupwizard|setupwraith|\\.setup\\b|oobe", RegexOption.IGNORE_CASE)
    private val protectedPrefixes = listOf("com.android.providers.", "com.android.server.", "com.google.android.modulemetadata", "com.android.cts")

    private val makerPrefixes = mapOf(
        "xiaomi" to listOf("com.xiaomi.", "com.mitv.", "com.duokan.", "mitv."),
        "sony" to listOf("com.sony."),
        "philips" to listOf("com.tpvision.", "org.droidtv."),
        "tpvision" to listOf("com.tpvision.", "org.droidtv."),
        "tcl" to listOf("com.tcl."),
        "hisense" to listOf("com.hisense.", "com.jamdeo."),
        "xgimi" to listOf("com.xgimi."),
        "dangbei" to listOf("com.dangbei."),
        "anker" to listOf("com.anker.", "com.nebula."),
        "skyworth" to listOf("com.skyworth."),
        "nvidia" to listOf("com.nvidia."),
        "amlogic" to listOf("com.droidlogic.", "com.amlogic."),
        "realtek" to listOf("com.realtek.", "com.rtk."),
        "mediatek" to listOf("com.mediatek."),
    )
    private val promoWords = Regex("(?i)(ads?|advert|promo|tips|demo|market|store|shop|recommend|analytics|feedback|guide|gallery|video|music|browser|game)")
    private val keepWords = Regex("(?i)(update|ota|upgrade|firmware|setting|keystone|focus|projector|input|hdmi|cec|remote|bluetooth|wifi|network|ime|keyboard|audio|sound|display|picture|motor|sensor|factory|service|provider|framework|system|core|tvinput|tuner|livetv|launcher)")

    fun makerName(manufacturer: String): String = manufacturer.trim().ifEmpty { "Maker" }.lowercase().replaceFirstChar(Char::uppercaseChar)

    fun makerPrefixesFor(manufacturer: String): List<String> =
        makerPrefixes.entries.filter { manufacturer.lowercase().contains(it.key) }.flatMap { it.value }.ifEmpty {
            // Unknown maker: fall back to the chip platforms most TVs and projectors are built on.
            makerPrefixes.getValue("amlogic") + makerPrefixes.getValue("mediatek") + makerPrefixes.getValue("realtek")
        }

    private fun isMaker(pkg: String, inv: Inventory) = makerPrefixesFor(inv.manufacturer).any { pkg.startsWith(it) }

    fun isProtected(p: PackageEntry, inv: Inventory, keptScreens: Set<String>): Boolean =
        p.name == inv.ownPackage || p.name in protectedExact || protectedPrefixes.any { p.name.startsWith(it) } ||
            setupWords.containsMatchIn(p.name) ||
            p.tvInput || p.keyboard || p.name in keptScreens

    /** Packages in a category on this TV: those that are on, plus those an earlier SimpleTV setup turned off. */
    fun packagesFor(categoryId: String, inv: Inventory, screens: List<MakerScreen>): List<PackageEntry> {
        val keptScreenPkgs = screens.map { it.pkg }.toSet()
        val off = inv.turnedOff.toSet()
        val present = inv.packages.filter { (it.enabled || it.name in off) && !isProtected(it, inv, keptScreenPkgs) }
        val byName = present.associateBy { it.name }
        val knownAll = known.values.flatten().toSet()
        return when (categoryId) {
            "home" -> (known.getValue("home").mapNotNull { byName[it] } +
                present.filter { it.home && it.name != inv.ownPackage && it.name !in knownAll }).distinctBy { it.name }
            "maker" -> present.filter { p ->
                isMaker(p.name, inv) && !p.home && !keepWords.containsMatchIn(p.name + " " + p.label) &&
                    (p.launchable || promoWords.containsMatchIn(p.name + " " + p.label))
            }
            "streaming" -> present.filter { p ->
                p.launchable && !p.home && p.name !in knownAll && !isMaker(p.name, inv) &&
                    !p.name.startsWith("com.android.")
            }
            else -> known[categoryId].orEmpty().mapNotNull { byName[it] }
        }
    }

    /** Maker settings screens found on the TV ("Found on your TV"). */
    fun findMakerScreens(inv: Inventory): List<MakerScreen> {
        val kinds = listOf(
            "projector" to Regex("(?i)(keystone|focus|projector|trapez|obstacle|screen.?fit|autofit|calibrat)"),
            "picture" to Regex("(?i)(picture|image|display|colou?r|hdr|backlight|brightness)"),
            "sound" to Regex("(?i)(sound|audio|dolby|speaker|equali)"),
            "inputs" to Regex("(?i)(hdmi|cec|source|signal|input)"),
        )
        val settingsWord = Regex("(?i)(setting|setup|config|menu|control)")
        return inv.activities
            // Maker apps only; Android's and Google's own screens (accessibility, media projection ...) are not maker settings.
            .filter { a -> !a.pkg.startsWith("com.android.") && !a.pkg.startsWith("com.google.") && a.pkg != "android" }
            .filter { a -> isMaker(a.pkg, inv) || kinds.first().second.containsMatchIn(a.cls + " " + a.label) }
            .mapNotNull { a ->
                val text = a.cls.substringAfterLast('.') + " " + a.label
                val kind = kinds.firstOrNull { it.second.containsMatchIn(text) }?.first
                when {
                    kind != null -> MakerScreen(a.pkg, a.cls, a.label.ifBlank { humanize(a.cls) }, kind, true)
                    settingsWord.containsMatchIn(text) -> MakerScreen(a.pkg, a.cls, "Unknown ${makerName(inv.manufacturer)} screen", "other", false)
                    else -> null
                }
            }
            .distinctBy { it.component }
            .sortedWith(compareBy({ !it.recognised }, { listOf("projector", "picture", "sound", "inputs", "other").indexOf(it.kind) }, { it.title }))
    }

    fun humanize(cls: String): String = cls.substringAfterLast('.')
        .removeSuffix("Activity").replace(Regex("([a-z])([A-Z])"), "$1 $2").replace('_', ' ').trim()
        .lowercase().replaceFirstChar(Char::uppercaseChar)

    /** [disable]: apps to turn off. [enable]: apps an earlier setup turned off that are no longer chosen. */
    data class Plan(val disable: List<PackageEntry>, val commands: List<String>, val enable: List<String> = emptyList())

    /** Everything setup will do over ADB, as shell commands. Same plan on the TV and in the desktop installer. */
    fun plan(inv: Inventory, cfg: SetupConfig, screens: List<MakerScreen>, homeComponent: String): Plan {
        val cats = cfg.categoriesToTurnOff()
        val pkgs = LinkedHashMap<String, PackageEntry>()
        cats.forEach { c -> packagesFor(c, inv, screens).forEach { pkgs[it.name] = it } }
        val kept = screens.map { it.pkg }.toSet()
        inv.packages.filter { it.name in cfg.extraPackages && (it.enabled || it.name in inv.turnedOff) && !isProtected(it, inv, kept) }.forEach { pkgs[it.name] = it }
        val enabledNow = inv.packages.filter { it.enabled }.map { it.name }.toSet()
        val reEnable = inv.turnedOff.filter { it !in pkgs }
        val own = inv.ownPackage
        val cmds = ArrayList<String>()
        cmds += "cmd package set-home-activity $homeComponent"
        reEnable.forEach { cmds += "pm enable $it" }
        // Only apps that are on right now need turning off; the rest are already off from an earlier setup
        pkgs.keys.filter { it in enabledNow }.forEach { cmds += "pm disable-user --user 0 $it" }
        cmds += "appops set $own GET_USAGE_STATS allow"
        cmds += "appops set $own REQUEST_INSTALL_PACKAGES allow"
        // Not MANAGE_EXTERNAL_STORAGE here: changing it stops SimpleTV (it's granted when "From USB" is used)
        cmds += "pm grant $own android.permission.WRITE_SECURE_SETTINGS"
        if ("ambient" in cats) {
            cmds += "settings put secure screensaver_components $own/.BlackScreenDream"
            cmds += "settings put secure screensaver_default_component $own/.BlackScreenDream"
        } else {
            // Ambient kept on: put the TV's own screensaver back if SimpleTV's black one was set earlier
            cmds += "if [ \"$(settings get secure screensaver_components)\" = \"$own/.BlackScreenDream\" ]; then " +
                "settings delete secure screensaver_components; settings delete secure screensaver_default_component; fi"
        }
        return Plan(pkgs.values.toList(), cmds, reEnable)
    }

    /** What is off after running [plan]: earlier ones still chosen plus newly turned off (successful commands only). */
    fun offAfter(inv: Inventory, plan: Plan, newlyOff: Collection<String>): List<String> =
        (inv.turnedOff.filter { it in plan.disable.map { p -> p.name } } + newlyOff).distinct()

    fun undoCommands(disabled: Collection<String>): List<String> = disabled.map { "pm enable $it" }
}
