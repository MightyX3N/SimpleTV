package io.github.mightyx3n.simpletv.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colours and sizes from the desktop installer mockups (1280x800 window). */
object C {
    val bg = Color(0xFF15171B)
    val side = Color(0xFF111317)
    val card = Color(0xFF1B1D22)
    val hi = Color(0xFF23262C)
    val field = Color(0xFF0D0E10)
    val line = Color(0xFF2C3038)
    val text = Color(0xFFE8EAEE)
    val muted = Color(0xFFA3A9B3)
    val dim = Color(0xFF8F95A0)
    val soft = Color(0xFFC4C9D1)
    val green = Color(0xFF3CCF7A)
    val amber = Color(0xFFF0B35A)
    val blue = Color(0xFF4DA3FF)
    val dark = Color(0xFF111317)
    // Bundled fonts (SIL OFL 1.1, licences next to them in resources/font), as in the mockups
    val sans = FontFamily(
        Font("font/Inter-Regular.ttf", FontWeight.Normal),
        Font("font/Inter-Medium.ttf", FontWeight.Medium),
        Font("font/Inter-SemiBold.ttf", FontWeight.SemiBold),
        Font("font/Inter-Bold.ttf", FontWeight.Bold),
    )
    val mono = FontFamily(Font("font/JetBrainsMono-Regular.ttf", FontWeight.Normal))
}

@Composable
fun T(s: String, size: Int = 15, color: Color = C.text, weight: FontWeight = FontWeight.Normal, mono: Boolean = false, maxLines: Int = Int.MAX_VALUE, modifier: Modifier = Modifier) =
    Text(s, modifier = modifier, color = color, fontSize = size.sp, fontWeight = weight, fontFamily = if (mono) C.mono else C.sans, maxLines = maxLines, overflow = TextOverflow.Ellipsis, lineHeight = (size * 1.45).sp)

/** A small read-only tag, like the channel names in the mockups. */
@Composable
fun Chip(s: String, color: Color = C.soft) =
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(C.hi).padding(horizontal = 10.dp, vertical = 5.dp)) { T(s, 12, color, maxLines = 1) }

@Composable
fun Label(s: String, modifier: Modifier = Modifier) = T(s.uppercase(), 13, C.dim, FontWeight.SemiBold, modifier = modifier)

@Composable
fun Sidebar(steps: List<String>, current: Int, footer: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.width(260.dp).fillMaxHeight().background(C.side).padding(horizontal = 20.dp, vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEachIndexed { i, s ->
            val n = i + 1
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(if (n == current) C.hi else Color.Transparent).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(when { n < current -> C.green; n == current -> C.text; else -> Color.Transparent })
                        .then(if (n > current) Modifier.border(1.5.dp, Color(0xFF5A606A), CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) { T(if (n < current) "✓" else "$n", 13, if (n <= current) C.dark else C.dim) }
                T(s, 15, if (n == current) C.text else if (n < current) C.soft else C.dim, if (n == current) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
        Spacer(Modifier.weight(1f))
        footer()
    }
}

@Composable
fun Page(title: String, sub: String, footer: @Composable RowScope.() -> Unit, headerEnd: @Composable RowScope.() -> Unit = {}, scrolls: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                T(title, 28, weight = FontWeight.Bold)
                T(sub, 15, C.muted)
            }
            headerEnd()
        }
        // scrolls = false: the page scrolls a part of itself (a long list with its own scrollbar)
        Column(Modifier.weight(1f).fillMaxWidth().then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = footer)
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, dashed: Boolean = false, content: @Composable ColumnScope.() -> Unit) =
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).then(if (dashed) Modifier.border(1.dp, C.line, RoundedCornerShape(14.dp)) else Modifier.background(C.card))
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
    )

@Composable
fun Btn(text: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.height(44.dp).clip(RoundedCornerShape(10.dp)).background(if (!enabled) C.hi.copy(alpha = 0.5f) else if (primary) C.text else C.hi)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = if (primary) 28.dp else 22.dp),
        contentAlignment = Alignment.Center,
    ) { T(text, 15, if (primary && enabled) C.dark else if (enabled) C.text else C.dim, if (primary) FontWeight.SemiBold else FontWeight.Medium) }
}

@Composable
fun SmallBtn(text: String, onClick: () -> Unit) =
    Box(Modifier.height(34.dp).clip(RoundedCornerShape(8.dp)).background(C.hi).clickable(onClick = onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { T(text, 13) }

@Composable
fun CheckRow(title: String, sub: String, checked: Boolean, subColor: Color = C.dim, dashed: Boolean = false, trailing: (@Composable () -> Unit)? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp))
            .then(if (dashed) Modifier.border(BorderStroke(1.dp, Color(0xFF5A606A)), RoundedCornerShape(10.dp)) else Modifier.background(C.card))
            .clickable { onChange(!checked) }.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Checkbox(checked, { onChange(it) }, Modifier.size(18.dp), colors = CheckboxDefaults.colors(checkedColor = C.blue, uncheckedColor = Color(0xFF5A606A), checkmarkColor = C.field))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            T(title, 15, weight = FontWeight.Medium, maxLines = 1)
            T(sub, 12, subColor, maxLines = 1)
        }
        trailing?.invoke()
    }
}

@Composable
fun LockRow(title: String, sub: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).border(1.dp, C.line, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        T("🔒", 13, C.dim)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { T(title, 15, weight = FontWeight.Medium); T(sub, 12, C.dim) }
    }
}

@Composable
fun Radio(text: String, selected: Boolean, onClick: () -> Unit) =
    Row(Modifier.clickable(onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RadioButton(selected, onClick, Modifier.size(18.dp), colors = RadioButtonDefaults.colors(selectedColor = C.blue, unselectedColor = Color(0xFF5A606A)))
        T(text, 14, if (selected) C.text else C.soft)
    }

@Composable
fun Segmented(options: List<String>, selected: Int, onPick: (Int) -> Unit) =
    Row(Modifier.clip(RoundedCornerShape(10.dp)).background(C.field).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, o ->
            Box(Modifier.height(36.dp).clip(RoundedCornerShape(8.dp)).background(if (i == selected) Color(0xFF2C3038) else Color.Transparent).clickable { onPick(i) }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                T(o, 14, if (i == selected) C.text else C.muted, if (i == selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }

@Composable
fun Field(label: String, value: String, placeholder: String, width: Int, mono: Boolean = true, onChange: (String) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotEmpty()) T(label, 12, C.muted)
        Box(Modifier.width(width.dp).height(40.dp).clip(RoundedCornerShape(8.dp)).background(C.field).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) T(placeholder, 14, Color(0xFF6B717B), mono = mono, maxLines = 1)
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = C.text, fontSize = 14.sp, fontFamily = if (mono) C.mono else C.sans), cursorBrush = SolidColor(C.text), modifier = Modifier.fillMaxWidth())
        }
    }

@Composable
fun <T> Select(label: String, items: List<T>, selected: T?, text: (T) -> String, width: Int, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotEmpty()) T(label, 12, C.muted)
        Box {
            Row(Modifier.width(width.dp).height(40.dp).clip(RoundedCornerShape(8.dp)).background(C.field).clickable { open = true }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                T(selected?.let(text) ?: "Choose…", 14, maxLines = 1, modifier = Modifier.weight(1f)); T("▾", 12, C.muted)
            }
            DropdownMenu(open, { open = false }) {
                items.forEach { it2 -> DropdownMenuItem(text = { Text(text(it2)) }, onClick = { onPick(it2); open = false }) }
            }
        }
    }
}

@Composable
fun Tabs(tvs: List<Tv>, current: Int, trailing: @Composable () -> Unit = {}, onPick: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        T("TV", 13, C.dim)
        tvs.forEachIndexed { i, tv ->
            Box(Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(if (i == current) Color(0xFF2C3038) else Color.Transparent).clickable { onPick(i) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                T(tv.name, 13, if (i == current) C.text else C.muted, if (i == current) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun Bar(progress: Float, color: Color = C.text) =
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(C.line)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(color))
    }

@Suppress("unused") val unusedPadding = PaddingValues(0.dp)


/** The On/Off switch from the mockups: green when on. */
@Composable
fun OnOff(on: Boolean) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterEnd) { T(if (on) "On" else "Off", 13, if (on) C.green else C.muted, FontWeight.SemiBold) }
    Box(
        Modifier.width(40.dp).height(22.dp).clip(RoundedCornerShape(11.dp)).background(if (on) C.green else Color(0xFF4A4F58)).padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(16.dp).clip(RoundedCornerShape(8.dp)).background(Color.White)) }
}

/** One app in the "What to turn off" list: name, what it does, On/Off. Click anywhere on it to switch. */
@Composable
fun AppSwitchRow(title: String, sub: String, on: Boolean, onToggle: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(10.dp)).background(C.card).clickable(onClick = onToggle).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) { T(title, 15, weight = FontWeight.Medium, maxLines = 1); T(sub, 12, C.dim, maxLines = 2) }
        OnOff(on)
    }

/** A group heading in the list, with an optional note on the right. */
@Composable
fun GroupLabel(title: String, note: String) = Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(title, color = C.dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = C.sans, letterSpacing = 0.8.sp, modifier = Modifier.weight(1f))
    if (note.isNotEmpty()) T(note, 12, C.dim, FontWeight.Medium)
}
