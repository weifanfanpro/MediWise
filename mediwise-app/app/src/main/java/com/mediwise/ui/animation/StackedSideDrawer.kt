package com.mediwise.ui.animation

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 浅色层叠底色（对齐图二 DeepSeek 效果：无黑底，柔和浅灰衬托右侧浮起卡片）。
 */
private val DrawerBackdrop = Color(0xFFF7F8FA)

/**
 * DeepSeek 同款层叠侧栏：
 * - 浅灰白底 + 左侧历史栏固定底层；
 * - 主内容卡片右移、微缩并带大圆角与柔和扩散阴影，自然浮在浅色底上；
 * - 横向 [draggable] 挂在根容器：关闭时右滑呼出，打开后在屏幕任意位置左滑都能滑回；
 * - 打开时点击右侧露出的卡片直接收起，不误触卡片内控件。
 */
@Composable
fun StackedSideDrawer(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    drawerFraction: Float = 0.80f,
    drawerContent: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val openState by rememberUpdatedState(open)
    val onOpenChangeState by rememberUpdatedState(onOpenChange)

    var offsetPx by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var drawerWidthPx by remember { mutableFloatStateOf(1f) }

    val springSpec = remember {
        spring<Float>(dampingRatio = 0.92f, stiffness = 2_600f)
    }

    // 外部切换 open（点菜单按钮 / 系统返回 / 点会话）时平滑动画
    LaunchedEffect(open, drawerWidthPx) {
        if (dragging || drawerWidthPx <= 1f) return@LaunchedEffect
        val target = if (open) drawerWidthPx else 0f
        if (abs(offsetPx - target) < 0.5f) {
            offsetPx = target
            return@LaunchedEffect
        }
        animate(
            initialValue = offsetPx,
            targetValue = target,
            animationSpec = springSpec
        ) { value, _ ->
            offsetPx = value
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(DrawerBackdrop)
    ) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val measuredDrawerWidth = widthPx * drawerFraction

        LaunchedEffect(measuredDrawerWidth) {
            drawerWidthPx = measuredDrawerWidth
            if (!dragging) {
                offsetPx = if (openState) measuredDrawerWidth else offsetPx.coerceIn(0f, measuredDrawerWidth)
            }
        }

        val p = (offsetPx / measuredDrawerWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)

        val draggableState = rememberDraggableState { delta ->
            offsetPx = (offsetPx + delta).coerceIn(0f, measuredDrawerWidth)
        }

        // 根容器统一接管横向滑动（不抢 LazyColumn 竖滑与子项点击），打开后在侧栏上左滑也能关
        Box(
            modifier = Modifier
                .fillMaxSize()
                .draggable(
                    state = draggableState,
                    orientation = Orientation.Horizontal,
                    enabled = true,
                    onDragStarted = { dragging = true },
                    onDragStopped = { velocity ->
                        val shouldOpen = when {
                            velocity > 500f -> true
                            velocity < -500f -> false
                            else -> offsetPx > measuredDrawerWidth * 0.32f
                        }
                        val target = if (shouldOpen) measuredDrawerWidth else 0f
                        animate(
                            initialValue = offsetPx,
                            targetValue = target,
                            animationSpec = springSpec
                        ) { value, _ ->
                            offsetPx = value
                        }
                        dragging = false
                        if (shouldOpen != openState) {
                            onOpenChangeState(shouldOpen)
                        }
                    }
                )
        ) {
            // 底层：历史侧栏
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(with(density) { measuredDrawerWidth.toDp() })
                    .background(DrawerBackdrop)
            ) {
                drawerContent()
            }

            // 上层：主内容浮起卡片（大圆角 + 柔和灰阴影，无黑缝）
            val cardShape = RoundedCornerShape(26.dp * p)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(offsetPx.roundToInt(), 0) }
                    .graphicsLayer {
                        val scale = 1f - 0.045f * p
                        scaleX = scale
                        scaleY = scale
                    }
                    .shadow(
                        elevation = 20.dp * p,
                        shape = cardShape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.14f),
                        spotColor = Color.Black.copy(alpha = 0.18f)
                    )
                    .clip(cardShape)
            ) {
                content()

                // 打开态拦截右侧露出卡片的点击，轻点直接收起侧栏
                if (p > 0.15f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (openState) onOpenChangeState(false)
                            }
                    )
                }
            }
        }
    }
}
