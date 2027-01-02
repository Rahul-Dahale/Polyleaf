package app.polyleaf

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private fun vector(d: String, filled: Boolean): ImageVector = ImageVector.Builder("icon", 24.dp, 24.dp, 24f, 24f)
    .addPath(
        addPathNodes(d), pathFillType = PathFillType.EvenOdd,
        fill = if (filled) SolidColor(Color.White) else null,
        stroke = SolidColor(Color.White), strokeLineWidth = if (filled) 1.2f else 1.7f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()

private fun line(d: String) = lazy { vector(d, false) }

/** A chisel-tip pen over a solid bar of ink, so it never reads as the eraser. */
private fun highlighter() = ImageVector.Builder("highlighter", 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes("M14.5 3.5l5 5-7.5 7.5H9L7 14v-3z M11.5 6.5l5 5 M7 14l-2.5 2.5H8l1-.5"), stroke = SolidColor(Color.White), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    .addPath(addPathNodes("M4 20.8h16"), stroke = SolidColor(Color.White), strokeLineWidth = 3.4f, strokeLineCap = StrokeCap.Round)
    .build()
private fun solid(d: String) = lazy { vector(d, true) }
private const val STAR = "M12 3.5l2.6 5.3 5.9.9-4.25 4.1 1 5.8L12 16.9l-5.25 2.7 1-5.8L3.5 9.7l5.9-.9z"

/** One outline icon family on a 24-unit grid (filled variants for selected states). Tint recolours them. */
object Icn {
    val Home by line("M4 10.5L12 4l8 6.5V20h-5v-6H9v6H4z")
    val HomeFill by solid("M4 10.5L12 4l8 6.5V20h-5v-6H9v6H4z")
    val Create by line("M13 3H6v18h12V8z M13 3v5h5 M12 11v6 M9 14h6")
    val CreateFill by solid("M13 3H6v18h12V8z M10.7 9.8h2.6v2.9h2.9v2.6h-2.9v2.9h-2.6v-2.9H7.8v-2.6h2.9z")
    val Folder by line("M3.5 6.5H9l2 2.5h9.5v10h-17z")
    val FolderFill by solid("M3.5 6.5H9l2 2.5h9.5v10h-17z")
    val Sheet by line("M4 4.5h16v15H4z M4 9.5h16 M4 14.5h16 M10 9.5v10")
    val SheetFill by solid("M4 4.5h16v4H4z M4 11h6.5v3.5H4z M13 11h7v3.5h-7z M4 17h6.5v2.5H4z M13 17h7v2.5h-7z")
    val Tools by line("M4.5 4.5h6v6h-6z M13.5 4.5h6v6h-6z M4.5 13.5h6v6h-6z M13.5 13.5h6v6h-6z")
    val ToolsFill by solid("M4.5 4.5h6v6h-6z M13.5 4.5h6v6h-6z M4.5 13.5h6v6h-6z M13.5 13.5h6v6h-6z")

    val Search by line("M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 0 0 0-13z M20 20l-4.8-4.8")
    val Bell by line("M6 10a6 6 0 0 1 12 0c0 5 2 6.5 2 7.5H4c0-1 2-2.5 2-7.5z M10 20.5a2.1 2.1 0 0 0 4 0")
    val User by line("M12 11.5a3.75 3.75 0 1 0 0-7.5a3.75 3.75 0 0 0 0 7.5z M5 20c.7-3.4 3.6-5.3 7-5.3s6.3 1.9 7 5.3")
    val Back by line("M20 12H4.5 M11 5.5L4.5 12l6.5 6.5")
    val Plus by line("M12 5v14 M5 12h14")
    val Close by line("M6 6l12 12 M18 6L6 18")
    val Check by line("M5 12.5l4.5 4.5L19 7.5")
    val Chevron by line("M9.5 5.5L16 12l-6.5 6.5")
    val Up by line("M6 14.5l6-6 6 6")
    val Down by line("M6 9.5l6 6 6-6")
    val More by solid("M11 5a1 1 0 1 0 2 0a1 1 0 1 0-2 0z M11 12a1 1 0 1 0 2 0a1 1 0 1 0-2 0z M11 19a1 1 0 1 0 2 0a1 1 0 1 0-2 0z")
    val Share by line("M18 8.5a2.5 2.5 0 1 0 0-5a2.5 2.5 0 0 0 0 5z M6 14.5a2.5 2.5 0 1 0 0-5a2.5 2.5 0 0 0 0 5z M18 20.5a2.5 2.5 0 1 0 0-5a2.5 2.5 0 0 0 0 5z M8.2 10.9l7.6-3.8 M8.2 13.1l7.6 3.8")
    val Speaker by line("M4 9.5h3.5L12 5.5v13l-4.5-4H4z M15.5 9a4.5 4.5 0 0 1 0 6 M18.2 6.5a8 8 0 0 1 0 11")
    val SpeakerOff by line("M4 9.5h3.5L12 5.5v13l-4.5-4H4z M16 9.5l5 5 M21 9.5l-5 5")
    val Reflow by line("M8 4c2.4 3.4 4.8 6.4 4.8 9.4a4.8 4.8 0 0 1-9.6 0C3.2 10.4 5.6 7.4 8 4z M15 8h6 M16 12h5 M15.5 16h5.5")
    val Print by line("M7 9V3.5h10V9 M7 18H4V9.5h16V18h-3 M7 14h10v6.5H7z")
    val Star by line(STAR)
    val StarFill by solid(STAR)
    val Glasses by line("M6.5 17.5a3.5 3.5 0 1 0 0-7a3.5 3.5 0 0 0 0 7z M17.5 17.5a3.5 3.5 0 1 0 0-7a3.5 3.5 0 0 0 0 7z M10 13.5c1.2-1 2.8-1 4 0 M3 14l2-7.5h2 M21 14l-2-7.5h-2")
    val Pages by line("M5 4h5.5v7H5z M13.5 4H19v7h-5.5z M5 13.5h5.5V20H5z M13.5 13.5H19V20h-5.5z")
    val Bookmark by line("M7 3.5h10v17l-5-3.6-5 3.6z")
    val BookmarkFill by solid("M7 3.5h10v17l-5-3.6-5 3.6z")
    val Bookmarks by line("M5 3.5h9v17l-4.5-3.2L5 20.5z M17 6.5h3 M17 10.5h3 M17 14.5h3")
    val BookmarkAdd by line("M6 3.5h12v17L12 16.6 6 20.5z M12 7.5v5 M9.5 10h5")
    val Comment by line("M12 4a8 8 0 0 1 0 16c-1.4 0-2.7-.35-3.85-.96L4 20l1.1-3.9A8 8 0 0 1 12 4z M8.5 10.5h7 M8.5 14h4.5")
    val Edit by line("M11 5H5v14h14v-6 M17.5 3.8l2.7 2.7-8.2 8.2-3.3.6.6-3.3z")
    val Export by line("M13 3H6v18h6 M13 3l5 5v4 M13 3v5h5 M13.5 17.5H21 M18 14.5l3 3-3 3")
    val Compress by line("M9 3.5V9H3.5 M15 3.5V9h5.5 M9 20.5V15H3.5 M15 20.5V15h5.5")
    val Combine by line("M12 8.5v-5H4v13h5 M9 8.5h8l3 3v9H9z M14.5 12v5 M12.3 14.8l2.2 2.2 2.2-2.2")
    val Lock by line("M6 10.5h12v10H6z M8.5 10.5V8a3.5 3.5 0 0 1 7 0v2.5 M12 14.5v2")
    val Copy by line("M9 9h11v11H9z M15 5.5V4H4v11h1.5")
    val Highlight by lazy { highlighter() }
    val Underline by line("M7.5 4v7a4.5 4.5 0 0 0 9 0V4 M5.5 20h13")
    val Strike by line("M16.5 7.5C15.8 5.5 14.1 4.5 12 4.5c-2.6 0-4.5 1.4-4.5 3.5 0 1.8 1.4 2.8 3.5 3.3 M4 12h16 M16 14.5c.4.5.6 1.2.6 1.9 0 2.1-2 3.6-4.6 3.6-2.3 0-4.1-1.1-4.7-3")
    val Squiggly by line("M4 19c1.33-2 2.67-2 4 0s2.67 2 4 0 2.67-2 4 0 2.67 2 4 0 M7.5 4h9 M12 4v10")
    val Draw by line("M15.5 4l4.5 4.5L9 19.5l-5 .5.5-5z M13.5 6l4.5 4.5")
    val Marker by line("M15.5 3.5l5 5-8 8h-5v-5z M10.5 8.5l5 5 M3.5 20.5c2-1.6 4 1.6 6 0s4-1.6 6 0 3.5 1 5 0")
    val Eraser by line("M3.8 15.2L13 6l6.8 6.8-7.2 7.2h-4z M8.5 10.5l6.8 6.8 M12 20h8")
    val LineTool by line("M5 19L19 5")
    val Arrow by line("M5 19L19 5 M10 5h9v9")
    val Square by line("M5 5h14v14H5z")
    val Circle by line("M12 4.5a7.5 7.5 0 1 0 0 15a7.5 7.5 0 0 0 0-15z")
    val Note by line("M4.5 4.5h15V15L15 19.5H4.5z M15 19.5V15h4.5")
    val TextBox by line("M5 7.5V5h14v2.5 M12 5v14 M9.5 19h5")
    val Signature by line("M3 16c3-1.5 5-9.5 7.3-9.5 2.2 0-1.8 10 .9 10 1.8 0 2.6-3.6 4.1-3.6 1.3 0 .4 3 1.9 3 1.1 0 1.9-1.6 3.8-1.9 M3 20.5h18")
    val Stamp by line("M9.8 12.5C9 11 8 9.8 8 8a4 4 0 0 1 8 0c0 1.8-1 3-1.8 4.5-.5 1 0 2 1 2H19V18H5v-3.5h3.8c1 0 1.5-1 1-2z M5 21h14")
    val Move by line("M12 3v18 M3 12h18 M9 6l3-3 3 3 M9 18l3 3 3-3 M6 9l-3 3 3 3 M18 9l3 3-3 3")
    val Rotate by line("M19.5 12a7.5 7.5 0 1 1-2.3-5.4 M18 3v4.2h-4.2")
    val Undo by line("M8.5 5L4 9.5 8.5 14 M4 9.5h10.5a5 5 0 0 1 0 10H11")
    val Redo by line("M15.5 5L20 9.5 15.5 14 M20 9.5H9.5a5 5 0 0 0 0 10H13")
    val Save by line("M5 4h11l3 3v13H5z M8 4v5h7V4 M8 20v-6h8v6")
    val Trash by line("M4.5 7h15 M9.5 7V4.5h5V7 M6.5 7l1 13h9l1-13 M10 11v5.5 M14 11v5.5")
    val Fx by line("M13 4.5c-2.8-.5-3.5 1.3-4 4.5l-1.5 8c-.5 2.8-1.5 3.6-3.5 3 M6 10h7 M14 13l6 7 M20 13l-6 7")
    val BarChart by line("M4 20h16 M6.5 20v-7.5 M11.5 20V5 M16.5 20v-10.5")
    val LineChart by line("M4 4v16h16 M7 15l4-5 3 3 5.5-7")
    val File by line("M13 3H6v18h12V8z M13 3v5h5")
    val TextDoc by line("M13 3H6v18h12V8z M13 3v5h5 M9 13h6 M9 16.5h4")
    val Image by line("M4 5h16v14H4z M8.5 11a1.5 1.5 0 1 0 0-3a1.5 1.5 0 0 0 0 3z M5 18l5-5 3.5 3.5 2.5-2.5 4 4")
    val Organize by line("M4 4h7v10H4z M13 10h7v10h-7z M14 4.5h4.5V7 M10 19.5H5.5V17")
    val Crop by line("M7 2.5V17h14.5 M2.5 7H17v14.5")
    val Book by line("M12 6.5C10 4.9 7 4.5 4 5v13.5c3-.5 6 0 8 1.5 2-1.5 5-2 8-1.5V5c-3-.5-6-.1-8 1.5z M12 6.5V20")
    val Phone by line("M7 3h10v18H7z M10.5 18h3")
    val Cloud by line("M7 19a4.5 4.5 0 0 1-.6-8.96 6 6 0 0 1 11.6 1.46A3.75 3.75 0 0 1 17.5 19z")
    val Sun by line("M12 8a4 4 0 1 0 0 8a4 4 0 0 0 0-8z M12 2.5v2 M12 19.5v2 M2.5 12h2 M19.5 12h2 M5.3 5.3l1.4 1.4 M17.3 17.3l1.4 1.4 M18.7 5.3l-1.4 1.4 M6.7 17.3l-1.4 1.4")
    val Moon by line("M19.5 14.5A8 8 0 0 1 9.5 4.5a8 8 0 1 0 10 10z")
    val Pin by line("M9 3.5h6l-.8 6 3.3 3.5h-11L9.8 9.5z M12 13v7.5")
    val Sliders by line("M4 7h9 M17 7h3 M4 17h3 M11 17h9 M15 4.5v5 M9 14.5v5")
    val Camera by line("M4 8h3.5L9 5.5h6L16.5 8H20v11.5H4z M12 17a3.5 3.5 0 1 0 0-7a3.5 3.5 0 0 0 0 7z")
    val Sign by line("M14 4H4.5v16H12 M7.5 8.5H12 M7.5 12h3 M18.5 8.5l2.5 2.5-7 7-3 .5.5-3z")
}
