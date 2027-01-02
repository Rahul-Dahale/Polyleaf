package app.polyleaf

// Everything around the PDF page: top bar, tool dock and tray, selection menu and sheets. No PDF or Android APIs here.

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Bottom dock entries, each with the annotation tools it offers and its starting colour. */
enum class Dock(val label: String, val icon: ImageVector, val tools: List<String>, val color: Long) {
    Edit("Edit PDF", Icn.Edit, listOf("freetext", "note", "move"), 0xFF111111),
    Comment("Comment", Icn.Comment, listOf("note", "freetext", "move"), 0xFFFFD60A),
    Highlight("Highlight", Icn.Highlight, listOf("highlight", "underline", "strikeout", "squiggly", "move"), 0xFFFFD60A),
    Draw("Draw", Icn.Draw, listOf("pen", "marker", "eraser", "line", "arrow", "square", "circle", "move"), 0xFF3B82F6),
    Sign("Fill & Sign", Icn.Sign, listOf("signature", "freetext", "APPROVED", "CONFIDENTIAL", "DRAFT", "PAID", "REVIEWED", "move", "rotate"), 0xFF111111),
}

val inkColors = listOf(0xFFFFD60A, 0xFF3B82F6, 0xFFE11D48, 0xFF8B5CF6, 0xFFF97316, 0xFF111111)

private fun toolLook(tool: String): Pair<String, ImageVector> = when (tool) {
    "freetext" -> "Text" to Icn.TextBox
    "note", "text" -> "Note" to Icn.Note
    "move" -> "Move" to Icn.Move
    "highlight" -> "Highlight" to Icn.Highlight
    "underline" -> "Underline" to Icn.Underline
    "strikeout" -> "Strike" to Icn.Strike
    "squiggly" -> "Squiggly" to Icn.Squiggly
    "pen", "ink" -> "Pen" to Icn.Draw
    "marker" -> "Marker" to Icn.Marker
    "eraser" -> "Eraser" to Icn.Eraser
    "line" -> "Line" to Icn.LineTool
    "arrow" -> "Arrow" to Icn.Arrow
    "square" -> "Box" to Icn.Square
    "circle" -> "Oval" to Icn.Circle
    "signature" -> "Signature" to Icn.Signature
    "rotate" -> "Rotate" to Icn.Rotate
    else -> tool.lowercase().replaceFirstChar { it.uppercase() } to Icn.Stamp
}

@Composable
fun ViewerTopBar(
    reading: Boolean, onBack: () -> Unit, onRead: () -> Unit, onView: () -> Unit,
    onSearch: () -> Unit, onShare: () -> Unit, onMore: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(Ink.Bar).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icn.Back, "Back", onBack)
            Box(Modifier.width(1.dp).height(26.dp).background(Ink.Line))
            ReadSwitch(reading, onRead, Modifier.padding(start = 12.dp))
            Spacer(Modifier.weight(1f))
            IconBtn(Icn.Reflow, "View mode", onView)
            IconBtn(Icn.Search, "Search", onSearch)
            IconBtn(Icn.Share, "Share", onShare)
            IconBtn(Icn.More, "More options", onMore)
        }
        Hairline()
    }
}

@Composable
private fun ReadSwitch(on: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    val knob by animateDpAsState(if (on) 28.dp else 2.dp, glide(), label = "knob")
    val track by animateColorAsState(if (on) Ink.Cobalt else Ink.Raised, label = "track")
    Box(modifier.size(60.dp, 34.dp).clip(CircleShape).background(track).toggleable(on, role = Role.Switch) { onToggle() }) {
        Box(Modifier.offset(x = knob, y = 2.dp).size(30.dp).background(Color.White, CircleShape), Alignment.Center) {
            Icon(if (on) Icn.Speaker else Icn.SpeakerOff, "Read aloud", Modifier.size(18.dp), Ink.Bar)
        }
    }
}

@Composable
fun ViewerSearchBar(query: String, onQuery: (String) -> Unit, status: String, onPrev: () -> Unit, onNext: () -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Ink.Bar).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icn.Back, "Close search", onClose)
            SearchField(query, onQuery, "Find in document", Modifier.weight(1f), status)
            IconBtn(Icn.Up, "Previous match", onPrev)
            IconBtn(Icn.Down, "Next match", onNext)
        }
        Hairline()
    }
}

@Composable
fun ToolDock(active: Dock?, onPick: (Dock) -> Unit, onMore: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Ink.Bar)) {
        Hairline()
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 6.dp)) {
            Dock.entries.forEach { d -> DockButton(d.icon, d.label, d == active, Modifier.weight(1f)) { onPick(d) } }
            DockButton(Icn.Tools, "More tools", false, Modifier.weight(1f), onMore)
        }
    }
}

@Composable
private fun DockButton(icon: ImageVector, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color by animateColorAsState(if (on) Ink.Cobalt else Ink.Fg, label = "dock")
    val wash by animateColorAsState(if (on) Ink.Cobalt.copy(alpha = 0.16f) else Color.Transparent, label = "wash")
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(46.dp, 30.dp).background(wash, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), color) }
        Text(label, Modifier.padding(top = 3.dp), color = color, fontSize = 10.5.sp, maxLines = 1)
    }
}

/** The compact glass toolbar that rises above the dock while a tool is active. */
@Composable
fun ToolTray(
    dock: Dock, tool: String, onTool: (String) -> Unit,
    color: Long, onColor: (Long) -> Unit,
    width: Float, onWidth: (Float) -> Unit,
    opacity: Float, onOpacity: (Float) -> Unit,
    onUndo: () -> Unit, onRedo: () -> Unit, onSave: () -> Unit, onDone: () -> Unit,
    backdrop: Backdrop?, modifier: Modifier = Modifier,
) {
    var fine by remember { mutableStateOf(false) }
    Column(
        modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp).frost(backdrop, RoundedCornerShape(20.dp))
            .pointerInput(Unit) { detectTapGestures {} }.padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icn.Undo, "Undo", onUndo)
            IconBtn(Icn.Redo, "Redo", onRedo)
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.clip(CircleShape).clickable(onClick = onSave).padding(horizontal = 12.dp, vertical = 8.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                Icon(Icn.Save, null, Modifier.size(18.dp), Ink.Cobalt)
                Text("Save copy", color = Ink.Cobalt, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            IconBtn(Icn.Check, "Done", onDone)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(2.dp)) {
            dock.tools.forEach { t ->
                val (label, icon) = toolLook(t)
                val on = t == tool
                Column(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) Ink.Cobalt.copy(alpha = 0.2f) else Color.Transparent)
                        .clickable { onTool(t) }.widthIn(min = 52.dp).padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(icon, null, Modifier.size(20.dp), if (on) Ink.Cobalt else Ink.Fg)
                    Text(label, fontSize = 10.sp, color = if (on) Ink.Cobalt else Ink.Fg.copy(alpha = 0.8f), maxLines = 1)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            inkColors.forEach { c -> ColorDot(c, c == color) { onColor(c) } }
            Spacer(Modifier.weight(1f))
            listOf(0.003f, 0.006f, 0.012f).forEachIndexed { i, w -> StrokeDot((4 + i * 3).dp, width == w) { onWidth(w) } }
            IconBtn(Icn.Sliders, "Fine-tune thickness and opacity", { fine = !fine }, tint = if (fine) Ink.Cobalt else Ink.Fg)
        }
        AnimatedVisibility(fine, enter = expandVertically(glide()) + fadeIn(), exit = shrinkVertically(glide()) + fadeOut()) {
            Column(Modifier.padding(horizontal = 10.dp)) {
                Text("Thickness", fontSize = 12.sp, color = Ink.Muted)
                Slider(width, onWidth, valueRange = 0.001f..0.02f)
                Text("Opacity ${(opacity * 100).toInt()}%", fontSize = 12.sp, color = Ink.Muted)
                Slider(opacity, onOpacity, valueRange = 0.1f..1f)
            }
        }
    }
}

@Composable
private fun ColorDot(c: Long, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = "Colour" }, Alignment.Center) {
        if (on) Box(Modifier.size(28.dp).border(2.dp, Ink.Cobalt, CircleShape))
        Box(Modifier.size(20.dp).background(Color(c), CircleShape).border(1.dp, Color(0x55FFFFFF), CircleShape))
    }
}

@Composable
private fun StrokeDot(d: Dp, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(28.dp).clip(CircleShape).background(if (on) Ink.Cobalt.copy(alpha = 0.22f) else Color.Transparent).clickable(onClick = onClick)
            .semantics { contentDescription = "Thickness" },
        Alignment.Center,
    ) { Box(Modifier.size(d).background(if (on) Ink.Cobalt else Ink.Fg, CircleShape)) }
}

/** The menu for selected text: an icon strip over a few list rows. */
@Composable
fun SelectionMenu(
    backdrop: Backdrop?, onComment: () -> Unit, onHighlight: () -> Unit, onUnderline: () -> Unit, onStrike: () -> Unit,
    onEdit: () -> Unit, onCopy: () -> Unit, onRead: () -> Unit, onDefine: () -> Unit, modifier: Modifier = Modifier,
) {
    Column(modifier.width(236.dp).frost(backdrop, RoundedCornerShape(16.dp)).pointerInput(Unit) { detectTapGestures {} }.padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceBetween) {
            IconBtn(Icn.Comment, "Comment", onComment)
            IconBtn(Icn.Highlight, "Highlight", onHighlight)
            IconBtn(Icn.Underline, "Underline", onUnderline)
            IconBtn(Icn.Strike, "Strikethrough", onStrike)
        }
        Hairline(Modifier.padding(vertical = 2.dp))
        MenuRow(Icn.Edit, "Edit text", onEdit, soon = true)
        MenuRow(Icn.Copy, "Copy text", onCopy)
        MenuRow(Icn.Speaker, "Read aloud", onRead)
        MenuRow(Icn.Book, "Define", onDefine)
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, onClick: () -> Unit, soon: Boolean = false) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), if (soon) Ink.Muted else Ink.Fg)
        Text(label, Modifier.weight(1f).padding(start = 14.dp), color = if (soon) Ink.Muted else Ink.Fg, fontSize = 14.sp)
        if (soon) SoonTag()
    }
}

enum class More(val label: String, val icon: ImageVector, val chevron: Boolean = false, val soon: Boolean = false) {
    ViewSettings("View settings", Icn.Glasses, chevron = true),
    Pages("Pages", Icn.Pages, chevron = true),
    Bookmarks("Bookmarks", Icn.Bookmarks, chevron = true),
    Comments("Comment List", Icn.Comment, chevron = true),
    AddBookmark("Add bookmark", Icn.BookmarkAdd),
    EditPdf("Edit PDF", Icn.Edit),
    ExportAs("Export as…", Icn.Export),
    Compress("Compress PDF", Icn.Compress, soon = true),
    Combine("Combine files", Icn.Combine, soon = true),
    Password("Set password", Icn.Lock, soon = true),
    ReadAloud("Read aloud", Icn.Speaker),
    SaveCopy("Save a copy", Icn.Save),
}

@Composable
fun ColumnScope.MoreSheet(
    name: String, meta: String, starred: Boolean, bookmarked: Boolean,
    onPrint: () -> Unit, onStar: () -> Unit, onPick: (More) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(meta, fontSize = 13.sp, color = Ink.Muted, maxLines = 1)
        }
        IconBtn(Icn.Print, "Print", onPrint)
        IconBtn(if (starred) Icn.StarFill else Icn.Star, if (starred) "Remove star" else "Add star", onStar, tint = if (starred) Ink.Amber else Ink.Fg)
    }
    Hairline()
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        More.entries.forEach { m ->
            val remove = m == More.AddBookmark && bookmarked
            SheetRow(
                if (remove) Icn.BookmarkFill else m.icon, if (remove) "Remove bookmark" else m.label, { onPick(m) },
                chevron = m.chevron, soon = m.soon,
            )
            if (m == More.Comments || m == More.Password) Hairline(Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
    }
}

@Composable
fun SheetNote(text: String) = Text(text, Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = Ink.Muted, fontSize = 14.sp, lineHeight = 20.sp)

@Composable
fun ViewSettings(theme: String, onTheme: (String) -> Unit, reflow: Boolean, onReflow: (Boolean) -> Unit, textSize: Float, onTextSize: (Float) -> Unit) {
    SheetTitle("View settings")
    Chips(listOf("Light", "Sepia", "Dark"), theme, onTheme)
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(Icn.Reflow, Ink.Coral)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text("Liquid mode", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(if (canReadText) "Reflow the text to fit your screen" else "Needs Android 15 or newer", color = Ink.Muted, fontSize = 13.sp)
        }
        Switch(reflow, onReflow, enabled = canReadText)
    }
    if (reflow) Column(Modifier.padding(horizontal = 20.dp)) {
        Text("Text size", color = Ink.Muted, fontSize = 13.sp)
        Slider(textSize, onTextSize, valueRange = 13f..26f)
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
fun ColumnScope.PagesSheet(count: Int, current: Int, marked: List<Int>, thumb: @Composable (Int) -> ImageBitmap?, onJump: (Int) -> Unit) {
    SheetTitle("Pages", if (count == 1) "1 page" else "$count pages")
    LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.weight(1f, fill = false), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(count) { i ->
            Column(Modifier.clickable { onJump(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                val shape = RoundedCornerShape(8.dp)
                Box(
                    Modifier.fillMaxWidth().aspectRatio(0.72f).clip(shape).background(Color.White)
                        .border(if (i == current) 2.dp else 1.dp, if (i == current) Ink.Cobalt else Ink.Line, shape),
                ) {
                    thumb(i)?.let { Image(it, "Page ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    if (i in marked) Icon(Icn.BookmarkFill, "Bookmarked", Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp), Ink.Crimson)
                }
                Text("${i + 1}", Modifier.padding(top = 4.dp), fontSize = 12.sp, color = if (i == current) Ink.Cobalt else Ink.Muted)
            }
        }
    }
}

@Composable
fun ColumnScope.BookmarksSheet(pages: List<Int>, onJump: (Int) -> Unit, onRemove: (Int) -> Unit) {
    SheetTitle("Bookmarks")
    if (pages.isEmpty()) SheetNote("No bookmarks yet. Use “Add bookmark” while reading.")
    LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(bottom = 12.dp)) {
        items(pages) { p ->
            Row(Modifier.fillMaxWidth().clickable { onJump(p) }.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icn.BookmarkFill, null, Modifier.size(20.dp), Ink.Crimson)
                Text("Page ${p + 1}", Modifier.weight(1f).padding(start = 16.dp))
                IconBtn(Icn.Trash, "Remove bookmark", { onRemove(p) }, tint = Ink.Muted)
            }
        }
    }
}

/** [id] = null marks an annotation made by another app, shown read-only. */
data class CommentItem(val id: String?, val page: Int, val kind: String, val text: String)

@Composable
fun ColumnScope.CommentsSheet(entries: List<CommentItem>, onJump: (Int) -> Unit, onEdit: (String) -> Unit, onDelete: (String) -> Unit) {
    SheetTitle("Comment List", if (entries.isEmpty()) null else "${entries.size} on this document")
    if (entries.isEmpty()) SheetNote("Notes, highlights and drawings show up here.")
    LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(bottom = 12.dp)) {
        items(entries) { c ->
            Row(
                Modifier.fillMaxWidth().clickable { onJump(c.page) }.padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val (label, icon) = toolLook(c.kind.lowercase())
                IconTile(icon, if (c.id == null) Ink.Muted else Ink.Cobalt, 36.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("$label, page ${c.page + 1}" + if (c.id == null) " (read-only)" else "", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    if (c.text.isNotBlank()) Text(c.text, color = Ink.Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val id = c.id
                if (id != null) {
                    if (c.kind == "note" || c.kind == "freetext") IconBtn(Icn.Edit, "Edit", { onEdit(id) }, tint = Ink.Muted)
                    IconBtn(Icn.Trash, "Delete", { onDelete(id) }, tint = Ink.Muted)
                }
            }
        }
    }
}

@Composable
fun ExportSheet(onImage: () -> Unit, onText: () -> Unit) {
    SheetTitle("Export as…")
    SheetRow(Icn.Image, "This page as an image (PNG)", onImage)
    SheetRow(Icn.TextDoc, "All text (.txt)", onText)
    SheetNote("Word and PowerPoint export isn’t available yet.")
}
