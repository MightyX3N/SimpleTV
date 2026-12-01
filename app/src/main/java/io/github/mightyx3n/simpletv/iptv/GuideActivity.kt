package io.github.mightyx3n.simpletv.iptv

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.mightyx3n.simpletv.R
import io.github.mightyx3n.simpletv.core.Programme
import io.github.mightyx3n.simpletv.ui.col
import io.github.mightyx3n.simpletv.ui.dp
import io.github.mightyx3n.simpletv.ui.hbox
import io.github.mightyx3n.simpletv.ui.lp
import io.github.mightyx3n.simpletv.ui.pill
import io.github.mightyx3n.simpletv.ui.text
import io.github.mightyx3n.simpletv.ui.vbox
import kotlin.concurrent.thread

/** Program guide as a time grid (mockup "program guide"). */
class GuideActivity : Activity() {
    private var channels: List<ChannelRow> = emptyList()
    private var progs: Map<String, List<Programme>> = emptyMap()
    private var windowStart = 0L
    private val windowMs = 2 * 3_600_000L
    private lateinit var grid: RecyclerView
    private lateinit var infoTitle: TextView
    private lateinit var infoSub: TextView
    private lateinit var times: FrameLayout
    private lateinit var nowLine: View
    private var timelineWidth = 0
    private val labelW get() = dp(150)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val now = System.currentTimeMillis()
        windowStart = now - now % 1_800_000L
        val root = vbox(10).apply { setPadding(dp(48), dp(32), dp(48), dp(24)); setBackgroundColor(col(R.color.bg)) }
        val head = hbox(12).apply { gravity = Gravity.BOTTOM }
        head.addView(text("Guide", 20f, bold = true))
        head.addView(text(DateUtils.formatDateTime(this, now, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE), 13f, R.color.text_muted), lp(0, -2, 1f))
        head.addView(pill("‹ Earlier") { shift(-3_600_000L) }, LinearLayout.LayoutParams(-2, dp(30)))
        head.addView(pill("Later ›") { shift(3_600_000L) }, LinearLayout.LayoutParams(-2, dp(30)))
        head.addView(TextClock(this).apply { textSize = 18f; setTextColor(col(R.color.text)) })
        root.addView(head)
        val card = vbox(3).apply { background = ContextCompat.getDrawable(this@GuideActivity, R.drawable.bg_card); setPadding(dp(14), dp(10), dp(14), dp(10)) }
        infoTitle = text("", 14f, bold = true); infoSub = text("", 11f, R.color.text_muted, lines = 2)
        card.addView(infoTitle); card.addView(infoSub)
        root.addView(card, lp())
        val body = FrameLayout(this)
        val col = vbox(4)
        times = FrameLayout(this)
        val timesRow = hbox().apply { addView(View(this@GuideActivity), LinearLayout.LayoutParams(labelW, 1)); addView(times, lp(0, dp(16), 1f)) }
        col.addView(timesRow, lp())
        grid = RecyclerView(this).apply { layoutManager = LinearLayoutManager(this@GuideActivity); itemAnimator = null; clipToPadding = false; setPadding(0, dp(2), 0, dp(2)) }
        col.addView(grid, lp(-1, 0, 1f))
        body.addView(col, FrameLayout.LayoutParams(-1, -1))
        nowLine = View(this).apply { background = ContextCompat.getDrawable(this@GuideActivity, R.drawable.now_line) }
        body.addView(nowLine, FrameLayout.LayoutParams(dp(2), -1).apply { topMargin = dp(16) })
        root.addView(body, lp(-1, 0, 1f))
        root.addView(text("Arrows · move     OK · watch now     Back · close guide", 11f, R.color.text_dim))
        setContentView(root)
        io.github.mightyx3n.simpletv.ui.FocusRoom.install(this)
        times.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) { timelineWidth = r - l; redraw() } }
        thread {
            val chs = Iptv.channels(this)
            val from = windowStart - 12 * 3_600_000L
            val map = chs.associate { it.id to Iptv.programmes(this, it.tvgId, from, from + 7 * 86_400_000L) }
            runOnUiThread {
                channels = chs; progs = map
                if (chs.isEmpty()) infoTitle.text = "No channels yet"
                redraw()
                grid.post { grid.findViewHolderForAdapterPosition(0)?.itemView?.let { (it as? ViewGroup)?.let { g -> firstButton(g)?.requestFocus() } } }
            }
        }
    }

    private fun firstButton(g: ViewGroup): View? {
        for (i in 0 until g.childCount) {
            val c = g.getChildAt(i)
            if (c.isFocusable) return c
            if (c is ViewGroup) firstButton(c)?.let { return it }
        }
        return null
    }

    private fun shift(by: Long) { windowStart += by; redraw() }

    private fun x(t: Long) = ((t - windowStart).toDouble() / windowMs * timelineWidth).toInt()

    private fun redraw() {
        if (timelineWidth == 0) return
        times.removeAllViews()
        for (k in 0 until 4) {
            val t = windowStart + k * 1_800_000L
            times.addView(text(DateFormat.getTimeFormat(this).format(java.util.Date(t)), 11f, R.color.text_dim), FrameLayout.LayoutParams(-2, -2).apply { leftMargin = x(t) })
        }
        val now = System.currentTimeMillis()
        nowLine.visibility = if (now in windowStart until windowStart + windowMs) View.VISIBLE else View.GONE
        (nowLine.layoutParams as FrameLayout.LayoutParams).leftMargin = labelW + x(now)
        nowLine.requestLayout()
        grid.adapter = Rows()
    }

    private inner class Rows : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = channels.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val row = hbox().apply { layoutParams = RecyclerView.LayoutParams(-1, dp(42)).apply { bottomMargin = dp(4) } }
            return object : RecyclerView.ViewHolder(row) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val ch = channels[position]
            val row = holder.itemView as LinearLayout
            row.removeAllViews()
            val label = hbox(9)
            label.addView(text(ch.number.toString(), 11f, R.color.text_dim, bold = true), LinearLayout.LayoutParams(dp(20), -2))
            label.addView(text(ch.name, 13f, bold = true), lp(0, -2, 1f))
            row.addView(label, LinearLayout.LayoutParams(labelW, -1).apply { marginEnd = 0 })
            val line = FrameLayout(this@GuideActivity)
            val list = progs[ch.id].orEmpty().filter { it.stopMs > windowStart && it.startMs < windowStart + windowMs }
            if (list.isEmpty()) line.addView(block(ch, null, 0, timelineWidth))
            list.forEach { p ->
                val l = x(p.startMs).coerceAtLeast(0); val r = x(p.stopMs).coerceAtMost(timelineWidth)
                if (r - l > dp(6)) line.addView(block(ch, p, l, r))
            }
            row.addView(line, lp(0, -1, 1f))
        }
    }

    private fun block(ch: ChannelRow, p: Programme?, l: Int, r: Int): View {
        val v = vbox(2).apply {
            isFocusable = true; isClickable = true
            background = ContextCompat.getDrawable(this@GuideActivity, R.drawable.bg_program)
            setPadding(dp(10), 0, dp(6), 0)
            gravity = Gravity.CENTER_VERTICAL
            addView(text(p?.title ?: "No guide", 12f, bold = true, followsParent = true, colorList = R.color.text_primary_sel))
            if (p != null) addView(text("${tf(p.startMs)} – ${tf(p.stopMs)}", 9f, followsParent = true, colorList = R.color.text_secondary_sel))
            layoutParams = FrameLayout.LayoutParams(r - l, -1).apply { leftMargin = l }
            setOnFocusChangeListener { _, f ->
                if (f) {
                    infoTitle.text = if (p != null) "${p.title} · ${ch.name}" else ch.name
                    infoSub.text = if (p != null) "${tf(p.startMs)} – ${tf(p.stopMs)}" + (if (p.description.isNotBlank()) " · ${p.description}" else "") else "No guide for this channel"
                }
            }
            setOnClickListener {
                // "OK · watch now": switch to this programme's channel
                startActivity(Intent(this@GuideActivity, WatchActivity::class.java).putExtra("channel", ch.id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                finish()
            }
        }
        return v
    }

    private fun tf(ms: Long) = DateFormat.getTimeFormat(this).format(java.util.Date(ms))
}
