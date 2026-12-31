package app.polyleaf

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.*

object Pdf {
    init { System.loadLibrary("polyleaf_core") }
    external fun load(path: String): String
    external fun save(input: String, output: String, json: String): String
}

data class Mark(val id: String, val page: Int, val kind: String, val pts: List<Float>, val color: Long,
    val opacity: Float, val width: Float, val text: String, val time: Long, val angle: Float = 0f)

private fun List<Mark>.json() = JSONArray(map {
    JSONObject().put("id", it.id).put("page", it.page).put("kind", it.kind).put("pts", JSONArray(it.pts))
        .put("color", it.color).put("opacity", it.opacity.toDouble()).put("width", it.width.toDouble())
        .put("text", it.text).put("time", it.time).put("angle", it.angle.toDouble())
}).toString()

private fun parse(s: String) = JSONArray(s).let { a -> List(a.length()) { i ->
    val o = a.getJSONObject(i); val p = o.getJSONArray("pts")
    Mark(o.getString("id"), o.getInt("page"), o.getString("kind"), List(p.length()) { p.getDouble(it).toFloat() },
        o.getLong("color"), o.getDouble("opacity").toFloat(), o.getDouble("width").toFloat(), o.getString("text"), o.getLong("time"), o.optDouble("angle", 0.0).toFloat())
} }

/** One per opened file, kept while the app runs so switching tabs loses nothing. */
private class Session(val source: File, val renderer: PdfRenderer, val note: String) {
    var marks by mutableStateOf(listOf<Mark>())
    var external = listOf<Mark>()
    private val past = mutableStateListOf<List<Mark>>()
    private val future = mutableStateListOf<List<Mark>>()
    fun checkpoint() { past.add(marks); if (past.size > 100) past.removeAt(0); future.clear() }
    fun commit(next: List<Mark>) { checkpoint(); marks = next }
    fun undo() { if (past.isNotEmpty()) { future.add(marks); marks = past.removeAt(past.lastIndex) } }
    fun redo() { if (future.isNotEmpty()) { past.add(marks); marks = future.removeAt(future.lastIndex) } }
}
private val sessions = mutableMapOf<Uri, Session>()

private val modes = linkedMapOf(
    "View" to emptyList<String>(),
    "Annotate" to listOf("highlight", "underline", "strikeout", "squiggly", "note", "freetext", "move"),
    "Draw" to listOf("pen", "marker", "eraser", "line", "arrow", "square", "circle", "move"),
    "Sign" to listOf("signature", "APPROVED", "CONFIDENTIAL", "DRAFT", "PAID", "REVIEWED", "move", "rotate"))
private val palette = listOf(0xFFFFD60A, 0xFF12B85A, 0xFF1677FF, 0xFFE5383B, 0xFF9B5DE5, 0xFF111111)

private fun bounds(p: List<Float>): Rect {
    val x = p.filterIndexed { i, _ -> i % 2 == 0 }; val y = p.filterIndexed { i, _ -> i % 2 == 1 }
    return Rect(x.min(), y.min(), x.max(), y.max())
}

private fun DrawScope.paint(m: Mark) {
    val p = m.pts.chunked(2).map { Offset(it[0] * size.width, it[1] * size.height) }
    val s = p.first(); val e = p.last()
    val r = bounds(m.pts).let { Rect(it.left * size.width, it.top * size.height, it.right * size.width, it.bottom * size.height) }
    val c = Color(m.color).copy(alpha = m.opacity)
    val w = m.width * size.width
    val stroke = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun line(a: Offset, b: Offset) = drawLine(c, a, b, w, StrokeCap.Round)
    fun text(x: Float, y: Float, px: Float, align: Paint.Align) = drawContext.canvas.nativeCanvas.drawText(
        m.text, x, y, Paint().apply { color = c.toArgb(); textSize = px; textAlign = align; isAntiAlias = true })
    rotate(m.angle, r.center) { when (m.kind) {
        "highlight" -> drawRect(c, r.topLeft, r.size, blendMode = BlendMode.Multiply)
        "underline" -> line(r.bottomLeft, r.bottomRight)
        "strikeout" -> line(r.centerLeft, r.centerRight)
        "squiggly" -> {
            var x = r.left; var up = true
            val path = Path().apply { moveTo(x, r.bottom) }
            while (x < r.right && w > 0) { x = min(x + w * 2, r.right); path.lineTo(x, if (up) r.bottom - w * 1.5f else r.bottom); up = !up }
            drawPath(path, c, style = stroke)
        }
        "ink" -> drawPath(Path().apply {
            moveTo(s.x, s.y)
            for (i in 1 until p.size) quadraticTo(p[i - 1].x, p[i - 1].y, (p[i - 1].x + p[i].x) / 2, (p[i - 1].y + p[i].y) / 2)
            lineTo(e.x, e.y)
        }, c, style = stroke)
        "line" -> line(s, e)
        "arrow" -> {
            line(s, e)
            val an = atan2(e.y - s.y, e.x - s.x)
            for (d in listOf(0.5f, -0.5f)) line(e, Offset(e.x - w * 5 * cos(an + d), e.y - w * 5 * sin(an + d)))
        }
        "square" -> drawRect(c, r.topLeft, r.size, style = stroke)
        "circle" -> drawOval(c, r.topLeft, r.size, style = stroke)
        "note" -> {
            drawRoundRect(c, r.topLeft, r.size, CornerRadius(8f))
            for (i in 1..3) drawLine(Color.Black, Offset(r.left + 6, r.top + r.height * i / 4), Offset(r.right - 6, r.top + r.height * i / 4), 2f)
        }
        "freetext" -> text(r.left, r.top + size.width * 0.025f, size.width * 0.025f, Paint.Align.LEFT)
        "stamp" -> {
            drawRoundRect(c, r.topLeft, r.size, CornerRadius(12f), style = Stroke(w * 2))
            val px = min(r.height * 0.55f, r.width / (m.text.length * 0.72f))
            text(r.center.x, r.center.y + px * 0.35f, px, Paint.Align.CENTER)
        }
    }
    }
    if (m.kind == "stamp" || m.kind == "square" || m.kind == "circle") drawCircle(Color(0xFF1677FF), 7f, r.bottomRight)
}

@Composable
private fun Tool(label: String, on: Boolean = false, go: () -> Unit) {
    TextButton(go) { Text(label, color = if (on) Leaf else Color.White) }
}

@Composable
fun PdfScreen(uri: Uri?) {
    val ctx = LocalContext.current
    if (uri == null) { Text("Open a PDF from Home."); return }
    var failed by remember(uri) { mutableStateOf(false) }
    val session by key(uri) { produceState(sessions[uri], uri) {
        if (value == null) value = withContext(Dispatchers.IO) { runCatching {
            val source = File.createTempFile("src", ".pdf", ctx.cacheDir)
            ctx.contentResolver.openInputStream(uri)!!.use { i -> source.outputStream().use { i.copyTo(it) } }
            val loaded = Pdf.load(source.path)
            // Render a copy without our marks so they are never drawn twice.
            val clean = File.createTempFile("clean", ".pdf", ctx.cacheDir)
            val shown = if (Pdf.save(source.path, clean.path, "[]").isEmpty()) clean else source
            val renderer = PdfRenderer(ParcelFileDescriptor.open(shown, ParcelFileDescriptor.MODE_READ_ONLY))
            Session(source, renderer, if (loaded.startsWith("!")) loaded.drop(1) else "").also {
                if (it.note.isEmpty()) {
                    val (theirs, mine) = parse(loaded).partition { m -> m.kind == "external" }
                    it.external = theirs; it.marks = mine
                }
                sessions[uri] = it
            }
        }.onFailure { failed = true }.getOrNull() }
    } }
    val s = session
    if (s == null) { Text(if (failed) "This PDF can’t be shown. It may be locked or damaged." else "Opening…"); return }
    Editor(s)
}

@Composable
private fun Editor(s: Session) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pages = rememberBackdrop()
    val list = rememberLazyListState()
    var mode by remember { mutableStateOf("View") }
    var tool by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(palette[0]) }
    var opacity by remember { mutableStateOf(0.45f) }
    var width by remember { mutableStateOf(0.005f) }
    var picker by remember { mutableStateOf(false) }
    var drawer by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Mark?>(null) }
    var status by remember { mutableStateOf(s.note) }
    var reading by remember { mutableStateOf("Light") }
    val filter = when (reading) {
        "Sepia" -> ColorFilter.tint(Color(0xFFF4E4C1), BlendMode.Multiply)
        "Dark" -> ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(-1f,0f,0f,0f,255f, 0f,-1f,0f,0f,255f, 0f,0f,-1f,0f,255f, 0f,0f,0f,1f,0f)))
        else -> null
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { out ->
        if (out != null) scope.launch {
            val json = s.marks.json()
            status = withContext(Dispatchers.IO) { runCatching {
                val tmp = File.createTempFile("out", ".pdf", ctx.cacheDir)
                val error = Pdf.save(s.source.path, tmp.path, json)
                if (error.isEmpty()) ctx.contentResolver.openOutputStream(out)!!.use { o -> tmp.inputStream().use { it.copyTo(o) } }
                tmp.delete()
                if (error.isNotEmpty()) android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, out)
                error.ifEmpty { "Saved copy" }
            }.getOrElse { "Couldn’t save: ${it.message}" } }
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().backdropSource(pages), list, userScrollEnabled = mode == "View",
            contentPadding = PaddingValues(bottom = 140.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(s.renderer.pageCount) { i ->
                val bitmap by produceState<Bitmap?>(null, i) {
                    value = withContext(Dispatchers.IO) { synchronized(s.renderer) { s.renderer.openPage(i).use { p ->
                        Bitmap.createBitmap(1080, max(1, 1080 * p.height / p.width), Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(android.graphics.Color.WHITE)
                            p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        } } } }
                }
                val page = bitmap ?: return@items Box(Modifier.fillMaxWidth().height(400.dp))
                var draft by remember { mutableStateOf<Mark?>(null) }
                Box(Modifier.fillMaxWidth().aspectRatio(page.width.toFloat() / page.height)) {
                    Image(page.asImageBitmap(), "Page ${i + 1}", Modifier.fillMaxSize(), colorFilter = filter)
                    Canvas(Modifier.fillMaxSize().pointerInput(mode, tool, color, opacity, width) {
                        if (mode == "View") return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            fun at(o: Offset) = listOf((o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f))
                            val start = at(down.position)
                            val free = tool == "pen" || tool == "marker" || tool == "signature"
                            val stamp = tool.firstOrNull()?.isUpperCase() == true
                            var pts = start + start
                            val target = if (tool != "move" && tool != "rotate") null else s.marks.lastOrNull {
                                it.page == i && (tool == "move" || it.kind == "stamp") && bounds(it.pts).inflate(0.03f).contains(Offset(start[0], start[1])) }
                            var moved = false
                            fun erase(q: List<Float>) {
                                val left = s.marks.filterNot { m -> m.page == i && m.kind == "ink" &&
                                    m.pts.chunked(2).any { hypot(it[0] - q[0], it[1] - q[1]) < 0.025f } }
                                if (left.size != s.marks.size) { if (!moved) s.checkpoint(); moved = true; s.marks = left }
                            }
                            fun make() = Mark(UUID.randomUUID().toString(), i,
                                if (free) "ink" else if (stamp) "stamp" else tool, pts, color,
                                if (tool == "pen" || tool == "signature" || tool == "freetext" || stamp) 1f else opacity,
                                if (tool == "marker") width * 4 else width,
                                if (stamp) tool else "", System.currentTimeMillis())
                            if (tool == "eraser") erase(start)
                            drag(down.id) { change ->
                                change.consume()
                                val q = at(change.position)
                                when {
                                    tool == "eraser" -> erase(q)
                                    tool == "rotate" -> if (target != null) {
                                        if (!moved) s.checkpoint(); moved = true
                                        val mid = bounds(target.pts).center
                                        val deg = Math.toDegrees(atan2(((q[1] - mid.y) * size.height).toDouble(), ((q[0] - mid.x) * size.width).toDouble())).toFloat() + 90
                                        s.marks = s.marks.map { if (it.id == target.id) it.copy(angle = (deg / 5).roundToInt() * 5f) else it }
                                    }
                                    tool == "move" -> if (target != null) {
                                        if (!moved) s.checkpoint(); moved = true
                                        val b = bounds(target.pts)
                                        val resize = hypot(start[0] - b.right, start[1] - b.bottom) < 0.05f
                                        val sx = max(0.1f, (q[0] - b.left) / max(b.width, 0.01f))
                                        val sy = max(0.1f, (q[1] - b.top) / max(b.height, 0.01f))
                                        val next = target.pts.mapIndexed { k, v ->
                                            val x = k % 2 == 0
                                            (if (resize) (if (x) b.left + (v - b.left) * sx else b.top + (v - b.top) * sy)
                                            else v + if (x) (q[0] - start[0]).coerceIn(-b.left, 1 - b.right) else (q[1] - start[1]).coerceIn(-b.top, 1 - b.bottom)).coerceIn(0f, 1f)
                                        }
                                        s.marks = s.marks.map { if (it.id == target.id) it.copy(pts = next) else it }
                                    }
                                    else -> { pts = if (free) pts + q else start + q; draft = make() }
                                }
                            }
                            draft = null
                            if (tool == "" || tool == "eraser" || tool == "move" || tool == "rotate") return@awaitEachGesture
                            val tiny = bounds(pts).let { it.width < 0.02f && it.height < 0.008f }
                            if (tool == "note") pts = start + listOf(start[0] + 0.05f, start[1] + 0.035f)
                            else if (tiny && stamp) pts = start + listOf(start[0] + 0.3f, start[1] + 0.06f)
                            else if (tiny && tool == "freetext") pts = start + listOf(start[0] + 0.4f, start[1] + 0.04f)
                            else if (tiny && !free) return@awaitEachGesture
                            val mark = make()
                            s.commit(s.marks + mark)
                            if (tool == "note" || tool == "freetext") editing = mark
                        }
                    }) { s.marks.filter { it.page == i }.forEach { paint(it) }; draft?.let { paint(it) } }
                }
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            if (status.isNotEmpty()) Text(status, Modifier.glass(12, pages).clickable { status = "" }.padding(8.dp))
            AnimatedVisibility(picker, enter = slideInVertically(liquid()) { it } + fadeIn(), exit = fadeOut()) {
                Column(Modifier.fillMaxWidth().glass(24, pages).padding(16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        palette.forEach { c -> Box(Modifier.size(32.dp).background(Color(c), CircleShape)
                            .border(if (c == color) 3.dp else 1.dp, Color.White, CircleShape).clickable { color = c }) }
                    }
                    Text("Opacity"); Slider(opacity, { opacity = it }, valueRange = 0.1f..1f)
                    Text("Stroke width"); Slider(width, { width = it }, valueRange = 0.002f..0.02f)
                }
            }
            val corner by animateDpAsState(if (mode == "View") 32.dp else 20.dp, liquid(), label = "corner")
            Column(Modifier.glass(corner.value.toInt().coerceAtLeast(0), pages).animateContentSize(liquid()).padding(4.dp)) {
                AnimatedContent(mode, transitionSpec = { (fadeIn(liquid()) + scaleIn(liquid(), 0.9f)) togetherWith fadeOut() }, label = "tools") { m ->
                    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                        if (m == "View") {
                            Tool(reading) { reading = when (reading) { "Light" -> "Sepia"; "Sepia" -> "Dark"; else -> "Light" } }
                            Tool("Notes list") { drawer = true }
                            if (s.note.isEmpty()) Tool("Save copy") { save.launch("annotated.pdf") }
                        } else {
                            Tool("Undo") { s.undo() }; Tool("Redo") { s.redo() }; Tool("Style", picker) { picker = !picker }
                            modes[m]!!.forEach { t -> Tool(t.replaceFirstChar { it.uppercase() }, tool == t) { tool = t } }
                        }
                    }
                }
                Row {
                    modes.keys.filter { it == "View" || s.note.isEmpty() }.forEach { m ->
                        TextButton({ mode = m; tool = modes[m]!!.firstOrNull() ?: ""; picker = false }) {
                            Text(m, color = if (m == mode) Leaf else Color.White) }
                    }
                }
            }
        }

        AnimatedVisibility(drawer, Modifier.align(Alignment.CenterEnd), slideInHorizontally(liquid()) { it }, slideOutHorizontally { it }) {
            Column(Modifier.fillMaxHeight().width(280.dp).glass(24, pages).padding(12.dp)) {
                TextButton({ drawer = false }) { Text("Close") }
                if (s.marks.isEmpty() && s.external.isEmpty()) Text("No annotations yet. Pick Annotate to add one.")
                LazyColumn {
                    items(s.external, key = { it.id }) { m ->
                        Text("Page ${m.page + 1}, read-only: ${m.text}", Modifier.fillMaxWidth()
                            .clickable { scope.launch { list.animateScrollToItem(m.page) }; drawer = false }.padding(vertical = 6.dp))
                    }
                    items(s.marks.sortedBy { it.page }, key = { it.id }) { m ->
                        Column(Modifier.fillMaxWidth().clickable { scope.launch { list.animateScrollToItem(m.page) }; drawer = false }.padding(vertical = 6.dp)) {
                            Text("Page ${m.page + 1}: ${m.text.ifEmpty { m.kind }}", maxLines = 2)
                            Text(android.text.format.DateFormat.format("d MMM, HH:mm", m.time).toString(), style = MaterialTheme.typography.bodySmall)
                            Row {
                                if (m.kind == "note" || m.kind == "freetext") TextButton({ editing = m }) { Text("Edit") }
                                TextButton({ s.commit(s.marks - m) }) { Text("Delete") }
                            }
                        }
                    }
                }
            }
        }

        editing?.let { m ->
            var value by remember(m.id) { mutableStateOf(m.text) }
            AlertDialog({ editing = null },
                title = { Text(if (m.kind == "note") "Note" else "Text box") },
                text = { Column {
                    OutlinedTextField(value, { value = it })
                    if (m.kind == "freetext" && value.any { it.code > 126 }) Text("Other PDF readers may show these characters as ?.")
                } },
                confirmButton = { TextButton({
                    s.commit(s.marks.map { if (it.id == m.id) it.copy(text = value, time = System.currentTimeMillis()) else it })
                    editing = null }) { Text("Save") } },
                dismissButton = { TextButton({ editing = null }) { Text("Cancel") } })
        }
    }
}
