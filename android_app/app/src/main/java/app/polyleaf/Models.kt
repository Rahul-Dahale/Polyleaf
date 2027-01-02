package app.polyleaf

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Kind(val label: String) { Pdf("PDF"), Word("DOC"), Sheet("CSV"), Text("TXT"), Image("IMG"), Other("FILE") }

fun kindOf(name: String, mime: String): Kind {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when {
        mime == "application/pdf" || ext == "pdf" -> Kind.Pdf
        ext == "doc" || ext == "docx" || mime == "application/msword" || "wordprocessingml" in mime -> Kind.Word
        ext == "csv" || ext == "xlsx" || mime == "text/csv" || mime == "text/comma-separated-values" || "spreadsheetml" in mime -> Kind.Sheet
        mime.startsWith("image/") -> Kind.Image
        mime.startsWith("text/") || ext in setOf("txt", "md", "json", "xml", "log", "tsv") || mime == "application/json" || mime == "application/xml" -> Kind.Text
        else -> Kind.Other
    }
}

private val LOCAL_AUTHORITIES = listOf(
    "com.android.externalstorage.documents", "com.android.providers.downloads.documents",
    "com.android.providers.media.documents", "media",
)

/** A file the user has opened. [uri] keeps read access across restarts. */
data class DocEntry(val uri: String, val name: String, val mime: String = "", val size: Long = -1, val time: Long = 0, val starred: Boolean = false) {
    val ext: String get() = name.substringAfterLast('.', "").lowercase()
    val kind: Kind get() = kindOf(name, mime)
    val onDevice: Boolean get() = uri.startsWith("file:") || LOCAL_AUTHORITIES.any { uri.startsWith("content://$it/") }
    val meta: String get() = listOfNotNull(ext.uppercase().ifEmpty { kind.label }, dateText(time), sizeText(size)).joinToString("  •  ")
}

fun sizeText(bytes: Long): String? = when {
    bytes < 0 -> null
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / 1048576.0)
}

fun dateText(time: Long): String? = if (time <= 0) null else SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(time))

enum class Style { H1, H2, H3, Body, Bullet, Code }
data class Block(val text: String, val style: Style = Style.Body, val bold: List<IntRange> = emptyList())
data class OpenDoc(val name: String, val blocks: List<Block>)

/** Text picked on a PDF page; rects are page-relative [left, top, right, bottom] in 0..1. */
data class Picked(val page: Int, val text: String, val rects: List<List<Float>>)
data class Hit(val page: Int, val rects: List<List<Float>>)

/** What a PDF should do as soon as it opens (set by quick actions and the Tools tab). */
enum class Start { Read, Edit, Comment, Sign, Liquid, ReadAloud, Export }
