package app.polyleaf

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

object Core {
    init { System.loadLibrary("polyleaf_core") }
    external fun evaluate(input: String): String
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GlassTheme { App() } }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var tab by remember { mutableStateOf("Home") }
    var pdf by remember { mutableStateOf<Uri?>(null) }
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val cells = remember { mutableStateMapOf("A1" to "120", "A2" to "340", "A3" to "210", "A4" to "=SUM(A1:A3)") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        error = ""
        runCatching {
            val type = ctx.contentResolver.getType(uri).orEmpty()
            if (type == "application/pdf") { pdf = uri; tab = "PDF" } else {
                val body = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { r ->
                    val buf = CharArray(200_000); var n = 0
                    while (n < buf.size) { val got = r.read(buf, n, buf.size - n); if (got < 0) break; n += got }
                    String(buf, 0, n)
                }
                if (type == "text/csv" || type == "text/comma-separated-values") {
                    cells.clear()
                    val comma = Regex(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)")
                    body.lineSequence().take(1000).forEachIndexed { r, line ->
                        line.split(comma).take(26).forEachIndexed { c, v ->
                            if (v.isNotEmpty()) cells["${'A' + c}${r + 1}"] = v.trim('"').replace('\t', ' ')
                        }
                    }
                    tab = "Sheet"
                } else { text = body; tab = "Docs" }
            }
        }.onFailure { error = "Couldn’t open that file. Try another one." }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Crossfade(tab, animationSpec = liquid(), label = "tab") { t ->
                when (t) {
                    "PDF" -> PdfScreen(pdf)
                    "Sheet" -> SheetScreen(cells)
                    "Docs" -> DocScreen(text)
                    else -> Home(error, { picker.launch(arrayOf("application/pdf", "text/*", "application/json", "application/xml")) }) { tab = "Sheet" }
                }
            }
        }
        Row(Modifier.fillMaxWidth().glass(32).padding(4.dp), Arrangement.SpaceEvenly) {
            listOf("Home", "PDF", "Sheet", "Docs").forEach {
                TextButton({ tab = it }) { Text(it, color = if (tab == it) Leaf else Color.White) }
            }
        }
    }
}

@Composable
fun Home(error: String, open: () -> Unit, sheet: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Image(painterResource(R.drawable.ic_fg), "Polyleaf", Modifier.size(96.dp).glass())
        Text("Polyleaf", fontSize = 36.sp)
        listOf("Open a file" to open, "Edit spreadsheet" to sheet).forEach { (label, go) ->
            Text(label, Modifier.fillMaxWidth().glass().clickable(onClick = go).padding(24.dp), fontSize = 20.sp)
        }
        if (error.isNotEmpty()) Text(error)
    }
}

@Composable
fun SheetScreen(cells: MutableMap<String, String>) {
    var sel by remember { mutableStateOf("A1") }
    val shown by remember { derivedStateOf {
        Core.evaluate(cells.entries.joinToString("\n") { "${it.key}\t${it.value}" })
            .lines().filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t') }
    } }
    val scroll = rememberScrollState()
    val col = sel.takeWhile { it.isLetter() }
    val bars = (1..1000).mapNotNull { shown["$col$it"]?.toDoubleOrNull() }.take(20)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(cells[sel] ?: "", { if (it.isEmpty()) cells.remove(sel) else cells[sel] = it },
            Modifier.fillMaxWidth(), label = { Text(sel) }, singleLine = true)
        LazyColumn(Modifier.weight(1f).glass(12)) {
            items(1001) { r ->
                Row(Modifier.horizontalScroll(scroll)) {
                    Text(if (r == 0) "" else "$r", Modifier.width(44.dp).padding(8.dp))
                    for (c in 'A'..'Z') {
                        val id = "$c$r"
                        Text(if (r == 0) "$c" else shown[id] ?: "",
                            Modifier.width(96.dp).border(0.5.dp, if (id == sel) Leaf else Color.White.copy(alpha = 0.15f))
                                .clickable(enabled = r > 0) { sel = id }.padding(8.dp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        val grow by animateFloatAsState(if (bars.isEmpty()) 0f else 1f, liquid(), label = "grow")
        Canvas(Modifier.fillMaxWidth().height(120.dp).glass(12).padding(12.dp)) {
            val max = bars.maxOfOrNull { abs(it) }?.takeIf { it > 0 } ?: return@Canvas
            val w = size.width / bars.size
            bars.forEachIndexed { i, v ->
                val h = (abs(v) / max).toFloat() * size.height * grow
                drawRect(if (v < 0) Rust else Leaf, Offset(i * w + 3, size.height - h), Size((w - 6).coerceAtLeast(1f), h.coerceAtLeast(0f)))
            }
        }
    }
}

@Composable
fun DocScreen(text: String) {
    if (text.isEmpty()) { Text("Open a text, Markdown, JSON or XML file from Home."); return }
    var find by remember { mutableStateOf("") }
    val lines = remember(text, find) { text.lines().filter { it.contains(find, ignoreCase = true) } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), label = { Text("Find in document") }, singleLine = true)
        LazyColumn(Modifier.fillMaxSize().glass(12).padding(12.dp)) { items(lines) { Text(it) } }
    }
}
