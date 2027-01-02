package app.polyleaf

import androidx.compose.foundation.Image
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class Quick(val label: String, val about: String, val icon: ImageVector, val tint: Color) {
    CreatePdf("Create PDF", "Turn photos and pictures into one PDF", Icn.Create, Ink.Crimson),
    EditPdf("Edit PDF", "Add text, notes and shapes", Icn.Edit, Ink.Violet),
    FillSign("Fill & Sign", "Sign and stamp a form", Icn.Sign, Ink.Cobalt),
    Scan("Scan", "Photograph pages and save them as a PDF", Icn.Camera, Ink.Sky),
    NewSheet("New Sheet", "A blank spreadsheet with formulas", Icn.Sheet, Ink.Amber),
}

@Composable
fun HomeScreen(
    files: List<DocEntry>,
    thumb: @Composable (DocEntry) -> ImageBitmap?,
    onOpen: (DocEntry) -> Unit,
    onMore: (DocEntry) -> Unit,
    onQuick: (Quick) -> Unit,
    onAdd: () -> Unit,
    onAlerts: () -> Unit,
    onProfile: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val shown = files.filter { (tab == 0 || tab == 1 && it.starred || tab == 2 && it.onDevice) && it.name.contains(query, ignoreCase = true) }

    BackHandler(searching) { searching = false; query = "" }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (searching) {
                        SearchField(query, { query = it }, "Search your files", Modifier.weight(1f))
                        IconBtn(Icn.Close, "Close search", { searching = false; query = "" })
                    } else {
                        Image(PolyleafLogo, "Polyleaf", Modifier.size(34.dp))
                        Spacer(Modifier.weight(1f))
                        IconBtn(Icn.Search, "Search", { searching = true })
                        IconBtn(Icn.Bell, "Notifications", onAlerts)
                        IconBtn(Icn.User, "Profile", onProfile)
                    }
                }
            }
            item { Text("Welcome back", Modifier.padding(start = 20.dp, top = 10.dp, bottom = 14.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
            item { QuickRow(onQuick) }
            item {
                Column {
                    FilterTabs(listOf("Recent", "Starred", "On device"), tab, { tab = it }, Modifier.padding(start = 6.dp, top = 14.dp))
                    Hairline()
                }
            }
            if (shown.isEmpty()) item {
                val (title, body) = when {
                    query.isNotEmpty() -> "No matches" to "No file here is called “$query”."
                    tab == 1 -> "No starred files" to "Star a file from its menu to keep it here."
                    tab == 2 -> "Nothing from this device yet" to "Files you open from this phone’s storage show up here."
                    else -> "No recent files" to "Tap + to open a PDF, Word, spreadsheet or text file."
                }
                EmptyState(title, body)
            }
            items(shown, key = { it.uri }) { FileRow(it, thumb(it), { onOpen(it) }, { onMore(it) }) }
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(18.dp).shadow(12.dp, RoundedCornerShape(18.dp)).size(58.dp)
                .clip(RoundedCornerShape(18.dp)).background(Ink.Cobalt).clickable(onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) { Icon(Icn.Plus, "Open or import a file", Modifier.size(28.dp), Color.White) }
    }
}

@Composable
private fun QuickRow(onQuick: (Quick) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(Quick.entries) { q ->
            Column(
                Modifier.width(80.dp).clip(RoundedCornerShape(16.dp)).clickable { onQuick(q) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val shape = RoundedCornerShape(18.dp)
                Box(Modifier.size(66.dp).clip(shape).background(q.tint.copy(alpha = 0.13f)).border(1.dp, q.tint.copy(alpha = 0.3f), shape), Alignment.Center) {
                    Icon(q.icon, null, Modifier.size(30.dp), q.tint)
                }
                Text(q.label, Modifier.padding(top = 8.dp), fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

@Composable
fun CreateScreen(onQuick: (Quick) -> Unit, onOpen: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        ScreenTitle("Create")
        Quick.entries.forEach { q -> ActionCard(q.icon, q.tint, q.label, q.about, { onQuick(q) }) }
        ActionCard(Icn.Folder, Ink.Cobalt, "Open a file", "Browse this phone or a cloud drive", onOpen)
    }
}

@Composable
fun FilesScreen(
    files: List<DocEntry>,
    thumb: @Composable (DocEntry) -> ImageBitmap?,
    onOpen: (DocEntry) -> Unit,
    onMore: (DocEntry) -> Unit,
    onBrowse: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf("All") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val shown = files.filter {
        it.name.contains(query, ignoreCase = true) && when (filter) {
            "PDF" -> it.kind == Kind.Pdf
            "Documents" -> it.kind == Kind.Word || it.kind == Kind.Text
            "Sheets" -> it.kind == Kind.Sheet
            else -> true
        }
    }
    BackHandler(searching) { searching = false; query = "" }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column {
                ScreenTitle("Files") {
                    IconBtn(if (searching) Icn.Close else Icn.Search, if (searching) "Close search" else "Search", { searching = !searching; query = "" })
                }
                if (searching) SearchField(query, { query = it }, "Search your files", Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp))
            }
        }
        item { ActionCard(Icn.Folder, Ink.Cobalt, "Browse files", "Open from this phone or a cloud drive", onBrowse) }
        item { Chips(listOf("All", "PDF", "Documents", "Sheets"), filter, { filter = it }, Modifier.padding(vertical = 10.dp)) }
        if (shown.isEmpty()) item { EmptyState("Nothing here yet", "Files you open are listed here.") }
        items(shown, key = { it.uri }) { FileRow(it, thumb(it), { onOpen(it) }, { onMore(it) }) }
    }
}
