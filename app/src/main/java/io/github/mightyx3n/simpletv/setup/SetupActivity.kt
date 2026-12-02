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
    private lateinit var fixedTop: LinearLayout
    private lateinit var buttons: LinearLayout
    private var step = 1
    private val stepNames = listOf("Access", "Found on your TV", "TV channels", "What to turn off", "Finish")

    private var connected: Boolean? = null
    private var withoutAccess = false
    private var inventory: Inventory? = null
    private var screens: List<MakerScreen> = emptyList()
    private var shown = HashSet<String>()
    private var cfg = SetupConfig()
    private var channelChoice = 2 // 1 own playlist, 2 none
    private var ownUrl = ""
    private var ownGuide = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.of(this)
        prefs.setupOpened = true
        // Redo: start from the previous setup's choices and the channel sources already on the TV
        runCatching { SetupConfig.fromJson(prefs.setupConfig) }.getOrNull()?.let { cfg = it }
        val own = prefs.sources.firstOrNull { it.kind == "own" }
        if (own != null) { channelChoice = 1; ownUrl = own.playlistUrl; ownGuide = own.guideUrl }
        intent.getStringExtra("config")?.let { b64 ->
            // Sent by the desktop installer ("Send to the TV and finish there"): choices come filled in.
            runCatching { SetupConfig.decode(b64) }.getOrNull()?.let { c ->
                cfg = c
                sentPreset = c.preset
                channelChoice = if (c.channels.ownPlaylistUrl.isNotBlank()) 1 else 2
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
        fixedTop = vbox(0)
        right.addView(fixedTop, lp())
        content = vbox(8).apply { setPadding(dp(14), dp(6), dp(14), dp(8)) }
        // The list scrolls and shows a scrollbar whenever there is more than fits
        val scroll = ScrollView(this).apply {
            addView(content); clipToPadding = false
            isVerticalScrollBarEnabled = true; isScrollbarFadingEnabled = false
            scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
            scrollBarSize = dp(4)
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                verticalScrollbarTrackDrawable = android.graphics.drawable.GradientDrawable().apply { cornerRadius = dp(2).toFloat(); setColor(0xFF23262C.toInt()) }
                verticalScrollbarThumbDrawable = android.graphics.drawable.GradientDrawable().apply { cornerRadius = dp(2).toFloat(); setColor(0xFF5A606A.toInt()) }
            }
        }
        right.addView(scroll, lp(-1, 0, 1f))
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
        b.forEach { (t, f) -> buttons.addView(pill(t) { f() }.apply { id = View.generateViewId() }, LinearLayout.LayoutParams(-2, dp(36))) }
        if (focusLast) buttons.getChildAt(buttons.childCount - 1)?.requestFocus()
    }

    private fun go(n: Int) {
        step = n
        drawSteps()
        content.removeAllViews()
        fixedTop.removeAllViews()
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
                    line.addView(pill("Right · open it") { runCatching { startActivity(io.github.mightyx3n.simpletv.data.ScreenIntents.intent(this, sc.pkg, sc.cls)) }.onFailure { Toast.makeText(this, "This screen can't be opened directly", Toast.LENGTH_SHORT).show() } }, LinearLayout.LayoutParams(-2, dp(36)))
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
        val opts = listOf(
            Triple("My own playlist", "An M3U link from your provider, or a playlist file on USB.", 1),
            Triple("No TV channels", "The TV channels tile stays hidden. A playlist can be added later in Settings.", 2),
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

    // ---------- 4. What to turn off (mockup: SetupTurnOff) ----------
    /** Apps switched Off. Presets only set these switches. */
    private var offSel: MutableSet<String>? = null
    /** The preset chosen in the desktop installer's "Send to the TV" (CUSTOM there means "fine-tune on the TV"). */
    private var sentPreset: Preset? = null

    private fun turnOff() {
        titleView.text = "What to turn off"
        subView.text = "Each app is On or Off. Off means turned off, not deleted, so it can be switched back on anytime."
        setButtons("Back" to { go(3) }, "Apply & finish" to { go(5) }, focusLast = false)
        val inv = inventory ?: InventoryCollector.collect(this).also { inventory = it }
        val maker = Debloat.makerName(inv.manufacturer)
        val groups = Debloat.appGroups(inv, screens) // every maker settings screen is kept, shown or not
        val listed = groups.flatMap { it.apps }.map { it.pkg }
        // Redo: start from what is off on the TV now; first time: Light
        val off = offSel ?: (cfg.offApps?.toMutableSet()
            ?: when (sentPreset) {
                Preset.LIGHT -> Debloat.startOff(Debloat.Start.LIGHT, groups).toMutableSet()
                Preset.BARE_MINIMUM -> Debloat.startOff(Debloat.Start.BARE_MINIMUM, groups).toMutableSet()
                else -> if (inv.turnedOff.isNotEmpty()) inv.turnedOff.toMutableSet() else Debloat.startOff(Debloat.Start.LIGHT, groups).toMutableSet()
            }).also { offSel = it }

        // Above the list: presets and the count (they don't scroll away)
        val presets = hbox(5).apply { setPadding(dp(14), dp(10), dp(14), dp(4)) }
        presets.addView(text("Start from", 11f, R.color.text_muted).apply { setPadding(0, 0, dp(4), 0) })
        val pills = Debloat.Start.entries.associateWith { st ->
            pill(st.title) { applyStart(st) }.also {
                it.background = ContextCompat.getDrawable(this, R.drawable.bg_choice)
                it.textSize = 11f; it.minHeight = 0; it.minimumHeight = 0
                presets.addView(it, LinearLayout.LayoutParams(-2, dp(26)))
            }
        }
        presets.addView(View(this), lp(0, 1, 1f))
        val count = text("", 10f, R.color.text_dim)
        presets.addView(count)
        fixedTop.addView(presets, lp())

        val rows = HashMap<String, Row>()
        fun refreshState() {
            rows.forEach { (pkg, r) ->
                val on = pkg !in off
                r.setSwitch(on)
                r.valueView?.text = if (on) "On" else "Off"
                r.valueView?.setTextColor(android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                    intArrayOf(if (on) 0xFF1E9E55.toInt() else 0xFF3D434D.toInt(), if (on) col(R.color.green) else 0xFFA3A9B3.toInt())))
            }
            val nOff = listed.count { it in off }
            count.text = "$nOff apps off · ${listed.size - nOff} on · nothing deleted"
            val match = Debloat.matchingStart(off, groups)
            pills.forEach { (st, b) ->
                b.isSelected = st == match
                b.setTypeface(android.graphics.Typeface.DEFAULT, if (st == match) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                b.setTextColor(android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf(android.R.attr.state_selected), intArrayOf()),
                    intArrayOf(col(R.color.focus_text), col(R.color.text), 0xFFA3A9B3.toInt())))
            }
        }
        startApplier = { st ->
            off.clear(); off += Debloat.startOff(st, groups)
            refreshState()
        }

        var firstRow: View? = null; var lastRow: View? = null
        groups.forEach { g ->
            content.addView(hbox().apply {
                setPadding(0, dp(5), 0, 0)
                addView(label(g.title), lp(0, -2, 1f))
                if (g.note.isNotEmpty()) addView(text(g.note, 9f, R.color.text_dim))
            }, lp())
            g.apps.forEach { a ->
                val r = Row(this, a.label, a.note, value = "Off", switchOn = false)
                r.minimumHeight = dp(33)
                r.onOffStyle()
                r.titleView.textSize = 12f; r.titleView.setTypeface(r.titleView.typeface, android.graphics.Typeface.BOLD)
                r.subtitleView?.textSize = 9f
                r.valueView?.apply { textSize = 11f; setTypeface(typeface, android.graphics.Typeface.BOLD); gravity = Gravity.END; minWidth = dp(24) }
                (r.getChildAt(r.childCount - 1).layoutParams as LinearLayout.LayoutParams).apply { width = dp(32); height = dp(18); marginStart = dp(7) }
                r.setOnClickListener {
                    // The TV's own home apps switch together (its setup app turns Home back on otherwise)
                    val now = Debloat.toggled(off.toSet(), a.pkg, groups)
                    off.clear(); off += now
                    refreshState()
                }
                rows[a.pkg] = r
                content.addView(r, lp())
                if (firstRow == null) firstRow = r
                lastRow = r
            }
        }
        if (groups.isEmpty()) content.addView(text("Nothing on this TV needs turning off.", 12f, R.color.text_muted), lp())
        refreshState()

        // Below the list: what's never in it, next to the buttons
        buttons.addView(text("Not in the list: TV inputs, Settings, keyboard, remote and $maker's own screens. They always stay on.", 9.5f, R.color.text_dim, lines = 2).apply {
            gravity = Gravity.CENTER_VERTICAL
        }, 0, lp(0, -1, 1f).apply { marginEnd = dp(8) })
        // Down from the last app goes to "Apply & finish" (standard next-focus id, no key handling)
        lastRow?.nextFocusDownId = buttons.getChildAt(buttons.childCount - 1)?.id ?: View.NO_ID
        (firstRow ?: buttons.getChildAt(buttons.childCount - 1))?.requestFocus()
    }

    private var startApplier: ((Debloat.Start) -> Unit)? = null
    private fun applyStart(st: Debloat.Start) { startApplier?.invoke(st) }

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
            1 -> ChannelSetup(ownPlaylistUrl = ownUrl, ownGuideUrl = ownGuide)
            else -> ChannelSetup()
        }
        val inv0 = inventory ?: InventoryCollector.collect(this).also { inventory = it }
        val groups0 = Debloat.appGroups(inv0, screens)
        val offApps = offSel?.toList() ?: cfg.offApps ?: Debloat.startOff(if (sentPreset == Preset.BARE_MINIMUM) Debloat.Start.BARE_MINIMUM else Debloat.Start.LIGHT, groups0).toList()
        val finalCfg = cfg.copy(channels = channelsCfg, shownMakerScreens = shown.toList(), offApps = offApps)
        thread {
            fun say(s: String, p: Int) = runOnUiThread { lines.addView(text(s, 12f)); bar.progress = p }
            val inv = inventory ?: InventoryCollector.collect(this)
            var disabled = emptyList<String>()
            var homeRestored = false
            var late = emptyList<String>()
            // Choices are saved first, so channels and settings are kept even if turning apps off is interrupted
            SetupApply.saveChoices(this, finalCfg, screens)
            ProblemLog.add("Setup started on ${InventoryCollector.deviceName()} (Android ${android.os.Build.VERSION.RELEASE}) · ${offApps.size} apps off: ${offApps.sorted()}")
            if (!withoutAccess) {
                val plan = Debloat.plan(inv, finalCfg, screens, ComponentName(this, HomeActivity::class.java).flattenToShortString())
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
                    homeRestored = res.any { it.third.contains(Debloat.HOME_RESTORED) }
                    if (homeRestored) ProblemLog.add("Home still didn't open SimpleTV after turning the TV's own home apps off, so they were turned back on")
                    disabled = (Debloat.offAfter(inv, plan, newlyOff, homeRestored) + inv.turnedOff.filter { it in plan.enable && it !in backOn }).distinct()
                    late = plan.late
                    say(when {
                        newlyOff.isEmpty() && backOn.isEmpty() -> "✓ No changes · ${disabled.size} apps off"
                        else -> "✓ ${disabled.size} apps off" + (if (newlyOff.isNotEmpty()) " · ${newlyOff.size} turned off now" else "") +
                            (if (backOn.isNotEmpty()) " · ${backOn.size} turned back on" else "")
                    }, 40)
                }
            } else disabled = inv.turnedOff
            SetupApply.finish(this, disabled)
            // Last, once everything is saved: Android stops SimpleTV when this permission changes
            if (late.isNotEmpty()) thread { Thread.sleep(4000); SelfAdb.use(this) { k -> SelfAdb.run(k, late) } }
            say(if (shown.isEmpty()) "✓ No maker settings screens to add on this TV" else "✓ ${shown.size} ${Debloat.makerName(inv.manufacturer)} settings screens added to SimpleTV's Settings", 60)
            say(if (channelChoice == 1 && ownUrl.isNotBlank()) "✓ Your playlist added · guide loading in the background" else "✓ No TV channels", 80)
            if (!withoutAccess) say(if (homeRestored) "Home kept on the TV's own home screen: this TV didn't accept SimpleTV as Home" else "✓ SimpleTV is the home app", 90)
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
