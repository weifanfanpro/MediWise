package com.mediwise.ui.screen.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.model.ReminderItem
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.EmptyState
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
import com.mediwise.ui.theme.Warning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val ENTER_MS = 420
private const val ENTER_STAGGER_MS = 70

/**
 * 首页（第一眼）：问候英雄区 + 完成度环 + 下一顿高亮 + 今日时间线。
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onLoggedOut: () -> Unit,
    onOpenPharmacy: () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val enterState = remember { MutableTransitionState(false).apply { targetState = true } }

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) {
        if (state.unauthorized) onLoggedOut()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        // 气氛光斑：撑起第一屏景深，不抢内容
        HomeAtmosphere()

        when {
            state.loading && state.dashboard == null -> LoadingBox()
            state.error != null && state.dashboard == null -> ErrorBox(
                message = state.error!!,
                onRetry = { viewModel.load() }
            )
            else -> {
                val pending = (state.totalCount - state.takenCount).coerceAtLeast(0)
                val nextUp = state.reminders.firstOrNull {
                    it.status == "due" || it.status == "overdue"
                } ?: state.reminders.firstOrNull { it.status != "taken" }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        EnterItem(enterState, 0) {
                            HomeTopBar(
                                refreshing = state.refreshing,
                                points = state.wallet?.pointsBalance,
                                onRefresh = { viewModel.load(isRefresh = true) }
                            )
                        }
                    }

                    item {
                        EnterItem(enterState, 1) {
                            HomeHeroCard(
                                taken = state.takenCount,
                                pending = pending,
                                overdue = state.overdueCount,
                                total = state.totalCount
                            )
                        }
                    }

                    item {
                        EnterItem(enterState, 2) {
                            NearbyPharmacyEntry(onClick = onOpenPharmacy)
                        }
                    }

                    if (nextUp != null && nextUp.status != "taken") {
                        item {
                            EnterItem(enterState, 3) {
                                NextUpCard(
                                    reminder = nextUp,
                                    taking = state.takingId == nextUp.id,
                                    onTake = { viewModel.takeMedicine(nextUp.id) }
                                )
                            }
                        }
                    }

                    item {
                        EnterItem(enterState, 4) {
                            Text(
                                text = "今日时间线",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 2.dp, top = 4.dp)
                            )
                        }
                    }

                    if (state.reminders.isEmpty()) {
                        item {
                            EnterItem(enterState, 4) {
                                AppCard {
                                    EmptyState(
                                        text = "今天还没有用药提醒",
                                        hint = "去「扫药」添加药品并设置提醒",
                                        icon = Icons.Outlined.Medication
                                    )
                                }
                            }
                        }
                    } else {
                        itemsIndexed(state.reminders, key = { _, r -> r.id }) { index, reminder ->
                            EnterItem(enterState, 4 + index.coerceAtMost(4)) {
                                TimelineReminderCard(
                                    reminder = reminder,
                                    isLast = index == state.reminders.lastIndex,
                                    taking = state.takingId == reminder.id,
                                    onTake = { viewModel.takeMedicine(reminder.id) }
                                )
                            }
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

/** 首页附近药店入口：跳转列表后可调百度地图查看 / 导航。 */
@Composable
private fun NearbyPharmacyEntry(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .semantics { contentDescription = "附近药店" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(BrandTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.LocalPharmacy,
                contentDescription = null,
                tint = Brand,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "附近药店",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "定位查找 · 百度地图查看与导航",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = Brand,
            modifier = Modifier.size(22.dp)
        )
    }
}

/** 右上柔光，营造医疗蓝氛围。 */
@Composable
private fun HomeAtmosphere() {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .size(260.dp)
                .align(Alignment.TopEnd)
                .offset(x = 70.dp, y = (-60).dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            BrandLighter.copy(alpha = 0.55f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(180.dp)
                .align(Alignment.CenterStart)
                .offset(x = (-70).dp, y = 40.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            BrandLight.copy(alpha = 0.22f),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

/** 顶栏：品牌问候 + 日期 + 积分 + 刷新。 */
@Composable
private fun HomeTopBar(
    refreshing: Boolean,
    points: Int?,
    onRefresh: () -> Unit
) {
    val dateText = remember {
        SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(Date())
    }
    val greeting = remember {
        val hour = SimpleDateFormat("H", Locale.getDefault()).format(Date()).toIntOrNull() ?: 12
        when {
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
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(listOf(Brand, BrandLight))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.LocalHospital,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "$greeting，智药助理",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = dateText,
                style = MaterialTheme.typography.labelMedium,
                color = TextTertiary
            )
        }
        if (points != null) {
            PillTag(
                text = "$points 积分",
                color = Brand,
                background = BrandTint
            )
            Spacer(Modifier.width(6.dp))
        }
        FilledIconButton(
            onClick = onRefresh,
            enabled = !refreshing,
            modifier = Modifier
                .size(44.dp)
                .semantics { contentDescription = "刷新首页" },
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = Color.White,
                contentColor = Brand
            )
        ) {
            if (refreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Brand
                )
            } else {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * 第一屏英雄卡：完成度环形进度 + 鼓励文案 + 三态统计。
 */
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
        taken >= total -> "今日用药已全部完成"
        overdue > 0 -> "有 $overdue 次提醒已逾期"
        pending > 0 -> "还有 $pending 次等待你打卡"
        else -> "按时服药，守护健康"
    }
    val subline = when {
        total == 0 -> "添加药品并设置提醒后，会出现在这里"
        taken >= total -> "做得很棒，继续保持这个节奏"
        overdue > 0 -> "尽快补打卡，积分与健康都在等你"
        else -> "下一次提醒快到了，准备好药物"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Brand, BrandLight, BrandLighter)))
            .padding(22.dp)
    ) {
        // 装饰圆环背景
        Box(
            modifier = Modifier
                .size(140.dp)
                .align(Alignment.TopEnd)
                .offset(x = 36.dp, y = (-28).dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f))
        )

        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(
                    progress = animatedProgress,
                    centerLabel = if (total == 0) "—" else "${(animatedProgress * 100).toInt()}%",
                    modifier = Modifier.size(88.dp)
                )
                Spacer(Modifier.width(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "今日完成度",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f)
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
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.16f))
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                HeroStat("已服", taken.toString(), Color.White)
                HeroStatDivider()
                HeroStat("待服", pending.toString(), Color.White)
                HeroStatDivider()
                HeroStat("漏服", overdue.toString(), if (overdue > 0) Color(0xFFFFE082) else Color.White)
            }
        }
    }
}

/** 白色描边进度环。 */
@Composable
private fun ProgressRing(
    progress: Float,
    centerLabel: String,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 8.dp.toPx()
            val pad = stroke / 2
            drawArc(
                color = Color.White.copy(alpha = 0.22f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = Color.White,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Text(
            text = centerLabel,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun HeroStat(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp),
            color = valueColor,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun HeroStatDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(30.dp)
            .background(Color.White.copy(alpha = 0.28f))
    )
}

/** 下一顿高亮卡：第一屏的行动焦点。 */
@Composable
private fun NextUpCard(
    reminder: ReminderItem,
    taking: Boolean,
    onTake: () -> Unit
) {
    val isOverdue = reminder.status == "overdue"
    val accent = if (isOverdue) Danger else Warning

    Column {
        Text(
            text = if (isOverdue) "需要关注" else "接下来",
            style = MaterialTheme.typography.titleSmall,
            color = TextSecondary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 2.dp, bottom = 8.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White)
                .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(22.dp))
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (isOverdue) Icons.Filled.WarningAmber else Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = reminder.time ?: "--:--",
                            style = MaterialTheme.typography.titleMedium,
                            color = accent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    PillTag(
                        text = if (isOverdue) "已逾期" else "待服",
                        color = accent
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = reminder.medicineName ?: "未知药品",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!reminder.doseText.isNullOrBlank()) {
                        Text(
                            text = reminder.doseText!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary
                        )
                    }
                }
                Button(
                    onClick = onTake,
                    enabled = !taking,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Brand),
                    modifier = Modifier
                        .height(48.dp)
                        .semantics { contentDescription = "打卡服药" }
                ) {
                    if (taking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Icon(Icons.Filled.Check, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("打卡", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** 时间线样式提醒行。 */
@Composable
private fun TimelineReminderCard(
    reminder: ReminderItem,
    isLast: Boolean,
    taking: Boolean,
    onTake: () -> Unit
) {
    val (statusText, statusColor, statusIcon) = reminderStatus(reminder.status)
    val taken = reminder.status == "taken"

    Row(modifier = Modifier.fillMaxWidth()) {
        // 时间轴线
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(22.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(72.dp)
                        .background(BrandTint)
                )
            }
        }
        Spacer(Modifier.width(10.dp))

        AppCard(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(statusColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = reminder.time ?: "--:--",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(8.dp))
                        PillTag(text = statusText, color = statusColor)
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = reminder.medicineName ?: "未知药品",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        fontWeight = FontWeight.Medium
                    )
                    if (!reminder.doseText.isNullOrEmpty()) {
                        Text(
                            text = "用量 ${reminder.doseText}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                    }
                }
                if (taken) {
                    Text(
                        text = "已完成",
                        style = MaterialTheme.typography.labelMedium,
                        color = Success,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Button(
                        onClick = onTake,
                        enabled = !taking,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand),
                        modifier = Modifier.height(40.dp)
                    ) {
                        if (taking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Text("打卡", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

private fun reminderStatus(status: String?): Triple<String, Color, ImageVector> = when (status) {
    "taken" -> Triple("已服", Success, Icons.Filled.CheckCircle)
    "overdue" -> Triple("已逾期", Danger, Icons.Filled.WarningAmber)
    "due" -> Triple("待服", Warning, Icons.Filled.Schedule)
    else -> Triple("未到时间", TextTertiary, Icons.Filled.Schedule)
}

@Composable
private fun EnterItem(
    enterState: MutableTransitionState<Boolean>,
    index: Int,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visibleState = enterState,
        enter = fadeIn(
            animationSpec = tween(ENTER_MS, delayMillis = index * ENTER_STAGGER_MS)
        ) + slideInVertically(
            animationSpec = tween(ENTER_MS, delayMillis = index * ENTER_STAGGER_MS),
            initialOffsetY = { it / 10 }
        )
    ) {
        content()
    }
}
