package com.mediwise.ui.animation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import kotlin.math.hypot
import kotlin.math.max

/**
 * 从 [origin] 圆心做圆形揭示（深浅主题切换同款水波扩散）。
 *
 * @param visible   目标显隐；true 扩散铺满，false 向圆心收起
 * @param origin    扩散圆心（与本层同坐标系）
 * @param onSettled 动画落稳：true=完全展开，false=完全收起
 */
@Composable
fun CircularRevealHost(
    visible: Boolean,
    origin: Offset,
    modifier: Modifier = Modifier,
    onSettled: (fullyShown: Boolean) -> Unit = {},
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(0f) }
    val density = LocalDensity.current
    val rippleWidthPx = with(density) { 56.dp.toPx() }
    var primed by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        // 进程恢复时若已是展开态，直接对齐，避免再播一次扩散
        if (!primed) {
            progress.snapTo(if (visible) 1f else 0f)
            primed = true
            onSettled(visible)
            return@LaunchedEffect
        }
        val target = if (visible) 1f else 0f
        if (progress.value == target) {
            onSettled(visible)
            return@LaunchedEffect
        }
        progress.animateTo(
            targetValue = target,
            animationSpec = tween(
                durationMillis = if (visible) 560 else 420,
                easing = FastOutSlowInEasing
            )
        )
        onSettled(visible)
    }

    val p = progress.value
    if (p <= 0.001f && !visible) return

    // 水波略快于内容，更像液体推开
    val waterP = (p * 1.08f).coerceAtMost(1f)
    val contentP = ((p - 0.04f) / 0.96f).coerceIn(0f, 1f)

    Box(modifier = modifier.fillMaxSize()) {
        if (contentP > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = 0.94f + 0.06f * contentP
                        scaleX = s
                        scaleY = s
                        alpha = (0.55f + 0.45f * contentP).coerceIn(0f, 1f)
                    }
                    .clip(CircularRevealShape(origin, contentP))
            ) {
                content()
            }
        }

        if (waterP in 0.02f..0.98f) {
            Canvas(Modifier.fillMaxSize()) {
                val maxRadius = maxDistanceToCorners(origin, size).coerceAtLeast(1f)
                val r = maxRadius * waterP
                if (r <= 0f) return@Canvas
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.72f to Brand.copy(alpha = 0f),
                            0.88f to BrandLight.copy(alpha = 0.35f),
                            1f to Brand.copy(alpha = 0.22f)
                        ),
                        center = origin,
                        radius = r
                    ),
                    radius = r,
                    center = origin
                )
                drawCircle(
                    color = Brand.copy(alpha = 0.28f * (1f - waterP)),
                    radius = r,
                    center = origin,
                    style = Stroke(width = rippleWidthPx * (1f - waterP * 0.45f))
                )
            }
        }
    }
}

private class CircularRevealShape(
    private val center: Offset,
    private val progress: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val maxRadius = maxDistanceToCorners(center, size).coerceAtLeast(1f)
        val radius = maxRadius * progress.coerceIn(0f, 1f)
        return Outline.Generic(
            Path().apply { addOval(Rect(center = center, radius = radius)) }
        )
    }
}

private fun maxDistanceToCorners(center: Offset, size: Size): Float {
    val w = size.width
    val h = size.height
    return max(
        max(hypot(center.x, center.y), hypot(w - center.x, center.y)),
        max(hypot(center.x, h - center.y), hypot(w - center.x, h - center.y))
    )
}
