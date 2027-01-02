package app.polyleaf

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

// Readers for what the Docs viewer and Sheets accept. Plain JVM code with no Android types.

fun InputStream.readCapped(max: Int = 24_000_000): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16_384)
    while (out.size() < max) {
        val n = read(buf, 0, minOf(buf.size, max - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

private fun unzip(input: InputStream, wanted: (String) -> Boolean): Map<String, ByteArray> {
    val out = LinkedHashMap<String, ByteArray>()
    ZipInputStream(input.buffered()).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            if (wanted(entry.name)) out[entry.name] = zip.readCapped()
        }
    }
    return out
}

private fun parseXml(xml: ByteArray, handler: DefaultHandler) =
    SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().parse(ByteArrayInputStream(xml), handler)

private fun Attributes.named(name: String): String =
    (0 until length).firstOrNull { getLocalName(it) == name }?.let { getValue(it) }.orEmpty()

/* ---------- .docx ---------- */

fun readDocx(input: InputStream): List<Block> {
    val xml = unzip(input) { it == "word/document.xml" }["word/document.xml"] ?: error("This isn’t a Word document")
    val blocks = mutableListOf<Block>()
    val text = StringBuilder()
    val cell = StringBuilder()
    val row = mutableListOf<String>()
    var style = Style.Body
    var inText = false
    var rows = 0
    var fallback = 0 // mc:Fallback repeats text-box content, so it is skipped
    parseXml(xml, object : DefaultHandler() {
        override fun startElement(uri: String, local: String, q: String, a: Attributes) {
            when (local) {
                "Fallback" -> fallback++
                "t" -> inText = fallback == 0
                "tab" -> if (a.length == 0) text.append('\t') // with attributes it is a tab-stop definition
                "br", "cr" -> text.append('\n')
                "pStyle" -> style = styleFor(a.named("val"))
                "numPr" -> if (style == Style.Body) style = Style.Bullet
                "tr" -> { rows++; row.clear() }
                "tc" -> cell.clear()
            }
        }
        override fun characters(ch: CharArray, start: Int, length: Int) { if (inText) text.append(ch, start, length) }
        override fun endElement(uri: String, local: String, q: String) {
            when (local) {
                "Fallback" -> fallback--
                "t" -> inText = false
                "p" -> {
                    if (rows > 0) {
                        if (text.isNotEmpty()) { if (cell.isNotEmpty()) cell.append(' '); cell.append(text) }
                    } else blocks += Block(text.toString(), style)
                    text.clear()
                    style = Style.Body
                }
                "tc" -> row += cell.toString()
                "tr" -> { blocks += Block(row.joinToString(CELL)); rows-- }
            }
        }
    })
    return blocks
}

private fun styleFor(id: String) = when {
    id.equals("Title", true) || id.equals("Heading1", true) -> Style.H1
    id.equals("Subtitle", true) || id.equals("Heading2", true) -> Style.H2
    id.startsWith("Heading", true) -> Style.H3
    id.startsWith("ListBullet", true) || id.startsWith("ListNumber", true) -> Style.Bullet
    else -> Style.Body
}

private const val CELL = "   |   "

/* ---------- .xlsx and .csv ---------- */

private val CALC = setOf("SUM", "AVERAGE", "MIN", "MAX", "MEDIAN", "ABS", "SQRT", "ROUND", "MOD", "AND", "OR", "NOT", "PMT", "IF", "IFERROR", "COUNT")

/** First worksheet of an .xlsx as "A1" -> content, within the grid (A–Z, 1000 rows). */
fun readXlsx(input: InputStream): Map<String, String> {
    val files = unzip(input) { it == "xl/sharedStrings.xml" || (it.startsWith("xl/worksheets/") && it.endsWith(".xml")) }
    val strings = mutableListOf<String>()
    files["xl/sharedStrings.xml"]?.let { xml ->
        parseXml(xml, object : DefaultHandler() {
            val s = StringBuilder()
            var on = false
            override fun startElement(uri: String, local: String, q: String, a: Attributes) {
                if (local == "si") s.clear() else if (local == "t") on = true
            }
            override fun characters(ch: CharArray, start: Int, length: Int) { if (on) s.append(ch, start, length) }
            override fun endElement(uri: String, local: String, q: String) {
                if (local == "t") on = false else if (local == "si") strings.add(s.toString())
            }
        })
    }
    val sheet = files["xl/worksheets/sheet1.xml"]
        ?: files.filterKeys { it.startsWith("xl/worksheets/") }.minByOrNull { it.key }?.value
        ?: error("This workbook has no sheets")
    val cells = LinkedHashMap<String, String>()
    val inGrid = Regex("[A-Z][0-9]{1,4}")
    parseXml(sheet, object : DefaultHandler() {
        var ref = ""
        var type = ""
        val value = StringBuilder()
        val formula = StringBuilder()
        var into: StringBuilder? = null
        override fun startElement(uri: String, local: String, q: String, a: Attributes) {
            when (local) {
                "c" -> { ref = a.named("r"); type = a.named("t"); value.clear(); formula.clear() }
                "v", "t" -> into = value
                "f" -> into = formula
            }
        }
        override fun characters(ch: CharArray, start: Int, length: Int) { into?.append(ch, start, length) }
        override fun endElement(uri: String, local: String, q: String) {
            if (local == "v" || local == "t" || local == "f") into = null
            if (local != "c" || !inGrid.matches(ref) || ref.drop(1).toInt() !in 1..1000) return
            val saved = when (type) {
                "s" -> strings.getOrElse(value.toString().toIntOrNull() ?: -1) { "" }
                "b" -> if (value.toString() == "1") "TRUE" else "FALSE"
                else -> value.toString()
            }
            val content = supported(formula.toString())?.let { "=$it" } ?: saved
            if (content.isNotEmpty()) cells[ref] = content.replace('\t', ' ').replace('\n', ' ')
        }
    })
    return cells
}

/** The formula, if Polyleaf’s calculator understands all of it; otherwise the saved value is shown. */
private fun supported(formula: String): String? {
    val f = formula.replace("$", "").replace(" ", "").uppercase()
    if (f.isEmpty() || !Regex("[A-Z0-9.+\\-*/^(),:<>=]+").matches(f)) return null
    return f.takeIf { Regex("([A-Z]+)\\(").findAll(f).all { it.groupValues[1] in CALC } }
}

/** CSV rows into "A1"-style cells (first 1000 rows, columns A–Z). */
fun readCsv(body: String): Map<String, String> {
    val cells = LinkedHashMap<String, String>()
    val comma = Regex(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)")
    body.lineSequence().take(1000).forEachIndexed { r, line ->
        line.split(comma).take(26).forEachIndexed { c, v ->
            if (v.isNotEmpty()) cells["${'A' + c}${r + 1}"] = v.trim('"').replace('\t', ' ')
        }
    }
    return cells
}

/* ---------- text, Markdown, JSON, XML ---------- */

fun readText(body: String, ext: String): List<Block> = when (ext) {
    "md", "markdown" -> markdown(body)
    "json" -> prettyJson(body).lines().map { Block(it, Style.Code) }
    "xml", "log", "tsv" -> body.lines().map { Block(it, Style.Code) }
    else -> body.lines().map { Block(it) }
}

private fun markdown(body: String): List<Block> {
    var code = false
    return body.lines().mapNotNull { line ->
        val t = line.trimStart()
        when {
            t.startsWith("```") -> { code = !code; null }
            code -> Block(line, Style.Code)
            t.startsWith("# ") -> inline(t.drop(2), Style.H1)
            t.startsWith("## ") -> inline(t.drop(3), Style.H2)
            t.startsWith("###") -> inline(t.trimStart('#', ' '), Style.H3)
            t.startsWith("- ") || t.startsWith("* ") -> inline(t.drop(2), Style.Bullet)
            else -> inline(line, Style.Body)
        }
    }
}

/** Turns **bold** into bold ranges and drops code backticks. */
private fun inline(s: String, style: Style): Block {
    val out = StringBuilder()
    val bold = mutableListOf<IntRange>()
    s.split("**").forEachIndexed { i, part ->
        val clean = part.replace("`", "")
        if (i % 2 == 1 && clean.isNotEmpty()) bold.add(out.length until out.length + clean.length)
        out.append(clean)
    }
    return Block(out.toString(), style, bold)
}

/** Re-indents JSON without reordering keys or rewriting any value. */
fun prettyJson(json: String): String {
    val out = StringBuilder()
    var depth = 0
    var quoted = false
    var escaped = false
    fun newline() { out.append('\n'); repeat(depth) { out.append("  ") } }
    for (c in json) {
        if (quoted) {
            out.append(c)
            if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false
            continue
        }
        when (c) {
            '"' -> { quoted = true; out.append(c) }
            '{', '[' -> { out.append(c); depth++; newline() }
            '}', ']' -> {
                depth = maxOf(0, depth - 1)
                var last = out.length - 1
                while (last >= 0 && out[last].isWhitespace()) last--
                if (last >= 0 && (out[last] == '{' || out[last] == '[')) out.setLength(last + 1) else newline()
                out.append(c)
            }
            ',' -> { out.append(c); newline() }
            ':' -> out.append(": ")
            ' ', '\n', '\r', '\t' -> {}
            else -> out.append(c)
        }
    }
    return out.toString()
}

/* ---------- legacy .doc ---------- */

private fun le16(b: ByteArray, at: Int) = (b[at].toInt() and 255) or ((b[at + 1].toInt() and 255) shl 8)
private fun le32(b: ByteArray, at: Int) = le16(b, at) or (le16(b, at + 2) shl 16)

/** Body text of a Word 97–2003 file, read through its piece table. */
fun readDoc(bytes: ByteArray): List<Block> {
    val file = Ole(bytes)
    val word = file.stream("WordDocument") ?: error("This isn’t a Word document")
    require(word.size > 0x1AA && le16(word, 0) == 0xA5EC) { "This Word file is too old to read" }
    val flags = le16(word, 10)
    require(flags and 0x0100 == 0) { "This document is password protected" }
    val table = file.stream(if (flags and 0x0200 != 0) "1Table" else "0Table") ?: error("This Word file is damaged")
    val body = le32(word, 0x4C)
    var at = le32(word, 0x1A2)
    val end = at + le32(word, 0x1A6)
    while (at < end && table[at].toInt() == 1) at += 3 + le16(table, at + 1)
    require(at < end && table[at].toInt() == 2) { "This Word file is damaged" }
    val pieces = (le32(table, at + 1) - 4) / 12
    val plc = at + 5
    val text = StringBuilder()
    val cp1252 = charset("windows-1252")
    for (i in 0 until pieces) {
        if (text.length >= body) break
        val count = le32(table, plc + 4 * (i + 1)) - le32(table, plc + 4 * i)
        val fc = le32(table, plc + 4 * (pieces + 1) + 8 * i + 2)
        val offset = fc and 0x3FFFFFFF
        if (fc and 0x40000000 != 0) text.append(String(word, offset / 2, count, cp1252))
        else text.append(String(word, offset, count * 2, Charsets.UTF_16LE))
    }
    return wordBlocks(text.substring(0, minOf(body, text.length)))
}

private fun wordBlocks(raw: String): List<Block> {
    val out = mutableListOf<Block>()
    val line = StringBuilder()
    val fields = ArrayList<Boolean>() // true while inside a field's instruction part
    var cellEnd = false
    for (c in raw) {
        val code = c.code
        when {
            code == 0x13 -> fields.add(true)
            code == 0x14 -> if (fields.isNotEmpty()) fields[fields.lastIndex] = false
            code == 0x15 -> if (fields.isNotEmpty()) fields.removeAt(fields.lastIndex)
            fields.any { it } -> {}
            code == 0x07 && cellEnd -> { // a second cell mark ends the table row
                out.add(Block(line.toString().removeSuffix(CELL))); line.clear(); cellEnd = false
                continue
            }
            code == 0x07 -> { line.append(CELL); cellEnd = true; continue }
            code == 0x0D || code == 0x0C -> { out.add(Block(line.toString())); line.clear() }
            code == 0x0B -> line.append('\n')
            code == 0x1E -> line.append('-')
            code == 9 || code >= 32 -> line.append(c)
        }
        cellEnd = false
    }
    if (line.isNotEmpty()) out.add(Block(line.toString()))
    return out
}

/** Just enough of the OLE2 compound-file format to pull out one named stream. */
private class Ole(private val data: ByteArray) {
    private class Entry(val name: String, val type: Int, val start: Int, val size: Int)
    private val sector: Int
    private val fat: IntArray
    private val entries: List<Entry>

    init {
        require(data.size >= 1536 && le32(data, 0) == 0xE011CFD0.toInt()) { "This isn’t a Word document" }
        sector = 1 shl le16(data, 30)
        require(sector == 512 || sector == 4096) { "This Word file is damaged" }
        val fatSectors = ArrayList<Int>()
        for (i in 0 until 109) le32(data, 76 + 4 * i).let { if (it >= 0) fatSectors.add(it) }
        var difat = le32(data, 68)
        var guard = 0
        while (difat >= 0 && guard++ < data.size / sector) {
            val base = offset(difat)
            for (i in 0 until sector / 4 - 1) le32(data, base + 4 * i).let { if (it >= 0) fatSectors.add(it) }
            difat = le32(data, base + sector - 4)
        }
        val perSector = sector / 4
        fat = IntArray(fatSectors.size * perSector)
        fatSectors.forEachIndexed { k, s -> for (i in 0 until perSector) fat[k * perSector + i] = le32(data, offset(s) + 4 * i) }
        val dir = chain(le32(data, 48))
        entries = (0 until dir.size / 128).map { i ->
            val at = i * 128
            val chars = (le16(dir, at + 64) / 2 - 1).coerceIn(0, 31)
            Entry(String(dir, at, chars * 2, Charsets.UTF_16LE), dir[at + 66].toInt(), le32(dir, at + 116), le32(dir, at + 120))
        }
    }

    private fun offset(s: Int) = (s + 1) * sector

    private fun chain(start: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var s = start
        var steps = 0
        while (s >= 0 && s < fat.size && steps++ <= fat.size) {
            val from = offset(s)
            if (from >= data.size) break
            out.write(data, from, minOf(sector, data.size - from))
            s = fat[s]
        }
        return out.toByteArray()
    }

    fun stream(name: String): ByteArray? {
        val e = entries.firstOrNull { it.type == 2 && it.name == name } ?: return null
        require(e.size in 0..data.size) { "This Word file is damaged" }
        if (e.size >= le32(data, 56)) return chain(e.start).copyOf(e.size)
        val mini = chain(entries.first { it.type == 5 }.start) // small streams live inside the root entry
        val miniFat = chain(le32(data, 60))
        val out = ByteArrayOutputStream()
        var s = e.start
        var steps = 0
        while (s >= 0 && s * 64 + 64 <= mini.size && steps++ <= mini.size / 64) {
            out.write(mini, s * 64, 64)
            s = le32(miniFat, s * 4)
        }
        return out.toByteArray().copyOf(e.size)
    }
}
