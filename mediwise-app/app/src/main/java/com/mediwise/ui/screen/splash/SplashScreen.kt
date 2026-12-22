package com.mediwise.ui.screen.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediwise.R
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.BrandLighter
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Success
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 欢迎页停留时长：产品要求 2 秒后进入下一页。 */
private const val SPLASH_HOLD_MS = 2000L

/** 心跳线描边时长，短于停留，末段留给字标呼吸。 */
private const val HEARTBEAT_DRAW_MS = 1280

/**
 * 进入软件时的欢迎页。
 *
 * 视觉跟登录页同一套蓝白医疗气质：浅蓝底、柔光、胶囊品牌标。
 * 动效参考医疗/健康类启动页的常见做法：标志弹入、同心脉冲环、心跳线描出。
 * 停留 [SPLASH_HOLD_MS] 后回调 [onFinished]，由导航决定去登录页或主框架。
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    var finished by remember { mutableStateOf(false) }

    val logoScale = remember { Animatable(0.72f) }
    val logoAlpha = remember { Animatable(0f) }
    val copyAlpha = remember { Animatable(0f) }
    val copyOffset = remember { Animatable(18f) }
    val heartbeat = remember { Animatable(0f) }
    val holdProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch { logoAlpha.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        launch {
            logoScale.animateTo(
                1f,
                spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow)
            )
        }
        launch {
            delay(280)
            copyAlpha.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        }
        launch {
            delay(280)
            copyOffset.animateTo(0f, tween(520, easing = FastOutSlowInEasing))
        }
        launch {
            delay(420)
            heartbeat.animateTo(1f, tween(HEARTBEAT_DRAW_MS, easing = FastOutSlowInEasing))
        }
        // 底部细线与停留同步走完，让 2 秒等待有可见进度
        launch { holdProgress.animateTo(1f, tween(SPLASH_HOLD_MS.toInt(), easing = LinearEasing)) }

        delay(SPLASH_HOLD_MS)
        if (!finished) {
            finished = true
            onFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        SplashAtmosphere()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(0.92f))

            LogoStage(
                scale = logoScale.value,
                alpha = logoAlpha.value
            )

            Spacer(Modifier.height(28.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = copyAlpha.value
                    translationY = copyOffset.value
                }
            ) {
                Text(
                    text = "智药助理",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 32.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    ),
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "MediWise",
                    style = MaterialTheme.typography.labelMedium.copy(
                        letterSpacing = 3.4.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = Brand,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "每次用药，都有人替你记着",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    ),
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(22.dp))
                HeartbeatLine(
                    progress = heartbeat.value,
                    modifier = Modifier
                        .width(168.dp)
                        .height(28.dp)
                )
            }

            Spacer(Modifier.weight(1.08f))

            HoldTrack(progress = holdProgress.value)

            Spacer(Modifier.height(10.dp))
            Text(
                text = "家庭用药提醒",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
                modifier = Modifier.graphicsLayer { alpha = copyAlpha.value }
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

/**
 * 标志舞台：柔光底、两圈脉冲环、品牌方标与星芒。
 * 脉冲环用无限循环，2 秒内能看到完整的一次扩散。
 */
@Composable
private fun LogoStage(scale: Float, alpha: Float) {
    val pulse = rememberInfiniteTransition(label = "splash-pulse")
    val ring by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring"
    )
    val sparkle by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sparkle"
    )

    Box(
        modifier = Modifier
            .size(196.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension * 0.48f

            // 标志背后的柔光，让方标从浅底里托起来
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        BrandLighter.copy(alpha = 0.55f),
                        BrandTint.copy(alpha = 0.0f)
                    ),
                    center = center,
                    radius = maxR * 0.92f
                ),
                radius = maxR * 0.92f,
                center = center
            )

            // 两圈错开半拍的脉冲，对应健康类启动页常见的「呼吸环」
            listOf(ring, (ring + 0.48f) % 1f).forEach { t ->
                val radius = maxR * (0.42f + 0.58f * t)
                drawCircle(
                    color = Brand.copy(alpha = (1f - t) * 0.28f),
                    radius = radius,
                    center = center,
                    style = Stroke(width = 2.4.dp.toPx())
                )
            }
        }

        Image(
            painter = painterResource(R.drawable.ic_brand_logo),
            contentDescription = "智药助理",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(96.dp)
                .shadow(
                    elevation = 16.dp,
                    shape = RoundedCornerShape(22.dp),
                    ambientColor = Brand.copy(alpha = 0.28f),
                    spotColor = Brand.copy(alpha = 0.32f)
                )
                .clip(RoundedCornerShape(22.dp))
        )

        // 星芒呼应品牌标左上角的四角星
        Canvas(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-28).dp, y = 36.dp)
                .size(18.dp)
                .graphicsLayer { this.alpha = sparkle }
        ) {
            drawSparkle(center = Offset(size.width / 2f, size.height / 2f), radius = size.minDimension / 2f)
        }
    }
}

/** 浅底上的漂浮光斑：右上蓝、左下更亮的蓝、中部一点胶囊薄荷绿。 */
@Composable
private fun SplashAtmosphere() {
    val drift = rememberInfiniteTransition(label = "splash-orbs")
    val t by drift.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(4200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "drift"
    )
    val wave = sin(t * PI).toFloat()

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .size(300.dp)
                .align(Alignment.TopEnd)
                .offset(x = (52 + wave * 10).dp, y = (-48 - wave * 8).dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            BrandLighter.copy(alpha = 0.62f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(240.dp)
                .align(Alignment.BottomStart)
                .offset(x = (-56 - wave * 8).dp, y = (36 + wave * 10).dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            BrandLight.copy(alpha = 0.30f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(180.dp)
                .align(Alignment.CenterStart)
                .offset(x = (-40).dp, y = (48 + wave * 12).dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Success.copy(alpha = 0.16f),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

/**
 * 心跳线：从左描到右。
 * 参考 StepsApp 启动页「脉冲线画出品牌」的做法，这里只作医疗语义点缀，不替代标志。
 */
@Composable
private fun HeartbeatLine(progress: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val path = heartbeatPath(size.width, size.height)
        val measure = PathMeasure()
        measure.setPath(path, false)
        val drawn = Path()
        measure.getSegment(0f, measure.length * progress.coerceIn(0f, 1f), drawn, true)

        // 未描完的底轨，避免线条突然出现
        drawPath(
            path = path,
            color = Brand.copy(alpha = 0.14f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
        drawPath(
            path = drawn,
            color = Brand,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

/** 2 秒停留的细进度轨，走完即离开欢迎页。 */
@Composable
private fun HoldTrack(progress: Float) {
    Box(
        modifier = Modifier
            .width(112.dp)
            .height(3.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(Brand.copy(alpha = 0.14f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(3.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(
                    Brush.horizontalGradient(listOf(Brand, BrandLight))
                )
        )
    }
}

/** 标准心电波形：平线、小抬、下探、主峰、回落。 */
private fun heartbeatPath(width: Float, height: Float): Path {
    val mid = height * 0.58f
    return Path().apply {
        moveTo(0f, mid)
        lineTo(width * 0.26f, mid)
        lineTo(width * 0.34f, mid - height * 0.16f)
        lineTo(width * 0.40f, mid + height * 0.10f)
        lineTo(width * 0.48f, mid - height * 0.78f)
        lineTo(width * 0.56f, mid + height * 0.36f)
        lineTo(width * 0.64f, mid - height * 0.10f)
        lineTo(width * 0.72f, mid)
        lineTo(width, mid)
    }
}

/** 四角星，呼应品牌标上的星芒。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSparkle(
    center: Offset,
    radius: Float
) {
    val path = Path()
    val points = 4
    for (i in 0 until points * 2) {
        val angle = (i * PI / points) - PI / 2
        val r = if (i % 2 == 0) radius else radius * 0.28f
        val x = center.x + (cos(angle) * r).toFloat()
        val y = center.y + (sin(angle) * r).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color = BrandLight)
}
