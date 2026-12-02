package io.github.mightyx3n.simpletv.settings

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.format.DateUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import io.github.mightyx3n.simpletv.BuildConfig
import io.github.mightyx3n.simpletv.R
import io.github.mightyx3n.simpletv.adb.SelfAdb
import io.github.mightyx3n.simpletv.core.Debloat
import io.github.mightyx3n.simpletv.core.MakerScreen
import io.github.mightyx3n.simpletv.data.HomeItems
import io.github.mightyx3n.simpletv.data.InputItem
import io.github.mightyx3n.simpletv.data.Placement
import io.github.mightyx3n.simpletv.data.Prefs
import io.github.mightyx3n.simpletv.iptv.Iptv
import io.github.mightyx3n.simpletv.iptv.move
import io.github.mightyx3n.simpletv.setup.InventoryCollector
import io.github.mightyx3n.simpletv.setup.SetupActivity
import io.github.mightyx3n.simpletv.ui.Row
import io.github.mightyx3n.simpletv.ui.col
import io.github.mightyx3n.simpletv.ui.dp
import io.github.mightyx3n.simpletv.ui.hbox
import io.github.mightyx3n.simpletv.ui.label
import io.github.mightyx3n.simpletv.ui.lp
import io.github.mightyx3n.simpletv.ui.text
import io.github.mightyx3n.simpletv.ui.vbox
import io.github.mightyx3n.simpletv.update.Release
import io.github.mightyx3n.simpletv.update.Updater
import kotlin.concurrent.thread

/** Settings: menu on the left, the focused section on the right (mockups 3, 4, 5 and 14). */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var panel: LinearLayout
    private lateinit var panelScroll: ScrollView
    private lateinit var menu: LinearLayout
    private val menuButtons = LinkedHashMap<String, Button>()
    private var current = ""
    private var release: Release? = null
    private var releaseChecked = false
    private var releaseFailed = false

    @Deprecated("Back while moving an app puts it down where it is")
    override fun onBackPressed() {
        if (movingRow != null) { dropMove(); return }
        @Suppress("DEPRECATION") super.onBackPressed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.of(this)
        val root = hbox().apply {
            gravity = Gravity.TOP
            setPadding(dp(48), dp(40), dp(48), dp(40))
            setBackgroundColor(col(R.color.bg))
        }
        val left = vbox().apply { }
        left.addView(text("Settings", 22f, bold = true), lp().apply { bottomMargin = dp(10) })
        menu = vbox(4)
        val menuScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(menu) }
        left.addView(menuScroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(left, LinearLayout.LayoutParams(dp(240), ViewGroup.LayoutParams.MATCH_PARENT).apply { marginEnd = dp(36) })

        panel = vbox(6).apply { setPadding(dp(4), dp(4), dp(8), dp(24)) }
        panelScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = true; isFillViewport = true; addView(panel); clipToPadding = false }
        root.addView(panelScroll, lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        setContentView(root)
        io.github.mightyx3n.simpletv.ui.FocusRoom.install(this)
        buildMenu()
        (menuButtons[intent.getStringExtra("section") ?: "inputs"] ?: menuButtons.values.first()).requestFocus()
        if (intent.getBooleanExtra("confirmUndo", false)) confirmUndo()
    }

    override fun onResume() {
        super.onResume()
        if (current.isNotEmpty()) refresh()
    }

    private fun buildMenu() {
        menu.removeAllViews(); menuButtons.clear()
        fun item(key: String, title: String) {
            val b = Button(this, null, 0, R.style.Pill).apply {
                text = title
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                background = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.bg_menu)
                setTextColor(ContextCompat.getColorStateList(this@SettingsActivity, R.color.text_menu_sel))
                textSize = 13f
                minHeight = dp(29); minimumHeight = dp(29)
                setPadding(dp(14), 0, dp(14), 0)
                setOnFocusChangeListener { _, f -> if (f) showSection(key) }
                setOnClickListener { onMenuClick(key) }
            }
            b.id = View.generateViewId()
            menu.addView(b, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)))
            menuButtons[key] = b
        }
        item("inputs", "Inputs & start-up")
        item("apps", "Apps")
        item("channels", "TV channels")
        if (prefs.projectorScreens().isNotEmpty()) item("projector", "Projector: focus & keystone")
        item("picture", "Picture")
        item("sound", "Sound")
        item("network", "Network")
        item("remote", "Remote & HDMI-CEC")
        item("updates", "Updates")
        item("about", "About this TV")
        val all = Button(this, null, 0, R.style.Pill).apply {
            text = "All device settings"
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            textSize = 13f
            setPadding(dp(14), 0, dp(14), 0)
            setCompoundDrawablesRelative(null, null, null, null)
            setOnClickListener { open(Intent(Settings.ACTION_SETTINGS)) }
            setOnFocusChangeListener { _, f -> if (f) showSection("all") }
        }
        val allBox = FrameLayout(this).apply {
            addView(all, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34)))
            addView(text("Android ›", 11f, R.color.text_dim).apply { isFocusable = false }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(14) })
            setPadding(0, dp(6), 0, 0)
        }
        menu.addView(allBox, lp())
        menu.addView(text("Projector, Picture, Sound and Network open the device's own screens. Projector only shows on projectors.", 10f, R.color.text_dim, lines = 4).apply { setPadding(dp(4), dp(6), 0, 0) }, lp())
    }

    private fun onMenuClick(key: String) {
        // OK on a menu item moves into its section.
        panel.post { panel.getChildAt(0)?.let { firstFocusable(panel)?.requestFocus() } }
    }

    private fun firstFocusable(v: View): View? {
        if (v.isFocusable && v.visibility == View.VISIBLE && v !is LinearLayout || v is Row) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) firstFocusable(v.getChildAt(i))?.let { return it }
        return null
    }

    private var building = false

    private fun showSection(key: String) {
        // Removing the focused row moves focus to a menu button, whose listener would rebuild mid-build
        if (building) return
        building = true
        try { buildSection(key) } finally { building = false }
    }

    /** Left from the leftmost controls goes back to the open section's menu item (standard nextFocusLeftId). */
    private fun linkLeft() {
        val target = menuButtons[current]?.id ?: return
        val views = ArrayList<View>().also { panel.addFocusables(it, View.FOCUS_LEFT) }
        val loc = IntArray(2)
        val lefts = views.map { it.getLocationOnScreen(loc); loc[0] }
        val min = lefts.minOrNull() ?: return
        views.forEachIndexed { i, v -> if (lefts[i] - min < dp(40)) v.nextFocusLeftId = target }
        // Up from the top row / Down from the bottom row stay in the column instead of jumping into the menu
        views.firstOrNull()?.let { if (it.id == View.NO_ID) it.id = View.generateViewId(); it.nextFocusUpId = it.id }
        views.lastOrNull()?.let { if (it.id == View.NO_ID) it.id = View.generateViewId(); it.nextFocusDownId = it.id }
    }

    private fun buildSection(key: String) {
        panel.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() { panel.viewTreeObserver.removeOnGlobalLayoutListener(this); linkLeft() }
        })
        current = key
        menuButtons.forEach { (k, b) -> b.isSelected = k == key }
        panel.removeAllViews()
        panelScroll.scrollTo(0, 0)
        panel.addView(View(this), lp(1, dp(38)))
        when (key) {
            "inputs" -> inputsSection()
            "apps" -> appsSection()
            "channels" -> channelsSection()
            "projector" -> makerSection("projector", "PROJECTOR", null)
            "picture" -> makerSection("picture", "PICTURE", Intent(Settings.ACTION_DISPLAY_SETTINGS) to "Android picture & display settings")
            "sound" -> makerSection("sound", "SOUND", Intent(Settings.ACTION_SOUND_SETTINGS) to "Android sound settings")
            "network" -> makerSection(null, "NETWORK", Intent(Settings.ACTION_WIFI_SETTINGS) to "Network & internet")
            "remote" -> remoteSection()
            "updates" -> updatesSection()
            "about" -> aboutSection()
            "all" -> {
                panel.addView(label("ALL DEVICE SETTINGS"))
                panel.addView(text("Opens the TV's full Android settings, the same screen Google TV's own settings button opens.", 12f, R.color.text_muted, lines = 4))
            }
        }
    }

    /** Rebuilds the open section in place and keeps focus on the same row (focus stays in the menu if it was there). */
    private fun refresh(move: Int = 0) {
        val before = ArrayList<View>().also { panel.addFocusables(it, View.FOCUS_DOWN) }
        val idx = before.indexOf(currentFocus)
        val y = panelScroll.scrollY
        showSection(current)
        if (idx < 0) return
        panelScroll.scrollTo(0, y)
        panel.post {
            val now = ArrayList<View>().also { panel.addFocusables(it, View.FOCUS_DOWN) }
            (now.getOrNull(idx + move) ?: now.getOrNull(idx) ?: now.lastOrNull())?.requestFocus()
        }
    }

    private fun row(title: String, sub: String? = null, value: String? = null, switchOn: Boolean? = null, onClick: (Row) -> Unit): Row =
        Row(this, title, sub, value, switchOn).also { r -> r.setOnClickListener { onClick(r) }; panel.addView(r, lp()) }

    private fun choose(title: String, options: List<String>, checked: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(options.toTypedArray(), checked) { d, w -> onPick(w); d.dismiss(); refresh() }.show()
    }

    private fun open(i: Intent) {
        runCatching { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    // ---------- Inputs & start-up (mockup 3) ----------
    private fun inputsSection() {
        panel.addView(label("START-UP"))
        row("When the TV turns on", value = if (prefs.startup == "last") "Last used input ›" else "Show home screen ›") {
            choose("When the TV turns on", listOf("Show home screen", "Last used input"), if (prefs.startup == "last") 1 else 0) { prefs.startup = if (it == 1) "last" else "home" }
        }
        row("When a device turns the TV on", "Over HDMI-CEC, e.g. your box or a console", if (prefs.cecMode == "home") "Stay on home screen ›" else "Go to that input ›") {
            choose("When a device turns the TV on", listOf("Go to that input", "Stay on home screen"), if (prefs.cecMode == "home") 1 else 0) { prefs.cecMode = if (it == 1) "home" else "input" }
        }
        panel.addView(label("INPUTS").apply { setPadding(0, dp(16), 0, dp(2)) })
        // Pinned apps are managed under Apps (mockup); only real inputs and TV channels here
        val items = HomeItems.tvInputs(this) +
            (if (prefs.sources.isNotEmpty()) listOf(InputItem.Channels(prefs.sources.sumOf { it.channelCount })) else emptyList())
        if (items.isEmpty()) panel.addView(text("This TV doesn't report any inputs.", 12f, R.color.text_muted))
        items.forEach { item ->
            val custom = prefs.inputNames[item.key]?.takeIf { it.isNotBlank() }
            val hidden = item.key in prefs.hiddenInputs
            val value = listOfNotNull(if (item is InputItem.Channels) "IPTV" else null, custom ?: if (item is InputItem.Tv && !item.tuner) "Not named" else null, if (hidden) "Hidden" else if (custom == null) "Shown" else null).joinToString(" · ") + " ›"
            row(if (item is InputItem.Channels) "TV channels" else item.defaultName, value = value) {
                startActivity(Intent(this, EditInputActivity::class.java).putExtra("key", item.key).putExtra("defaultName", item.defaultName).putExtra("defaultIcon", item.defaultIcon))
            }
        }
    }

    // ---------- Apps (mockup 4) ----------
    private fun appsSection() {
        panel.addView(label("HOME SCREEN"))
        row("Show Apps tab", "Turn off for an inputs-only TV", switchOn = prefs.showAppsTab) { r -> prefs.showAppsTab = !prefs.showAppsTab; r.setSwitch(prefs.showAppsTab) }
        panel.addView(label("APPS · SHOW IN: APPS TAB, INPUTS OR HIDDEN · HOLD OK TO MOVE").apply { setPadding(0, dp(16), 0, dp(2)) })
        val apps = HomeItems.apps(this)
        apps.forEach { app ->
            val pl = prefs.placement(app.pkg)
            val r = Row(this, app.label, value = when (pl) { Placement.APPS -> "Apps tab ›"; Placement.INPUTS -> "Inputs ›"; Placement.HIDDEN -> "Hidden ›" })
            val icon = ImageView(this).apply {
                setImageDrawable(HomeItems.appIcon(this@SettingsActivity, app.pkg) ?: app.icon)
                background = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.bg_icon_box)
                setPadding(dp(3), dp(3), dp(3), dp(3))
            }
            r.addView(icon, 0, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(10) })
            if (pl == Placement.HIDDEN) r.titleView.setTextColor(ContextCompat.getColorStateList(this, R.color.text_secondary_sel))
            r.tag = app.pkg
            r.setOnClickListener {
                if (movingRow != null) { dropMove(); return@setOnClickListener }
                choose(app.label, listOf("Apps tab", "Inputs", "Hidden"), pl.ordinal) { prefs.setPlacement(app.pkg, Placement.entries[it]) }
            }
            r.setOnLongClickListener { if (movingRow == null) startMove(r); true }
            // Move mode: Android's normal focus moves up or down to the next app, and the app being moved takes its place
            r.setOnFocusChangeListener { _, has ->
                val m = movingRow ?: return@setOnFocusChangeListener
                if (!has || m === r) return@setOnFocusChangeListener
                val to = panel.indexOfChild(r)
                panel.removeView(m); panel.addView(m, to)
                m.requestFocus()
            }
            panel.addView(r, lp())
        }
        panel.addView(text("Only apps kept by the installer are listed · ${apps.size} apps", 10f, R.color.text_dim).apply { setPadding(0, dp(6), 0, 0) })
    }

    /** The app row being moved, or null. */
    private var movingRow: Row? = null

    private var locked: List<View> = emptyList()

    private fun startMove(r: Row) {
        movingRow = r
        locked = io.github.mightyx3n.simpletv.ui.lockFocus(window.decorView) { v -> v.tag is String && v.parent === panel }
        r.isActivated = true
        r.valueView?.text = "Moving · OK to put it here"
    }

    /** Saves the order the rows are in now. */
    private fun dropMove() {
        val r = movingRow ?: return
        movingRow = null
        io.github.mightyx3n.simpletv.ui.unlockFocus(locked); locked = emptyList()
        r.isActivated = false
        val shown = (0 until panel.childCount).mapNotNull { panel.getChildAt(it).tag as? String }
        val all = HomeItems.apps(this).map { it.pkg }
        prefs.appOrder = shown + all.filter { it !in shown }
        refresh()
    }

    // ---------- TV channels (mockup 14) ----------
    private fun channelsSection() {
        panel.addView(label("CHANNEL SOURCES (M3U)"))
        prefs.sources.forEach { s ->
            val short = if (s.playlistUrl.startsWith("file://")) "From USB · " + s.playlistUrl.substringAfterLast('/') else s.playlistUrl.replace(Regex("^https?://"), "").let { if (it.length > 40) it.take(14) + "…/" + it.substringAfterLast('/') else it }
            row(s.name, "$short · ${s.channelCount} channels", (if (s.updatedAt > 0) "Updated " + DateUtils.getRelativeTimeSpanString(s.updatedAt).toString().lowercase() else "Not loaded yet") + " ›") { sourceOptions(s) }
        }
        row("Add playlist", value = "Type URL · USB · from PC ›") { addPlaylist() }
        panel.addView(label("PROGRAM GUIDE (EPG)").apply { setPadding(0, dp(16), 0, dp(2)) })
        val own = prefs.sources.firstOrNull { it.kind == "own" }
        row("Guide source", "XMLTV, read from the playlist or set by hand", if (own != null && own.guideUrl.isNotBlank()) "Set by hand ›" else "From playlist ›") { guideSource() }
        val updated = if (prefs.guideUpdatedAt > 0) "Last updated " + DateUtils.formatDateTime(this, prefs.guideUpdatedAt, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE) else "Not loaded yet"
        row("Update guide", "$updated · 7 days ahead", "Every day at %02d:00 ›".format(prefs.guideHour)) {
            AlertDialog.Builder(this).setItems(arrayOf("Update now", "Change the time")) { _, w ->
                if (w == 0) refreshNow() else choose("Update the guide at", (0..23).map { "%02d:00".format(it) }, prefs.guideHour) { prefs.guideHour = it }
            }.show()
        }
        panel.addView(label("CHANNELS").apply { setPadding(0, dp(16), 0, dp(2)) })
        row("Order, favourites & hidden channels", value = "›") { channelOrder() }
        val broken = prefs.brokenChannels - prefs.hiddenChannels
        if (broken.isNotEmpty()) row("Hide channels that didn't play", "${broken.size} channels didn't play last time they were tried", "Hide ›") {
            prefs.hiddenChannels = prefs.hiddenChannels + broken
            Toast.makeText(this, "${broken.size} channels hidden. Show them again under Order, favourites & hidden channels.", Toast.LENGTH_LONG).show()
            refresh()
        }
    }

    private fun refreshNow() {
        Toast.makeText(this, "Updating channels and guide…", Toast.LENGTH_SHORT).show()
        Iptv.refreshInBackground(this) { runOnUiThread { Toast.makeText(this, "Channels and guide updated", Toast.LENGTH_SHORT).show(); if (current == "channels") refresh() } }
    }

    private fun sourceOptions(s: io.github.mightyx3n.simpletv.data.Source) {
        val opts = arrayOf("Update now", "Remove")
        AlertDialog.Builder(this).setTitle(s.name).setItems(opts) { _, w ->
            when (opts[w]) {
                "Update now" -> refreshNow()
                "Remove" -> { Iptv.removeSource(this, s.id); refresh() }
            }
        }.show()
    }

    private fun input(title: String, hint: String, initial: String = "", onOk: (String) -> Unit) {
        val e = EditText(this).apply { setText(initial); this.hint = hint; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; setSingleLine() }
        AlertDialog.Builder(this).setTitle(title).setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) })
            .setPositiveButton("OK") { _, _ -> onOk(e.text.toString().trim()) }.setNegativeButton("Cancel", null).show()
    }

    private fun addPlaylist() {
        AlertDialog.Builder(this).setTitle("Add playlist").setItems(arrayOf("Type the playlist link", "From USB", "Send it from the desktop installer")) { _, w ->
            when (w) {
                0 -> input("Playlist link (.m3u)", "https://…/playlist.m3u") { url ->
                    if (url.startsWith("http")) { Iptv.addOwn(this, url, ""); refreshNow(); refresh() }
                }
                1 -> io.github.mightyx3n.simpletv.iptv.UsbPlaylists.pick(this) { url, name -> Iptv.addOwn(this, url, "", name); refreshNow(); refresh() }
                2 -> AlertDialog.Builder(this).setMessage("In the desktop installer, connect this TV and type the playlist and guide links under TV channels. They are sent straight to this TV.").setPositiveButton("OK", null).show()
            }
        }.show()
    }

    private fun guideSource() {
        val own = prefs.sources.firstOrNull { it.kind == "own" }
        if (own == null) { AlertDialog.Builder(this).setMessage("Add a playlist first. Its guide link can then be set here.").setPositiveButton("OK", null).show(); return }
        input("Guide link (.xml or .xml.gz)", "Leave empty to read it from the playlist", own.guideUrl) { url ->
            prefs.sources = prefs.sources.map { if (it.id == own.id) it.copy(guideUrl = url) else it }
            refreshNow(); refresh()
        }
    }

    private fun channelOrder(focus: Int = 0) {
        val list = Iptv.channels(this, includeHidden = true)
        if (list.isEmpty()) { Toast.makeText(this, "No channels yet", Toast.LENGTH_SHORT).show(); return }
        val fav = prefs.favourites; val hid = prefs.hiddenChannels
        val broken = prefs.brokenChannels
        val names = list.map { c -> listOfNotNull(c.name, if (c.id in fav) "★" else null, if (c.id in hid) "(hidden)" else null, if (c.id in broken) "· didn't play" else null).joinToString(" ") }
        AlertDialog.Builder(this).setTitle("Channels").setItems(names.toTypedArray()) { _, w ->
            val c = list[w]
            AlertDialog.Builder(this).setTitle(c.name).setItems(arrayOf(if (c.id in prefs.favourites) "Remove from favourites" else "Add to favourites", if (c.id in prefs.hiddenChannels) "Show" else "Hide", "Move earlier", "Move later")) { _, o ->
                when (o) {
                    0 -> prefs.favourites = if (c.id in prefs.favourites) prefs.favourites - c.id else prefs.favourites + c.id
                    1 -> prefs.hiddenChannels = if (c.id in prefs.hiddenChannels) prefs.hiddenChannels - c.id else prefs.hiddenChannels + c.id
                    2 -> Iptv.move(this, c.id, true)
                    3 -> Iptv.move(this, c.id, false)
                }
                channelOrder((when (o) { 2 -> w - 1; 3 -> w + 1; else -> w }).coerceIn(0, list.size - 1)) // reopen on the same channel
            }.show()
        }.show().listView.setSelection(focus)
    }

    // ---------- Maker screens: projector / picture / sound / network ----------
    private fun makerSection(kind: String?, title: String, androidScreen: Pair<Intent, String>?) {
        panel.addView(label(title))
        val screens = if (kind == null) emptyList() else prefs.visibleScreens().filter { it.kind == kind }
        screens.forEach { s -> row(s.title, Debloat.makerName(android.os.Build.MANUFACTURER) + " · " + MakerScreen.kindTitle(s.kind), "Open ›") { openScreen(s) } }
        androidScreen?.let { (i, t) -> row(t, value = "Open ›") { open(i) } }
        if (screens.isEmpty() && androidScreen == null) panel.addView(text("Nothing found for this TV.", 12f, R.color.text_muted))
    }

    private fun openScreen(s: MakerScreen) = open(io.github.mightyx3n.simpletv.data.ScreenIntents.intent(this, s.pkg, s.cls))

    private fun remoteSection() {
        panel.addView(label("REMOTE & HDMI-CEC"))
        prefs.visibleScreens().filter { it.kind == "inputs" }.forEach { s -> row(s.title, "${Debloat.makerName(android.os.Build.MANUFACTURER)} · Inputs", "Open ›") { openScreen(s) } }
        row("Remotes & Bluetooth devices", value = "Open ›") { open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        row("HDMI-CEC and inputs", "Android TV keeps these under Device preferences › Inputs", "Open ›") {
            open(Intent("android.settings.HDMI_CEC_SETTINGS").takeIf { packageManager.resolveActivity(it, 0) != null } ?: Intent(Settings.ACTION_SETTINGS))
        }
    }

    // ---------- Updates (mockup 5) ----------
    private fun updatesSection() {
        panel.addView(label("SIMPLETV"))
        val card = vbox(7).apply { background = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.bg_surface); setPadding(dp(18), dp(16), dp(18), dp(16)) }
        panel.addView(card, lp())
        val r = release
        if (!releaseChecked) {
            card.addView(text("Checking GitHub for updates…", 14f, bold = true))
            card.addView(text("Current version ${Updater.current()}", 11f, R.color.text_muted))
            checkUpdate(false)
        } else if (r != null && Updater.isNewer(r.version)) {
            val head = hbox()
            head.addView(text("Update available", 16f, bold = true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            head.addView(text("${Updater.current()} → ${r.version}", 12f, R.color.text_muted))
            card.addView(head, lp())
            card.addView(text(r.notes.ifBlank { "No release notes" }.take(600), 11f, R.color.text_muted, lines = 8).apply { setLineSpacing(0f, 1.3f) })
            card.addView(text("Downloaded from the SimpleTV releases on GitHub · %.1f MB".format(r.apkSize / 1_048_576.0), 10f, R.color.text_dim))
            val viaAdb = SelfAdb.debuggingEnabled(this)
            row("Update now", if (viaAdb) "Installed through SimpleTV's debugging access" else "The TV asks you to confirm · press OK") { doUpdate(r) }.requestFocus()
        } else if (releaseFailed) {
            card.addView(text("Couldn't check for updates", 16f, bold = true))
            card.addView(text("Version ${Updater.current()} · GitHub couldn't be reached. Check the internet connection.", 11f, R.color.text_muted, lines = 2))
        } else {
            card.addView(text("SimpleTV is up to date", 16f, bold = true))
            card.addView(text("Version ${Updater.current()}" + (r?.let { " · newest on GitHub: ${it.version}" } ?: ""), 11f, R.color.text_muted))
        }
        val last = if (prefs.lastUpdateCheck > 0) "Last checked " + DateUtils.getRelativeTimeSpanString(prefs.lastUpdateCheck).toString().lowercase() else "Never checked"
        row("Check for updates", value = last) { checkUpdate(true) }
        row("Check automatically", value = if (prefs.autoCheck) "Once a day ›" else "Off ›") {
            choose("Check automatically", listOf("Once a day", "Off"), if (prefs.autoCheck) 0 else 1) { prefs.autoCheck = it == 0 }
        }
        row("Update channel", value = if (prefs.updateChannel == "beta") "Beta ›" else "Stable ›") {
            choose("Update channel", listOf("Stable", "Beta"), if (prefs.updateChannel == "beta") 1 else 0) { prefs.updateChannel = if (it == 1) "beta" else "stable"; releaseChecked = false }
        }
    }

    private fun checkUpdate(toast: Boolean) {
        thread {
            val r = runCatching { Updater.latest(this) }
            runOnUiThread {
                releaseChecked = true
                release = r.getOrNull()
                releaseFailed = r.isFailure
                if (r.isFailure && toast) Toast.makeText(this, "Couldn't reach GitHub", Toast.LENGTH_LONG).show()
                if (current == "updates") refresh()
            }
        }
    }

    private fun doUpdate(r: Release) {
        val msg = text("Downloading… 0%", 14f)
        val d = AlertDialog.Builder(this).setTitle("Updating SimpleTV").setView(FrameLayout(this).apply { setPadding(dp(20), dp(12), dp(20), dp(12)); addView(msg) }).setCancelable(false).show()
        thread {
            val res = runCatching {
                val f = Updater.download(this, r) { p -> runOnUiThread { msg.text = "Downloading… $p%" } }
                runOnUiThread { msg.text = "Installing…" }
                Updater.install(this, f)
            }
            runOnUiThread {
                d.dismiss()
                res.onFailure { Toast.makeText(this, "Update failed: ${it.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    // ---------- About ----------
    private fun aboutSection() {
        panel.addView(label("ABOUT THIS TV"))
        row(InventoryCollector.deviceName(), "Android ${android.os.Build.VERSION.RELEASE}", null) { }
        row("SimpleTV ${BuildConfig.VERSION_NAME}", "github.com/${BuildConfig.UPDATE_REPO}", null) { }
        // Typed into the desktop installer's "Add by address" when the search doesn't find this TV
        row("Network address", "For the desktop installer · needs USB debugging on", lanAddress() ?: "Not connected") { }
        if (prefs.bootMsLatest > 0) row("Start-up time", "From power-on to the home screen", formatBoot()) { }
        val other = prefs.visibleScreens().filter { it.kind == "other" }
        if (other.isNotEmpty()) {
            panel.addView(label("MORE ${Debloat.makerName(android.os.Build.MANUFACTURER).uppercase()} SETTINGS").apply { setPadding(0, dp(16), 0, dp(2)) })
            other.forEach { s -> row(s.title, value = "Open ›") { openScreen(s) } }
        }
        panel.addView(label("SETUP").apply { setPadding(0, dp(16), 0, dp(2)) })
        if (prefs.setupDone) {
            row("Redo setup", "Choose again what is turned off, channels and settings screens", "›") { startActivity(Intent(this, SetupActivity::class.java)) }
            row("Undo setup", "Turns ${prefs.disabledPackages.size} apps back on and gives the home screen back to Google TV", "›") { confirmUndo() }
        } else {
            row("Set up", "Setup isn't finished, or was undone. It chooses what's turned off, TV channels and settings screens.", "›") { startActivity(Intent(this, SetupActivity::class.java)) }
        }
        // What went wrong on this TV (crashes, setup steps, channels that didn't play), to pass on when reporting a problem
        val log = io.github.mightyx3n.simpletv.data.ProblemLog.read()
        row("Problem log", if (log.isBlank()) "Nothing has gone wrong" else "${log.lines().count { it.isNotBlank() }} entries · last: ${log.trim().lines().last().take(60)}", "›") { showProblemLog() }
    }

    private fun lanAddress(): String? = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<java.net.Inet4Address>().firstOrNull { it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    private fun showProblemLog() {
        val log = io.github.mightyx3n.simpletv.data.ProblemLog.read().trim().ifEmpty { "Nothing has gone wrong." }
        val tv = TextView(this).apply {
            text = log.lines().takeLast(200).joinToString("\n"); textSize = 11f; setTextColor(getColor(R.color.text))
            typeface = android.graphics.Typeface.MONOSPACE; setPadding(dp(20), dp(8), dp(20), dp(8))
            isFocusable = true // so the remote can scroll it
        }
        val scroll = ScrollView(this).apply { addView(tv) }
        AlertDialog.Builder(this).setTitle("Problem log").setView(scroll)
            .setPositiveButton("Close", null)
            .setNegativeButton("Clear") { _, _ -> io.github.mightyx3n.simpletv.data.ProblemLog.clear(); refresh() }
            .show()
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun formatBoot(): String {
        val now = "%.0f s".format(prefs.bootMsLatest / 1000.0)
        return if (prefs.bootMsBeforeSetup > 0 && prefs.setupDone) "%.0f s before setup → %s".format(prefs.bootMsBeforeSetup / 1000.0, now) else now
    }

    private fun confirmUndo() {
        AlertDialog.Builder(this).setTitle("Undo setup?")
            .setMessage("This turns every app SimpleTV turned off back on and puts the TV's own screensaver back. Do this before uninstalling SimpleTV, so the TV has its normal home screen again.")
            .setPositiveButton("Undo setup") { _, _ -> undo() }.setNegativeButton("Cancel", null).show()
    }

    private fun undo() {
        Toast.makeText(this, "Connecting… press Allow on the TV if asked", Toast.LENGTH_LONG).show()
        thread {
            // Everything setup turned off, also from an earlier setup that never finished saving
            val inv = io.github.mightyx3n.simpletv.setup.InventoryCollector.collect(this)
            val inCategories = Debloat.categories.flatMap { c -> Debloat.packagesFor(c.id, inv, emptyList()).map { it.name } }.toSet()
            val pkgs = (prefs.disabledPackages + inv.turnedOff.filter { it in inCategories }).distinct()
            val ok = SelfAdb.use(this) { k -> SelfAdb.run(k, Debloat.undoCommands(pkgs) + "settings delete secure screensaver_components" + "settings delete secure screensaver_default_component"); true } ?: false
            runOnUiThread {
                if (ok) {
                    prefs.disabledPackages = emptyList(); prefs.setupDone = false
                    Toast.makeText(this, "Done. All apps are back on.", Toast.LENGTH_LONG).show()
                    refresh()
                } else {
                    AlertDialog.Builder(this).setTitle("Couldn't connect")
                        .setMessage("SimpleTV needs USB debugging on to undo the setup. Turn it on in Developer options, or use the desktop installer: it has Undo everything on its first screen.")
                        .setPositiveButton("OK", null).show()
                }
            }
        }
    }

    @Suppress("unused")
    private fun unusedTv(): TextView? = null
}
