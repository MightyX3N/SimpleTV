package io.github.mightyx3n.simpletv.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import io.github.mightyx3n.simpletv.R

/** Small view builders so every screen uses the same sizes as the mockups (mockup px / 2 = dp). */
fun Context.dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()
fun Context.dp(v: Int): Int = dp(v.toFloat())
fun View.dp(v: Int) = context.dp(v)
fun Context.col(id: Int) = ContextCompat.getColor(this, id)
fun Context.colList(id: Int): ColorStateList = ContextCompat.getColorStateList(this, id)!!

fun Context.text(
    s: CharSequence,
    sp: Float,
    color: Int = R.color.text,
    bold: Boolean = false,
    lines: Int = 1,
    followsParent: Boolean = false,
    colorList: Int? = null,
): TextView = TextView(this).apply {
    text = s
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    if (colorList != null) setTextColor(colList(colorList)) else setTextColor(col(color))
    if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
    if (lines > 0) {
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
    }
    isDuplicateParentStateEnabled = followsParent
    includeFontPadding = false
}

fun Context.label(s: String) = TextView(this, null, 0, R.style.SectionLabel).apply {
    text = s
    setPadding(0, dp(6), 0, dp(2))
}

fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
    LinearLayout.LayoutParams(w, h, weight)

fun Context.vbox(gapDp: Int = 0) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    if (gapDp > 0) {
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        dividerDrawable = android.graphics.drawable.ShapeDrawable().apply { intrinsicHeight = dp(gapDp); paint.color = 0 }
    }
}

fun Context.hbox(gapDp: Int = 0) = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    if (gapDp > 0) {
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        dividerDrawable = android.graphics.drawable.ShapeDrawable().apply { intrinsicWidth = dp(gapDp); paint.color = 0 }
    }
}

/**
 * A settings-style row: title (+ subtitle) on the left, value or switch on the right.
 * Turns white with dark text when the remote is on it; Android's normal focus moves between rows.
 */
class Row(ctx: Context, title: String, subtitle: String? = null, value: String? = null, switchOn: Boolean? = null, tall: Boolean = subtitle != null) :
    LinearLayout(ctx) {
    val titleView: TextView
    val subtitleView: TextView?
    val valueView: TextView?
    private val switchView: SwitchMark?

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        isClickable = true
        background = ContextCompat.getDrawable(ctx, R.drawable.bg_row)
        stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(ctx, R.animator.focus_scale_small)
        minimumHeight = ctx.dp(if (tall) 48 else 42)
        setPadding(ctx.dp(20), ctx.dp(6), ctx.dp(20), ctx.dp(6))
        val left = ctx.vbox(3)
        titleView = ctx.text(title, 14f, bold = false, lines = 2, followsParent = true, colorList = R.color.text_primary_sel)
        left.addView(titleView)
        subtitleView = subtitle?.let { ctx.text(it, 10f, lines = 2, followsParent = true, colorList = R.color.text_secondary_sel) }?.also { left.addView(it) }
        left.isDuplicateParentStateEnabled = true
        addView(left, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        valueView = value?.let {
            ctx.text(it, 12f, lines = 1, followsParent = true, colorList = R.color.text_secondary_sel).apply {
                setPadding(ctx.dp(16), 0, 0, 0)
            }
        }?.also { addView(it, lp(ViewGroup.LayoutParams.WRAP_CONTENT)) }
        switchView = switchOn?.let { SwitchMark(ctx, it) }?.also {
            addView(it, LinearLayout.LayoutParams(ctx.dp(38), ctx.dp(21)).apply { marginStart = ctx.dp(16) })
        }
    }

    fun setValue(v: String) { valueView?.text = v }
    fun setSwitch(on: Boolean) { switchView?.on = on }
    fun onOffStyle() { switchView?.onOffStyle = true }
}

/** The on/off switch drawn in the mockups (green when on). Not focusable itself; the row is. */
class SwitchMark(ctx: Context, on: Boolean) : FrameLayout(ctx) {
    private val knob = View(ctx)
    var on: Boolean = on
        set(v) { field = v; update() }
    /** The "What to turn off" style: white knob, grey track when off (lighter while the row is focused). */
    var onOffStyle = false
        set(v) { field = v; update() }

    init {
        isDuplicateParentStateEnabled = true
        addView(knob, LayoutParams(ctx.dp(16), ctx.dp(16)))
        update()
    }

    override fun drawableStateChanged() { super.drawableStateChanged(); if (onOffStyle) update() }

    private fun update() {
        val focused = isFocused || (parent as? View)?.isFocused == true
        val offTrack = if (!onOffStyle) 0xFF3A3F47.toInt() else if (focused) 0xFF8F95A0.toInt() else 0xFF4A4F58.toInt()
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = context.dp(11).toFloat()
            setColor(if (on) context.col(R.color.green) else offTrack)
        }
        knob.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(if (onOffStyle) 0xFFFFFFFF.toInt() else context.col(R.color.bg))
        }
        val size = if (onOffStyle) (height - context.dp(4)).coerceAtLeast(context.dp(10)) else context.dp(16)
        (knob.layoutParams as LayoutParams).apply {
            width = size; height = size
            gravity = (if (on) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
            marginStart = context.dp(if (onOffStyle) 2 else 3); marginEnd = marginStart
        }
        knob.requestLayout()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); if (onOffStyle) post { update() } }
}

fun Context.pill(textValue: String, onClick: (View) -> Unit): Button =
    Button(this, null, 0, R.style.Pill).apply {
        text = textValue
        setOnClickListener(onClick)
    }

fun Context.iconView(res: Int, sizeDp: Int, tintList: Int = R.color.icon_sel) = ImageView(this).apply {
    setImageResource(res)
    imageTintList = colList(tintList)
    isDuplicateParentStateEnabled = true
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
}

/** Lays children out left to right and wraps to a new line, like the name chips in the rename mockup. */
class FlowLayout(ctx: Context, private val hGap: Int = ctx.dp(8), private val vGap: Int = ctx.dp(8)) : ViewGroup(ctx) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxW = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        var x = 0; var y = 0; var rowH = 0; var widest = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == GONE) continue
            measureChild(c, MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), heightMeasureSpec)
            if (x > 0 && x + c.measuredWidth > maxW) { x = 0; y += rowH + vGap; rowH = 0 }
            x += c.measuredWidth + hGap
            widest = maxOf(widest, x - hGap)
            rowH = maxOf(rowH, c.measuredHeight)
        }
        val w = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(widthMeasureSpec) else widest + paddingLeft + paddingRight
        setMeasuredDimension(w, y + rowH + paddingTop + paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l - paddingLeft - paddingRight
        var x = 0; var y = 0; var rowH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == GONE) continue
            if (x > 0 && x + c.measuredWidth > maxW) { x = 0; y += rowH + vGap; rowH = 0 }
            c.layout(paddingLeft + x, paddingTop + y, paddingLeft + x + c.measuredWidth, paddingTop + y + c.measuredHeight)
            x += c.measuredWidth + hGap
            rowH = maxOf(rowH, c.measuredHeight)
        }
    }
}

/** The tick box from the mockups: blue with a tick, dark when the row is focused. */
class TickBox(ctx: Context, on: Boolean) : TextView(ctx) {
    var on: Boolean = on
        set(v) { field = v; update() }
    init {
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        typeface = Typeface.DEFAULT_BOLD
        isDuplicateParentStateEnabled = true
        update()
    }
    override fun drawableStateChanged() { super.drawableStateChanged(); update() }
    private fun update() {
        val focused = isFocused || (parent as? View)?.isFocused == true
        text = if (on) "✓" else ""
        setTextColor(if (focused) context.col(R.color.focus_bg) else context.col(R.color.bg))
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = context.dp(5).toFloat()
            if (on) setColor(if (focused) context.col(R.color.focus_text) else context.col(R.color.blue))
            else { setColor(0); setStroke(context.dp(2), 0xFF5A606A.toInt()) }
        }
    }
}

/**
 * Focused rows, tiles and buttons grow a little; containers clip what is drawn outside them, which cut the
 * focus effect off. Applied to a whole screen (also to views added later): plain containers stop clipping.
 * A scrolling list only clips along the way it scrolls (so scrolled-away items never draw over what is around it)
 * and gets just enough room inside at its ends for its biggest item to grow: measured from the items it really
 * holds, not a fixed number. Across the other way it doesn't clip at all, so wide rows are never cut at the sides.
 */
object FocusRoom {
    /** The most a focused item grows (focus_scale) plus its raised shadow. */
    private const val GROW = 0.06f

    fun install(act: android.app.Activity) {
        val root = act.window.decorView
        root.viewTreeObserver.addOnGlobalLayoutListener { apply(root, act) }
    }

    private fun vertical(v: View) = when (v) {
        is android.widget.HorizontalScrollView -> false
        is androidx.recyclerview.widget.RecyclerView -> v.layoutManager?.canScrollVertically() ?: true
        else -> true
    }

    private fun apply(v: View, ctx: Context) {
        if (v !is android.view.ViewGroup) return
        val scroller = v is android.widget.ScrollView || v is android.widget.HorizontalScrollView || v is androidx.recyclerview.widget.RecyclerView
        if (v.getTag(R.id.focus_room) == null) {
            v.setTag(R.id.focus_room, intArrayOf(0))
            if (!scroller) v.clipChildren = false
            v.clipToPadding = false
            if (scroller) v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> fit(view as android.view.ViewGroup, ctx) }
        }
        if (scroller) fit(v, ctx)
        for (i in 0 until v.childCount) apply(v.getChildAt(i), ctx)
    }

    /** Room at the list's two ends = half of what its biggest item grows by, plus the shadow; clip only along the scroll. */
    private fun fit(v: android.view.ViewGroup, ctx: Context) {
        val vert = vertical(v)
        var biggest = 0
        fun walk(g: View) {
            if (g.isFocusable && g.visibility == View.VISIBLE) biggest = maxOf(biggest, if (vert) g.height else g.width)
            if (g is android.view.ViewGroup) for (i in 0 until g.childCount) walk(g.getChildAt(i))
        }
        for (i in 0 until v.childCount) walk(v.getChildAt(i))
        val need = (biggest * GROW / 2).toInt() + ctx.dp(5)
        val added = v.getTag(R.id.focus_room) as IntArray
        if (need > added[0]) {
            val d = need - added[0]; added[0] = need
            if (vert) v.setPadding(v.paddingLeft, v.paddingTop + d, v.paddingRight, v.paddingBottom + d)
            else v.setPadding(v.paddingLeft + d, v.paddingTop, v.paddingRight + d, v.paddingBottom)
        }
        val big = 100_000
        v.clipBounds = if (vert) android.graphics.Rect(-big, 0, big, v.height) else android.graphics.Rect(0, -big, v.width, big)
    }
}

/**
 * While an app is being moved, only the apps can take focus: everything else on the screen stops being focusable,
 * so plain arrows can never carry the move out of the list. Returns what was switched off; [unlockFocus] puts it back.
 */
fun lockFocus(root: View, keep: (View) -> Boolean): List<View> {
    // Every focusable view, containers included: a scrolling container whose items are switched off would take focus itself
    val off = ArrayList<View>()
    fun walk(v: View) {
        if (v.isFocusable && !keep(v)) { v.isFocusable = false; off += v }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
    }
    walk(root)
    return off
}

fun unlockFocus(views: List<View>) = views.forEach { it.isFocusable = true }
