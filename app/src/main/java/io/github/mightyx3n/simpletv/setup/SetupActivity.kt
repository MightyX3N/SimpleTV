package io.github.mightyx3n.simpletv.setup

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import io.github.mightyx3n.simpletv.R
import io.github.mightyx3n.simpletv.adb.SelfAdb
import io.github.mightyx3n.simpletv.core.ChannelSetup
import io.github.mightyx3n.simpletv.core.Debloat
import io.github.mightyx3n.simpletv.core.FreeTv
import io.github.mightyx3n.simpletv.core.Inventory
import io.github.mightyx3n.simpletv.core.M3u
import io.github.mightyx3n.simpletv.core.MakerScreen
import io.github.mightyx3n.simpletv.core.Preset
import io.github.mightyx3n.simpletv.core.SetupConfig
import io.github.mightyx3n.simpletv.data.Prefs
import io.github.mightyx3n.simpletv.data.ProblemLog
import io.github.mightyx3n.simpletv.home.HomeActivity
import io.github.mightyx3n.simpletv.iptv.Iptv
import io.github.mightyx3n.simpletv.iptv.UsbPlaylists
import io.github.mightyx3n.simpletv.ui.Row
import io.github.mightyx3n.simpletv.ui.TickBox
import io.github.mightyx3n.simpletv.ui.col
import io.github.mightyx3n.simpletv.ui.dp
import io.github.mightyx3n.simpletv.ui.hbox
import io.github.mightyx3n.simpletv.ui.label
import io.github.mightyx3n.simpletv.ui.lp
import io.github.mightyx3n.simpletv.ui.pill
import io.github.mightyx3n.simpletv.ui.text
import io.github.mightyx3n.simpletv.ui.vbox
import java.util.Locale
import kotlin.concurrent.thread

/** Setup on the TV itself, with the remote (mockups "Setup on the TV" 1-5). */
class SetupActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var stepsCol: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var subView: TextView
    private lateinit var content: LinearLayout
    private lateinit var buttons: LinearLayout
    private var step = 1
    private val stepNames = listOf("Access", "Found on your TV", "TV channels", "What to turn off", "Finish")

    private var connected: Boolean? = null
    private var withoutAccess = false
    private var inventory: Inventory? = null
    private var screens: List<MakerScreen> = emptyList()
    private var shown = HashSet<String>()
    private var cfg = SetupConfig()
    private var channelChoice = 0 // 0 free, 1 own, 2 none
    private var country = ""
    private var countryCount: Int? = null
    private var ownUrl = ""
    private var ownGuide = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.of(this)
        prefs.setupOpened = true
        country = InventoryCollector.countrySlug()
        // Redo: start from the previous setup's choices and the channel sources already on the TV
        runCatching { SetupConfig.fromJson(prefs.setupConfig) }.getOrNull()?.let { cfg = it }
        val own = prefs.sources.firstOrNull { it.kind == "own" }
        val free = prefs.sources.firstOrNull { it.kind == "free" }
        if (own != null) { channelChoice = 1; ownUrl = own.playlistUrl; ownGuide = own.guideUrl }
        else if (free != null) { channelChoice = 0; country = free.country.ifEmpty { country } }
        else if (prefs.setupConfig.isNotBlank()) channelChoice = 2
        intent.getStringExtra("config")?.let { b64 ->
            // Sent by the desktop installer ("Send to the TV and finish there"): choices come filled in.
            runCatching { SetupConfig.decode(b64) }.getOrNull()?.let { c ->
                cfg = c
                country = c.channels.freeCountry.ifEmpty { country }
                channelChoice = when { c.channels.ownPlaylistUrl.isNotBlank() -> 1; c.channels.freeCountry.isNotBlank() -> 0; else -> 2 }
                ownUrl = c.channels.ownPlaylistUrl; ownGuide = c.channels.ownGuideUrl
            }
        }
        val root = hbox().apply {
            gravity = Gravity.TOP
            setPadding(dp(48), dp(40), dp(48), dp(40))
            setBackgroundColor(col(R.color.bg))
        }
        val left = vbox(5)
        left.addView(text("SimpleTV setup", 12f, R.color.text_dim))
        left.addView(text("Set up this TV", 22f, bold = true), lp().apply { bottomMargin = dp(18) })
        stepsCol = vbox(5)
        left.addView(stepsCol)
        left.addView(View(this), lp(1, 0, 1f))
        left.addView(text("Runs on the TV itself. Redo it anytime from Settings › About.", 10f, R.color.text_dim, lines = 3))
        root.addView(left, LinearLayout.LayoutParams(dp(200), -1).apply { marginEnd = dp(40) })
        val right = vbox(14)
        titleView = text("", 22f, bold = true)
        subView = text("", 12f, R.color.text_muted, lines = 3)
        right.addView(vbox(5).apply { addView(titleView); addView(subView) })
        content = vbox(8).apply { setPadding(dp(14), dp(6), dp(14), dp(8)) }
        right.addView(ScrollView(this).apply { addView(content); clipToPadding = false }, lp(-1, 0, 1f))
        buttons = hbox(8).apply { gravity = Gravity.END }
        right.addView(buttons, lp())
        root.addView(right, lp(0, -1, 1f))
        setContentView(root)
        io.github.mightyx3n.simpletv.ui.FocusRoom.install(this)
        go(1)
    }

    private fun drawSteps() {
        stepsCol.removeAllViews()
        stepNames.forEachIndexed { i, t ->
            val n = i + 1
            val row = hbox(10).apply { minimumHeight = dp(32); setPadding(dp(10), 0, dp(10), 0) }
            val circle = TextView(this).apply {
                gravity = Gravity.CENTER; textSize = 11f
                text = if (n < step) "✓" else n.toString()
                setTextColor(col(if (n <= step) R.color.focus_text else R.color.text_dim))
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    when {
                        n < step -> setColor(col(R.color.green))
                        n == step -> setColor(col(R.color.text))
                        else -> setStroke(dp(1), 0xFF5A606A.toInt())
                    }
                }
            }
            row.addView(circle, LinearLayout.LayoutParams(dp(20), dp(20)))
            row.addView(text(t, 13f, if (n == step) R.color.text else if (n < step) R.color.text_muted else R.color.text_dim, bold = n == step))
            if (n == step) row.background = ContextCompat.getDrawable(this, R.drawable.bg_surface)
            stepsCol.addView(row, lp())
        }
    }

    private fun setButtons(vararg b: Pair<String, () -> Unit>, focusLast: Boolean = true) {
        buttons.removeAllViews()
        b.forEach { (t, f) -> buttons.addView(pill(t) { f() }, LinearLayout.LayoutParams(-2, dp(36))) }
        if (focusLast) buttons.getChildAt(buttons.childCount - 1)?.requestFocus()
    }

    private fun go(n: Int) {
        step = n
        drawSteps()
        content.removeAllViews()
        when (n) {
            1 -> access()
            2 -> found()
            3 -> channels()
            4 -> turnOff()
            5 -> finishStep()
        }
    }

    private fun card(dashed: Boolean = false) = vbox(8).apply {
        background = ContextCompat.getDrawable(this@SetupActivity, if (dashed) R.drawable.bg_dashed else R.drawable.bg_card)
        setPadding(dp(16), dp(14), dp(16), dp(14))
    }

    // ---------- 1. Access ----------
    private fun access() {
        titleView.text = "Access"
        subView.text = "SimpleTV needs debugging access once, to turn off the apps you choose."
        val status = card()
        content.addView(status, lp())
        val done = card()
        content.addView(done, lp())
        val help = card(dashed = true)
        content.addView(help, lp())
        help.addView(text("If it can't connect on a TV", 12f, R.color.amber, bold = true))
        help.addView(text("Use the desktop installer from the SimpleTV releases on GitHub; it does the same work over the network. Or continue without turning apps off: home screen, inputs, apps and TV channels still work.", 11f, R.color.text_muted, lines = 6))

        fun render() {
            status.removeAllViews(); done.removeAllViews()
            val dbg = SelfAdb.debuggingEnabled(this); val dev = SelfAdb.developerOptionsOn(this) || dbg // USB debugging only exists inside developer options
            val head = hbox(8)
            head.addView(View(this).apply {
                background = ContextCompat.getDrawable(this@SetupActivity, if (connected == true) R.drawable.dot_green else R.drawable.dot_empty)
            }, LinearLayout.LayoutParams(dp(9), dp(9)))
            head.addView(text(when (connected) { true -> "Connected to this TV"; false -> "Couldn't connect"; null -> "Connecting to this TV…" }, 15f, bold = true))
            status.addView(head)
            status.addView(text(when (connected) {
                true -> "SimpleTV used the TV's own debugging to get the access it needs to turn apps off. You pressed Allow on the TV's \"Allow debugging?\" popup."
                false -> if (!dev || !dbg) "Turn on USB debugging first: Settings › Device preferences › About › press Build 7 times, then Developer options › USB debugging." else "Debugging is on, but this TV doesn't let apps connect to it. Use the desktop installer, or continue without."
                null -> "On the TV's \"Allow USB debugging?\" popup: tick Always allow from this computer, then press Allow."
            }, 11f, R.color.text_muted, lines = 5))
            done.addView(text("Already done", 13f, bold = true))
            done.addView(text((if (dev) "✓" else "–") + " Developer options turned on", 11f, if (dev) R.color.text else R.color.text_dim))
            done.addView(text((if (dbg) "✓" else "–") + " USB debugging turned on" + if (connected == true) " (works over the network on this TV)" else "", 11f, if (dbg) R.color.text else R.color.text_dim))
            done.addView(text((if (connected == true) "✓" else "–") + " SimpleTV set as the home app", 11f, if (connected == true) R.color.text else R.color.text_dim))
            when (connected) {
                true -> if (prefs.setupDone || prefs.disabledPackages.isNotEmpty())
                    // Set up before: offer putting the TV back the way it was (asks first, in Settings › About)
                    setButtons("Undo setup" to { startActivity(Intent(this, io.github.mightyx3n.simpletv.settings.SettingsActivity::class.java).putExtra("section", "about").putExtra("confirmUndo", true)) },
                        "Continue without" to { withoutAccess = true; go(2) }, "Next" to { withoutAccess = false; go(2) })
                else setButtons("Continue without" to { withoutAccess = true; go(2) }, "Next" to { withoutAccess = false; go(2) })
                false -> setButtons("Open developer options" to { runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }.onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) } },
                    "Continue without" to { withoutAccess = true; go(2) }, "Try again" to { connected = null; render(); tryConnect(::render) })
                null -> setButtons("Continue without" to { withoutAccess = true; go(2) })
            }
        }
        render()
        if (connected == null) tryConnect(::render)
    }

    private fun tryConnect(after: () -> Unit) {
        thread {
            val ok = SelfAdb.use(this) { k ->
                // Make SimpleTV the home app straight away, so the TV starts into it from now on.
                k.shell("cmd package set-home-activity ${ComponentName(this, HomeActivity::class.java).flattenToShortString()}")
                true
            } ?: false
            runOnUiThread { if (step == 1) { connected = ok; after() } else connected = ok }
        }
    }

    // ---------- 2. Found on your TV ----------
    private fun found() {
        val maker = Debloat.makerName(android.os.Build.MANUFACTURER)
        titleView.text = "Found on your TV"
        subView.text = "$maker's own settings screens. They're always kept. OK ticks a screen to show it in SimpleTV's Settings."
        setButtons("Back" to { go(1) }, "Next" to { go(3) }, focusLast = false)
        val loading = text("Looking through the TV…", 12f, R.color.text_muted)
        content.addView(loading)
        thread {
            val inv = inventory ?: InventoryCollector.collect(this).also { inventory = it }
            val s = Debloat.findMakerScreens(inv)
            runOnUiThread {
                if (step != 2) return@runOnUiThread
                if (screens.isEmpty()) {
                    screens = s
                    shown.clear()
                    shown += if (cfg.shownMakerScreens.isNotEmpty()) cfg.shownMakerScreens.toSet() else s.filter { it.recognised }.map { it.component }
                }
                content.removeAllViews()
                content.addView(label("TICKED = SHOWN IN SIMPLETV SETTINGS · ALL ARE KEPT"))
                if (screens.isEmpty()) content.addView(text("No extra settings screens found on this TV. That's fine: SimpleTV opens Android's own settings.", 12f, R.color.text_muted, lines = 3))
                screens.forEachIndexed { i, sc ->
                    val line = hbox(8)
                    val r = Row(this, sc.title, sc.subtitle)
                    val tick = TickBox(this, sc.component in shown)
                    r.addView(tick, 0, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(12) })
                    if (!sc.recognised) { r.subtitleView?.setTextColor(col(R.color.amber)); r.background = ContextCompat.getDrawable(this, R.drawable.bg_row_dashed) }
                    r.setOnClickListener {
                        if (sc.component in shown) shown -= sc.component else shown += sc.component
                        tick.on = sc.component in shown
                    }
                    line.addView(r, lp(0, -2, 1f))
                    line.addView(pill("Right · open it") { runCatching { startActivity(Intent().setComponent(ComponentName(sc.pkg, sc.cls))) }.onFailure { Toast.makeText(this, "This screen can't be opened directly", Toast.LENGTH_SHORT).show() } }, LinearLayout.LayoutParams(-2, dp(36)))
                    content.addView(line, lp())
                    if (i == 0) r.requestFocus()
                }
                if (screens.isEmpty()) buttons.getChildAt(1)?.requestFocus()
            }
        }
    }

    // ---------- 3. TV channels ----------
    private fun channels() {
        titleView.text = "TV channels"
        subView.text = "Watch TV over the internet with a channel list and guide. Channel lists load from their links, never copied."
        setButtons("Back" to { go(2) }, "Next" to { go(if (withoutAccess) 5 else 4) }, focusLast = false)
        val countryName = FreeTv.displayName(country)
        val opts = listOf(
            Triple("Free channels for your country", "Free-to-air channels from the Free-TV list on GitHub. No account needed.", 0),
            Triple("My own playlist", "The M3U link from your provider. Works together with the free channels.", 1),
            Triple("No TV channels", "The TV channels tile stays hidden.", 2),
        )
        // Android's focus search prefers the full-width row below over the smaller buttons under a row,
        // so the buttons are linked with the standard next-focus ids (no custom key handling).
        var lastExtra: View? = null
        opts.forEach { (t, s, idx) ->
            val box = vbox(8)
            val r = Row(this, (if (channelChoice == idx) "◉  " else "○  ") + t, s).apply { id = View.generateViewId() }
            lastExtra?.let { e -> r.nextFocusUpId = e.id; e.nextFocusDownId = r.id; lastExtra = null }
            r.setOnClickListener { channelChoice = idx; go(3) }
            box.addView(r, lp())
            if (idx == 0 && channelChoice == 0) {
                val extra = hbox(10).apply { setPadding(dp(20), 0, 0, 0) }
                val cp = pill("$countryName${if (country == InventoryCollector.countrySlug()) " (from the TV)" else ""} ›") { pickCountry() }.apply { id = View.generateViewId() }
                extra.addView(cp, LinearLayout.LayoutParams(-2, dp(34)))
                r.nextFocusDownId = cp.id; cp.nextFocusUpId = r.id; lastExtra = cp
                if (countryCount == -1) countryCount = null // couldn't load last time: try again
                val info = text(countryCount?.let { "$it channels · guide for $countryName only" } ?: "Counting channels…", 11f, R.color.text_muted)
                extra.addView(info)
                box.addView(extra, lp())
                if (countryCount == null) thread {
                    val n = runCatching { M3u.parse(Iptv.fetchText(FreeTv.countryFor(country).playlistUrl)).channels.size }.getOrNull()
                    runOnUiThread { countryCount = n ?: -1; if (step == 3) info.text = if (n != null) "$n channels · guide for $countryName only" else "Couldn't load the list for $countryName" }
                }
            }
            if (idx == 1 && channelChoice == 1) {
                val extra = hbox(10).apply { setPadding(dp(20), 0, 0, 0) }
                // Mockup: "Type the playlist link" · "From USB" · "or send it from the desktop installer"
                val shown = when { ownUrl.isBlank() -> "Type the playlist link"; ownUrl.startsWith("file://") -> "From USB: " + ownUrl.substringAfterLast('/'); else -> shortLink(ownUrl) }
                val p1 = pill(shown) { ask("Playlist link (.m3u)", ownUrl.takeUnless { it.startsWith("file://") } ?: "") { if (it != ownUrl) ownGuide = ""; ownUrl = it; go(3) } }.apply { id = View.generateViewId() }
                val p2 = pill("From USB") { UsbPlaylists.pick(this) { url, _ -> ownUrl = url; ownGuide = ""; go(3) } }.apply { id = View.generateViewId() }
                extra.addView(p1, LinearLayout.LayoutParams(-2, dp(34)))
                extra.addView(p2, LinearLayout.LayoutParams(-2, dp(34)))
                r.nextFocusDownId = p1.id; p1.nextFocusUpId = r.id; p2.nextFocusUpId = r.id; lastExtra = p1
                extra.addView(text("or send it from the desktop installer", 10f, R.color.text_dim, lines = 2), lp(0, -2, 1f))
                box.addView(extra, lp())
            }
            content.addView(box, lp())
            if (idx == channelChoice) r.requestFocus()
        }
    }

    private fun ask(title: String, initial: String, onOk: (String) -> Unit) {
        val e = EditText(this).apply { setText(initial); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; setSingleLine() }
        AlertDialog.Builder(this).setTitle(title).setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) })
            .setPositiveButton("OK") { _, _ -> onOk(e.text.toString().trim()) }.setNegativeButton("Cancel", null).show()
    }

    private fun pickCountry() {
        thread {
            val list = Iptv.countries(this)
            runOnUiThread {
                if (list.isEmpty()) { Toast.makeText(this, "Couldn't load the country list", Toast.LENGTH_LONG).show(); return@runOnUiThread }
                AlertDialog.Builder(this).setTitle("Free channels for").setItems(list.map { it.name }.toTypedArray()) { _, w ->
                    country = list[w].slug; countryCount = null; go(3)
                }.show().listView.setSelection(list.indexOfFirst { it.slug == country }.coerceAtLeast(0)) // opens on the current country
            }
        }
    }

    // ---------- 4. What to turn off ----------
    private var selected: MutableSet<String>? = null

    private fun turnOff() {
        titleView.text = "What to turn off"
        subView.text = "Apps are turned off, not deleted, so everything can be switched back."
        setButtons("Back" to { go(3) }, "Turn off & finish" to { go(5) }, focusLast = false)
        val inv = inventory ?: InventoryCollector.collect(this).also { inventory = it }
        val sel = selected ?: cfg.categoriesToTurnOff().toMutableSet().also { selected = it }
        val maker = Debloat.makerName(inv.manufacturer)
        val keptScreens = screens // every maker settings screen is kept, shown or not
        val counts = Debloat.categories.associate { it.id to Debloat.packagesFor(it.id, inv, keptScreens).size }

        val presets = hbox(6)
        presets.addView(text("Preset", 11f, R.color.text_muted).apply { setPadding(0, 0, dp(6), 0) })
        listOf(Preset.LIGHT to "Light", Preset.BARE_MINIMUM to "Bare minimum", Preset.CUSTOM to "Custom", null to "Nothing").forEach { (p, name) ->
            presets.addView(pill(name) {
                focusPreset = name
                if (p == null) { cfg = cfg.copy(preset = Preset.CUSTOM, turnOff = emptySet()); selected = mutableSetOf() } // turns everything back on
                else {
                    cfg = cfg.copy(preset = p)
                    if (p != Preset.CUSTOM) selected = cfg.categoriesToTurnOff().toMutableSet()
                }
                go(4)
            }.apply {
                isSelected = if (p == null) cfg.preset == Preset.CUSTOM && sel.isEmpty() else cfg.preset == p && (p != Preset.CUSTOM || sel.isNotEmpty())
                if (focusPreset == name) presetToFocus = this
            },
                LinearLayout.LayoutParams(-2, dp(32)))
        }
        val total = Debloat.plan(inv, SetupConfig(Preset.CUSTOM, sel), keptScreens, "x").disable.size
        presets.addView(View(this), lp(0, 1, 1f))
        presets.addView(text("$total apps · nothing deleted · undo anytime", 10f, R.color.text_dim))
        content.addView(presets, lp())

        val cols = hbox(12).apply { gravity = Gravity.TOP }
        val leftCol = vbox(4); val rightCol = vbox(4)
        leftCol.addView(label("TURN OFF"))
        rightCol.addView(label("KEEP (YOUR CHOICE)"))
        var first: View? = null
        Debloat.categories.forEach { c ->
            val n = counts[c.id] ?: 0
            if (n == 0) return@forEach
            val title = when (c.id) { "maker" -> "$maker apps & promotions"; "streaming" -> "Streaming apps ($n found)"; else -> c.title }
            val off = Debloat.packagesFor(c.id, inv, keptScreens).count { it.name in inv.turnedOff }
            val r = Row(this, title, c.subtitle + if (off > 0) " · $off off now" else "")
            r.addView(TickBox(this, c.id in sel), 0, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(12) })
            if (focusRow == c.id) rowToFocus = r
            r.setOnClickListener {
                focusRow = c.id
                if (c.id in sel) sel -= c.id else sel += c.id
                cfg = cfg.copy(preset = Preset.CUSTOM, turnOff = sel.toSet())
                go(4)
            }
            (if (c.keepGroup) rightCol else leftCol).addView(r, lp())
            if (first == null) first = r
        }
        rightCol.addView(label("ALWAYS KEPT").apply { setPadding(0, dp(10), 0, dp(2)) })
        listOf("TV inputs & Live TV service" to "HDMI and antenna need it", "Settings, keyboard, remote & CEC" to "The TV must stay fixable",
            "$maker settings screens (${screens.size})" to "Everything found in step 2").forEach { (t, s) ->
            rightCol.addView(hbox(12).apply {
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = ContextCompat.getDrawable(this@SetupActivity, R.drawable.bg_card)
                addView(android.widget.ImageView(this@SetupActivity).apply { setImageResource(R.drawable.ic_lock); imageTintList = android.content.res.ColorStateList.valueOf(col(R.color.text_dim)) }, LinearLayout.LayoutParams(dp(15), dp(15)))
                addView(vbox(2).apply { addView(text(t, 12f, R.color.text, bold = true)); addView(text(s, 10f, R.color.text_dim)) })
            }, lp())
        }
        cols.addView(leftCol, lp(0, -2, 1f)); cols.addView(rightCol, lp(0, -2, 1f))
        content.addView(cols, lp())
        // After picking a preset, focus stays on it; otherwise the first row
        (presetToFocus ?: rowToFocus ?: first)?.requestFocus()
        focusPreset = null; presetToFocus = null; focusRow = null; rowToFocus = null
    }
    private var focusRow: String? = null
    private var rowToFocus: View? = null
    private var focusPreset: String? = null
    private var presetToFocus: View? = null

    // ---------- 5. Finish ----------
    private fun finishStep() {
        titleView.text = "Setting up…"
        subView.text = "This takes a moment."
        buttons.removeAllViews()
        val box = card()
        content.addView(box, lp())
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { progressDrawable = ContextCompat.getDrawable(this@SetupActivity, R.drawable.progress_bar); max = 100 }
        box.addView(bar, lp(-1, dp(5)))
        val lines = vbox(6)
        box.addView(lines)
        val startTime = System.currentTimeMillis()
        val channelsCfg = when (channelChoice) {
            0 -> ChannelSetup(freeCountry = country)
            1 -> ChannelSetup(ownPlaylistUrl = ownUrl, ownGuideUrl = ownGuide)
            else -> ChannelSetup()
        }
        val finalCfg = cfg.copy(channels = channelsCfg, shownMakerScreens = shown.toList(), turnOff = selected ?: cfg.turnOff,
            preset = if (selected != null && selected != cfg.categoriesToTurnOff()) Preset.CUSTOM else cfg.preset)
        thread {
            fun say(s: String, p: Int) = runOnUiThread { lines.addView(text(s, 12f)); bar.progress = p }
            val inv = inventory ?: InventoryCollector.collect(this)
            var disabled = emptyList<String>()
            // Choices are saved first, so channels and settings are kept even if turning apps off is interrupted
            SetupApply.saveChoices(this, finalCfg, screens)
            ProblemLog.add("Setup started on ${InventoryCollector.deviceName()} (Android ${android.os.Build.VERSION.RELEASE}) · ${finalCfg.categoriesToTurnOff().sorted()}")
            if (!withoutAccess) {
                val plan = Debloat.plan(inv, finalCfg.copy(preset = Preset.CUSTOM, turnOff = finalCfg.categoriesToTurnOff()), screens, ComponentName(this, HomeActivity::class.java).flattenToShortString())
                val total = plan.commands.size
                val progress = runOnUiThreadAndGet { text("Connecting…", 11f, R.color.text_muted).also { lines.addView(it) } }
                val res = SelfAdb.use(this) { k ->
                    plan.commands.mapIndexed { i, cmd ->
                        val what = when {
                            cmd.startsWith("pm disable-user") -> "Turning off " + cmd.substringAfterLast(' ')
                            cmd.startsWith("pm enable ") -> "Turning back on " + cmd.substringAfterLast(' ')
                            else -> "Setting up SimpleTV"
                        }
                        runOnUiThread { progress.text = "$what (${i + 1} of $total)…"; bar.progress = 5 + 30 * i / total }
                        val r = SelfAdb.run(k, listOf(cmd)).first()
                        if (r.second != 0 || r.third.contains("Exception")) ProblemLog.add("Setup command failed (${r.second}): $cmd · ${r.third.trim().take(200)}")
                        r
                    }
                }
                runOnUiThread { lines.removeView(progress) }
                if (res == null) {
                    say("Couldn't connect to turn apps off. Nothing was changed.", 40)
                    disabled = inv.turnedOff
                } else {
                    val ok = res.filter { it.second == 0 && !it.third.contains("Exception") }.map { it.first }
                    val newlyOff = ok.filter { it.startsWith("pm disable-user") }.map { it.substringAfterLast(' ') }
                    val backOn = ok.filter { it.startsWith("pm enable ") }.map { it.substringAfterLast(' ') }
                    disabled = (Debloat.offAfter(inv, plan, newlyOff) + inv.turnedOff.filter { it in plan.enable && it !in backOn }).distinct()
                    say(when {
                        newlyOff.isEmpty() && backOn.isEmpty() -> "✓ No changes · ${disabled.size} apps off"
                        else -> "✓ ${disabled.size} apps off" + (if (newlyOff.isNotEmpty()) " · ${newlyOff.size} turned off now" else "") +
                            (if (backOn.isNotEmpty()) " · ${backOn.size} turned back on" else "")
                    }, 40)
                }
            } else disabled = inv.turnedOff
            SetupApply.finish(this, disabled)
            say(if (shown.isEmpty()) "✓ No maker settings screens to add on this TV" else "✓ ${shown.size} ${Debloat.makerName(inv.manufacturer)} settings screens added to SimpleTV's Settings", 60)
            when (channelChoice) {
                0 -> say("✓ Free channels for ${FreeTv.displayName(country)} added · guide loading in the background", 80)
                1 -> say("✓ Your playlist added · guide loading in the background", 80)
                else -> say("✓ No TV channels", 80)
            }
            if (!withoutAccess) say("✓ SimpleTV is the home app", 90)
            val before = prefs.bootMsBeforeSetup
            say("✓ Start-up time measured: " + (if (before > 0) "%.0f s before".format(before / 1000.0) else "not measured yet") + " → shown after the next restart", 100)
            runOnUiThread {
                titleView.text = "All set"
                subView.text = "Your TV now starts straight into SimpleTV."
                box.addView(text("Took %.0f s".format((System.currentTimeMillis() - startTime) / 1000.0), 11f, R.color.text_dim), 0)
                content.addView(text("Debugging can stay on so SimpleTV can undo or redo this later, or you can turn it off in Developer options. Undo everything: Settings › About › Undo setup.", 11f, R.color.text_muted, lines = 4), lp())
                setButtons("Undo setup" to { startActivity(Intent(this, io.github.mightyx3n.simpletv.settings.SettingsActivity::class.java).putExtra("section", "about")) },
                    "Go to home screen" to { startActivity(Intent(this, HomeActivity::class.java).putExtra("skipSetup", true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)); finish() })
            }
        }
    }

    /** Runs [make] on the UI thread and waits for its result (for views made from a background thread). */
    private fun <T> runOnUiThreadAndGet(make: () -> T): T {
        val latch = java.util.concurrent.CountDownLatch(1); var out: T? = null
        runOnUiThread { out = make(); latch.countDown() }
        latch.await()
        @Suppress("UNCHECKED_CAST") return out as T
    }

    /** A long link shortened at the start ("…/path/playlist.m3u"), so the end that identifies it stays readable. */
    private fun shortLink(u: String) = u.removePrefix("https://").removePrefix("http://").let { if (it.length > 40) "…" + it.takeLast(39) else it }

    @Deprecated("Back moves one step back in setup")
    override fun onBackPressed() {
        if (step in 2..4) go(step - 1) else if (step == 1) super.onBackPressed()
    }

}

/** Saves setup choices on the TV. Used by setup on the TV and by the desktop installer through [ApplyActivity]. */
object SetupApply {
    /** Settings screens, channels and the choices themselves: saved before anything is turned off. */
    fun saveChoices(ctx: android.content.Context, cfg: SetupConfig, screens: List<MakerScreen>) {
        val p = Prefs.of(ctx)
        if (screens.isNotEmpty()) p.foundScreens = screens
        p.shownScreens = cfg.shownMakerScreens.toSet()
        p.setupConfig = cfg.toJson()
        if (cfg.channels.freeCountry.isNotBlank()) Iptv.addFree(ctx, cfg.channels.freeCountry)
        cfg.channels.ownPlaylistUrl.takeIf { it.isNotBlank() }?.let { u ->
            Iptv.addOwn(ctx, u, cfg.channels.ownGuideUrl, if (u.startsWith("file://")) "USB · " + u.substringAfterLast('/').substringBeforeLast('.') else "My playlist")
        }
        Iptv.refreshInBackground(ctx)
    }

    fun apply(ctx: android.content.Context, cfg: SetupConfig, screens: List<MakerScreen>, disabled: List<String>) {
        saveChoices(ctx, cfg, screens)
        finish(ctx, disabled)
    }

    /** What is off now, and setup done. */
    fun finish(ctx: android.content.Context, disabled: List<String>) {
        val p = Prefs.of(ctx)
        p.disabledPackages = disabled.distinct()
        p.setupDone = true
        ProblemLog.add("Setup finished · ${disabled.size} apps off")
    }
}

/**
 * Receives the result of a desktop installer setup:
 *   am start -n io.github.mightyx3n.simpletv/.setup.ApplyActivity --es config <b64> --es screens <b64> --es disabled <list>
 * Protected by android.permission.DUMP, so only the ADB shell can start it.
 */
class ApplyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra("undone", false)) {
            // The desktop installer's "Undo everything" turned the apps back on
            Prefs.of(this).apply { disabledPackages = emptyList(); setupDone = false }
            finish(); return
        }
        val cfg = intent.getStringExtra("config")?.let { runCatching { SetupConfig.decode(it) }.getOrNull() }
        if (cfg != null) {
            if (cfg.finishOnTv) {
                Prefs.of(this).setupDone = false // being set up again; the installer waits for "All set"
                startActivity(Intent(this, SetupActivity::class.java).putExtra("config", intent.getStringExtra("config")))
            } else {
                val inv = InventoryCollector.collect(this)
                val disabled = intent.getStringExtra("disabled").orEmpty().split(',').filter { it.isNotBlank() && it != "none" }
                SetupApply.apply(this, cfg, Debloat.findMakerScreens(inv), disabled) // the installer sends the full list of what is off
                startActivity(Intent(this, HomeActivity::class.java).putExtra("skipSetup", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            }
        }
        finish()
    }
}
