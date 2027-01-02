package app.polyleaf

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** [ready] = false means the tool is listed but not built yet; it says so instead of pretending. */
enum class Tool(val title: String, val about: String, val icon: ImageVector, val tint: Color, val groups: String, val ready: Boolean = true) {
    EditPdf("Edit PDF", "Add text boxes, notes and shapes", Icn.Edit, Ink.Violet, "Edit"),
    FillSign("Fill & Sign", "Complete a form and add your signature", Icn.Sign, Ink.Cobalt, "Edit"),
    Comment("Add comment", "Sticky notes and text comments", Icn.Comment, Ink.Amber, "Edit Read"),
    Liquid("Liquid mode", "Reflow PDF text to fit your screen", Icn.Reflow, Ink.Coral, "Read"),
    ReadAloud("Read aloud", "Listen to your PDF on the go", Icn.Speaker, Ink.Sky, "Read"),
    Documents("Documents", "Read Word, text, Markdown and JSON", Icn.TextDoc, Ink.Cobalt, "Read"),
    CreatePdf("Create PDF", "Turn photos and images into a PDF", Icn.Create, Ink.Crimson, "Create Convert"),
    Scan("New scan", "Photograph pages and save as PDF", Icn.Camera, Ink.Sky, "Create"),
    NewSheet("New Spreadsheet", "Blank sheet with formulas and charts", Icn.Sheet, Ink.Violet, "Sheets Create"),
    Export("Export PDF", "Save a page as an image, or the text", Icn.Export, Ink.Crimson, "Convert"),
    Combine("Combine files", "Merge several files into one PDF", Icn.Combine, Ink.Cobalt, "Convert Create", false),
    Organize("Organize pages", "Rotate, move and delete PDF pages", Icn.Organize, Ink.Amber, "Edit", false),
    Crop("Crop pages", "Trim margins or resize pages", Icn.Crop, Ink.Violet, "Edit", false),
    Compress("Compress", "Make PDFs smaller for sharing", Icn.Compress, Ink.Coral, "Convert", false),
    Password("Set password", "Protect a PDF with a password", Icn.Lock, Ink.Cobalt, "Edit", false),
}

@Composable
fun ToolsScreen(pinned: Set<String>, onTool: (Tool) -> Unit, onMore: (Tool) -> Unit) {
    var group by rememberSaveable { mutableStateOf("All") }
    val shown = Tool.entries.filter { group == "All" || group in it.groups }.sortedByDescending { it.name in pinned }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Tools")
        Chips(listOf("All", "Read", "Create", "Edit", "Convert", "Sheets"), group, { group = it }, Modifier.padding(bottom = 14.dp))
        LazyVerticalGrid(
            GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shown, key = { it.name }) { t -> ToolCard(t, t.name in pinned, { onTool(t) }, { onMore(t) }) }
        }
    }
}

@Composable
private fun ToolCard(tool: Tool, pinned: Boolean, onClick: () -> Unit, onMore: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.clip(shape).background(Ink.Card).border(1.dp, Ink.Line, shape).clickable(onClick = onClick).padding(bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 2.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(top = 10.dp)) { IconTile(tool.icon, tool.tint) }
            Spacer(Modifier.weight(1f))
            if (!tool.ready) SoonTag()
            if (pinned) Icon(Icn.Pin, "Pinned", Modifier.size(14.dp), Ink.Muted)
            IconBtn(Icn.More, "Options for ${tool.title}", onMore, tint = Ink.Muted)
        }
        Text(
            tool.title, Modifier.padding(start = 14.dp, end = 10.dp, top = 12.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            tool.about, Modifier.padding(start = 14.dp, end = 12.dp, top = 4.dp), color = Ink.Muted, fontSize = 12.5.sp, lineHeight = 17.sp,
            minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}
