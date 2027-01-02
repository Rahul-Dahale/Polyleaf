package app.polyleaf

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Sheets, dialogs and toasts live above every screen so they can frost what is behind them. */
class Overlay {
    var sheet by mutableStateOf<(@Composable ColumnScope.() -> Unit)?>(null)
        private set
    var dialog by mutableStateOf<(@Composable ColumnScope.() -> Unit)?>(null)
        private set
    var toast by mutableStateOf("")
    fun showSheet(content: @Composable ColumnScope.() -> Unit) { dialog = null; sheet = content }
    fun showDialog(content: @Composable ColumnScope.() -> Unit) { sheet = null; dialog = content }
    fun say(message: String) { toast = message }
    fun close() { sheet = null; dialog = null }
}

/** Remembers the last non-null value, so closing content stays on screen while it animates out. */
@Composable
fun <T : Any> latest(value: T?): T? {
    val holder = remember { arrayOfNulls<Any>(1) }
    if (value != null) holder[0] = value
    @Suppress("UNCHECKED_CAST")
    return holder[0] as T?
}

@Composable
fun OverlayHost(overlay: Overlay, backdrop: Backdrop) {
    val sheet = latest(overlay.sheet)
    val dialog = latest(overlay.dialog)
    val toast = latest(overlay.toast.ifEmpty { null })
    val open = overlay.sheet != null || overlay.dialog != null
    if (overlay.toast.isNotEmpty()) LaunchedEffect(overlay.toast) { delay(2600); overlay.toast = "" }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tallest = maxHeight * 0.84f
        AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Scrim).pointerInput(Unit) { detectTapGestures { overlay.close() } })
        }
        AnimatedVisibility(
            overlay.sheet != null, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(0.86f, Spring.StiffnessMediumLow)) { it }, exit = slideOutVertically { it },
        ) { SheetSurface(backdrop, tallest, overlay::close) { sheet?.let { content -> content() } } }
        AnimatedVisibility(
            overlay.dialog != null, Modifier.align(Alignment.Center).imePadding(),
            enter = fadeIn() + scaleIn(glide(), initialScale = 0.92f), exit = fadeOut() + scaleOut(targetScale = 0.95f),
        ) {
            Column(
                Modifier.padding(24.dp).widthIn(max = 420.dp).fillMaxWidth().frost(backdrop, RoundedCornerShape(24.dp), overScrim = true)
                    .pointerInput(Unit) { detectTapGestures {} }.padding(22.dp),
            ) { dialog?.let { content -> content() } }
        }
        AnimatedVisibility(
            overlay.toast.isNotEmpty(), Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp),
            enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut(),
        ) {
            Text(
                toast.orEmpty(), Modifier.padding(horizontal = 24.dp).frost(backdrop, CircleShape).padding(horizontal = 20.dp, vertical = 12.dp),
                fontSize = 14.sp, textAlign = TextAlign.Center,
            )
        }
    }
    if (open) BackHandler { overlay.close() }
}

@Composable
private fun SheetSurface(backdrop: Backdrop, maxHeight: Dp, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    var drag by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 90.dp.toPx() }
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth()
            .offset { IntOffset(0, drag.roundToInt()) }
            .frost(backdrop, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), overScrim = true)
            .pointerInput(Unit) { detectTapGestures {} }
            .navigationBarsPadding().imePadding().heightIn(max = maxHeight),
    ) {
        Box(
            Modifier.fillMaxWidth().height(28.dp).draggable(
                rememberDraggableState { drag = (drag + it).coerceAtLeast(0f) }, Orientation.Vertical,
                onDragStopped = { if (drag > threshold) onDismiss(); drag = 0f },
            ),
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(40.dp, 4.dp).background(Color(0xFF4B4B5A), CircleShape)) }
        content()
    }
}

@Composable
fun SheetTitle(title: String, detail: String? = null) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, fontSize = 13.sp, color = Ink.Muted, maxLines = 3)
    }
}

@Composable
fun SheetRow(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = Ink.Fg, chevron: Boolean = false, soon: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), if (soon) Ink.Muted else tint)
        Spacer(Modifier.width(18.dp))
        Text(label, Modifier.weight(1f), color = if (soon) Ink.Muted else tint, fontSize = 15.sp)
        if (soon) SoonTag()
        if (chevron) Icon(Icn.Chevron, null, Modifier.size(18.dp), Ink.Muted)
    }
}

@Composable
fun DialogButtons(confirm: String, onConfirm: () -> Unit, dismiss: String, onDismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) {
        GhostButton(dismiss, onDismiss)
        PrimaryButton(confirm, onConfirm)
    }
}
