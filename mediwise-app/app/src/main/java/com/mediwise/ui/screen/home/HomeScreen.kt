package com.mediwise.ui.screen.home

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.model.ReminderItem
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.PillTag
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.BrandLighter
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.Success
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val HomeListBottomPadding = 36.dp

/**
 * 首页：今日概览、下一次服药和当日时间线。
 * 时间线卡片随滚动浮入，轴线与焦点节点同步推进。
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onLoggedOut: () -> Unit,
    onOpenPharmacy: () -> Unit = {},
    onOpenScan: () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) {
        if (state.unauthorized) onLoggedOut()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        HomeStoryAtmosphere(listState = listState)

        when {
            state.loading && state.dashboard == null -> LoadingBox()
            state.error != null && state.dashboard == null -> ErrorBox(
                message = state.error!!,
                onRetry = { viewModel.load() }
            )
            else -> {
                val pending = (state.totalCount - state.takenCount).coerceAtLeast(0)
                val nextUp = state.reminders.firstOrNull { it.status == "due" }
                    ?: state.reminders.firstOrNull { it.status == "overdue" }
                    ?: state.reminders.firstOrNull { it.status != "taken" }

                val listCenterRootY = remember { mutableFloatStateOf(0f) }
                val listBottomRootY = remember { mutableFloatStateOf(0f) }
                val timelineSectionBottomRootY = remember { mutableFloatStateOf(0f) }
                val listBandPx = remember { mutableFloatStateOf(500f) }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned {
                            val rootY = it.positionInRoot().y
                            listCenterRootY.floatValue = rootY + it.size.height * 0.46f
                            listBottomRootY.floatValue = rootY + it.size.height
                            listBandPx.floatValue = it.size.height.toFloat() * 0.28f
                        }
                        .statusBarsPadding(),
                    contentPadding = PaddingValues(
                        start = 18.dp, end = 18.dp, top = 12.dp, bottom = HomeListBottomPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "topbar") {
                        Box {
                            HomeTopBar(
                                displayName = state.displayName,
                                points = state.wallet?.pointsBalance
                            )
                        }
                    }

                    item(key = "hero") {
                        Box {
                            HomeHeroCard(
                                taken = state.takenCount,
                                pending = pending,
                                overdue = state.overdueCount,
                                total = state.totalCount
                            )
                        }
                    }

                    // 下一次服药
                    if (nextUp != null && nextUp.status != "taken") {
                        item(key = "chapter1") {
                            Box {
                                ChapterHeading(
                                    eyebrow = "服药提醒",
                                    title = if (nextUp.status == "overdue") "已逾期" else "下一次服药"
                                )
                            }
                        }
                        item(key = "nextup-${nextUp.id}") {
                            Box {
                                NextUpCard(
                                    reminder = nextUp,
                                    taking = state.takingId == nextUp.id,
                                    onTake = { viewModel.takeMedicine(nextUp.id) }
                                )
                            }
                        }
                    }

                    // 第二章：全天时间线叙事（整块单 item，轴线与卡片坐标精确统一）
                    item(key = "timelineSection") {
                        Column(
                            modifier = Modifier.onGloballyPositioned {
                                timelineSectionBottomRootY.floatValue = it.positionInRoot().y + it.size.height
                            }
                        ) {
                            ChapterHeading(
                                eyebrow = "用药计划",
                                title = "今日时间线"
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = when {
                                        state.totalCount == 0 -> "记录每天的每一次准时服药"
                                        state.takenCount >= state.totalCount -> "今天的计划已全部完成"
                                        else -> "已完成 ${state.takenCount} 次，还剩 ${(state.totalCount - state.takenCount).coerceAtLeast(0)} 次"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (state.totalCount > 0) {
                                    Text(
                                        text = "${state.takenCount}/${state.totalCount}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Brand,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))

                            if (state.reminders.isEmpty()) {
                                TimelineEmpty()
                            } else {
                                TimelineNarrativeGroup(
                                    reminders = state.reminders,
                                    takingId = state.takingId,
                                    listCenterRootY = listCenterRootY,
                                    listBottomRootY = listBottomRootY,
                                    timelineSectionBottomRootY = timelineSectionBottomRootY,
                                    listBandPx = listBandPx,
                                    onTake = { viewModel.takeMedicine(it) }
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            NearbyPharmacyEntry(onClick = onOpenPharmacy)
                        }
                    }

                }
            }
        }

        state.toast?.let { message ->
            LaunchedEffect(message) {
                kotlinx.coroutines.delay(1800)
                viewModel.consumeToast()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TextPrimary.copy(alpha = 0.92f))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(message, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

private fun Modifier.softCard(shape: Shape, elevation: Dp = 6.dp): Modifier = this
    .shadow(
        elevation = elevation,
        shape = shape,
        ambientColor = Brand.copy(alpha = 0.07f),
        spotColor = Brand.copy(alpha = 0.12f)
    )
    .clip(shape)
    .background(Color.White)

/** 计算某点距离焦点中心的柔和聚焦系数 0..1。 */
private fun focusFactor(pointY: Float, focalY: Float, bandPx: Float): Float {
    if (bandPx <= 1f) return 0f
    val dist = kotlin.math.abs(pointY - focalY)
    val t = (1f - dist / bandPx).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 卡片从屏幕下沿进入时，在短距离内完成显现，离开顶部后保持稳定。 */
private fun entranceFactor(pointY: Float, viewportBottomY: Float, bandPx: Float): Float {
    if (viewportBottomY <= 1f || bandPx <= 1f) return 1f
    val t = ((viewportBottomY - pointY) / (bandPx * 0.72f)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 背景：干净的浅蓝底色与顶部轻柔渐变。 */
@Composable
private fun HomeStoryAtmosphere(listState: LazyListState) {
    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFFE3EFFF), Color.Transparent)))
        )
    }
}

/** 叙事章节标题：轻竖条 + eyebrow 小标签 + 主标题。 */
@Composable
private fun ChapterHeading(
    eyebrow: String,
    title: String
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(width = 3.dp, height = 11.dp)
                    .background(Brand, RoundedCornerShape(2.dp))
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = eyebrow,
                style = MaterialTheme.typography.labelMedium,
                color = Brand,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}

/** 顶栏：问候、日期和积分。 */
@Composable
private fun HomeTopBar(
    displayName: String,
    points: Int?
) {
    val dateText = remember {
        SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(Date())
    }
    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hour < 5 -> "夜深了"
            hour < 11 -> "早上好"
            hour < 14 -> "中午好"
            hour < 18 -> "下午好"
            else -> "晚上好"
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "$greeting，$displayName",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = dateText,
                style = MaterialTheme.typography.labelMedium,
                color = TextTertiary
            )
        }
        if (points != null) {
            Row(
                modifier = Modifier
                    .softCard(RoundedCornerShape(50), elevation = 2.dp)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Stars, null, tint = Brand, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "$points",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** 英雄卡：品牌蓝渐变 + 完成度（已移除扫药入口）。 */
@Composable
private fun HomeHeroCard(
    taken: Int,
    pending: Int,
    overdue: Int,
    total: Int
) {
    val progress = if (total > 0) taken.toFloat() / total else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(900),
        label = "home-progress"
    )
    val headline = when {
        total == 0 -> "今天暂无用药计划"
        taken >= total -> "今日用药全部完成"
        overdue > 0 -> "有 $overdue 次提醒已逾期"
        else -> "还有 $pending 次待打卡"
    }
    val subline = when {
        total == 0 -> "添加药品后，可设置每日服药提醒"
        taken >= total -> "今天没有待服提醒"
        overdue > 0 -> "请核对漏服记录"
        else -> "到时间后，在首页完成打卡"
    }
    val shape = RoundedCornerShape(26.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 12.dp,
                shape = shape,
                ambientColor = Brand.copy(alpha = 0.18f),
                spotColor = Brand.copy(alpha = 0.26f)
            )
            .clip(shape)
            .background(Brush.linearGradient(listOf(Brand, BrandLight, BrandLighter)))
    ) {
        Box(
            modifier = Modifier
                .size(160.dp)
                .align(Alignment.TopEnd)
                .offset(x = 36.dp, y = (-28).dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f))
        )

        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(
                    progress = animatedProgress,
                    taken = taken,
                    total = total,
                    modifier = Modifier.size(90.dp)
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "今日完成度",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            lineHeight = 26.sp
                        ),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = subline,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.90f)
                    )
                }
            }

            if (total > 0) {
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    HeroStat("已服", taken.toString())
                    HeroStatDivider()
                    HeroStat("待服", pending.toString())
                    HeroStatDivider()
                    HeroStat(
                        "漏服",
                        overdue.toString(),
                        if (overdue > 0) Color(0xFFFFE082) else Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgressRing(
    progress: Float,
    taken: Int,
    total: Int,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 8.dp.toPx()
            val pad = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = Color.White.copy(alpha = 0.22f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (progress > 0f) {
                drawArc(
                    color = Color.White,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (total == 0) "—" else "$taken/$total",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            if (total > 0) {
                Text(
                    text = "已完成",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String, valueColor: Color = Color.White) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp),
            color = valueColor,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.88f)
        )
    }
}

@Composable
private fun HeroStatDivider() {
    Box(modifier = Modifier.width(1.dp).height(28.dp).background(Color.White.copy(alpha = 0.28f)))
}

@Composable
private fun NearbyPharmacyEntry(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 32.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.52f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics { contentDescription = "查找附近药店" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(BrandTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.LocalPharmacy,
                contentDescription = null,
                tint = Brand,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "附近药店",
            style = MaterialTheme.typography.titleSmall,
            color = TextSecondary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun TimelineEmpty() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .softCard(RoundedCornerShape(22.dp))
            .padding(vertical = 28.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(BrandTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Medication, null, tint = Brand, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "今天还没有用药提醒",
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "在药箱中设置好服药时间后，会自动排进这条时间线",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )
    }
}

@Composable
private fun NextUpCard(
    reminder: ReminderItem,
    taking: Boolean,
    onTake: () -> Unit
) {
    val isOverdue = reminder.status == "overdue"
    val accent = if (isOverdue) Danger else Brand

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .softCard(RoundedCornerShape(20.dp), elevation = 7.dp)
            .border(1.dp, accent.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .size(66.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(accent.copy(alpha = 0.10f)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isOverdue) Icons.Filled.WarningAmber else Icons.Filled.Schedule,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = reminder.time ?: "--:--",
                style = MaterialTheme.typography.titleMedium,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isOverdue) "已逾期提醒" else "到点记得服药",
                style = MaterialTheme.typography.labelMedium,
                color = if (isOverdue) Danger else TextSecondary,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = reminder.medicineName ?: "未知药品",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            if (!reminder.doseText.isNullOrBlank()) {
                Text(reminder.doseText!!, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
            }
            if (isOverdue) {
                Text("已逾期，不可打卡", style = MaterialTheme.typography.labelSmall, color = Danger)
            }
        }
        if (reminder.status == "due") {
            Button(
                onClick = onTake,
                enabled = !taking,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Brand),
                modifier = Modifier
                    .height(48.dp)
                    .semantics { contentDescription = "打卡服药" }
            ) {
                if (taking) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Icon(Icons.Filled.Check, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("打卡", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun TimelineNarrativeGroup(
    reminders: List<ReminderItem>,
    takingId: Long?,
    listCenterRootY: androidx.compose.runtime.MutableFloatState,
    listBottomRootY: androidx.compose.runtime.MutableFloatState,
    timelineSectionBottomRootY: androidx.compose.runtime.MutableFloatState,
    listBandPx: androidx.compose.runtime.MutableFloatState,
    onTake: (Long) -> Unit
) {
    val boxRootY = remember { mutableFloatStateOf(0f) }
    val dotRootYs = remember { mutableStateMapOf<Long, Float>() }

    Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { boxRootY.floatValue = it.positionInRoot().y }
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val boxY = boxRootY.floatValue
                val scrollFocalY = listCenterRootY.floatValue - boxY
                val cx = 11.dp.toPx()
                val points = reminders.mapNotNull { reminder ->
                    dotRootYs[reminder.id]?.let { it - boxY }
                }
                if (points.isEmpty()) return@Canvas

                val topY = points.first()
                val bottomY = points.last()
                val remainingPx = (
                    timelineSectionBottomRootY.floatValue + HomeListBottomPadding.toPx() -
                        listBottomRootY.floatValue
                    ).coerceAtLeast(0f)
                val endRangePx = (listBandPx.floatValue * 2f).coerceAtLeast(1f)
                val endPhase = (1f - remainingPx / endRangePx).coerceIn(0f, 1f)
                val focalY = scrollFocalY + (bottomY - scrollFocalY) * endPhase
                val litEnd = focalY.coerceIn(topY, bottomY)
                val focusedIndex = reminders.indices.minByOrNull { index ->
                    dotRootYs[reminders[index].id]?.let { dotY ->
                        kotlin.math.abs(dotY - boxY - focalY)
                    } ?: Float.MAX_VALUE
                } ?: 0

                if (bottomY > topY) {
                    drawLine(
                        color = Brand.copy(alpha = 0.12f),
                        start = Offset(cx, topY),
                        end = Offset(cx, bottomY),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
                if (litEnd > topY + 1f) {
                    drawLine(
                        color = Brand.copy(alpha = 0.08f),
                        start = Offset(cx, topY),
                        end = Offset(cx, litEnd),
                        strokeWidth = 7.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        brush = Brush.verticalGradient(
                            colors = listOf(BrandLighter, BrandLight, Brand),
                            startY = topY,
                            endY = litEnd
                        ),
                        start = Offset(cx, topY),
                        end = Offset(cx, litEnd),
                        strokeWidth = 2.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = Brand.copy(alpha = 0.13f),
                        radius = 9.dp.toPx(),
                        center = Offset(cx, litEnd)
                    )
                    drawCircle(
                        color = Brand,
                        radius = 3.dp.toPx(),
                        center = Offset(cx, litEnd)
                    )
                }

                reminders.forEachIndexed { index, reminder ->
                    val localY = dotRootYs[reminder.id]?.let { it - boxY } ?: return@forEachIndexed
                    val (_, statusColor) = reminderStatus(reminder.status)
                    val isTaken = reminder.status == "taken"
                    val isFocused = index == focusedIndex
                    val near = focusFactor(localY, focalY, listBandPx.floatValue)
                    val center = Offset(cx, localY)

                    if (near > 0.02f) {
                        drawCircle(
                            color = Brand.copy(alpha = 0.13f * near),
                            radius = 12.dp.toPx() + 3.dp.toPx() * near,
                            center = center
                        )
                    }
                    drawCircle(
                        color = Color.White,
                        radius = 7.dp.toPx() + 1.dp.toPx() * near,
                        center = center
                    )
                    if (isFocused) {
                        drawCircle(
                            color = Brand,
                            radius = 6.dp.toPx(),
                            center = center,
                            style = Stroke(width = 1.8.dp.toPx())
                        )
                    }
                    drawCircle(
                        color = if (isTaken) Success else statusColor.copy(alpha = if (isFocused) 1f else 0.62f),
                        radius = if (isTaken) 4.5.dp.toPx() else 3.2.dp.toPx(),
                        center = center
                    )
                    if (isTaken) {
                        drawLine(
                            color = Color.White,
                            start = Offset(cx - 2.dp.toPx(), localY),
                            end = Offset(cx - 0.5.dp.toPx(), localY + 1.6.dp.toPx()),
                            strokeWidth = 1.2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = Color.White,
                            start = Offset(cx - 0.5.dp.toPx(), localY + 1.6.dp.toPx()),
                            end = Offset(cx + 2.4.dp.toPx(), localY - 1.8.dp.toPx()),
                            strokeWidth = 1.2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                reminders.forEach { reminder ->
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Box(
                            modifier = Modifier
                                .padding(top = 20.dp)
                                .size(22.dp)
                                .onGloballyPositioned {
                                    val rootY = it.positionInRoot().y + it.size.height / 2f
                                    dotRootYs[reminder.id] = rootY
                                }
                        )
                        Spacer(Modifier.width(10.dp))
                        TimelineNarrativeCard(
                            reminder = reminder,
                            taking = takingId == reminder.id,
                            listCenterRootY = listCenterRootY,
                            listBottomRootY = listBottomRootY,
                            listBandPx = listBandPx,
                            modifier = Modifier.weight(1f),
                            onTake = { onTake(reminder.id) }
                        )
                    }
                }
            }
        }
}

@Composable
private fun TimelineNarrativeCard(
    reminder: ReminderItem,
    taking: Boolean,
    listCenterRootY: androidx.compose.runtime.MutableFloatState,
    listBottomRootY: androidx.compose.runtime.MutableFloatState,
    listBandPx: androidx.compose.runtime.MutableFloatState,
    modifier: Modifier = Modifier,
    onTake: () -> Unit
) {
    val (statusText, statusColor, statusIcon) = reminderStatus(reminder.status)
    val taken = reminder.status == "taken"
    val cardCenterY = remember { mutableFloatStateOf(0f) }
    fun focus(): Float = focusFactor(
        cardCenterY.floatValue,
        listCenterRootY.floatValue,
        listBandPx.floatValue
    )
    fun entrance(): Float = entranceFactor(
        cardCenterY.floatValue,
        listBottomRootY.floatValue,
        listBandPx.floatValue
    )

    Row(
        modifier = modifier
            .onGloballyPositioned {
                cardCenterY.floatValue = it.positionInRoot().y + it.size.height / 2f
            }
            .graphicsLayer {
                val focus = focus()
                val entrance = entrance()
                val scale = 0.985f + 0.015f * focus
                scaleX = scale
                scaleY = scale
                translationX = 10.dp.toPx() * (1f - entrance)
                translationY = 20.dp.toPx() * (1f - entrance) - 2.dp.toPx() * focus
                alpha = (0.38f + 0.62f * entrance) * (0.94f + 0.06f * focus)
            }
            .shadow(
                elevation = 4.dp,
                shape = RoundedCornerShape(20.dp),
                ambientColor = Brand.copy(alpha = 0.06f),
                spotColor = Brand.copy(alpha = 0.10f)
            )
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .drawBehind {
                val focus = focus()
                val radius = CornerRadius(20.dp.toPx(), 20.dp.toPx())
                drawRoundRect(
                    color = Brand.copy(alpha = 0.018f + 0.038f * focus),
                    cornerRadius = radius
                )
                drawRoundRect(
                    color = Brand.copy(alpha = 0.06f + 0.20f * focus),
                    style = Stroke(width = 1.dp.toPx()),
                    cornerRadius = radius
                )
                drawRoundRect(
                    color = Brand.copy(alpha = 0.22f + 0.68f * focus),
                    topLeft = Offset(0f, size.height * 0.29f),
                    size = Size(3.dp.toPx(), size.height * 0.42f),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
            }
            .padding(horizontal = 15.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .graphicsLayer {
                    val focus = focus()
                    val entrance = entrance()
                    translationY = -9.dp.toPx() * (1f - entrance) - 2.dp.toPx() * focus
                    val scale = 0.96f + 0.04f * entrance
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(15.dp))
                .background(statusColor.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(statusIcon, null, tint = statusColor, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .graphicsLayer { translationY = 4.dp.toPx() * (1f - entrance()) }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = reminder.time ?: "--:--",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                PillTag(text = statusText, color = statusColor)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = reminder.medicineName ?: "未知药品",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!reminder.doseText.isNullOrEmpty()) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "用量 ${reminder.doseText}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            }
        }
        when {
            taken -> Text(
                "已完成",
                style = MaterialTheme.typography.labelMedium,
                color = Success,
                fontWeight = FontWeight.Medium
            )
            reminder.status == "due" -> Button(
                onClick = onTake,
                enabled = !taking,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Brand),
                modifier = Modifier
                    .height(48.dp)
                    .semantics { contentDescription = "${reminder.time ?: "当前"} 服药打卡" }
            ) {
                if (taking) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Text("打卡", style = MaterialTheme.typography.labelMedium)
                }
            }
            reminder.status == "overdue" -> Text(
                "已逾期",
                style = MaterialTheme.typography.labelMedium,
                color = Danger,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private fun reminderStatus(status: String?): Triple<String, Color, ImageVector> = when (status) {
    "taken" -> Triple("已服", Success, Icons.Filled.CheckCircle)
    "overdue" -> Triple("已逾期", Danger, Icons.Filled.WarningAmber)
    "due" -> Triple("待服", WarningSoft, Icons.Filled.Schedule)
    else -> Triple("未到时间", TextTertiary, Icons.Filled.Schedule)
}

private val WarningSoft = Color(0xFFD9861C)
