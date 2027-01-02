package app.polyleaf

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

@Composable
fun SheetScreen(cells: MutableMap<String, String>, name: String, onNew: () -> Unit, onOpen: () -> Unit) {
    var sel by rememberSaveable { mutableStateOf("A1") }
    val shown by remember(cells) {
        derivedStateOf {
            Core.evaluate(cells.entries.joinToString("\n") { "${it.key}\t${it.value}" })
                .lines().filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t') }
        }
    }
    val scroll = rememberScrollState()
    val col = sel.takeWhile { it.isLetter() }
    val bars = (1..1000).mapNotNull { shown["$col$it"]?.toDoubleOrNull() }.take(20)
    val focus = LocalFocusManager.current
    var editing by remember { mutableStateOf(false) }
    var showChart by rememberSaveable { mutableStateOf(true) }
    var asLine by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Sheets", name) {
            IconBtn(Icn.Create, "New sheet", onNew)
            IconBtn(Icn.Folder, "Open a CSV or Excel file", onOpen)
            IconBtn(Icn.BarChart, "Show chart", { showChart = !showChart }, tint = if (showChart) Ink.Cobalt else Ink.Fg)
        }
        FormulaBar(
            sel, cells[sel] ?: "", editing,
            onChange = { if (it.isEmpty()) cells.remove(sel) else cells[sel] = it },
            onFocus = { editing = it },
            onDone = { focus.clearFocus() },
        )
        Grid(shown, sel, { sel = it }, scroll, Modifier.weight(1f))
        AnimatedVisibility(showChart && !editing, enter = expandVertically(glide()) + fadeIn(), exit = shrinkVertically(glide()) + fadeOut()) {
            ChartCard(col, bars, asLine) { asLine = it }
        }
    }
}

@Composable
private fun FormulaBar(cell: String, value: String, editing: Boolean, onChange: (String) -> Unit, onFocus: (Boolean) -> Unit, onDone: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val edge by animateColorAsState(if (editing) Ink.Cobalt else Ink.Line, label = "edge")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).height(48.dp).clip(shape).background(Ink.Card).border(1.dp, edge, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(cell, Modifier.width(54.dp), color = Ink.Cobalt, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Box(Modifier.width(1.dp).height(24.dp).background(Ink.Line))
        Icon(Icn.Fx, "Formula", Modifier.padding(horizontal = 10.dp).size(20.dp), Ink.Muted)
        BasicTextField(
            value, onChange, Modifier.weight(1f).onFocusChanged { onFocus(it.isFocused) }, singleLine = true,
            textStyle = TextStyle(color = Ink.Fg, fontSize = 15.sp, fontFamily = FontFamily.Monospace), cursorBrush = SolidColor(Ink.Cobalt),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
        )
        if (value.isNotEmpty()) IconBtn(Icn.Trash, "Clear cell", { onChange("") }, tint = Ink.Muted)
        if (editing) IconBtn(Icn.Check, "Done", onDone, tint = Ink.Cobalt)
    }
}

private fun Modifier.gridLines() = drawBehind {
    val s = 1.dp.toPx()
    drawRect(Ink.Grid, Offset(size.width - s, 0f), Size(s, size.height))
    drawRect(Ink.Grid, Offset(0f, size.height - s), Size(size.width, s))
}

@Composable
private fun Grid(shown: Map<String, String>, sel: String, onSelect: (String) -> Unit, scroll: ScrollState, modifier: Modifier) {
    val selCol = sel.first()
    val selRow = sel.drop(1).toIntOrNull()
    Column(modifier.padding(top = 2.dp)) {
        Row {
            HeaderCell("", false, 46.dp, 30.dp)
            Row(Modifier.horizontalScroll(scroll)) { for (c in 'A'..'Z') HeaderCell("$c", c == selCol, 96.dp, 30.dp) }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(1000) { i ->
                val r = i + 1
                Row {
                    HeaderCell("$r", r == selRow, 46.dp, 36.dp)
                    Row(Modifier.horizontalScroll(scroll)) {
                        for (c in 'A'..'Z') {
                            val id = "$c$r"
                            Cell(shown[id] ?: "", id == sel) { onSelect(id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderCell(label: String, on: Boolean, width: Dp, height: Dp) {
    Box(Modifier.size(width, height).background(if (on) Ink.Cell else Ink.Bar).gridLines(), Alignment.Center) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (on) Ink.Cobalt else Ink.Muted)
    }
}

@Composable
private fun Cell(text: String, on: Boolean, onClick: () -> Unit) {
    val number = text.toDoubleOrNull() != null
    Box(
        Modifier.size(96.dp, 36.dp).background(if (on) Ink.Cell else Color.Transparent).gridLines()
            .then(if (on) Modifier.border(2.dp, Ink.Cobalt) else Modifier).clickable(onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = if (number) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Text(text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (text.startsWith("#")) Ink.Coral else Ink.Fg)
    }
}

/** Rounded, glassy bars in cobalt, coral and violet (or a cobalt line) for the selected column. */
@Composable
private fun ChartCard(column: String, values: List<Double>, asLine: Boolean, onStyle: (Boolean) -> Unit) {
    val grow by animateFloatAsState(if (values.isEmpty()) 0f else 1f, spring(0.7f, Spring.StiffnessLow), label = "grow")
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp).clip(shape).background(Ink.Card).border(1.dp, Ink.Line, shape)
            .padding(start = 14.dp, end = 6.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Column $column", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(if (values.isEmpty()) "  no numbers yet" else "  ${values.size} values", fontSize = 12.sp, color = Ink.Muted)
            Spacer(Modifier.weight(1f))
            IconBtn(Icn.BarChart, "Bar chart", { onStyle(false) }, tint = if (asLine) Ink.Muted else Ink.Cobalt)
            IconBtn(Icn.LineChart, "Line chart", { onStyle(true) }, tint = if (asLine) Ink.Cobalt else Ink.Muted)
        }
        Canvas(Modifier.fillMaxWidth().height(104.dp).padding(end = 8.dp)) {
            val max = values.maxOfOrNull { abs(it) }?.takeIf { it > 0 } ?: return@Canvas
            val colors = listOf(Ink.Cobalt, Ink.Coral, Ink.Violet)
            val slot = size.width / values.size
            if (!asLine) values.forEachIndexed { i, v ->
                val h = ((abs(v) / max).toFloat() * size.height * grow).coerceAtLeast(3f)
                val w = minOf(slot * 0.62f, 34.dp.toPx())
                val rect = Rect(Offset(i * slot + (slot - w) / 2, size.height - h), Size(w, h))
                val r = CornerRadius(minOf(8.dp.toPx(), w / 2))
                val bar = Path().apply { addRoundRect(RoundRect(rect, topLeft = r, topRight = r)) }
                val base = if (v < 0) Ink.Crimson else colors[i % colors.size]
                drawPath(bar, Brush.verticalGradient(listOf(base, base.copy(alpha = 0.35f)), rect.top, rect.bottom))
                drawPath(bar, Color.White.copy(alpha = 0.22f), style = Stroke(1.dp.toPx()))
            } else {
                val low = minOf(0.0, values.min())
                val high = maxOf(0.0, values.max())
                val pad = 6.dp.toPx()
                fun at(i: Int): Offset {
                    val x = if (values.size == 1) size.width / 2 else pad + i * (size.width - 2 * pad) / (values.size - 1)
                    val y = size.height - pad - ((values[i] - low) / (high - low)).toFloat() * (size.height - 2 * pad) * grow
                    return Offset(x, y)
                }
                val path = Path().apply { values.indices.forEach { i -> at(i).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
                val area = Path().apply { addPath(path); lineTo(at(values.lastIndex).x, size.height); lineTo(at(0).x, size.height); close() }
                drawPath(area, Brush.verticalGradient(listOf(Ink.Cobalt.copy(alpha = 0.35f), Color.Transparent)))
                drawPath(path, Ink.Cobalt, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                values.indices.forEach { drawCircle(Ink.Coral, 3.5.dp.toPx(), at(it)) }
            }
        }
    }
}
