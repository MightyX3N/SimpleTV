package io.github.mightyx3n.simpletv.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.mightyx3n.simpletv.core.ChannelSetup
import io.github.mightyx3n.simpletv.core.Debloat
import io.github.mightyx3n.simpletv.core.FreeTv
import io.github.mightyx3n.simpletv.core.M3u
import io.github.mightyx3n.simpletv.core.Preset
import io.github.mightyx3n.simpletv.core.SetupConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "SimpleTV Installer", state = rememberWindowState(size = DpSize(1280.dp, 800.dp))) {
        MaterialTheme(
            colorScheme = darkColorScheme(primary = C.blue, background = C.bg, surface = C.card),
            typography = androidx.compose.material3.Typography().let { t ->
                fun f(x: androidx.compose.ui.text.TextStyle) = x.copy(fontFamily = C.sans)
                t.copy(bodyLarge = f(t.bodyLarge), bodyMedium = f(t.bodyMedium), bodySmall = f(t.bodySmall), labelLarge = f(t.labelLarge),
                    labelMedium = f(t.labelMedium), labelSmall = f(t.labelSmall), titleMedium = f(t.titleMedium), titleSmall = f(t.titleSmall))
            },
        ) {
            Box(Modifier.fillMaxSize().background(C.bg)) { Installer() }
        }
    }
}

/** Everything the installer knows while it runs. */
object S {
    val tvs = mutableStateListOf<Tv>()
    var scanning by mutableStateOf(false)
    var full by mutableStateOf(true) // "Everything here on the PC" vs "Send to the TV and finish there"
    var step by mutableStateOf(1)
    var busy by mutableStateOf("")
    var error by mutableStateOf("")
    var profile by mutableStateOf<String?>(null)
    var cfg by mutableStateOf(SetupConfig())
    var sameChannels by mutableStateOf(true)
    var sameTurnOff by mutableStateOf(true)
    var tab by mutableStateOf(0)
    var countries by mutableStateOf<List<FreeTv.Country>>(emptyList())
    /** Channel names in the chosen free country's list (null while loading / if it couldn't load). */
    var preview by mutableStateOf<Triple<String, Boolean, List<String>?>?>(null)
    var channelChoice by mutableStateOf(0) // 0 free, 1 own, 2 none
    var manualAddress by mutableStateOf("")
    var pairingCode by mutableStateOf("")
    var profileName by mutableStateOf("Living room")
    var saved by mutableStateOf(false)
    val selected get() = tvs.filter { it.selected && it.ready }

    fun cfgFor(tv: Tv): SetupConfig = (if (sameTurnOff && sameChannels) cfg else tv.config ?: cfg).copy(shownMakerScreens = tv.shown.toList())
}

private val FULL = listOf("Connect TVs", "Found on your TV", "TV channels", "What to turn off", "Install")
private val QUICK = listOf("Connect TVs", "Send to TV", "Finish on the TV")

@Composable
fun Installer() {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        S.scanning = true
        val found = Discovery.scan()
        found.forEach { (h, p) -> if (S.tvs.none { it.host == h }) S.tvs += Tv(h, p) }
        S.scanning = false
        S.countries = withContext(Dispatchers.IO) { FreeTv.loadCountries { Net.get(it) } }
    }
    Row(Modifier.fillMaxSize()) {
        val steps = if (S.full) FULL else QUICK
        Sidebar(steps, S.step) {
            if (S.step == 1) {
                T("Already installed? Undo everything puts the TV back the way it was.", 13, C.dim)
                T("Undo everything", 13, C.blue, modifier = Modifier.clickable { scope.launch { undoAll() } })
            } else {
                val sel = S.selected
                T(if (sel.size == 1) sel[0].name else "${sel.size} TVs connected", 13, C.dim)
                if (sel.size > 1) sel.forEach { T(it.name, 13, C.dim) } else sel.firstOrNull()?.let { T(it.address, 13, C.dim, mono = true) }
                T(if (sel.size > 1) "All ready" else "Connected", 13, C.green)
            }
        }
        Box(Modifier.weight(1f)) {
            when {
                S.step == 1 -> ConnectScreen()
                S.full && S.step == 2 -> FoundScreen()
                S.full && S.step == 3 -> ChannelsScreen()
                S.full && S.step == 4 -> TurnOffScreen()
                S.full && S.step == 5 -> InstallScreen()
                !S.full && S.step == 2 -> SendScreen()
                else -> FinishOnTvScreen()
            }
        }
    }
}

private suspend fun undoAll() {
    if (S.selected.isEmpty()) { S.error = "Tick a connected TV first, then press Undo everything."; return }
    S.error = ""
    S.selected.forEach { tv ->
        S.busy = "Undoing on ${tv.name}…"
        tv.status = "Undoing…"
        withContext(Dispatchers.IO) {
            tv.refreshApp()
            val n = tv.app?.disabled?.size ?: 0
            Debloat.undoCommands(tv.app?.disabled.orEmpty()).forEach { tv.sh(it) }
            tv.sh("settings delete secure screensaver_components")
            tv.sh("am start -n $PKG/.setup.ApplyActivity --ez undone true")
            tv.refreshApp()
            tv.status = "Undone · $n apps back on · you can uninstall SimpleTV now"
        }
    }
    S.busy = ""
}

// ---------- 7. Connect TVs ----------
@Composable
fun ConnectScreen() {
    val scope = rememberCoroutineScope()
    Page("Connect your TVs", "Tick one or more. On each TV, turn on Developer options › USB debugging once, then press Allow on its popup.", footer = {
        T("${S.selected.size} TV${if (S.selected.size == 1) "" else "s"} selected", 14, C.muted); Spacer(Modifier.weight(1f))
        if (S.busy.isNotEmpty()) T(S.busy, 14, C.amber)
        Btn("Next", primary = true, enabled = S.selected.isNotEmpty() && S.busy.isEmpty()) { scope.launch { prepare() } }
    }) {
        Label("Found on your network")
        if (S.tvs.isEmpty()) T(if (S.scanning) "Looking for TVs with USB debugging on…" else "No TVs found. Add one by address below.", 14, C.muted)
        S.tvs.forEach { tv ->
            Row(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(if (tv.selected) C.hi else C.card)
                    .clickable { toggle(tv, scope) }.padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                androidx.compose.material3.Checkbox(tv.selected, { toggle(tv, scope) }, Modifier.size(18.dp))
                T(tv.name, 15, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                T(tv.status, 13, if (tv.ready) C.green else if (tv.waiting) C.amber else C.muted)
                T(tv.host, 13, C.muted, mono = true, modifier = Modifier.width(110.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            Field("", S.manualAddress, "Add by address: 192.168.1.x", 260) { S.manualAddress = it }
            Field("", S.pairingCode, "Pairing code, if shown", 190) { S.pairingCode = it }
            SmallBtn("Add") { scope.launch { addManual() } }
        }
        if (S.error.isNotEmpty()) T(S.error, 13, C.amber)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Card(Modifier.weight(1f)) {
                Label("Saved choices")
                val profiles = Profiles.list()
                Select("Start from a profile", listOf("None") + profiles, S.profile ?: "None", { p -> if (p == "None") "None" else "$p (saved ${SimpleDateFormat("d MMM").format(Date(Profiles.savedOn(p)))})" }, 330) { p ->
                    S.profile = p.takeIf { it != "None" }
                    S.profile?.let { Profiles.load(it) }?.let { c ->
                        S.cfg = c
                        S.channelChoice = when { c.channels.ownPlaylistUrl.isNotBlank() -> 1; c.channels.freeCountry.isNotBlank() -> 0; else -> 2 }
                    }
                }
            }
            Card(Modifier.weight(1f)) {
                Label("How to set up")
                Radio("Everything here on the PC", S.full) { S.full = true }
                Radio("Send to the TV and finish there", !S.full) { S.full = false }
            }
        }
    }
}

private fun toggle(tv: Tv, scope: kotlinx.coroutines.CoroutineScope) {
    tv.selected = !tv.selected
    if (tv.selected && !tv.ready && !tv.waiting) scope.launch { tv.connect() }
}

private suspend fun addManual() {
    val a = S.manualAddress.trim(); if (a.isEmpty()) return
    val host = a.substringBefore(':'); val port = a.substringAfter(':', "5555").toIntOrNull() ?: 5555
    S.error = ""
    if (S.pairingCode.isNotBlank()) {
        // Android 11+ wireless debugging: the address shown with the pairing code is a pairing port, not the connect port.
        val ok = runCatching { AdbKey.init(); com.flyfishxu.kadb.Kadb.pair(host, port, S.pairingCode.trim()) }.isSuccess
        if (!ok) { S.error = "Pairing failed. Check the code and the address shown next to it on the TV."; return }
        val connectPort = Discovery.scan().firstOrNull { it.first == host }?.second ?: 5555
        val tv = S.tvs.firstOrNull { it.host == host } ?: Tv(host, connectPort).also { S.tvs += it }
        tv.port = connectPort; tv.selected = true; tv.connect()
    } else {
        val tv = S.tvs.firstOrNull { it.host == host } ?: Tv(host, port).also { S.tvs += it }
        tv.selected = true; tv.connect()
    }
    S.manualAddress = ""; S.pairingCode = ""
}

/** After Connect: install or update SimpleTV on every TV and read what's on it. */
private suspend fun prepare() {
    S.error = ""
    S.busy = "Getting SimpleTV…"
    val apk = withContext(Dispatchers.IO) { runCatching { Apk.get() } }.getOrElse { S.busy = ""; S.error = "Couldn't get the SimpleTV app: ${it.message}"; return }
    for (tv in S.selected) {
        S.busy = "Installing SimpleTV on ${tv.name}…"
        val r = withContext(Dispatchers.IO) { runCatching { tv.install(apk); if (S.full) tv.loadInventory() } }
        if (r.isFailure) { S.busy = ""; S.error = "${tv.name}: ${r.exceptionOrNull()?.message}"; return }
    }
    if (S.cfg.channels.freeCountry.isEmpty() && S.channelChoice == 0) {
        S.cfg = S.cfg.copy(channels = S.cfg.channels.copy(freeCountry = S.selected.firstNotNullOfOrNull { it.inventory?.country } ?: "denmark"))
    }
    S.busy = ""; S.tab = 0; S.step = 2
}

// ---------- 8. Found on your TV ----------
@Composable
fun FoundScreen() {
    val tv = S.selected.getOrNull(S.tab) ?: return
    Page("Found on your TV", "${tv.maker}'s own settings screens. They're always kept. Tick the ones SimpleTV should show in its Settings.", footer = {
        Spacer(Modifier.weight(1f))
        T("${tv.screens.size} settings screens found · ${tv.shown.size} will show in SimpleTV · all ${tv.screens.size} kept", 14, C.muted)
        Btn("Back") { S.step = 1 }; Btn("Next", primary = true) { S.tab = 0; S.step = 3 }
    }) {
        if (S.selected.size > 1) Tabs(S.selected, S.tab) { S.tab = it }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) { Label("Show in SimpleTV", Modifier.weight(1f)); Label("Try it") }
        if (tv.screens.isEmpty()) T("No extra settings screens found on this TV. SimpleTV opens Android's own settings instead.", 14, C.muted)
        tv.screens.forEach { s ->
            CheckRow(s.title, s.subtitle, s.component in tv.shown, if (s.recognised) C.dim else C.amber, dashed = !s.recognised, trailing = {
                SmallBtn("Open on TV") { Thread { tv.sh("am start -n ${s.component}") }.start() }
            }) { on -> tv.shown = if (on) tv.shown + s.component else tv.shown - s.component }
        }
    }
}

// ---------- 9. TV channels ----------
@Composable
fun ChannelsScreen() {
    Page("TV channels", "Watch TV over the internet with a channel list and guide. You can change this later on the TV.", footer = {
        T("Channel lists are loaded from their links on the TV, never copied", 14, C.muted); Spacer(Modifier.weight(1f))
        Btn("Back") { S.step = 2 }; Btn("Next", primary = true) { applyChannelChoice(); S.step = 4 }
    }) {
        if (S.selected.size > 1) Tabs(S.selected, S.tab, trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { S.sameChannels = !S.sameChannels }) {
                androidx.compose.material3.Checkbox(S.sameChannels, { S.sameChannels = it }, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)); T("Same for all TVs", 13, C.soft)
            }
        }) { S.tab = it }
        val c = S.cfg.channels
        OptionBox(S.channelChoice == 0, "Free channels for your country", "Free-to-air channels from the Free-TV list on GitHub. No account or subscription.", { S.channelChoice = 0 }) {
            val slug = c.freeCountry
            LaunchedEffect(slug) {
                if (slug.isBlank() || S.preview?.first == slug) return@LaunchedEffect
                S.preview = Triple(slug, false, null)
                val names = withContext(Dispatchers.IO) { runCatching { M3u.parse(Net.get(FreeTv.countryFor(slug).playlistUrl)).channels.map { it.name } }.getOrNull() }
                if (S.cfg.channels.freeCountry == slug) S.preview = Triple(slug, true, names)
            }
            // Mockup: Country | Found: N channels · guide: <country> only | first channel names + N more
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Bottom) {
                val tvCountry = S.selected.firstOrNull()?.inventory?.country
                Select("Country", S.countries, S.countries.firstOrNull { it.slug == slug }, { it.name + if (it.slug == tvCountry) " (from the TV)" else "" }, 240) {
                    S.cfg = S.cfg.copy(channels = c.copy(freeCountry = it.slug))
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    T("Found", 13, C.soft)
                    val p = S.preview?.takeIf { it.first == slug }
                    val name = FreeTv.displayName(slug.ifEmpty { "-" })
                    T(when {
                        slug.isBlank() -> "Choose a country"
                        p == null || !p.second -> "Counting channels…"
                        p.third == null -> "Couldn't load the list · guide: $name only"
                        else -> "${p.third!!.size} channels · guide: $name only"
                    }, 14, C.muted, modifier = Modifier.height(40.dp).wrapContentHeight(Alignment.CenterVertically))
                }
            }
            S.preview?.takeIf { it.first == slug }?.third?.takeIf { it.isNotEmpty() }?.let { names ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    names.take(4).forEach { Chip(it) }
                    if (names.size > 4) Chip("+ ${names.size - 4} more", C.dim)
                }
            }
            T("Add more countries later in SimpleTV's settings.", 12, C.dim)
        }
        OptionBox(S.channelChoice == 1, "My own playlist", "Paste the M3U link from your provider. Both playlists can be used together.", { S.channelChoice = 1 }) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("", c.ownPlaylistUrl, "Playlist URL (.m3u)", 360) { S.cfg = S.cfg.copy(channels = S.cfg.channels.copy(ownPlaylistUrl = it)) }
                Field("", c.ownGuideUrl, "Guide URL (.xml) – optional", 280) { S.cfg = S.cfg.copy(channels = S.cfg.channels.copy(ownGuideUrl = it)) }
            }
        }
        OptionBox(S.channelChoice == 2, "No TV channels", "The TV channels tile stays hidden.", { S.channelChoice = 2 }) {}
    }
}

private fun applyChannelChoice() {
    val c = S.cfg.channels
    S.cfg = S.cfg.copy(channels = when (S.channelChoice) {
        // Only what's chosen on screen is sent: a hidden choice must never add channels
        0 -> c.copy(ownPlaylistUrl = "", ownGuideUrl = "")
        1 -> c.copy(freeCountry = "")
        else -> ChannelSetup()
    })
}

@Composable
fun OptionBox(selected: Boolean, title: String, sub: String, onPick: () -> Unit, extra: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.card)
            .then(if (selected) Modifier.border(2.dp, C.blue, RoundedCornerShape(12.dp)) else Modifier).clickable(onClick = onPick).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            androidx.compose.material3.RadioButton(selected, onPick, Modifier.size(18.dp))
            Column { T(title, 16, weight = FontWeight.SemiBold); T(sub, 13, C.muted) }
        }
        if (selected) Column(Modifier.padding(start = 32.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { extra() }
    }
}


// ---------- 10. What to turn off ----------
@Composable
fun TurnOffScreen() {
    val scope = rememberCoroutineScope()
    val tvs = S.selected
    val tv = tvs.getOrNull(S.tab) ?: return
    val inv = tv.inventory ?: return
    val cats = S.cfg.categoriesToTurnOff()
    val maker = tv.maker
    Page("What should be turned off?", "Apps are disabled, not deleted, so everything can be switched back.", footer = {
        val count = tvs.sumOf { t -> t.inventory?.let { Debloat.plan(it, S.cfgFor(t), t.screens, HOME).disable.size } ?: 0 }
        T(if (tvs.size > 1) (if (S.sameTurnOff) "Same for all TVs" else "Per TV") + " · $count apps · nothing deleted · undo anytime" else "$count apps will be turned off · nothing deleted · undo anytime", 14, C.muted)
        Spacer(Modifier.weight(1f))
        Btn("Back") { S.step = 3 }
        Btn(if (tvs.size > 1) "Install on ${tvs.size} TVs" else "Install SimpleTV", primary = true) { S.step = 5; scope.launch { installAll() } }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (tvs.size > 1) Tabs(tvs, S.tab) { S.tab = it }
            Spacer(Modifier.weight(1f))
            if (tvs.size > 1) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { S.sameTurnOff = !S.sameTurnOff }) {
                androidx.compose.material3.Checkbox(S.sameTurnOff, { S.sameTurnOff = it }, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)); T("Same for all TVs", 13, C.soft)
            }
            Segmented(listOf("Light", "Bare minimum", "Custom"), S.cfg.preset.ordinal) { i ->
                S.cfg = S.cfg.copy(preset = Preset.entries[i], turnOff = if (Preset.entries[i] == Preset.CUSTOM) S.cfg.categoriesToTurnOff() else S.cfg.turnOff)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("Turn off")
                Debloat.categories.filter { !it.keepGroup }.forEach { c -> catRow(c, inv, tv, cats, maker) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("Keep (your choice)")
                Debloat.categories.filter { it.keepGroup }.forEach { c -> catRow(c, inv, tv, cats, maker) }
                Spacer(Modifier.height(8.dp)); Label("Always kept")
                LockRow("TV inputs & Live TV service", "HDMI and antenna need it")
                LockRow("Settings, keyboard, remote & CEC", "The TV must stay fixable")
                LockRow("$maker settings screens (${tv.screens.size})", "Everything found in step 2, incl. focus & keystone")
            }
        }
    }
}

@Composable
private fun catRow(c: io.github.mightyx3n.simpletv.core.Category, inv: io.github.mightyx3n.simpletv.core.Inventory, tv: Tv, cats: Set<String>, maker: String) {
    val pkgs = Debloat.packagesFor(c.id, inv, tv.screens)
    val n = pkgs.size
    if (n == 0) return
    val title = when (c.id) { "maker" -> "$maker apps & promotions"; "streaming" -> "Streaming apps ($n found)"; else -> c.title }
    // Mockup: "Netflix, YouTube… kept apps show on the Apps page"
    val off = pkgs.count { it.name in inv.turnedOff }
    val sub = (if (c.id == "streaming") pkgs.take(2).joinToString(", ") { it.label } + (if (n > 2) "…" else "") + " · kept apps show on the Apps page" else c.subtitle) +
        if (off > 0) " · $off off now" else ""
    CheckRow(title, sub, c.id in cats) { on ->
        val set = cats.toMutableSet().apply { if (on) add(c.id) else remove(c.id) }
        S.cfg = S.cfg.copy(preset = Preset.CUSTOM, turnOff = set)
    }
}

/** Runs setup on every selected TV at the same time. */
private suspend fun installAll() {
    kotlinx.coroutines.coroutineScope {
        S.selected.forEach { tv ->
            launch(Dispatchers.IO) {
                tv.done = false; tv.lines = emptyList(); tv.progress = 0f
                fun say(s: String, p: Float) { tv.lines = tv.lines + s; tv.progress = p }
                val inv = tv.inventory ?: return@launch
                val cfg = S.cfgFor(tv)
                say("✓ SimpleTV ${tv.app?.version ?: ""} installed · settings kept", 0.15f)
                val plan = Debloat.plan(inv, cfg.copy(preset = Preset.CUSTOM, turnOff = cfg.categoriesToTurnOff()), tv.screens, HOME)
                val newlyOff = ArrayList<String>(); val backOn = ArrayList<String>()
                plan.commands.forEachIndexed { i, cmd ->
                    val (code, out) = tv.shCode(cmd)
                    val ok = code == 0 && !out.contains("Exception")
                    if (ok && cmd.startsWith("pm disable-user")) newlyOff += cmd.substringAfterLast(' ')
                    if (ok && cmd.startsWith("pm enable ")) backOn += cmd.substringAfterLast(' ')
                    tv.progress = 0.15f + 0.6f * (i + 1) / plan.commands.size
                }
                val disabled = (Debloat.offAfter(inv, plan, newlyOff) + inv.turnedOff.filter { it in plan.enable && it !in backOn }).distinct()
                say(if (newlyOff.isEmpty() && backOn.isEmpty()) "✓ No changes · ${disabled.size} apps off"
                    else "✓ ${disabled.size} apps off" + (if (newlyOff.isNotEmpty()) " · ${newlyOff.size} turned off now" else "") +
                        (if (backOn.isNotEmpty()) " · ${backOn.size} turned back on" else ""), 0.75f)
                say(if (tv.screens.isEmpty()) "✓ No maker settings screens to add on this TV" else "✓ ${tv.shown.size} maker settings screens added", 0.8f)
                when {
                    cfg.channels.ownPlaylistUrl.isNotBlank() -> say("✓ Your playlist added", 0.85f)
                    cfg.channels.freeCountry.isNotBlank() -> say("✓ Free channels for ${FreeTv.displayName(cfg.channels.freeCountry)} added", 0.85f)
                }
                tv.sh("am start -n $PKG/.setup.ApplyActivity --es config ${cfg.encode()} --es disabled ${disabled.joinToString(",").ifEmpty { "none" }}")
                say("✓ SimpleTV is the home app", 1f)
                tv.refreshApp()
                tv.done = true
            }
        }
    }
}

// ---------- 11. Install ----------
@Composable
fun InstallScreen() {
    val tvs = S.selected
    Page(if (tvs.size > 1) "Installing on ${tvs.size} TVs" else "Installing SimpleTV", if (tvs.size > 1) "Both run at the same time. You can close this window once both say Done." else "You can close this window once it says Done.", footer = {
        Spacer(Modifier.weight(1f))
        Btn("Set up more TVs") { S.tvs.forEach { it.selected = false; it.done = false }; S.step = 1; S.saved = false }
        Btn("Close", primary = true) { kotlin.system.exitProcess(0) }
    }) {
        tvs.forEach { tv ->
            Card {
                Row { T(tv.name, 16, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); T(if (tv.done) "Done" else "Working…", 13, if (tv.done) C.green else C.muted) }
                Bar(tv.progress, if (tv.done) C.green else C.text)
                tv.lines.forEach { T(it, 13, C.soft) }
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.card).padding(16.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field("Save these choices for next time", S.profileName, "Living room", 260, mono = false) { S.profileName = it }
            SmallBtn(if (S.saved) "Saved" else "Save profile") { Profiles.save(S.profileName, S.cfg); S.saved = true }
            T("Choices only · no passwords or TV-specific data", 12, C.dim)
        }
    }
}

// ---------- 12. Quick option: send to the TV ----------
@Composable
fun SendScreen() {
    val scope = rememberCoroutineScope()
    val tv = S.selected.firstOrNull()
    Page("Send SimpleTV to the TV", "Your choices are sent along. The TV runs the setup over this connection, and you check the rest on the TV.", footer = {
        Spacer(Modifier.weight(1f)); if (S.busy.isNotEmpty()) T(S.busy, 14, C.amber) else if (S.error.isNotEmpty()) T(S.error, 14, C.amber, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
        Btn("Back") { S.step = 1 }; Btn("Send & run setup", primary = true, enabled = S.busy.isEmpty()) { scope.launch { sendToTv() } }
    }) {
        Card {
            Label("On the TV")
            S.selected.forEach { t ->
                Row { T(t.app?.let { "SimpleTV ${it.version} is installed · " + if (it.setupDone) "setup done" else "setup not finished" } ?: "${t.name}: SimpleTV installed", 16, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); T(t.name, 14, C.muted) }
            }
        }
        Card {
            Label("What to turn off")
            Segmented(listOf("Light", "Bare minimum", "Fine-tune on the TV"), S.cfg.preset.ordinal) { S.cfg = S.cfg.copy(preset = Preset.entries[it]) }
        }
        Card {
            Label("TV channels")
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
                val c = S.cfg.channels
                val none = FreeTv.Country("", "None")
                Select("Free channels", listOf(none) + S.countries, S.countries.firstOrNull { it.slug == c.freeCountry } ?: none, { it.name }, 220) { S.cfg = S.cfg.copy(channels = c.copy(freeCountry = it.slug)) }
                Field("Own playlist (optional)", c.ownPlaylistUrl, "https://…/playlist.m3u", 300) { S.cfg = S.cfg.copy(channels = S.cfg.channels.copy(ownPlaylistUrl = it)) }
                Field("Guide link (optional)", c.ownGuideUrl, "https://…/guide.xml", 220) { S.cfg = S.cfg.copy(channels = S.cfg.channels.copy(ownGuideUrl = it)) }
            }
            T("Typing links is easier here than with a remote.", 12, C.dim)
        }
        if (tv == null) T("No TV connected", 14, C.amber)
    }
}

private suspend fun sendToTv() {
    S.busy = "Sending…"; S.error = ""
    val r = runCatching { withContext(Dispatchers.IO) {
        S.selected.forEach { tv ->
            tv.ensureTcpip()
            val cfg = S.cfg.copy(finishOnTv = true)
            tv.sh("am start -n $PKG/.setup.ApplyActivity --es config ${cfg.encode()}")
            tv.app = tv.app?.copy(setupDone = false) // wait for this setup, not an earlier one
            tv.lines = listOf("✓ SimpleTV ${tv.app?.version ?: ""} on the TV · your settings kept", "✓ Debugging access given to SimpleTV for this setup",
                "✓ Choices sent: " + listOf("Light", "Bare minimum", "Fine-tune on the TV")[S.cfg.preset.ordinal] + (if (cfg.channels.freeCountry.isNotBlank()) " · free channels for ${FreeTv.displayName(cfg.channels.freeCountry)}" else ""))
        }
    } }
    S.busy = ""
    if (r.isFailure) { S.error = "Couldn't send to the TV: ${r.exceptionOrNull()?.message}"; return }
    S.step = 3
}

// ---------- 13. Quick option: finish on the TV ----------
@Composable
fun FinishOnTvScreen() {
    LaunchedEffect(Unit) {
        while (S.selected.any { it.app?.setupDone != true }) {
            kotlinx.coroutines.delay(3000)
            withContext(Dispatchers.IO) { S.selected.forEach { it.refreshApp() } }
        }
    }
    Page("Finish on the TV", "The TV now shows SimpleTV's setup with your choices filled in. Check them with the remote and press Turn off & finish.", footer = {
        Spacer(Modifier.weight(1f)); Btn("Back") { S.step = 2 }; Btn("Close", primary = true) { kotlin.system.exitProcess(0) }
    }) {
        S.selected.forEach { tv ->
            Card {
                if (S.selected.size > 1) T(tv.name, 15, weight = FontWeight.SemiBold)
                tv.lines.forEach { T(it, 15, C.soft) }
                if (tv.app?.setupDone == true) T("✓ All set on the TV", 15, C.green) else T("• Waiting for you on the TV: Found on your TV → What to turn off", 15, C.amber)
            }
        }
        T("Keep this window open until the TV says \"All set\". The installer shows the result here when it's done.", 14, C.muted)
    }
}

@Suppress("unused") private val unusedShapes = listOf(CircleShape)
@Suppress("unused") @Composable private fun unusedCol() = Column(Modifier.heightIn(1.dp)) {}
