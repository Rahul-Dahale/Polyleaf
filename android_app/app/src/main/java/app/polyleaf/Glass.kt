package app.polyleaf

import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

/** The dimming drawn behind sheets and dialogs. */
val Scrim = Color(0x99000000)

/** A recording of what sits behind the glass. Glass must be a sibling of its source, never a child. */
class Backdrop(val layer: GraphicsLayer) { var origin by mutableStateOf(Offset.Zero) }

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

fun Modifier.backdropSource(b: Backdrop) = onGloballyPositioned { b.origin = it.positionInRoot() }
    .drawWithContent { b.layer.record { this@drawWithContent.drawContent() }; drawLayer(b.layer) }

/** Frosted #CC16161C glass with a hairline edge: for sheets, dialogs and floating toolbars only. */
fun Modifier.frost(backdrop: Backdrop?, shape: Shape, overScrim: Boolean = false): Modifier = composed {
    val layer = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    onGloballyPositioned { at = it.positionInRoot() }
        .clip(shape)
        .drawWithContent {
            if (backdrop != null && canBlur && size.width >= 1f && size.height >= 1f) {
                layer.renderEffect = BlurEffect(24.dp.toPx(), 24.dp.toPx(), TileMode.Clamp)
                layer.record {
                    drawRect(Ink.Bg)
                    translate(backdrop.origin.x - at.x, backdrop.origin.y - at.y) { drawLayer(backdrop.layer) }
                }
                drawLayer(layer)
                if (overScrim) drawRect(Scrim)
                drawRect(Color(0xCC16161C))
            } else drawRect(Color(0xF716161C))
            drawContent()
        }
        .border(1.dp, Ink.Line, shape)
}
