package app.polyleaf

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

/** Obsidian palette. Cobalt means "act", crimson marks PDFs. There is deliberately no green. */
object Ink {
    val Bg = Color(0xFF0B0B0F)
    val Bar = Color(0xFF111116)
    val Card = Color(0xFF16161C)
    val Raised = Color(0xFF1F1F28)
    val Line = Color(0xFF262630)
    val Grid = Color(0xFF27272F)
    val Cell = Color(0xFF1E293B)
    val Fg = Color(0xFFF4F4F5)
    val Muted = Color(0xFF9CA3AF)
    val Cobalt = Color(0xFF3B82F6)
    val Crimson = Color(0xFFE11D48)
    val Coral = Color(0xFFFB7185)
    val Violet = Color(0xFF8B5CF6)
    val Amber = Color(0xFFF59E0B)
    val Sky = Color(0xFF38BDF8)
}

/** The app's default motion: quick to settle, with a hint of spring. */
fun <T> glide() = spring<T>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)

@Composable
fun PolyleafTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Ink.Cobalt, onPrimary = Color.White, primaryContainer = Ink.Cell, onPrimaryContainer = Ink.Fg,
        secondary = Ink.Cobalt, onSecondary = Color.White, secondaryContainer = Ink.Cell, onSecondaryContainer = Ink.Fg,
        tertiary = Ink.Coral, background = Ink.Bg, onBackground = Ink.Fg, surface = Ink.Card, onSurface = Ink.Fg,
        surfaceVariant = Ink.Raised, onSurfaceVariant = Ink.Muted, surfaceTint = Ink.Cobalt,
        surfaceContainerLowest = Ink.Bg, surfaceContainerLow = Ink.Bar, surfaceContainer = Ink.Card,
        surfaceContainerHigh = Ink.Card, surfaceContainerHighest = Ink.Raised,
        outline = Color(0xFF4B4B5A), outlineVariant = Ink.Line, error = Ink.Coral,
    )
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides Ink.Fg, content = content)
    }
}
