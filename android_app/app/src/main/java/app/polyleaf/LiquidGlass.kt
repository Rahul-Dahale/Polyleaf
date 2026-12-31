package app.polyleaf

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp

val Night = Color(0xFF081220)
val Leaf = Color(0xFF12E06A)
val PageBlue = Color(0xFF2483FF)
val Rust = Color(0xFFC4622D)
fun <T> liquid() = spring<T>(dampingRatio = 0.75f, stiffness = Spring.StiffnessLow)

@Composable
fun GlassTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Leaf, secondary = PageBlue, background = Night)) {
        val drift by rememberInfiniteTransition(label = "bg").animateFloat(
            0f, 1f, infiniteRepeatable(tween(14000), RepeatMode.Reverse), label = "drift")
        val backdrop = rememberBackdrop()
        Box(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize().backdropSource(backdrop).background(Night)) {
                fun blob(c: Color, x: Float, y: Float) {
                    val at = Offset(size.width * x, size.height * y)
                    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.45f), Color.Transparent), at, size.width * 0.8f), size.width * 0.8f, at)
                }
                blob(Leaf, 0.1f + drift * 0.3f, 0.15f)
                blob(PageBlue, 0.9f - drift * 0.2f, 0.5f + drift * 0.1f)
                blob(Rust, 0.3f, 0.95f - drift * 0.15f)
            }
            CompositionLocalProvider(LocalContentColor provides Color.White, LocalBackdrop provides backdrop, content = content)
        }
    }
}
