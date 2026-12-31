package app.polyleaf

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.*
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp

class Backdrop(val layer: GraphicsLayer) { var origin by mutableStateOf(Offset.Zero) }
val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

/** Marks what glass can see. The glass itself must be a sibling drawn above, never a child. */
fun Modifier.backdropSource(b: Backdrop) = onGloballyPositioned { b.origin = it.positionInRoot() }
    .drawWithContent { b.layer.record { this@drawWithContent.drawContent() }; drawLayer(b.layer) }

private const val AGSL = """
uniform shader content;
uniform float2 size;
uniform float time;
uniform float radius;
half4 main(float2 p) {
    float2 h = size * 0.5;
    float2 q = abs(p - h) - h + radius;
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    float edge = smoothstep(-24.0, 0.0, d);
    float2 bend = normalize(p - h + 0.001) * edge * edge * 16.0;
    half4 c = content.eval(p - bend);
    c.r = content.eval(p - bend * 1.3).r;
    c.b = content.eval(p - bend * 0.7).b;
    float rim = smoothstep(-4.0, 0.0, d);
    float sweep = pow(0.5 + 0.5 * sin((p.x + p.y) / (size.x + size.y) * 6.283 - time), 8.0);
    c.rgb += half3(0.05 + rim * (0.12 + 0.5 * sweep));
    return c;
}
"""

@RequiresApi(33)
private fun liquidEffect(shader: RuntimeShader, blur: RenderEffect, w: Float, h: Float, t: Float, r: Float): RenderEffect {
    shader.setFloatUniform("size", w, h)
    shader.setFloatUniform("time", t)
    shader.setFloatUniform("radius", minOf(r, w / 2, h / 2))
    return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"), blur)
}

fun Modifier.glass(radius: Int = 24, source: Backdrop? = null): Modifier = composed {
    val backdrop = source ?: LocalBackdrop.current
    val layer = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    val time by rememberInfiniteTransition(label = "sheen")
        .animateFloat(0f, 6.283f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "t")
    val shader = remember { if (Build.VERSION.SDK_INT >= 33) RuntimeShader(AGSL) else null }
    val shape = RoundedCornerShape(radius.dp)
    onGloballyPositioned { at = it.positionInRoot() }.clip(shape).drawWithContent {
        if (backdrop != null && Build.VERSION.SDK_INT >= 31 && size.width >= 1f && size.height >= 1f) {
            val px = 28.dp.toPx()
            val blur = RenderEffect.createBlurEffect(px, px, Shader.TileMode.CLAMP)
            val effect = if (Build.VERSION.SDK_INT >= 33 && shader != null)
                liquidEffect(shader, blur, size.width, size.height, time, radius.dp.toPx()) else blur
            layer.renderEffect = effect.asComposeRenderEffect()
            layer.record {
                drawRect(Night)
                translate(backdrop.origin.x - at.x, backdrop.origin.y - at.y) { drawLayer(backdrop.layer) }
            }
            drawLayer(layer)
            drawRect(Color.White.copy(alpha = 0.08f))
        } else drawRect(Color(0xE61B2638))
        drawContent()
    }.border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.4f), Color.Transparent)), shape)
}
