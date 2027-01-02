package app.polyleaf

import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    if (m.kind == "stamp" || m.kind == "square" || m.kind == "circle") drawCircle(Ink.Cobalt, 7f, r.bottomRight)
}

/** A copy of the file as it looks now: the original plus this session's annotations. */
private fun Session.snapshot(dir: File, name: String, json: String): File {
    dir.mkdirs()
    val safe = name.replace('/', '_').ifBlank { "document" }
    val out = File(dir, if (safe.endsWith(".pdf", ignoreCase = true)) safe else "$safe.pdf")
    if (note.isNotEmpty() || Pdf.save(source.path, out.path, json).isNotEmpty()) source.copyTo(out, overwrite = true)
    return out
}

@Composable
fun PdfScreen(uri: Uri, start: Start, library: Library, overlay: Overlay, onBack: () -> Unit) {
    val ctx = LocalContext.current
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
    if (s != null) Editor(s, uri, start, library, overlay, onBack)
    else Column(Modifier.fillMaxSize().background(Ink.Bg).statusBarsPadding()) {
        IconBtn(Icn.Back, "Back", onBack, Modifier.padding(4.dp))
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            if (failed) EmptyState("This PDF can’t be shown", "It may be locked or damaged.", action = "Back to files", onAction = onBack)
            else CircularProgressIndicator(color = Ink.Cobalt)
        }
    }
}

@SuppressLint("NewApi") // the PDF text features below are only reached when canReadText (Android 15+)
@Composable
private fun Editor(s: Session, uri: Uri, start: Start, library: Library, overlay: Overlay, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val clipboard = LocalClipboardManager.current
    val pages = rememberBackdrop()
    val list = rememberLazyListState()
    val speaker = remember { Speaker(ctx.applicationContext) { overlay.say("No speech engine is set up on this phone") } }
    DisposableEffect(speaker) { onDispose { speaker.close() } }
    val entry = library.files.firstOrNull { it.uri == uri.toString() } ?: DocEntry(uri.toString(), "Document.pdf", "application/pdf")
    val baseName = entry.name.removeSuffix(".pdf").removeSuffix(".PDF")

    var dock by remember { mutableStateOf<Dock?>(null) }
    var tool by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(inkColors[0]) }
    var opacity by remember { mutableFloatStateOf(0.45f) }
    var width by remember { mutableFloatStateOf(0.005f) }
    var theme by rememberSaveable { mutableStateOf("Light") }
    var reflow by remember { mutableStateOf(start == Start.Liquid && canReadText) }
    var textSize by rememberSaveable { mutableFloatStateOf(17f) }
    var picked by remember { mutableStateOf<Picked?>(null) }
    var picking by remember { mutableStateOf<Job?>(null) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(emptyList<Hit>()) }
    var hit by remember { mutableIntStateOf(0) }
    var marked by remember { mutableStateOf(library.bookmarks(uri.toString())) }
    var exportPage by remember { mutableIntStateOf(0) }
    val spots = remember { mutableStateMapOf<Int, Rect>() } // where each composed page sits, for the selection menu
    var boxOrigin by remember { mutableStateOf(Offset.Zero) }
    val current by remember { derivedStateOf { list.mostVisible() } }
    val filter = when (theme) {
        "Sepia" -> ColorFilter.tint(Color(0xFFF4E4C1), BlendMode.Multiply)
        "Dark" -> ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(-1f,0f,0f,0f,255f, 0f,-1f,0f,0f,255f, 0f,0f,-1f,0f,255f, 0f,0f,0f,1f,0f)))
        else -> null
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { out ->
        if (out != null) scope.launch {
            val json = s.marks.json()
            val status = withContext(Dispatchers.IO) { runCatching {
                val tmp = File.createTempFile("out", ".pdf", ctx.cacheDir)
                val error = Pdf.save(s.source.path, tmp.path, json)
                if (error.isEmpty()) ctx.contentResolver.openOutputStream(out)!!.use { o -> tmp.inputStream().use { it.copyTo(o) } }
                tmp.delete()
                if (error.isNotEmpty()) DocumentsContract.deleteDocument(ctx.contentResolver, out)
                error.ifEmpty { "Saved copy" }
            }.getOrElse { "Couldn’t save: ${it.message}" } }
            overlay.say(status)
        }
    }
    val exportImage = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { out ->
        if (out != null) {
            val json = s.marks.json()
            val page = exportPage
            scope.launch {
                val done = withContext(Dispatchers.IO) { runCatching {
                    val file = s.snapshot(File(ctx.cacheDir, "share"), "export.pdf", json)
                    ctx.contentResolver.openOutputStream(out)!!.use { exportPng(file, page, it) }
                }.isSuccess }
                overlay.say(if (done) "Saved page ${page + 1} as an image" else "Couldn’t export the page")
            }
        }
    }
    val exportText = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { out ->
        if (out != null && canReadText) scope.launch {
            val done = withContext(Dispatchers.IO) { runCatching {
                ctx.contentResolver.openOutputStream(out)!!.bufferedWriter().use { w ->
                    for (i in 0 until s.renderer.pageCount) w.appendLine(PdfText.page(s.renderer, i)).appendLine()
                }
            }.isSuccess }
            overlay.say(if (done) "Saved the text" else "Couldn’t export the text")
        }
    }

    fun choose(d: Dock?) {
        if (d != null && s.note.isNotEmpty()) { overlay.say(s.note); return }
        dock = d
        picked = null
        if (d != null) { tool = d.tools.first(); color = d.color; reflow = false; searching = false }
    }
    fun saveCopy() { if (s.note.isEmpty()) save.launch("$baseName (annotated).pdf") else overlay.say(s.note) }
    fun withCopy(action: (File) -> Unit) {
        val json = s.marks.json()
        scope.launch {
            val file = withContext(Dispatchers.IO) { runCatching { s.snapshot(File(ctx.cacheDir, "share"), entry.name, json) }.getOrNull() }
            if (file == null) overlay.say("Couldn’t prepare the file")
            else runCatching { action(file) }.onFailure { overlay.say("No app on this phone can do that") }
        }
    }
    fun readAloud() {
        if (speaker.speaking) { speaker.stop(); return }
        if (!canReadText) { overlay.say("Read aloud needs Android 15 or newer"); return }
        val from = current
        scope.launch {
            val parts = withContext(Dispatchers.IO) {
                runCatching { (from until s.renderer.pageCount).map { it to PdfText.page(s.renderer, it) } }.getOrDefault(emptyList())
            }
            if (parts.all { it.second.isBlank() }) overlay.say("No readable text here. It may be a scanned page.") else speaker.speak(parts)
        }
    }
    fun pick(page: Int, a: Offset, b: Offset, area: IntSize) {
        if (!canReadText) { overlay.say("Selecting text needs Android 15 or newer"); return }
        picking?.cancel()
        picking = scope.launch {
            picked = withContext(Dispatchers.IO) {
                runCatching { PdfText.select(s.renderer, page, a.x / area.width, a.y / area.height, b.x / area.width, b.y / area.height) }.getOrNull()
            }
        }
    }
    fun toggleBookmark(page: Int) {
        marked = if (page in marked) marked - page else (marked + page).sorted()
        library.setBookmarks(uri.toString(), marked)
    }
    fun jump(page: Int) {
        overlay.close()
        scope.launch { list.animateScrollToItem(page) }
    }
    fun edit(m: Mark) = overlay.showDialog { NoteEditor(m, s, overlay) }
    fun markText(p: Picked, kind: String, tint: Long, alpha: Float) =
        p.rects.map { Mark(UUID.randomUUID().toString(), p.page, kind, it, tint, alpha, 0.003f, "", System.currentTimeMillis()) }
    fun annotate(p: Picked, kind: String, tint: Long, alpha: Float) {
        if (s.note.isNotEmpty()) { overlay.say(s.note); return }
        s.commit(s.marks + markText(p, kind, tint, alpha))
        picked = null
    }
    fun comment(p: Picked) {
        if (s.note.isNotEmpty()) { overlay.say(s.note); return }
        val first = p.rects.first()
        val x = first[0].coerceAtMost(0.94f)
        val y = (first[1] - 0.04f).coerceAtLeast(0f)
        val note = Mark(UUID.randomUUID().toString(), p.page, "note", listOf(x, y, x + 0.05f, y + 0.035f), 0xFFFFD60A, 0.9f, 0.003f, "", System.currentTimeMillis())
        s.commit(s.marks + markText(p, "highlight", 0xFFFFD60A, 0.45f) + note)
        picked = null
        edit(note)
    }
    fun define(words: String) {
        picked = null
        runCatching { ctx.startActivity(Intent(Intent.ACTION_DEFINE).putExtra(Intent.EXTRA_TEXT, words)) }
            .recoverCatching { ctx.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, "define $words")) }
            .onFailure { overlay.say("No app on this phone can define words") }
    }

    fun showView() = overlay.showSheet { ViewSettings(theme, { theme = it }, reflow, { reflow = it; if (it) choose(null) }, textSize) { textSize = it } }
    fun showPages() = overlay.showSheet { PagesSheet(s.renderer.pageCount, current, marked, { pageThumb(s, it) }) { jump(it) } }
    fun showBookmarks() = overlay.showSheet { BookmarksSheet(marked, { jump(it) }) { toggleBookmark(it) } }
    fun showComments() = overlay.showSheet {
        val theirs = s.external.map { CommentItem(null, it.page, it.text.substringBefore(' '), it.text.substringAfter(' ', "")) }
        val mine = s.marks.sortedBy { it.page }.map { CommentItem(it.id, it.page, it.kind, it.text) }
        CommentsSheet(theirs + mine, { jump(it) }, { id -> s.marks.firstOrNull { it.id == id }?.let { edit(it) } }) { id ->
            s.commit(s.marks.filterNot { it.id == id })
        }
    }
    fun showExport() = overlay.showSheet {
        ExportSheet(
            onImage = { overlay.close(); exportPage = current; exportImage.launch("$baseName page ${current + 1}.png") },
            onText = { overlay.close(); if (canReadText) exportText.launch("$baseName.txt") else overlay.say("Text export needs Android 15 or newer") },
        )
    }
    fun showMore() = overlay.showSheet {
        val e = library.files.firstOrNull { it.uri == uri.toString() } ?: entry
        MoreSheet(
            e.name, e.meta, e.starred, current in marked,
            onPrint = { overlay.close(); withCopy { printPdf(ctx, it, e.name) } },
            onStar = { library.toggleStar(e.uri) },
        ) { item ->
            when (item) {
                More.ViewSettings -> showView()
                More.Pages -> showPages()
                More.Bookmarks -> showBookmarks()
                More.Comments -> showComments()
                More.ExportAs -> showExport()
                More.AddBookmark -> {
                    val p = current
                    overlay.close()
                    toggleBookmark(p)
                    overlay.say(if (p in marked) "Bookmarked page ${p + 1}" else "Removed the bookmark")
                }
                More.EditPdf -> { overlay.close(); choose(Dock.Edit) }
                More.ReadAloud -> { overlay.close(); readAloud() }
                More.SaveCopy -> { overlay.close(); saveCopy() }
                More.Compress, More.Combine, More.Password -> overlay.say("${item.label} is coming soon")
            }
        }
    }

    LaunchedEffect(Unit) {
        if (s.note.isNotEmpty()) overlay.say(s.note)
        when (start) {
            Start.Edit -> choose(Dock.Edit)
            Start.Comment -> choose(Dock.Comment)
            Start.Sign -> choose(Dock.Sign)
            Start.Liquid -> if (!canReadText) overlay.say("Liquid mode needs Android 15 or newer") else Unit
            Start.ReadAloud -> readAloud()
            Start.Export -> showExport()
            Start.Read -> Unit
        }
    }
    LaunchedEffect(query, searching) {
        hits = emptyList()
        hit = 0
        if (!searching || query.isBlank() || !canReadText) return@LaunchedEffect
        delay(300)
        hits = withContext(Dispatchers.IO) { runCatching { PdfText.search(s.renderer, query) }.getOrDefault(emptyList()) }
    }
    LaunchedEffect(hits, hit) {
        val match = hits.getOrNull(hit) ?: return@LaunchedEffect
        val top = match.rects.firstOrNull()?.get(1) ?: 0f
        val ratio = withContext(Dispatchers.IO) { pageRatio(s.renderer, match.page) }
        list.animateScrollToItem(match.page, (top * ratio * list.layoutInfo.viewportSize.width - 220).toInt().coerceAtLeast(0))
    }
    LaunchedEffect(speaker.page) { if (speaker.page >= 0 && speaker.page != current) list.animateScrollToItem(speaker.page) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) picked = null }
    BackHandler(searching || dock != null || picked != null) {
        when {
            picked != null -> picked = null
            searching -> { searching = false; query = "" }
            else -> choose(null)
        }
    }

    Column(Modifier.fillMaxSize().background(Ink.Bg).imePadding()) {
        if (searching) {
            val status = when {
                !canReadText -> "Android 15+"
                query.isBlank() -> ""
                hits.isEmpty() -> "0/0"
                else -> "${hit + 1}/${hits.size}"
            }
            ViewerSearchBar(
                query, { query = it }, status,
                onPrev = { if (hits.isNotEmpty()) hit = (hit - 1 + hits.size) % hits.size },
                onNext = { if (hits.isNotEmpty()) hit = (hit + 1) % hits.size },
                onClose = { searching = false; query = "" },
            )
        } else ViewerTopBar(
            speaker.speaking, onBack, onRead = { readAloud() }, onView = { showView() },
            onSearch = {
                choose(null); reflow = false; searching = true
                if (!canReadText) overlay.say("Searching inside PDFs needs Android 15 or newer")
            },
            onShare = { withCopy { shareFile(ctx, it, it.name, "application/pdf") } },
            onMore = { showMore() },
        )

        Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { boxOrigin = it.positionInRoot() }) {
            if (reflow) Reflow(s, list, theme, textSize, Modifier.fillMaxSize().backdropSource(pages))
            else LazyColumn(
                Modifier.fillMaxSize().backdropSource(pages), list, userScrollEnabled = dock == null,
                contentPadding = PaddingValues(bottom = if (dock != null) 200.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(s.renderer.pageCount) { i ->
                    val bitmap by produceState<Bitmap?>(null, i) { value = withContext(Dispatchers.IO) { renderPage(s.renderer, i, 1080) } }
                    val page = bitmap ?: return@items Box(Modifier.fillMaxWidth().height(400.dp))
                    var draft by remember { mutableStateOf<Mark?>(null) }
                    var anchor by remember { mutableStateOf(Offset.Zero) }
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(page.width.toFloat() / page.height)
                            .onGloballyPositioned { spots[i] = Rect(it.positionInRoot(), it.size.toSize()) },
                    ) {
                        Image(page.asImageBitmap(), "Page ${i + 1}", Modifier.fillMaxSize(), colorFilter = filter)
                        Canvas(
                            Modifier.fillMaxSize()
                                // Reading: tap clears a selection, long press selects text, drag extends it.
                                .pointerInput(dock == null) { if (dock == null) detectTapGestures { picked = null } }
                                .pointerInput(dock == null) {
                                    if (dock == null) detectDragGesturesAfterLongPress(
                                        onDragStart = { anchor = it; pick(i, it, it, size) },
                                        onDrag = { change, _ -> change.consume(); pick(i, anchor, change.position, size) },
                                    )
                                }
                                .pointerInput(dock, tool, color, opacity, width) {
                                    if (dock == null) return@pointerInput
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
                                        if (tool == "note" || tool == "freetext") edit(mark)
                                    }
                                },
                        ) {
                            s.marks.filter { it.page == i }.forEach { paint(it) }
                            draft?.let { paint(it) }
                            hits.forEachIndexed { k, h ->
                                if (h.page == i) h.rects.forEach { wash(it, if (k == hit) Ink.Amber.copy(alpha = 0.5f) else Ink.Cobalt.copy(alpha = 0.3f)) }
                            }
                            picked?.takeIf { it.page == i }?.rects?.forEach { wash(it, Ink.Cobalt.copy(alpha = 0.32f)) }
                        }
                        if (i in marked) Icon(Icn.BookmarkFill, "Bookmarked", Modifier.align(Alignment.TopEnd).padding(end = 10.dp).size(22.dp), Ink.Crimson)
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                list.isScrollInProgress, Modifier.align(Alignment.TopEnd).padding(12.dp),
                enter = fadeIn(), exit = fadeOut(tween(400, delayMillis = 900)),
            ) {
                Text(
                    "${current + 1} / ${s.renderer.pageCount}", Modifier.frost(pages, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                )
            }

            val trayDock = latest(dock)
            androidx.compose.animation.AnimatedVisibility(
                dock != null, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(glide()) { it } + fadeIn(), exit = slideOutVertically(glide()) { it } + fadeOut(),
            ) {
                trayDock?.let { d ->
                    ToolTray(
                        d, tool, { tool = it }, color, { color = it }, width, { width = it }, opacity, { opacity = it },
                        onUndo = { s.undo() }, onRedo = { s.redo() }, onSave = { saveCopy() }, onDone = { choose(null) }, backdrop = pages,
                    )
                }
            }

            picked?.let { p ->
                val spot = spots[p.page] ?: return@let
                val gap = with(density) { 10.dp.toPx() }
                val top = spot.top - boxOrigin.y + p.rects.minOf { it[1] } * spot.height
                val bottom = spot.top - boxOrigin.y + p.rects.maxOf { it[3] } * spot.height
                SelectionMenu(
                    pages,
                    onComment = { comment(p) },
                    onHighlight = { annotate(p, "highlight", 0xFFFFD60A, 0.45f) },
                    onUnderline = { annotate(p, "underline", 0xFF3B82F6, 1f) },
                    onStrike = { annotate(p, "strikeout", 0xFFE11D48, 1f) },
                    onEdit = { overlay.say("Editing the PDF’s own text isn’t supported yet") },
                    onCopy = { clipboard.setText(AnnotatedString(p.text)); picked = null; overlay.say("Copied") },
                    onRead = { picked = null; speaker.speak(listOf(p.page to p.text)) },
                    onDefine = { define(p.text.trim()) },
                    modifier = Modifier.nearSelection(top, bottom, gap),
                )
            }
        }

        if (!searching) ToolDock(dock, { d -> choose(if (d == dock) null else d) }, { showMore() })
    }
}

@Composable
private fun NoteEditor(m: Mark, s: Session, overlay: Overlay) {
    var value by remember(m.id) { mutableStateOf(m.text) }
    Text(if (m.kind == "note") "Note" else "Text box", fontSize = 18.sp, fontWeight = FontWeight.Bold)
    OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth().padding(top = 12.dp), minLines = 3)
    if (m.kind == "freetext" && value.any { it.code > 126 }) {
        Text("Other PDF readers may show these characters as ?.", Modifier.padding(top = 6.dp), Ink.Muted, 12.sp)
    }
    DialogButtons("Save", {
        s.commit(s.marks.map { if (it.id == m.id) it.copy(text = value, time = System.currentTimeMillis()) else it })
        overlay.close()
    }, "Cancel", { overlay.close() })
}

/** Liquid mode: the page text reflowed to the screen width. */
@SuppressLint("NewApi")
@Composable
private fun Reflow(s: Session, list: LazyListState, theme: String, textSize: Float, modifier: Modifier) {
    val paper = when (theme) { "Sepia" -> Color(0xFFF4ECD8); "Dark" -> Ink.Bg; else -> Color(0xFFFCFCFD) }
    val ink = if (theme == "Dark") Ink.Fg else Color(0xFF1B1B1F)
    LazyColumn(modifier.background(paper), list, contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)) {
        items(s.renderer.pageCount) { i ->
            val text by produceState<String?>(null, i) {
                value = withContext(Dispatchers.IO) { runCatching { PdfText.page(s.renderer, i) }.getOrDefault("") }
            }
            Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                Text("Page ${i + 1}", Modifier.padding(vertical = 8.dp), Ink.Muted, 12.sp)
                val body = text?.reflowed() ?: "…"
                Text(
                    body.ifBlank { "No selectable text on this page (it may be a scan)." },
                    color = ink, fontSize = textSize.sp, lineHeight = (textSize * 1.6f).sp,
                )
            }
        }
    }
}

/** Joins the layout's hard line breaks and keeps blank lines between paragraphs. */
private fun String.reflowed() = replace("\r\n", "\n").replace(Regex("(?<!\n)\n(?!\n)"), " ")

@Composable
private fun pageThumb(s: Session, page: Int): ImageBitmap? {
    val bitmap by produceState<Bitmap?>(null, page) {
        value = withContext(Dispatchers.IO) { runCatching { renderPage(s.renderer, page, 240) }.getOrNull() }
    }
    return bitmap?.asImageBitmap()
}

private fun LazyListState.mostVisible(): Int = layoutInfo.let { info ->
    info.visibleItemsInfo.maxByOrNull { minOf(it.offset + it.size, info.viewportEndOffset) - maxOf(it.offset, info.viewportStartOffset) }?.index ?: 0
}

private fun DrawScope.wash(r: List<Float>, tint: Color) =
    drawRect(tint, Offset(r[0] * size.width, r[1] * size.height), Size((r[2] - r[0]) * size.width, (r[3] - r[1]) * size.height))

/** Places a popup just above the selected text, or below it when there is no room. */
private fun Modifier.nearSelection(top: Float, bottom: Float, gap: Float) = layout { measurable, constraints ->
    val popup = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        val y = if (top - gap - popup.height >= 0) top - gap - popup.height else bottom + gap
        popup.place((constraints.maxWidth - popup.width) / 2, y.toInt().coerceIn(0, maxOf(0, constraints.maxHeight - popup.height)))
    }
}
