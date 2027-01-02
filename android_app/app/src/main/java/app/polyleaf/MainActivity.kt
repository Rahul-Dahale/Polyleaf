package app.polyleaf

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

object Core {
    init { System.loadLibrary("polyleaf_core") }
    external fun evaluate(input: String): String
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        super.onCreate(savedInstanceState)
        setContent { PolyleafTheme { App() } }
    }
}

/** Full-screen destinations above the five tabs. */
private sealed interface Screen {
    data class Viewer(val uri: Uri, val start: Start) : Screen
    data class Reader(val doc: OpenDoc?) : Screen
}

private val ANY_FILE = arrayOf(
    "application/pdf", "text/*", "application/json", "application/xml", "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel", "application/octet-stream",
)
private val SHEET_FILES = arrayOf(
    "text/csv", "text/comma-separated-values", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-excel", "application/octet-stream",
)

@Composable
fun App() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val library = remember { Library(ctx) }
    val overlay = remember { Overlay() }
    val backdrop = rememberBackdrop()
    val tabStates = rememberSaveableStateHolder()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var screen by remember { mutableStateOf<Screen?>(null) }
    val cells = remember { mutableStateMapOf("A1" to "120", "A2" to "340", "A3" to "210", "A4" to "=SUM(A1:A3)") }
    var sheetName by rememberSaveable { mutableStateOf("Sample sheet") }
    var pendingStart by rememberSaveable { mutableStateOf(Start.Read) }
    var pendingPages by rememberSaveable { mutableStateOf(listOf<String>()) }
    var shotPath by rememberSaveable { mutableStateOf("") }
    var scanned by remember { mutableStateOf(false) }

    fun open(uri: Uri, mode: Start = Start.Read) {
        scope.launch {
            runCatching {
                val entry = withContext(Dispatchers.IO) { describe(ctx, uri) }
                when (entry.kind) {
                    Kind.Pdf -> screen = Screen.Viewer(uri, mode)
                    Kind.Sheet -> {
                        val loaded = withContext(Dispatchers.IO) { loadCells(ctx, uri, entry) }
                        cells.clear()
                        cells.putAll(loaded)
                        sheetName = entry.name
                        tab = Tab.Sheets
                        screen = null
                    }
                    Kind.Image -> { overlay.say("Use Create PDF to turn pictures into a PDF"); return@launch }
                    else -> {
                        val blocks = withContext(Dispatchers.IO) { loadBlocks(ctx, uri, entry) }
                        screen = Screen.Reader(OpenDoc(entry.name, blocks))
                    }
                }
                library.add(entry)
            }.onFailure {
                overlay.say((it as? IllegalStateException ?: it as? IllegalArgumentException)?.message ?: "Couldn’t open that file. Try another one.")
            }
        }
    }
    fun keep(uri: Uri) { runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }

    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { keep(uri); open(uri, pendingStart) }
    }
    fun pick(mode: Start = Start.Read, types: Array<String> = ANY_FILE) {
        pendingStart = mode
        openDocument.launch(if (mode == Start.Read) types else arrayOf("application/pdf"))
    }

    /* Pictures or camera shots -> PDF */
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { out ->
        val pages = pendingPages.map { Uri.parse(it) }
        pendingPages = emptyList()
        if (out != null && pages.isNotEmpty()) scope.launch {
            runCatching { withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(out)!!.use { imagesToPdf(ctx, pages, it) } } }
                .onSuccess { keep(out); open(out) }
                .onFailure { overlay.say("Couldn’t create the PDF") }
        }
    }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) { pendingPages = uris.map { it.toString() }; savePdf.launch("Pictures.pdf") }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) pendingPages = pendingPages + Uri.fromFile(File(shotPath)).toString()
        scanned = pendingPages.isNotEmpty()
    }
    fun capture() {
        val file = File(ctx.cacheDir, "share/scan-${System.currentTimeMillis()}.jpg")
        file.parentFile?.mkdirs()
        shotPath = file.path
        runCatching { camera.launch(FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)) }
            .onFailure { overlay.say("No camera app found on this phone") }
    }
    fun startScan() { pendingPages = emptyList(); capture() }
    LaunchedEffect(scanned) {
        if (!scanned) return@LaunchedEffect
        scanned = false
        overlay.showDialog {
            Text(if (pendingPages.size == 1) "1 page scanned" else "${pendingPages.size} pages scanned", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Add another page, or save them as one PDF.", Modifier.padding(top = 8.dp), Ink.Muted)
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                GhostButton("Discard", { pendingPages = emptyList(); overlay.close() }, color = Ink.Muted)
                Spacer(Modifier.weight(1f))
                GhostButton("Add page", { overlay.close(); capture() })
                PrimaryButton("Save PDF", { overlay.close(); savePdf.launch("Scan.pdf") })
            }
        }
    }

    /* Sheets */
    fun freshSheet() { cells.clear(); sheetName = "Untitled sheet"; tab = Tab.Sheets; screen = null }
    fun newSheet() {
        if (cells.isEmpty()) freshSheet()
        else overlay.showDialog {
            Text("Start a new sheet?", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("The current sheet isn’t saved and will be cleared.", Modifier.padding(top = 8.dp), Ink.Muted)
            DialogButtons("New sheet", { overlay.close(); freshSheet() }, "Cancel", { overlay.close() })
        }
    }

    /* Quick actions, tools and menus */
    fun quick(q: Quick) {
        when (q) {
            Quick.CreatePdf -> pickImages.launch("image/*")
            Quick.EditPdf -> pick(Start.Edit)
            Quick.FillSign -> pick(Start.Sign)
            Quick.Scan -> startScan()
            Quick.NewSheet -> newSheet()
        }
    }
    fun runTool(t: Tool) {
        if (!t.ready) { overlay.say("${t.title} is coming soon"); return }
        when (t) {
            Tool.EditPdf -> pick(Start.Edit)
            Tool.FillSign -> pick(Start.Sign)
            Tool.Comment -> pick(Start.Comment)
            Tool.Liquid -> pick(Start.Liquid)
            Tool.ReadAloud -> pick(Start.ReadAloud)
            Tool.Export -> pick(Start.Export)
            Tool.Documents -> screen = Screen.Reader(null)
            Tool.CreatePdf -> pickImages.launch("image/*")
            Tool.Scan -> startScan()
            Tool.NewSheet -> newSheet()
            else -> Unit
        }
    }
    fun toolMenu(t: Tool) = overlay.showSheet {
        SheetTitle(t.title, if (t.ready) t.about else "${t.about}. Coming soon.")
        SheetRow(t.icon, "Open", { overlay.close(); runTool(t) })
        SheetRow(Icn.Pin, if (t.name in library.pinned) "Unpin" else "Pin to top", { library.togglePin(t.name); overlay.close() })
        Spacer(Modifier.height(8.dp))
    }
    fun shareEntry(e: DocEntry) {
        scope.launch {
            runCatching {
                val copy = withContext(Dispatchers.IO) {
                    val out = File(File(ctx.cacheDir, "share").apply { mkdirs() }, e.name.replace('/', '_'))
                    ctx.contentResolver.openInputStream(Uri.parse(e.uri))!!.use { input -> out.outputStream().use { input.copyTo(it) } }
                    out
                }
                shareFile(ctx, copy, e.name, e.mime.ifEmpty { "*/*" })
            }.onFailure { overlay.say("Couldn’t share that file") }
        }
    }
    fun fileMenu(e: DocEntry) = overlay.showSheet {
        val now = library.files.firstOrNull { it.uri == e.uri } ?: e
        SheetTitle(e.name, e.meta)
        SheetRow(Icn.File, "Open", { overlay.close(); open(Uri.parse(e.uri)) })
        SheetRow(if (now.starred) Icn.StarFill else Icn.Star, if (now.starred) "Remove star" else "Add star", { library.toggleStar(e.uri); overlay.close() })
        SheetRow(Icn.Share, "Share", { overlay.close(); shareEntry(e) })
        SheetRow(Icn.Trash, "Remove from list", { library.remove(e.uri); overlay.close() }, tint = Ink.Coral)
        Spacer(Modifier.height(8.dp))
    }
    fun showAlerts() = overlay.showSheet {
        SheetTitle("Notifications")
        SheetNote("You’re all caught up. Polyleaf doesn’t send notifications.")
        Spacer(Modifier.height(12.dp))
    }
    fun showProfile() = overlay.showSheet {
        SheetTitle("Profile", "No account needed. Polyleaf works with the files you open.")
        SheetNote("${library.files.size} recent, ${library.files.count { it.starred }} starred")
        SheetRow(Icn.Trash, "Clear recent files, keep starred", { library.clearRecent(); overlay.close() })
        Spacer(Modifier.height(8.dp))
    }

    BackHandler(screen != null || tab != Tab.Home) { if (screen != null) screen = null else tab = Tab.Home }
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Box(Modifier.fillMaxSize().background(Ink.Bg)) {
        AnimatedContent(
            screen, Modifier.fillMaxSize().backdropSource(backdrop),
            transitionSpec = {
                (fadeIn(tween(220)) + slideInHorizontally { w -> if (targetState != null) w / 10 else -w / 10 }) togetherWith fadeOut(tween(140))
            },
            label = "screen",
        ) { target ->
            Box(Modifier.fillMaxSize().background(Ink.Bg)) {
                when (target) {
                    is Screen.Viewer -> PdfScreen(target.uri, target.start, library, overlay) { screen = null }
                    is Screen.Reader -> DocsScreen(target.doc, { screen = null }) { pick() }
                    null -> Column(Modifier.fillMaxSize().imePadding()) {
                        Box(Modifier.weight(1f).fillMaxWidth().statusBarsPadding()) {
                            AnimatedContent(
                                tab,
                                transitionSpec = {
                                    (fadeIn(tween(200)) + slideInHorizontally { w -> if (targetState > initialState) w / 14 else -w / 14 }) togetherWith fadeOut(tween(110))
                                },
                                label = "tab",
                            ) { t ->
                                tabStates.SaveableStateProvider(t.name) {
                                    when (t) {
                                        Tab.Home -> HomeScreen(
                                            library.files, { rememberThumbnail(it) }, { open(Uri.parse(it.uri)) }, { fileMenu(it) },
                                            { quick(it) }, { pick() }, { showAlerts() }, { showProfile() },
                                        )
                                        Tab.Create -> CreateScreen({ quick(it) }) { pick() }
                                        Tab.Files -> FilesScreen(library.files, { rememberThumbnail(it) }, { open(Uri.parse(it.uri)) }, { fileMenu(it) }) { pick() }
                                        Tab.Sheets -> SheetScreen(cells, sheetName, { newSheet() }) { pick(types = SHEET_FILES) }
                                        Tab.Tools -> ToolsScreen(library.pinned, { runTool(it) }, { toolMenu(it) })
                                    }
                                }
                            }
                        }
                        if (!keyboardOpen) BottomNav(tab) { tab = it }
                    }
                }
            }
        }
        OverlayHost(overlay, backdrop)
    }
}

private fun readBody(input: InputStream): String = input.bufferedReader().use { r ->
    val buf = CharArray(200_000)
    var n = 0
    while (n < buf.size) { val got = r.read(buf, n, buf.size - n); if (got < 0) break; n += got }
    String(buf, 0, n)
}

private fun loadCells(ctx: Context, uri: Uri, entry: DocEntry): Map<String, String> = ctx.contentResolver.openInputStream(uri)!!.use { input ->
    if (entry.ext == "xlsx" || "spreadsheetml" in entry.mime) readXlsx(input) else readCsv(readBody(input))
}

private fun loadBlocks(ctx: Context, uri: Uri, entry: DocEntry): List<Block> = ctx.contentResolver.openInputStream(uri)!!.use { input ->
    when {
        entry.ext == "docx" || "wordprocessingml" in entry.mime -> readDocx(input)
        entry.ext == "doc" || entry.mime == "application/msword" -> readDoc(input.readCapped())
        else -> {
            val body = readBody(input)
            require('\u0000' !in body) { "This file type isn’t supported yet" }
            readText(body, entry.ext.ifEmpty { if ("json" in entry.mime) "json" else if ("xml" in entry.mime) "xml" else "" })
        }
    }
}
