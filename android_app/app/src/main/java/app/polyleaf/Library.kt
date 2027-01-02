package app.polyleaf

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Recent files, stars, bookmarks and pinned tools, kept in SharedPreferences. */
class Library(context: Context) {
    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    var files by mutableStateOf(read())
        private set
    var pinned by mutableStateOf(prefs.getStringSet("pinned", null)?.toSet() ?: emptySet<String>())
        private set

    fun add(e: DocEntry) {
        val starred = files.any { it.uri == e.uri && it.starred }
        save(listOf(e.copy(starred = starred)) + files.filter { it.uri != e.uri })
    }
    fun toggleStar(uri: String) = save(files.map { if (it.uri == uri) it.copy(starred = !it.starred) else it })
    fun remove(uri: String) = save(files.filter { it.uri != uri })
    fun clearRecent() = save(files.filter { it.starred })
    fun togglePin(id: String) {
        pinned = if (id in pinned) pinned - id else pinned + id
        prefs.edit().putStringSet("pinned", pinned).apply()
    }
    fun bookmarks(uri: String): List<Int> = prefs.getString("bm:$uri", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }
    fun setBookmarks(uri: String, pages: List<Int>) = prefs.edit().putString("bm:$uri", pages.joinToString(",")).apply()

    private fun save(list: List<DocEntry>) {
        files = list.filterIndexed { i, e -> i < 60 || e.starred }
        val json = JSONArray()
        files.forEach { json.put(JSONObject().put("uri", it.uri).put("name", it.name).put("mime", it.mime).put("size", it.size).put("time", it.time).put("star", it.starred)) }
        prefs.edit().putString("files", json.toString()).apply()
    }

    private fun read(): List<DocEntry> = runCatching {
        val a = JSONArray(prefs.getString("files", "[]"))
        List(a.length()) { i ->
            a.getJSONObject(i).let { DocEntry(it.getString("uri"), it.getString("name"), it.optString("mime"), it.optLong("size", -1), it.optLong("time"), it.optBoolean("star")) }
        }
    }.getOrDefault(emptyList())
}

/** Name, size and date of a file chosen through the system picker. */
fun describe(context: Context, uri: Uri): DocEntry {
    var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Document"
    var size = -1L
    var time = 0L
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use
            fun column(key: String) = c.getColumnIndex(key).takeIf { it >= 0 && !c.isNull(it) }
            column(OpenableColumns.DISPLAY_NAME)?.let { name = c.getString(it) }
            column(OpenableColumns.SIZE)?.let { size = c.getLong(it) }
            column(DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.let { time = c.getLong(it) }
        }
    }
    if (uri.scheme == "file") uri.path?.let { File(it) }?.let { size = it.length(); time = it.lastModified() }
    val mime = context.contentResolver.getType(uri).orEmpty()
    return DocEntry(uri.toString(), name, mime, size, if (time > 0) time else System.currentTimeMillis())
}
