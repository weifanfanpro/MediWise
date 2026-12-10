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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.mediwise.ui.theme.Warning
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val ENTER_MS = 420
private const val ENTER_STAGGER_MS = 70

/**
 * 首页：问候（时段 + 用户名）+ 完成度英雄卡 + 附近药店 + 下一顿 + 今日时间线。
 * 扫药只保留英雄卡空态一个入口，避免首页入口堆叠。
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onLoggedOut: () -> Unit,
    onOpenPharmacy: () -> Unit = {},
    onOpenScan: () -> Unit = {}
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
        HomeAtmosphere()

        when {
            state.loading && state.dashboard == null -> LoadingBox()
            state.error != null && state.dashboard == null -> ErrorBox(
                message = state.error!!,
                onRetry = { viewModel.load() }
            )
            else -> {
                val pending = (state.totalCount - state.takenCount).coerceAtLeast(0)
                // 优先展示可打卡的「待服」；否则展示逾期/未到点的下一条（仅提示，逾期不可打）
                val nextUp = state.reminders.firstOrNull { it.status == "due" }
                    ?: state.reminders.firstOrNull { it.status == "overdue" }
                    ?: state.reminders.firstOrNull { it.status != "taken" }

                LazyColumn(
                    // 内容避让状态栏；氛围背景仍全屏延伸到顶
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                    contentPadding = PaddingValues(
                        start = 18.dp, end = 18.dp, top = 12.dp, bottom = 32.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        EnterItem(enterState, 0) {
                            HomeTopBar(
                                displayName = state.displayName,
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
                                total = state.totalCount,
                                onOpenScan = onOpenScan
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
                            SectionHeader(
                                title = "今日时间线",
                                trailing = if (state.totalCount > 0) {
                                    "${state.takenCount}/${state.totalCount} 已完成"
                                } else null
                            )
                        }
                    }

                    if (state.reminders.isEmpty()) {
                        item {
                            EnterItem(enterState, 5) { TimelineEmpty() }
                        }
                    } else {
                        itemsIndexed(state.reminders, key = { _, r -> r.id }) { index, reminder ->
                            EnterItem(enterState, 5 + index.coerceAtMost(4)) {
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

private fun Modifier.softCard(shape: Shape, elevation: Dp = 8.dp): Modifier = this
    .shadow(
        elevation = elevation,
        shape = shape,
        ambientColor = Brand.copy(alpha = 0.08f),
        spotColor = Brand.copy(alpha = 0.14f)
    )
    .clip(shape)
    .background(Color.White)

@Composable
private fun HomeAtmosphere() {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(BrandLighter.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(240.dp)
                .align(Alignment.TopEnd)
                .offset(x = 80.dp, y = (-70).dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(listOf(BrandLight.copy(alpha = 0.28f), Color.Transparent))
                )
        )
    }
}

/** 顶栏：下午好，{用户名} + 日期 + 积分 + 刷新。 */
@Composable
private fun HomeTopBar(
    displayName: String,
    refreshing: Boolean,
    points: Int?,
    onRefresh: () -> Unit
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
                    .softCard(RoundedCornerShape(50), elevation = 3.dp)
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
            Spacer(Modifier.width(8.dp))
        }
        Box(
            modifier = Modifier
                .size(42.dp)
                .softCard(CircleShape, elevation = 3.dp)
                .clickable(enabled = !refreshing, onClick = onRefresh)
                .semantics { contentDescription = "刷新首页" },
            contentAlignment = Alignment.Center
        ) {
            if (refreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Brand
                )
            } else {
                Icon(Icons.Filled.Refresh, null, tint = Brand, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * 英雄卡：品牌蓝渐变 + 完成度。
 * 无计划时只保留「扫药」一个行动入口。
 */
@Composable
private fun HomeHeroCard(
    taken: Int,
    pending: Int,
    overdue: Int,
    total: Int,
    onOpenScan: () -> Unit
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
        total == 0 -> "扫药识别后，设置提醒会出现在这里"
        taken >= total -> "做得很棒，继续保持这个节奏"
        overdue > 0 -> "尽快补打卡，健康不能等"
        else -> "下一次提醒快到了，准备好药物"
    }
    val shape = RoundedCornerShape(26.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 14.dp,
                shape = shape,
                ambientColor = Brand.copy(alpha = 0.22f),
                spotColor = Brand.copy(alpha = 0.32f)
            )
            .clip(shape)
            .background(Brush.linearGradient(listOf(Brand, BrandLight, BrandLighter)))
    ) {
        // 轻装饰，不抢主题色
        Box(
            modifier = Modifier
                .size(140.dp)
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

            Spacer(Modifier.height(16.dp))

            if (total == 0) {
                Button(
                    onClick = onOpenScan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .semantics { contentDescription = "扫药识别" },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Brand
                    )
                ) {
                    Icon(Icons.Filled.QrCodeScanner, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("扫药识别", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, modifier = Modifier.size(16.dp))
                }
            } else {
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
                    color = Color.White.copy(alpha = 0.8f)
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
            color = Color.White.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun HeroStatDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(28.dp)
            .background(Color.White.copy(alpha = 0.28f))
    )
}

/** 附近药店：保留原有单一辅助入口，不与扫药抢戏。 */
@Composable
private fun NearbyPharmacyEntry(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .softCard(RoundedCornerShape(18.dp))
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

@Composable
private fun SectionHeader(title: String, trailing: String?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        trailing?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, color = TextTertiary)
        }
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
                .size(56.dp)
                .clip(CircleShape)
                .background(BrandTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Medication, null, tint = Brand, modifier = Modifier.size(28.dp))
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
            "去底部「扫药」添加药品并设置提醒",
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
    val accent = if (isOverdue) Danger else Warning

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .softCard(RoundedCornerShape(20.dp))
            .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(accent.copy(alpha = 0.12f)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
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
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isOverdue) "需要关注" else "接下来",
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold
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
        // 仅「待服」窗口可打卡加分；逾期只提示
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
private fun TimelineReminderCard(
    reminder: ReminderItem,
    isLast: Boolean,
    taking: Boolean,
    onTake: () -> Unit
) {
    val (statusText, statusColor, statusIcon) = reminderStatus(reminder.status)
    val taken = reminder.status == "taken"

    Row(modifier = Modifier.fillMaxWidth()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(22.dp)
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 22.dp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(64.dp)
                        .background(BrandTint)
                )
            }
        }
        Spacer(Modifier.width(10.dp))

        Row(
            modifier = Modifier
                .weight(1f)
                .softCard(RoundedCornerShape(18.dp), elevation = 5.dp)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(statusColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(statusIcon, null, tint = statusColor, modifier = Modifier.size(22.dp))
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
                    Text("用量 ${reminder.doseText}", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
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
                reminder.status == "overdue" -> Text(
                    "已逾期",
                    style = MaterialTheme.typography.labelMedium,
                    color = Danger,
                    fontWeight = FontWeight.Medium
                )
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
