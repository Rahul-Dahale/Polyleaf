package app.polyleaf

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun IconBtn(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Ink.Fg, enabled: Boolean = true) {
    IconButton(onClick, modifier, enabled) { Icon(icon, label, tint = if (enabled) tint else tint.copy(alpha = 0.3f)) }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(Ink.Line))

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = Ink.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, trailing: String = "") {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(Ink.Card).border(1.dp, Ink.Line, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icn.Search, null, Modifier.size(18.dp), Ink.Muted)
        Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            if (value.isEmpty()) Text(hint, color = Ink.Muted, fontSize = 15.sp, maxLines = 1)
            BasicTextField(
                value, onChange, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                textStyle = TextStyle(color = Ink.Fg, fontSize = 15.sp), cursorBrush = SolidColor(Ink.Cobalt),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        if (trailing.isNotEmpty()) Text(trailing, color = Ink.Muted, fontSize = 12.sp)
    }
}

/** Text tabs with a cobalt underline that slides between them. */
@Composable
fun FilterTabs(items: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val spans = remember { mutableStateMapOf<Int, Pair<Dp, Dp>>() }
    val density = LocalDensity.current
    Box(modifier) {
        Row {
            items.forEachIndexed { i, label ->
                val color by animateColorAsState(if (i == selected) Ink.Fg else Ink.Muted, label = "tab")
                Text(
                    label, color = color, fontSize = 15.sp, fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Medium,
                    modifier = Modifier
                        .onGloballyPositioned { with(density) { spans[i] = it.positionInParent().x.toDp() to it.size.width.toDp() } }
                        .clip(RoundedCornerShape(8.dp)).clickable { onSelect(i) }.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
        }
        spans[selected]?.let { (x, w) ->
            val left by animateDpAsState(x + 14.dp, glide(), label = "left")
            val width by animateDpAsState(w - 28.dp, glide(), label = "width")
            Box(Modifier.align(Alignment.BottomStart).offset(x = left).width(width).height(3.dp).background(Ink.Cobalt, RoundedCornerShape(3.dp)))
        }
    }
}

/** Horizontally scrolling category pills. */
@Composable
fun Chips(items: List<String>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            val on = item == selected
            val bg by animateColorAsState(if (on) Ink.Cobalt else Ink.Card, label = "chip")
            Text(
                item, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = if (on) Color.White else Ink.Muted,
                modifier = Modifier.clip(CircleShape).background(bg).border(1.dp, if (on) Color.Transparent else Ink.Line, CircleShape)
                    .clickable { onSelect(item) }.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

val Kind.tint: Color
    get() = when (this) {
        Kind.Pdf -> Ink.Crimson; Kind.Word -> Ink.Cobalt; Kind.Sheet -> Ink.Violet
        Kind.Text -> Ink.Sky; Kind.Image -> Ink.Amber; Kind.Other -> Ink.Muted
    }
val Kind.icon: ImageVector
    get() = when (this) {
        Kind.Pdf -> Icn.File; Kind.Word -> Icn.TextDoc; Kind.Sheet -> Icn.Sheet
        Kind.Text -> Icn.TextDoc; Kind.Image -> Icn.Image; Kind.Other -> Icn.File
    }

@Composable
private fun FormatTag(text: String, color: Color, modifier: Modifier) {
    Text(
        text.uppercase().take(4), modifier.background(color, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp),
        fontSize = 8.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
    )
}

/** First-page thumbnail when there is one, otherwise a page glyph; both carry a coloured format tag. */
@Composable
fun FileThumb(e: DocEntry, thumb: ImageBitmap?) {
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.size(44.dp, 56.dp).clip(shape).background(if (thumb != null) Color.White else Ink.Card).border(1.dp, Ink.Line, shape)) {
        if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        else Icon(e.kind.icon, null, Modifier.align(Alignment.TopCenter).padding(top = 9.dp).size(22.dp), e.kind.tint)
        FormatTag(e.ext.ifEmpty { e.kind.label }, e.kind.tint, Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp))
    }
}

@Composable
fun FileRow(e: DocEntry, thumb: ImageBitmap?, onClick: () -> Unit, onMore: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileThumb(e, thumb)
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 4.dp)) {
            Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Row(Modifier.padding(top = 3.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                Icon(if (e.onDevice) Icn.Phone else Icn.Cloud, if (e.onDevice) "On device" else "Cloud", Modifier.size(13.dp), Ink.Muted)
                if (e.starred) Icon(Icn.StarFill, "Starred", Modifier.size(12.dp), Ink.Amber)
                Text(e.meta, fontSize = 12.sp, color = Ink.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconBtn(Icn.More, "Options for ${e.name}", onMore, tint = Ink.Muted)
    }
}

@Composable
fun IconTile(icon: ImageVector, tint: Color, size: Dp = 44.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(tint.copy(alpha = 0.14f)), Alignment.Center) {
        Icon(icon, null, Modifier.size(size * 0.54f), tint)
    }
}

/** A full-width action with an icon, a title and one line of explanation. */
@Composable
fun ActionCard(icon: ImageVector, tint: Color, title: String, about: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(shape).background(Ink.Card).border(1.dp, Ink.Line, shape)
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, tint)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(about, fontSize = 13.sp, color = Ink.Muted, lineHeight = 18.sp)
        }
        Icon(Icn.Chevron, null, Modifier.size(18.dp), Ink.Muted)
    }
}

@Composable
fun PrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(Ink.Cobalt).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), Color.White)
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun GhostButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Ink.Cobalt) {
    Text(
        label, modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
    )
}

@Composable
fun SoonTag(modifier: Modifier = Modifier) {
    Text(
        "Soon", modifier.border(1.dp, Color(0xFF3F3F4E), CircleShape).padding(horizontal = 8.dp, vertical = 1.dp),
        fontSize = 10.5.sp, lineHeight = 15.sp, color = Ink.Muted, fontWeight = FontWeight.Medium,
    )
}

/** Two stacked pages with a cobalt plus: the empty-state illustration. */
@Composable
fun DocsArt(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(Brush.radialGradient(listOf(Ink.Cobalt.copy(alpha = 0.22f), Color.Transparent), center, w * 0.55f), w * 0.55f)
        fun page(x: Float, y: Float, fill: Color, edge: Color) {
            drawRoundRect(fill, Offset(x, y), Size(w * 0.46f, h * 0.6f), CornerRadius(w * 0.06f))
            drawRoundRect(edge, Offset(x, y), Size(w * 0.46f, h * 0.6f), CornerRadius(w * 0.06f), style = Stroke(1.5.dp.toPx()))
        }
        rotate(-11f) { page(w * 0.17f, h * 0.19f, Ink.Card, Ink.Violet.copy(alpha = 0.75f)) }
        rotate(7f) {
            page(w * 0.34f, h * 0.18f, Ink.Raised, Color(0xFF4B4B5A))
            listOf(0.31f, 0.4f, 0.49f).forEachIndexed { i, y ->
                drawRoundRect(Ink.Muted.copy(alpha = 0.55f), Offset(w * 0.42f, h * y), Size(w * if (i == 2) 0.18f else 0.3f, h * 0.035f), CornerRadius(h * 0.02f))
            }
            drawRoundRect(Ink.Crimson, Offset(w * 0.42f, h * 0.6f), Size(w * 0.15f, h * 0.09f), CornerRadius(w * 0.02f))
        }
        val c = Offset(w * 0.74f, h * 0.75f)
        val r = w * 0.05f
        drawCircle(Ink.Cobalt, w * 0.13f, c)
        drawLine(Color.White, c - Offset(r, 0f), c + Offset(r, 0f), 2.5.dp.toPx(), StrokeCap.Round)
        drawLine(Color.White, c - Offset(0f, r), c + Offset(0f, r), 2.5.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        DocsArt(Modifier.size(128.dp))
        Text(title, Modifier.padding(top = 12.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(body, Modifier.padding(top = 6.dp), fontSize = 14.sp, lineHeight = 20.sp, color = Ink.Muted, textAlign = TextAlign.Center)
        if (action != null) PrimaryButton(action, onAction, Modifier.padding(top = 18.dp), Icn.Folder)
    }
}

enum class Tab { Home, Create, Files, Sheets, Tools }

private val Tab.icons: Pair<ImageVector, ImageVector>
    get() = when (this) {
        Tab.Home -> Icn.Home to Icn.HomeFill
        Tab.Create -> Icn.Create to Icn.CreateFill
        Tab.Files -> Icn.Folder to Icn.FolderFill
        Tab.Sheets -> Icn.Sheet to Icn.SheetFill
        Tab.Tools -> Icn.Tools to Icn.ToolsFill
    }

/** Docked five-tab bar: a pill slides to the chosen tab and its icon gives a small spring bounce. */
@Composable
fun BottomNav(selected: Tab, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Ink.Bar)) {
        Hairline()
        BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp)) {
            val slot = maxWidth / Tab.entries.size
            val pill by animateDpAsState(slot * selected.ordinal + (slot - 56.dp) / 2, spring(0.72f, Spring.StiffnessMediumLow), label = "pill")
            Box(Modifier.offset(x = pill, y = 8.dp).size(56.dp, 30.dp).background(Ink.Cobalt.copy(alpha = 0.18f), CircleShape))
            Row(Modifier.fillMaxSize()) {
                Tab.entries.forEach { tab ->
                    val on = tab == selected
                    val color by animateColorAsState(if (on) Ink.Cobalt else Ink.Muted, label = "tint")
                    val bounce = remember { Animatable(1f) }
                    LaunchedEffect(on) {
                        if (on) {
                            bounce.snapTo(0.75f)
                            bounce.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
                        }
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) { onSelect(tab) }
                            .padding(top = 11.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val (outline, filled) = tab.icons
                        Icon(if (on) filled else outline, null, Modifier.size(24.dp).graphicsLayer { scaleX = bounce.value; scaleY = bounce.value }, color)
                        Text(tab.name, Modifier.padding(top = 7.dp), color = color, fontSize = 11.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
                    }
                }
            }
        }
    }
}
