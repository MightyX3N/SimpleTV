package io.github.mightyx3n.simpletv.home

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.mightyx3n.simpletv.R
import io.github.mightyx3n.simpletv.data.AppEntry
import io.github.mightyx3n.simpletv.data.HomeItems
import io.github.mightyx3n.simpletv.data.Icons
import io.github.mightyx3n.simpletv.data.InputItem
import io.github.mightyx3n.simpletv.data.Placement
import io.github.mightyx3n.simpletv.data.Prefs
import io.github.mightyx3n.simpletv.settings.EditInputActivity
import io.github.mightyx3n.simpletv.settings.SettingsActivity
import io.github.mightyx3n.simpletv.setup.SetupActivity
import io.github.mightyx3n.simpletv.ui.col
import io.github.mightyx3n.simpletv.ui.dp
import io.github.mightyx3n.simpletv.ui.hbox
import io.github.mightyx3n.simpletv.ui.iconView
import io.github.mightyx3n.simpletv.ui.lp
import io.github.mightyx3n.simpletv.ui.text
import kotlin.concurrent.thread

class HomeActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var tabInputs: Button
    private lateinit var tabApps: Button
    private lateinit var inputsRow: RecyclerView
    private lateinit var appsGrid: RecyclerView
    private lateinit var hints: TextView
    private var inputs: List<InputItem> = emptyList()
    private var apps: List<AppEntry> = emptyList()
    private var showingApps = false
    private var firstResume = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        io.github.mightyx3n.simpletv.ui.FocusRoom.install(this)
        prefs = Prefs.of(this)
        tabInputs = findViewById(R.id.tabInputs)
        tabApps = findViewById(R.id.tabApps)
        inputsRow = findViewById(R.id.inputsRow)
        appsGrid = findViewById(R.id.appsGrid)
        hints = findViewById(R.id.hints)

        inputsRow.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        inputsRow.itemAnimator = null
        appsGrid.itemAnimator = null
        appsGrid.layoutManager = GridLayoutManager(this, 5)
        appsGrid.addOnLayoutChangeListener { v, l, _, r, _, ol, _, or, _ ->
            if (r - l != or - ol) {
                // Columns follow the real screen width: about 157dp per tile, like the mockup.
                (appsGrid.layoutManager as GridLayoutManager).spanCount = ((r - l) / dp(157)).coerceIn(2, 8)
            }
        }

        // Tabs change page only with OK, so Up from the row never switches page by itself
        tabInputs.setOnClickListener { show(false); focusFirst() }
        tabApps.setOnClickListener { show(true); focusFirst() }
        findViewById<Button>(R.id.settingsBtn).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        findViewById<Button>(R.id.focusBtn).setOnClickListener { openProjectorScreen() }

        // Setup opens by itself only on the very first start; after that, an unfinished setup is pointed out in the hints
        if (!prefs.setupDone && !prefs.setupOpened && savedInstanceState == null && !intent.getBooleanExtra("skipSetup", false)) {
            startActivity(Intent(this, SetupActivity::class.java))
        }
    }

    /** What had focus when the home screen was left: rebuilding the rows would otherwise drop focus on the tabs. */
    private var leftFrom: Pair<RecyclerView?, Int>? = null

    override fun onPause() {
        super.onPause()
        val f = currentFocus
        leftFrom = when {
            f == null -> null
            f.parent === inputsRow -> inputsRow to inputsRow.getChildAdapterPosition(f)
            f.parent === appsGrid -> appsGrid to appsGrid.getChildAdapterPosition(f)
            else -> null to f.id
        }
    }

    override fun onResume() {
        super.onResume()
        reload()
        if (firstResume) {
            firstResume = false
            onFirstShowAfterBoot()
            focusFirst()
        } else leftFrom?.let { (rv, pos) ->
            if (rv == null) findViewById<View>(pos)?.requestFocus()
            else focusItem(rv, pos.coerceIn(0, ((rv.adapter?.itemCount ?: 1) - 1).coerceAtLeast(0)), tries = 10)
        }
    }

    /** Focuses an item once the rebuilt row has laid it out (a few frames at most). */
    private fun focusItem(rv: RecyclerView, pos: Int, tries: Int) {
        rv.scrollToPosition(pos)
        rv.post {
            val v = rv.findViewHolderForAdapterPosition(pos)?.itemView
            if (v != null) v.requestFocus() else if (tries > 0) rv.postDelayed({ focusItem(rv, pos, tries - 1) }, 30)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Pressing Home while on the home screen: back to the Inputs row.
        show(false); focusFirst()
    }

    @Deprecated("Home screen: Back has nowhere to go")
    override fun onBackPressed() {
        if (showingApps) { show(false); focusFirst() }
    }

    private fun reload() {
        inputs = HomeItems.inputs(this).filter { it.key !in prefs.hiddenInputs }
        apps = HomeItems.apps(this).filter { prefs.placement(it.pkg) == Placement.APPS }
        tabApps.visibility = if (prefs.showAppsTab) View.VISIBLE else View.GONE
        if (!prefs.showAppsTab && showingApps) show(false)
        findViewById<Button>(R.id.focusBtn).visibility = if (prefs.projectorScreens().isNotEmpty()) View.VISIBLE else View.GONE
        inputsRow.adapter = InputsAdapter()
        appsGrid.adapter = AppsAdapter()
        show(showingApps)
    }

    private fun show(appsPage: Boolean) {
        showingApps = appsPage && prefs.showAppsTab
        tabInputs.isSelected = !showingApps
        tabApps.isSelected = showingApps
        findViewById<View>(R.id.inputsPage).visibility = if (showingApps) View.GONE else View.VISIBLE
        findViewById<View>(R.id.appsPage).visibility = if (showingApps) View.VISIBLE else View.GONE
        val empty = findViewById<TextView>(R.id.empty)
        when {
            !showingApps && inputs.isEmpty() -> { empty.text = "No inputs found on this TV"; empty.visibility = View.VISIBLE }
            showingApps && apps.isEmpty() -> { empty.text = "No apps here. Settings › Apps chooses what shows."; empty.visibility = View.VISIBLE }
            else -> empty.visibility = View.GONE
        }
        updateHints(0)
    }

    private fun updateHints(position: Int) {
        hints.text = if (showingApps) "Arrows · choose     OK · open     Menu · hide app"
        else {
            val count = if (inputs.size > 1) " (${position + 1} of ${inputs.size})" else ""
            "Left / Right · choose$count     OK · watch" + if (!prefs.setupDone) "     Setup isn't finished · Settings › About" else ""
        }
    }

    private fun focusFirst() {
        val rv = if (showingApps) appsGrid else inputsRow
        rv.post {
            val idx = if (!showingApps) inputs.indexOfFirst { it.key == prefs.lastInput }.coerceAtLeast(0) else 0
            rv.scrollToPosition(idx)
            if (rv.adapter?.itemCount ?: 0 > 0) focusItem(rv, idx, tries = 10) else (if (showingApps) tabApps else tabInputs).requestFocus()
        }
    }

    private fun onFirstShowAfterBoot() {
        val bootId = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        // Start-up time: from power-on to this screen, once per boot.
        if (kotlin.math.abs(prefs.bootMeasuredFor - bootId) > 5_000) {
            prefs.bootMeasuredFor = bootId
            if (SystemClock.elapsedRealtime() < 10 * 60_000L) {
                prefs.bootMsLatest = SystemClock.elapsedRealtime()
                if (!prefs.setupDone) prefs.bootMsBeforeSetup = prefs.bootMsLatest
            }
            if (prefs.startup == "last" && prefs.setupDone) {
                inputs.firstOrNull { it.key == prefs.lastInput }?.let { launch(it) }
            }
        }
    }

    private fun launch(item: InputItem) {
        val i = HomeItems.launchIntent(this, item)
        if (i == null) { Toast.makeText(this, "Can't open ${HomeItems.name(this, item)}", Toast.LENGTH_SHORT).show(); return }
        prefs.lastInput = item.key
        runCatching { startActivity(i) }.onFailure {
            Toast.makeText(this, "This TV couldn't open ${HomeItems.name(this, item)}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openProjectorScreen() {
        val s = prefs.projectorScreens().firstOrNull() ?: return
        runCatching {
            startActivity(Intent().setComponent(ComponentName(s.pkg, s.cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
    }

    // ---------- Inputs row (mockup 1) ----------

    private inner class InputsAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = inputs.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(InputTile(this@HomeActivity)) {}
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val item = inputs[position]
            val tile = holder.itemView as InputTile
            tile.bind(item, position)
        }
    }

    private inner class InputTile(ctx: Activity) : LinearLayout(ctx) {
        private val icon: ImageView = ctx.iconView(R.drawable.ic_box, 36)
        private val name = ctx.text("", 16f, bold = true, lines = 2, followsParent = true, colorList = R.color.text_primary_sel)
        private val status = ctx.hbox(5).apply { isDuplicateParentStateEnabled = true }

        init {
            orientation = VERTICAL
            isFocusable = true
            isClickable = true
            stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(ctx, R.animator.focus_scale)
            setPadding(ctx.dp(16), ctx.dp(16), ctx.dp(16), ctx.dp(16))
            layoutParams = RecyclerView.LayoutParams(ctx.dp(145), ctx.dp(150)).apply { marginEnd = ctx.dp(14) }
            addView(icon)
            addView(Space(ctx), lp(1, 0, 1f))
            addView(name, lp())
            addView(status, lp().apply { topMargin = ctx.dp(5) })
        }

        fun bind(item: InputItem, position: Int) {
            val label = HomeItems.name(context, item)
            name.text = label
            icon.setImageResource(Icons.res(HomeItems.iconKey(context, item)))
            status.removeAllViews()
            var dim = false
            val last = item.key == prefs.lastInput
            when (item) {
                is InputItem.Tv -> {
                    val sig = if (item.tuner) null else HomeItems.signal(context, item.key)
                    val portName = if (label != item.defaultName) item.defaultName else null
                    val stateText = when {
                        item.tuner -> "Antenna / cable"
                        last -> "Last used"
                        sig == true -> "Signal"
                        sig == false -> "No signal"
                        else -> ""
                    }
                    if (sig != null) status.addView(View(context).apply {
                        background = ContextCompat.getDrawable(context, if (sig) R.drawable.dot_green else R.drawable.dot_empty)
                        isDuplicateParentStateEnabled = true
                    }, LinearLayout.LayoutParams(dp(6), dp(6)))
                    status.addView(context.text(listOfNotNull(portName, stateText.ifEmpty { null }).joinToString(" · ").ifEmpty { " " }, 11f, followsParent = true, colorList = R.color.text_secondary_sel))
                    dim = sig == false
                }
                is InputItem.App -> {
                    status.addView(context.text("App", 9f, bold = true, followsParent = true, colorList = R.color.text_secondary_sel).apply {
                        background = ContextCompat.getDrawable(context, R.drawable.bg_badge)
                        setPadding(dp(5), dp(1), dp(5), dp(1))
                    })
                    status.addView(context.text(if (last) "Last used" else "Pinned to inputs", 11f, followsParent = true, colorList = R.color.text_secondary_sel))
                }
                is InputItem.Channels -> status.addView(
                    context.text(if (item.count > 0) "IPTV · ${item.count} channels" else "IPTV · loading…", 11f, followsParent = true, colorList = R.color.text_secondary_sel),
                )
            }
            background = ContextCompat.getDrawable(context, if (dim) R.drawable.bg_tile_dim else R.drawable.bg_tile)
            // Setting a background resets padding to the drawable's own; put the mockup's 16dp back.
            setPadding(dp(16), dp(16), dp(16), dp(16))
            if (dim) name.setTextColor(context.getColorStateList(R.color.text_secondary_sel)) else name.setTextColor(context.getColorStateList(R.color.text_primary_sel))
            setOnClickListener { launch(item) }
            setOnLongClickListener { openEdit(item); true }
            setOnFocusChangeListener { _, f -> if (f) updateHints(position) }
        }
    }

    private fun openEdit(item: InputItem) {
        startActivity(Intent(this, EditInputActivity::class.java).putExtra("key", item.key).putExtra("defaultName", item.defaultName).putExtra("defaultIcon", item.defaultIcon))
    }

    // ---------- Apps grid (mockup 2) ----------

    private inner class AppsAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = apps.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val ctx = this@HomeActivity
            val tile = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                isFocusable = true; isClickable = true
                background = ContextCompat.getDrawable(ctx, R.drawable.bg_tile)
                stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(ctx, R.animator.focus_scale)
                setPadding(ctx.dp(14), ctx.dp(14), ctx.dp(14), ctx.dp(14))
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(95)).apply { setMargins(ctx.dp(7), ctx.dp(7), ctx.dp(7), ctx.dp(7)) }
                addView(ImageView(ctx).apply { id = android.R.id.icon; scaleType = ImageView.ScaleType.FIT_CENTER; background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_box); setPadding(ctx.dp(3), ctx.dp(3), ctx.dp(3), ctx.dp(3)) }, LinearLayout.LayoutParams(ctx.dp(28), ctx.dp(28)))
                addView(Space(ctx), lp(1, 0, 1f))
                addView(ctx.text("", 14f, bold = true, followsParent = true, colorList = R.color.text_primary_sel).apply { id = android.R.id.text1 }, lp())
            }
            return object : RecyclerView.ViewHolder(tile) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val app = apps[position]
            val v = holder.itemView
            v.findViewById<ImageView>(android.R.id.icon).setImageDrawable(HomeItems.appIcon(this@HomeActivity, app.pkg) ?: app.icon)
            v.findViewById<TextView>(android.R.id.text1).text = app.label
            v.setOnClickListener { runCatching { startActivity(app.launch) } }
            v.setOnLongClickListener { appOptions(app); true }
            v.setOnKeyListener { _, code, e ->
                if (code == KeyEvent.KEYCODE_MENU && e.action == KeyEvent.ACTION_UP) { appOptions(app); true } else false
            }
        }
    }

    private fun appOptions(app: AppEntry) {
        val all = HomeItems.apps(this).map { it.pkg }
        val choices = arrayOf("Show in Apps tab", "Show in Inputs", "Hide", "Move earlier", "Move later")
        AlertDialog.Builder(this).setTitle(app.label).setItems(choices) { _, which ->
            when (which) {
                0 -> prefs.setPlacement(app.pkg, Placement.APPS)
                1 -> prefs.setPlacement(app.pkg, Placement.INPUTS)
                2 -> prefs.setPlacement(app.pkg, Placement.HIDDEN)
                3, 4 -> {
                    val order = (prefs.appOrder.filter { it in all } + all.filter { it !in prefs.appOrder }).toMutableList()
                    val i = order.indexOf(app.pkg)
                    val j = if (which == 3) i - 1 else i + 1
                    if (i >= 0 && j in order.indices) { order[i] = order[j]; order[j] = app.pkg; prefs.appOrder = order }
                }
            }
            reload()
        }.show()
    }

    @Suppress("unused")
    private fun unusedGravity() = Gravity.CENTER
}
