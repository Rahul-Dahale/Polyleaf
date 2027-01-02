package app.polyleaf

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Reader for Word, text, Markdown, JSON and XML files; [doc] = null shows the empty state. */
@Composable
fun DocsScreen(doc: OpenDoc?, onBack: () -> Unit, onBrowse: () -> Unit) {
    var searching by remember(doc) { mutableStateOf(false) }
    var find by remember(doc) { mutableStateOf("") }
    var current by remember(doc, find) { mutableIntStateOf(0) }
    var light by rememberSaveable { mutableStateOf(false) }
    val hits = remember(doc, find) {
        if (doc == null || find.isBlank()) emptyList() else doc.blocks.indices.filter { doc.blocks[it].text.contains(find, ignoreCase = true) }
    }
    val list = rememberLazyListState()
    BackHandler(searching) { searching = false; find = "" }
    LaunchedEffect(hits, current) { hits.getOrNull(current)?.let { list.animateScrollToItem(it) } }
    val paper = if (light) Color(0xFFFAFAF9) else Ink.Bg
    val ink = if (light) Color(0xFF18181B) else Ink.Fg

    Column(Modifier.fillMaxSize().background(paper)) {
        Column(Modifier.fillMaxWidth().background(Ink.Bar).statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (searching) {
                    IconBtn(Icn.Back, "Close search", { searching = false; find = "" })
                    val status = if (find.isBlank()) "" else "${if (hits.isEmpty()) 0 else current + 1}/${hits.size}"
                    SearchField(find, { find = it }, "Find in document", Modifier.weight(1f), status)
                    IconBtn(Icn.Up, "Previous match", { if (hits.isNotEmpty()) current = (current - 1 + hits.size) % hits.size })
                    IconBtn(Icn.Down, "Next match", { if (hits.isNotEmpty()) current = (current + 1) % hits.size })
                } else {
                    IconBtn(Icn.Back, "Back", onBack)
                    Text(
                        doc?.name ?: "Documents", Modifier.weight(1f).padding(horizontal = 8.dp),
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (doc != null) {
                        IconBtn(Icn.Search, "Search", { searching = true })
                        IconBtn(if (light) Icn.Moon else Icn.Sun, if (light) "Dark reading" else "Light reading", { light = !light })
                        IconBtn(Icn.Folder, "Open another file", onBrowse)
                    }
                }
            }
            Hairline()
        }
        if (doc == null) {
            Box(Modifier.fillMaxSize().navigationBarsPadding(), Alignment.Center) {
                EmptyState("No document open", "Read Word, text, Markdown, JSON and XML files here.", action = "Browse Files", onAction = onBrowse)
            }
        } else SelectionContainer(Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize().imePadding(), list,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 40.dp),
            ) {
                itemsIndexed(doc.blocks) { i, b -> BlockText(b, find, ink, hits.getOrNull(current) == i) }
                if (doc.blocks.all { it.text.isBlank() }) item { Text("This document has no text.", color = Ink.Muted) }
            }
        }
    }
}

@Composable
private fun BlockText(b: Block, find: String, ink: Color, focused: Boolean) {
    val text = buildAnnotatedString {
        append(b.text)
        b.bold.forEach { addStyle(SpanStyle(fontWeight = FontWeight.Bold), it.first, (it.last + 1).coerceAtMost(b.text.length)) }
        if (find.isNotBlank()) {
            var at = b.text.indexOf(find, ignoreCase = true)
            while (at >= 0) {
                val mark = if (focused) Ink.Amber.copy(alpha = 0.7f) else Ink.Cobalt.copy(alpha = 0.4f)
                addStyle(SpanStyle(background = mark), at, at + find.length)
                at = b.text.indexOf(find, at + find.length, ignoreCase = true)
            }
        }
    }
    when (b.style) {
        Style.H1 -> Text(text, Modifier.padding(top = 18.dp, bottom = 8.dp), ink, fontSize = 26.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold)
        Style.H2 -> Text(text, Modifier.padding(top = 14.dp, bottom = 6.dp), ink, fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
        Style.H3 -> Text(text, Modifier.padding(top = 10.dp, bottom = 4.dp), ink, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
        Style.Bullet -> Row(Modifier.padding(vertical = 2.dp)) {
            Text("•", Modifier.padding(start = 4.dp, end = 12.dp), Ink.Cobalt, fontSize = 16.sp, lineHeight = 25.sp)
            Text(text, color = ink, fontSize = 16.sp, lineHeight = 25.sp)
        }
        Style.Code -> Text(text, color = ink, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp)
        Style.Body -> Text(text, Modifier.padding(vertical = 3.dp), ink, fontSize = 16.sp, lineHeight = 25.sp)
    }
}
