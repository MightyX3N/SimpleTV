package io.github.mightyx3n.simpletv.iptv

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextClock
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.mightyx3n.simpletv.R
import io.github.mightyx3n.simpletv.data.Prefs
import io.github.mightyx3n.simpletv.ui.col
import io.github.mightyx3n.simpletv.ui.dp
import io.github.mightyx3n.simpletv.ui.hbox
import io.github.mightyx3n.simpletv.ui.lp
import io.github.mightyx3n.simpletv.ui.pill
import io.github.mightyx3n.simpletv.ui.text
import io.github.mightyx3n.simpletv.ui.vbox
import kotlin.concurrent.thread

/** Watching a channel (mockup "watching") with the channel list on OK (mockup "channel list"). */
@OptIn(UnstableApi::class)
class WatchActivity : Activity() {
    private lateinit var prefs: Prefs
    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var info: LinearLayout
    private lateinit var listPanel: LinearLayout
    private lateinit var listView: RecyclerView
    private lateinit var message: TextView
    private var channels: List<ChannelRow> = emptyList()
    private var shown: List<ChannelRow> = emptyList()
    private var index = 0
    private var group = "All"
    private val handler = Handler(Looper.getMainLooper())
    private val hideInfo = Runnable { info.visibility = View.GONE }

    // Info bar views
    private lateinit var numView: TextView
    private lateinit var nameView: TextView
    private lateinit var srcView: TextView
    private lateinit var nowTitle: TextView
    private lateinit var nowTime: TextView
    private lateinit var nowBar: ProgressBar
    private lateinit var nextTitle: TextView
    private lateinit var nextTime: TextView
    private lateinit var chips: LinearLayout
    private lateinit var listHead: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.of(this)
        val root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        playerView = PlayerView(this).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            isFocusable = false
            setKeepContentOnPlayerReset(false)
        }
        root.addView(playerView, FrameLayout.LayoutParams(-1, -1))
        message = text("", 16f, R.color.text_muted, lines = 3).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        root.addView(message, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        buildInfo(root)
        buildList(root)
        setContentView(root)
        io.github.mightyx3n.simpletv.ui.FocusRoom.install(this)

        thread {
            val all = Iptv.channels(this)
            runOnUiThread {
                channels = all
                if (channels.isEmpty()) {
                    message.text = "No channels yet.\nAdd a playlist in Settings › TV channels."
                    message.visibility = View.VISIBLE
                    return@runOnUiThread
                }
                val wanted = intent.getStringExtra("channel") ?: prefs.lastChannel
                index = channels.indexOfFirst { it.id == wanted }.coerceAtLeast(0)
                play(index)
            }
        }
    }

    private fun buildInfo(root: FrameLayout) {
        info = hbox(20).apply {
            background = ContextCompat.getDrawable(this@WatchActivity, R.drawable.bg_overlay)
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        numView = text("", 28f, bold = true).apply {
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(this@WatchActivity, R.drawable.bg_surface)
        }
        info.addView(numView, LinearLayout.LayoutParams(dp(60), dp(60)))
        val mid = vbox(7)
        val title = hbox(10).apply { gravity = Gravity.BOTTOM }
        nameView = text("", 20f, bold = true); srcView = text("", 12f, R.color.text_dim)
        title.addView(nameView); title.addView(srcView)
        mid.addView(title)
        val now = hbox(10)
        now.addView(text("NOW", 12f, R.color.green, bold = true))
        nowTitle = text("", 14f, bold = true); nowTime = text("", 12f, R.color.text_muted)
        now.addView(nowTitle); now.addView(nowTime)
        mid.addView(now)
        nowBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressDrawable = ContextCompat.getDrawable(this@WatchActivity, R.drawable.progress_bar); max = 1000
        }
        mid.addView(nowBar, lp(-1, dp(4)))
        val next = hbox(10)
        next.addView(text("NEXT", 12f, R.color.text_dim, bold = true))
        nextTitle = text("", 13f, R.color.text_muted); nextTime = text("", 12f, R.color.text_dim)
        next.addView(nextTitle); next.addView(nextTime)
        mid.addView(next)
        info.addView(mid, lp(0, -2, 1f))
        val right = vbox(5).apply { gravity = Gravity.END }
        right.addView(TextClock(this).apply { textSize = 18f; setTextColor(col(R.color.text)); gravity = Gravity.END })
        listOf("Up / Down · channel", "OK · channel list", "Guide · program guide").forEach { right.addView(text(it, 11f, R.color.text_dim).apply { gravity = Gravity.END }) }
        info.addView(right)
        root.addView(info, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(48), 0, dp(48), dp(32)) })
    }

    private fun buildList(root: FrameLayout) {
        listPanel = vbox(12).apply {
            background = ContextCompat.getDrawable(this@WatchActivity, R.drawable.bg_panel)
            setPadding(dp(24), dp(32), dp(24), dp(16))
            visibility = View.GONE
        }
        val head = hbox()
        head.addView(text("Channels", 18f, bold = true), lp(0, -2, 1f))
        listHead = text("", 11f, R.color.text_dim)
        head.addView(listHead)
        listPanel.addView(head)
        chips = hbox(4)
        listPanel.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        listView = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@WatchActivity)
            itemAnimator = null
            clipToPadding = false
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        listPanel.addView(listView, lp(-1, 0, 1f))
        root.addView(listPanel, FrameLayout.LayoutParams(dp(380), -1, Gravity.START))
    }

    private fun dataSource(ch: ChannelRow) = DefaultHttpDataSource.Factory()
        .setUserAgent(ch.userAgent.ifEmpty { Iptv.UA })
        .setAllowCrossProtocolRedirects(true)
        .apply { if (ch.referrer.isNotEmpty()) setDefaultRequestProperties(mapOf("Referer" to ch.referrer)) }

    private fun play(i: Int) {
        if (channels.isEmpty()) return
        index = (i + channels.size) % channels.size
        val ch = channels[index]
        prefs.lastChannel = ch.id
        message.visibility = View.GONE
        startChannel(ch, asHls = false, retried = false)
        showInfo()
    }

    /** Which channel start the player's events belong to; events from an earlier start are ignored. */
    private var generation = 0
    private var current: Triple<ChannelRow, Boolean, Boolean>? = null // channel, as HLS, retried

    /**
     * One player for the whole time the screen is open: changing channel only swaps what it plays. (A new player per
     * channel had to take the picture over from the last one, which timed out while that one was stuck on a slow stream.)
     */
    private fun ensurePlayer(): ExoPlayer? {
        player?.let { return it }
        // A small buffer (a few seconds instead of up to 50 s and ~130 MB) so a 2 GB TV keeps plenty of memory free
        val load = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(4_000, 15_000, 1_500, 3_000)
            .setTargetBufferBytes(16 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        val p = runCatching { ExoPlayer.Builder(this).setLoadControl(load).build() }.getOrNull() ?: return null
        player = p
        playerView.player = p
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val (ch, asHls, retried) = current ?: return
                val gen = generation
                when {
                    error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> { p.seekToDefaultPosition(); p.prepare() }
                    // The player itself was slow (not the channel): start it again once
                    error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT && !retried -> startChannel(ch, asHls, retried = true)
                    // A link without a file ending that isn't a plain video file: most IPTV links are HLS
                    !asHls && error.errorCode in listOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED) ->
                        startChannel(ch, asHls = true, retried = retried)
                    // A short network drop: try once more before giving up
                    !retried && error.errorCode in listOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) ->
                        playerView.postDelayed({ if (generation == gen) startChannel(ch, asHls, retried = true) }, 3000)
                    else -> showError(ch, error)
                }
            }
            override fun onPlaybackStateChanged(state: Int) {
                val ch = current?.first ?: return
                if (state == Player.STATE_READY) { message.visibility = View.GONE; Iptv.markWorking(this@WatchActivity, ch.id) }
            }
        })
        return p
    }

    /** Starts [ch]. Never throws: anything that goes wrong shows a message and the player stays open. */
    private fun startChannel(ch: ChannelRow, asHls: Boolean, retried: Boolean) {
        generation++
        current = Triple(ch, asHls, retried)
        val p = ensurePlayer() ?: return showError(ch, null)
        runCatching {
            val item = MediaItem.Builder().setUri(ch.url).apply { if (asHls) setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8) }.build()
            // Each channel can need its own user agent / referrer, so its source is built with its own connection settings
            p.setMediaSource(DefaultMediaSourceFactory(dataSource(ch)).createMediaSource(item))
            p.prepare()
            p.playWhenReady = true
        }.onFailure { showError(ch, null) }
    }

    /** Says why a channel doesn't play, in words. The player stays open so Up/Down still change channel. */
    private fun showError(ch: ChannelRow, error: PlaybackException?) {
        val http = ((error?.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode)
        val why = when {
            Iptv.isYouTube(ch.url) -> "This channel is a YouTube stream, which only plays in the YouTube app."
            http == 401 || http == 403 || http == 451 -> "The channel refused to play here (error $http). It may need a sign-in or only play in its own country."
            http == 404 || http == 410 -> "This channel's link no longer works."
            error == null || error.errorCode in listOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED) ->
                "This channel uses a format SimpleTV can't play."
            error.errorCode in listOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) ->
                "Couldn't reach this channel. It may be offline right now."
            else -> "This channel isn't available right now."
        }
        if (current?.first?.id != ch.id) return // a channel that is no longer showing
        Iptv.markBroken(this, ch.id)
        io.github.mightyx3n.simpletv.data.ProblemLog.add("Channel didn't play: ${ch.name} · ${error?.errorCodeName ?: "start failed"}${http?.let { " · HTTP $it" } ?: ""} · ${ch.url.take(120)}")
        message.text = "${ch.name}\n$why\nUp / Down · other channels"
        message.visibility = View.VISIBLE
        showInfo()
    }

    private fun time(ms: Long) = DateFormat.getTimeFormat(this).format(java.util.Date(ms))

    private fun showInfo() {
        val ch = channels.getOrNull(index) ?: return
        numView.text = ch.number.toString()
        nameView.text = ch.name
        srcView.text = prefs.sources.firstOrNull { it.id == ch.source }?.name ?: ""
        nowTitle.text = ""; nowTime.text = ""; nextTitle.text = ""; nextTime.text = ""; nowBar.progress = 0
        thread {
            val (now, next) = Iptv.nowNext(this, ch.tvgId)
            runOnUiThread {
                if (channels.getOrNull(index)?.id != ch.id) return@runOnUiThread
                if (now != null) {
                    nowTitle.text = now.title; nowTime.text = "${time(now.startMs)} – ${time(now.stopMs)}"
                    nowBar.progress = (((System.currentTimeMillis() - now.startMs) * 1000) / (now.stopMs - now.startMs).coerceAtLeast(1)).toInt()
                } else nowTitle.text = "No guide for this channel"
                if (next != null) { nextTitle.text = next.title; nextTime.text = "${time(next.startMs)} – ${time(next.stopMs)}" }
            }
        }
        info.visibility = View.VISIBLE
        handler.removeCallbacks(hideInfo)
        handler.postDelayed(hideInfo, 5000)
    }

    private fun openList() {
        handler.removeCallbacks(hideInfo); info.visibility = View.GONE
        val groups = listOf("All", "Favourites") + channels.map { it.group }.filter { it.isNotBlank() }.distinct()
        chips.removeAllViews()
        groups.forEach { g -> chips.addView(pill(g) { group = g; fillList(true) }.apply { isSelected = g == group }, LinearLayout.LayoutParams(-2, dp(30))) }
        listPanel.visibility = View.VISIBLE
        fillList(false)
    }

    private fun fillList(fromChip: Boolean) {
        (0 until chips.childCount).forEach { chips.getChildAt(it).isSelected = (chips.getChildAt(it) as TextView).text == group }
        shown = when (group) {
            "All" -> channels
            "Favourites" -> channels.filter { it.id in prefs.favourites }
            else -> channels.filter { it.group == group }
        }
        val srcs = prefs.sources
        listHead.text = (if (srcs.size == 1) srcs[0].name else "${srcs.size} sources") + " · " + shown.size
        listView.adapter = ListAdapter()
        val at = shown.indexOfFirst { it.id == channels.getOrNull(index)?.id }.coerceAtLeast(0)
        if (!fromChip) listView.post {
            (listView.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(at, dp(120))
            listView.post { listView.findViewHolderForAdapterPosition(at)?.itemView?.requestFocus() }
        }
    }

    private inner class ListAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = shown.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val ctx = this@WatchActivity
            val row = hbox(12).apply {
                isFocusable = true; isClickable = true
                background = ContextCompat.getDrawable(ctx, R.drawable.bg_row)
                stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(ctx, R.animator.focus_scale_small)
                setPadding(dp(14), dp(6), dp(14), dp(6))
                layoutParams = RecyclerView.LayoutParams(-1, dp(46)).apply { bottomMargin = dp(3) }
                addView(ctx.text("", 13f, bold = true, followsParent = true, colorList = R.color.text_secondary_sel).apply { id = android.R.id.text1 }, LinearLayout.LayoutParams(dp(26), -2))
                val col = ctx.vbox(4).apply { isDuplicateParentStateEnabled = true }
                val top = ctx.hbox(8).apply { isDuplicateParentStateEnabled = true }
                top.addView(ctx.text("", 14f, bold = true, followsParent = true, colorList = R.color.text_primary_sel).apply { id = android.R.id.text2 }, lp(0, -2, 1f))
                top.addView(ctx.text("", 11f, followsParent = true, colorList = R.color.text_secondary_sel).apply { id = android.R.id.summary })
                col.addView(top, lp())
                col.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
                    id = android.R.id.progress; max = 1000
                    progressDrawable = ContextCompat.getDrawable(ctx, R.drawable.progress_bar)
                }, lp(-1, dp(3)))
                addView(col, lp(0, -2, 1f))
            }
            return object : RecyclerView.ViewHolder(row) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val ch = shown[position]
            val v = holder.itemView
            v.findViewById<TextView>(android.R.id.text1).text = ch.number.toString()
            v.findViewById<TextView>(android.R.id.text2).text = ch.name
            val sum = v.findViewById<TextView>(android.R.id.summary); sum.text = ""
            val bar = v.findViewById<ProgressBar>(android.R.id.progress); bar.progress = 0
            if (ch.id in prefs.brokenChannels) sum.text = "Didn't play last time"
            else thread {
                val now = Iptv.nowNext(this@WatchActivity, ch.tvgId).first
                runOnUiThread {
                    if (holder.bindingAdapterPosition != position) return@runOnUiThread
                    sum.text = now?.title ?: ""
                    if (now != null) bar.progress = (((System.currentTimeMillis() - now.startMs) * 1000) / (now.stopMs - now.startMs).coerceAtLeast(1)).toInt()
                }
            }
            v.setOnClickListener { listPanel.visibility = View.GONE; play(channels.indexOfFirst { it.id == ch.id }) }
        }
    }

    // While the picture is showing (no list open), the remote changes channel; with the list open, Android's normal focus is used.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (listPanel.visibility == View.VISIBLE) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) { listPanel.visibility = View.GONE; return true }
            if (event.keyCode == KeyEvent.KEYCODE_BACK) return true
            return super.dispatchKeyEvent(event)
        }
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { play(index - 1); return true }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { play(index + 1); return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (channels.isNotEmpty()) openList(); return true }
            KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_MENU -> {
                startActivity(Intent(this, GuideActivity::class.java)); return true
            }
            KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> { showInfo(); return true }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("channel")?.let { id -> channels.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { play(it) } }
    }

    // Leaving the screen lets go of the player completely, so nothing keeps the video decoder, memory or network busy
    // while the home screen is showing; coming back starts the same channel again.
    override fun onStop() {
        super.onStop()
        generation++
        player?.let { playerView.player = null; it.release() }
        player = null
    }

    override fun onStart() {
        super.onStart()
        val (ch, asHls, _) = current ?: return
        if (player == null) startChannel(ch, asHls, retried = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(hideInfo)
        player?.release(); player = null
    }

}
