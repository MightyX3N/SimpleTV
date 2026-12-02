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
    /**
     * The TV's own home apps, in the order they are turned off (same list and order as Korie's setup):
     * Google TV's setup app first, because it turns Google TV Home straight back on when Home alone is off
     * and then keeps re-opening its recovery screen; then Google TV Home and Android TV Home.
     * Turned back on in the reverse order.
     */
    val stockHome = listOf(
        "com.google.android.tungsten.setupwraith",
        "com.google.android.apps.tv.launcherx",
        "com.google.android.tvlauncher",
        "com.google.android.leanbacklauncher",
    )
    /** Printed by the home check when SimpleTV didn't become Home and the TV's own home apps were turned back on. */
    const val HOME_RESTORED = "SIMPLETV_HOME_RESTORED"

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
        "home" to stockHome,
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
        "com.android.tv", "com.google.android.tv", "com.android.providers.tv",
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
            (setupWords.containsMatchIn(p.name) && p.name !in stockHome) ||
            p.tvInput || p.keyboard || p.name in keptScreens

    /** Packages in a category on this TV: those that are on, plus those an earlier SimpleTV setup turned off. */
    fun packagesFor(categoryId: String, inv: Inventory, screens: List<MakerScreen>): List<PackageEntry> {
        val keptScreenPkgs = screens.map { it.pkg }.toSet()
        val off = inv.turnedOff.toSet()
        val present = inv.packages.filter { (it.enabled || it.name in off) && !isProtected(it, inv, keptScreenPkgs) }
        val byName = present.associateBy { it.name }
        val knownAll = known.values.flatten().toSet()
        return when (categoryId) {
            // Only the TV's own home apps: other launchers the person installed (Korie and the like) are left alone
            "home" -> stockHome.mapNotNull { byName[it] }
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

    // ---------- The On/Off list ("What to turn off") ----------

    /** One app in the list. [label] is the name the TV reports. */
    data class AppRow(val pkg: String, val label: String, val note: String)
    data class AppGroup(val id: String, val title: String, val note: String, val apps: List<AppRow>)

    /** Presets only set the switches: Light keeps the app store and streaming apps on, Bare minimum turns all off. */
    enum class Start(val title: String) { LIGHT("Light"), BARE_MINIMUM("Bare minimum"), NOTHING("Nothing off") }

    private val keptByLight = setOf("store", "streaming")

    private fun note(pkg: String, group: String, maker: String) = when {
        pkg == "com.google.android.tungsten.setupwraith" -> "Goes off with Google TV Home, or it keeps turning Home back on"
        group == "home" -> "SimpleTV takes its place"
        pkg in known.getValue("ambient") -> "Replaced by a plain black screen"
        pkg in known.getValue("assistant") -> "The mic button will do nothing"
        pkg in known.getValue("recommendations") -> "Suggested shows and sponsored rows"
        pkg == "com.google.android.feedback" -> "Sends usage reports to Google"
        pkg == "com.google.android.apps.mediashell" -> "Casting from phones stops"
        pkg == "com.android.vending" -> "Needed to get and update apps"
        group == "streaming" -> "Streaming app"
        group == "maker" -> "$maker's own app"
        else -> "Google extra"
    }

    /** Every app that can be turned off on this TV, grouped. Anything not listed always stays on. */
    fun appGroups(inv: Inventory, screens: List<MakerScreen>): List<AppGroup> {
        val maker = makerName(inv.manufacturer)
        val seen = HashSet<String>()
        fun rows(group: String, vararg cats: String) = cats.flatMap { packagesFor(it, inv, screens) }
            .filter { seen.add(it.name) }
            // The setup app is listed right after the home apps it goes off with
            .let { l -> if (group == "home") l.sortedBy { if (it.name == stockHome.first()) 1 else 0 } else l }
            .map { p ->
                // Some apps (stubs) report no name: a readable one from the package, with the package shown under it
                val named = p.label.isNotBlank() && p.label != p.name
                if (named) AppRow(p.name, p.label, note(p.name, group, maker))
                else AppRow(p.name, humanize(p.name.substringAfterLast('.')), note(p.name, group, maker) + " · " + p.name)
            }
        return listOf(
            AppGroup("home", "HOME SCREEN", "", rows("home", "home")),
            AppGroup("voice", "SCREENSAVER & VOICE", "", rows("voice", "ambient", "assistant")),
            AppGroup("extras", "BACKGROUND EXTRAS", "", rows("extras", "recommendations", "extras")),
            AppGroup("store", "APP STORE", "", rows("store", "playstore")),
            AppGroup("streaming", "STREAMING APPS", "Shown on the Apps page while on", rows("streaming", "streaming")),
            AppGroup("maker", "${maker.uppercase()} APPS", "", rows("maker", "maker")),
        ).filter { it.apps.isNotEmpty() }
    }

    /** The apps a preset switches off. */
    fun startOff(start: Start, groups: List<AppGroup>): Set<String> = when (start) {
        Start.LIGHT -> groups.filter { it.id !in keptByLight }.flatMap { it.apps }.map { it.pkg }.toSet()
        Start.BARE_MINIMUM -> groups.flatMap { it.apps }.map { it.pkg }.toSet()
        Start.NOTHING -> emptySet()
    }

    /** The preset the switches match right now, or null when changed by hand. */
    fun matchingStart(off: Set<String>, groups: List<AppGroup>): Start? {
        val listed = groups.flatMap { it.apps }.map { it.pkg }.toSet()
        return Start.entries.firstOrNull { startOff(it, groups) == off.intersect(listed) }
    }

    /** Flips one switch. A home app takes the TV's other home apps with it, both ways. */
    fun toggled(off: Set<String>, pkg: String, groups: List<AppGroup>): Set<String> {
        val home = groups.firstOrNull { it.id == "home" }?.apps?.map { it.pkg }.orEmpty()
        val target = if (pkg in home) home.toSet() else setOf(pkg)
        return if (pkg in off) off - target else off + target
    }

    /**
     * The TV's own home apps go on and off together: Google TV's setup app turns Home straight back on
     * when Home alone is off, and a home app left on alone would take Home back from SimpleTV.
     */
    fun linked(off: Set<String>, groups: List<AppGroup>): Set<String> {
        val home = groups.firstOrNull { it.id == "home" }?.apps?.map { it.pkg }.orEmpty()
        if (home.isEmpty()) return off
        return if (home.any { it in off }) off + home else off - home.toSet()
    }

    /** [disable]: apps to turn off. [enable]: apps an earlier setup turned off that are no longer chosen. */
    data class Plan(val disable: List<PackageEntry>, val commands: List<String>, val enable: List<String> = emptyList(), val late: List<String> = emptyList())

    /** Everything setup will do over ADB, as shell commands. Same plan on the TV and in the desktop installer. */
    fun plan(inv: Inventory, cfg: SetupConfig, screens: List<MakerScreen>, homeComponent: String): Plan {
        val pkgs = LinkedHashMap<String, PackageEntry>()
        val ambientOff: Boolean
        if (cfg.offApps != null) {
            // Chosen app by app: only apps in the list can be turned off, the home apps together
            val groups = appGroups(inv, screens)
            val off = linked(cfg.offApps.toSet(), groups)
            val byName = inv.packages.associateBy { it.name }
            groups.flatMap { it.apps }.filter { it.pkg in off }.forEach { r -> byName[r.pkg]?.let { pkgs[it.name] = it } }
            ambientOff = known.getValue("ambient").any { it in pkgs }
        } else {
            val cats = cfg.categoriesToTurnOff()
            cats.forEach { c -> packagesFor(c, inv, screens).forEach { pkgs[it.name] = it } }
            ambientOff = "ambient" in cats
        }
        val kept = screens.map { it.pkg }.toSet()
        inv.packages.filter { it.name in cfg.extraPackages && (it.enabled || it.name in inv.turnedOff) && !isProtected(it, inv, kept) }.forEach { pkgs[it.name] = it }
        val enabledNow = inv.packages.filter { it.enabled }.map { it.name }.toSet()
        // Turned back on in reverse stockHome order: Google TV Home before its setup app
        val reEnable = inv.turnedOff.filter { it !in pkgs }.sortedBy { stockHome.indexOf(it).let { i -> if (i < 0) -1 else -i } }
        val own = inv.ownPackage
        val cmds = ArrayList<String>()
        cmds += "cmd package set-home-activity $homeComponent"
        reEnable.forEach { cmds += "pm enable $it" }
        // Only apps that are on right now need turning off; the TV's own home apps go first, in stockHome order
        val toOff = pkgs.keys.filter { it in enabledNow }.sortedBy { stockHome.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }
        toOff.forEach { cmds += "pm disable-user --user 0 $it" }
        val homeOff = stockHome.filter { it in pkgs }
        if (homeOff.isNotEmpty()) {
            val list = homeOff.joinToString(" ")
            // Something can turn one straight back on: check twice more after a moment, like Korie does
            cmds += "for i in 1 2; do sleep 2; for p in $list; do pm list packages -e --user 0 | grep -qx \"package:\$p\" && pm disable-user --user 0 \$p; done; done; true"
            cmds += "cmd package set-home-activity $homeComponent"
            // Never leave the TV without a home screen: if Home still doesn't open SimpleTV, turn the TV's own back on
            cmds += "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -n 1 | grep -q \"^$homeComponent\\$\" || " +
                "{ for p in ${homeOff.reversed().joinToString(" ")}; do pm enable \$p; done; echo $HOME_RESTORED; }"
        }
        cmds += "appops set $own GET_USAGE_STATS allow"
        // Not MANAGE_EXTERNAL_STORAGE here: changing it stops SimpleTV (it's granted when "From USB" is used)
        cmds += "pm grant $own android.permission.WRITE_SECURE_SETTINGS"
        if (ambientOff) {
            cmds += "settings put secure screensaver_components $own/.BlackScreenDream"
            cmds += "settings put secure screensaver_default_component $own/.BlackScreenDream"
        } else {
            // Ambient kept on: put the TV's own screensaver back if SimpleTV's black one was set earlier
            cmds += "if [ \"$(settings get secure screensaver_components)\" = \"$own/.BlackScreenDream\" ]; then " +
                "settings delete secure screensaver_components; settings delete secure screensaver_default_component; fi"
        }
        // Changing this permission makes Android stop SimpleTV, so it runs last (after setup is saved), and only when needed
        val late = listOf("appops get $own REQUEST_INSTALL_PACKAGES | grep -q ': allow' || appops set $own REQUEST_INSTALL_PACKAGES allow")
        return Plan(pkgs.values.toList(), cmds, reEnable, late)
    }

    /** What is off after running [plan]: earlier ones still chosen plus newly turned off (successful commands only). */
    fun offAfter(inv: Inventory, plan: Plan, newlyOff: Collection<String>, homeRestored: Boolean = false): List<String> =
        (inv.turnedOff.filter { it in plan.disable.map { p -> p.name } } + newlyOff).distinct()
            .filterNot { homeRestored && it in stockHome }

    /** Turns apps back on; the TV's own home apps in reverse stockHome order (Google TV Home before its setup app). */
    fun undoCommands(disabled: Collection<String>): List<String> =
        disabled.sortedBy { stockHome.indexOf(it).let { i -> if (i < 0) -1 else -i } }.map { "pm enable $it" }
}
