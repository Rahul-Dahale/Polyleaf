package app.polyleaf

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.models.selection.SelectionBoundary
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream

/* ---------- pages ---------- */

/** Only one page of a renderer may be open at a time, so every access goes through its lock. */
fun renderPage(renderer: PdfRenderer, index: Int, width: Int): Bitmap = synchronized(renderer) {
    renderer.openPage(index).use { p ->
        Bitmap.createBitmap(width, maxOf(1, width * p.height / p.width), Bitmap.Config.ARGB_8888).also {
            it.eraseColor(android.graphics.Color.WHITE)
            p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
    }
}

/** Height over width of a page. */
fun pageRatio(renderer: PdfRenderer, index: Int): Float = synchronized(renderer) {
    renderer.openPage(index).use { it.height.toFloat() / it.width }
}

/** Android 15's text APIs. Rects come back page-relative, ready to draw or save. */
@RequiresApi(35)
object PdfText {
    private fun relative(r: RectF, p: PdfRenderer.Page) = listOf(r.left / p.width, r.top / p.height, r.right / p.width, r.bottom / p.height)

    fun page(renderer: PdfRenderer, index: Int): String = synchronized(renderer) {
        renderer.openPage(index).use { p -> p.textContents.joinToString("\n") { it.text } }
    }

    fun search(renderer: PdfRenderer, query: String): List<Hit> {
        val hits = mutableListOf<Hit>()
        for (i in 0 until renderer.pageCount) {
            synchronized(renderer) {
                renderer.openPage(i).use { p -> p.searchText(query).forEach { m -> hits.add(Hit(i, m.bounds.map { relative(it, p) })) } }
            }
            if (hits.size >= 500) break
        }
        return hits
    }

    /** Text between two page-relative points; equal points select the word there. */
    fun select(renderer: PdfRenderer, index: Int, x1: Float, y1: Float, x2: Float, y2: Float): Picked? = synchronized(renderer) {
        renderer.openPage(index).use { p ->
            fun edge(x: Float, y: Float) = SelectionBoundary(Point((x.coerceIn(0f, 1f) * p.width).toInt(), (y.coerceIn(0f, 1f) * p.height).toInt()))
            val found = p.selectContent(edge(x1, y1), edge(x2, y2))?.selectedTextContents.orEmpty()
            val rects = found.flatMap { it.bounds }.map { relative(it, p) }
            val text = found.joinToString("") { it.text }
            if (text.isBlank() || rects.isEmpty()) null else Picked(index, text, rects)
        }
    }
}

/* ---------- read aloud ---------- */

/** The phone's speech engine, started on first use. [page] follows the reading so the viewer can scroll along. */
class Speaker(private val context: Context, private val onUnavailable: () -> Unit) {
    var speaking by mutableStateOf(false)
        private set
    var page by mutableIntStateOf(-1)
        private set
    private var engine: TextToSpeech? = null
    private var status: Int? = null
    private var pending: List<Pair<Int, String>>? = null

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) { page = utteranceId.substringBefore(':').toIntOrNull() ?: -1 }
        override fun onDone(utteranceId: String) { if (utteranceId.endsWith(":last")) quiet() }
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String) = quiet()
    }

    private fun quiet() { speaking = false; page = -1 }

    private fun start() = TextToSpeech(context) { result ->
        status = result
        pending?.let { speak(it) }
    }.also { it.setOnUtteranceProgressListener(progress) }

    fun speak(parts: List<Pair<Int, String>>) {
        speaking = true
        val tts = engine
        val ready = status
        if (ready == null) { // still connecting: remember what to say
            pending = parts
            if (tts == null) engine = start()
            return
        }
        pending = null
        if (ready != TextToSpeech.SUCCESS || tts == null) { quiet(); onUnavailable(); return }
        tts.stop()
        val chunks = parts.flatMap { (p, text) -> text.chunked(3000).filter { it.isNotBlank() }.map { p to it } }
        if (chunks.isEmpty()) { quiet(); return }
        chunks.forEachIndexed { i, (p, text) ->
            tts.speak(text, TextToSpeech.QUEUE_ADD, null, "$p:$i" + if (i == chunks.lastIndex) ":last" else "")
        }
    }

    fun stop() { pending = null; engine?.stop(); quiet() }
    fun close() { stop(); engine?.shutdown() }
}

/* ---------- share, print, export, create ---------- */

fun shareFile(context: Context, file: File, name: String, mime: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Share $name"))
}

fun printPdf(context: Context, file: File, name: String) {
    val manager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
    manager.print(name, object : PrintDocumentAdapter() {
        override fun onLayout(
            old: PrintAttributes?, new: PrintAttributes, signal: CancellationSignal?,
            callback: PrintDocumentAdapter.LayoutResultCallback, extras: Bundle?,
        ) {
            if (signal?.isCanceled == true) callback.onLayoutCancelled()
            else callback.onLayoutFinished(PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
        }

        override fun onWrite(
            pages: Array<out PageRange>, destination: ParcelFileDescriptor, signal: CancellationSignal?,
            callback: PrintDocumentAdapter.WriteResultCallback,
        ) {
            runCatching { FileInputStream(file).use { i -> FileOutputStream(destination.fileDescriptor).use { i.copyTo(it) } } }
                .onSuccess { callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
                .onFailure { callback.onWriteFailed(it.message) }
        }
    }, null)
}

fun exportPng(pdf: File, page: Int, out: OutputStream) {
    ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { r -> renderPage(r, page.coerceIn(0, r.pageCount - 1), 2000).compress(Bitmap.CompressFormat.PNG, 100, out) }
    }
}

/** Puts each picture on its own A4 page, turned to match its orientation. */
fun imagesToPdf(context: Context, images: List<Uri>, out: OutputStream) {
    val pdf = PdfDocument()
    var count = 0
    images.forEach { uri ->
        val bitmap = decodeImage(context, uri, 2200) ?: return@forEach
        val (w, h) = if (bitmap.width > bitmap.height) 842 to 595 else 595 to 842
        val scale = minOf(w.toFloat() / bitmap.width, h.toFloat() / bitmap.height)
        val left = (w - bitmap.width * scale) / 2
        val top = (h - bitmap.height * scale) / 2
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, ++count).create())
        page.canvas.drawBitmap(bitmap, null, RectF(left, top, left + bitmap.width * scale, top + bitmap.height * scale), Paint(Paint.FILTER_BITMAP_FLAG))
        pdf.finishPage(page)
        bitmap.recycle()
    }
    require(count > 0) { "Those pictures couldn’t be read" }
    pdf.writeTo(out)
    pdf.close()
}

/** Decodes a picture no larger than [max] on its long side, upright according to its EXIF tag. */
fun decodeImage(context: Context, uri: Uri, max: Int): Bitmap? {
    fun stream() = context.contentResolver.openInputStream(uri)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    stream()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > max) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = stream()?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val turn = runCatching { stream()?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } }.getOrNull() ?: 1
    val degrees = when (turn) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    return if (degrees == 0f) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
}

/* ---------- file list thumbnails ---------- */

private val thumbnails = LruCache<String, Bitmap>(48)

@Composable
fun rememberThumbnail(entry: DocEntry): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(thumbnails.get(entry.uri), entry.uri) {
        if (value == null && (entry.kind == Kind.Pdf || entry.kind == Kind.Image)) {
            value = withContext(Dispatchers.IO) { runCatching { thumbnail(context, entry) }.getOrNull() }
                ?.also { thumbnails.put(entry.uri, it) }
        }
    }
    return bitmap?.asImageBitmap()
}

private fun thumbnail(context: Context, entry: DocEntry): Bitmap? {
    val uri = Uri.parse(entry.uri)
    if (entry.kind == Kind.Image) return decodeImage(context, uri, 240)
    return context.contentResolver.openFileDescriptor(uri, "r")?.use { fd -> PdfRenderer(fd).use { renderPage(it, 0, 132) } }
}
