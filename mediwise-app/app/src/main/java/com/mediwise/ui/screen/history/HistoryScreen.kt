package com.mediwise.ui.screen.history

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.FamilyScopeBanner
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.PageAtmosphere
import com.mediwise.ui.components.PillTag
import com.mediwise.ui.components.SubpageHeader
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.Success
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private enum class HistoryPane { RECORDS, MISSED }

/**
 * 服药记录与漏服统计。
 *
 * 两个入口进同一页：服药记录看打卡日志，漏服统计看本周按时率和按日漏服。
 * 历史接口只返回已服记录，漏服条目不能从列表里反推。
 */
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onBack: () -> Unit,
    startOnMissed: Boolean = false,
    scopeLabel: String? = null,
    scopeAvatarUrl: String? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pane by remember { mutableStateOf(if (startOnMissed) HistoryPane.MISSED else HistoryPane.RECORDS) }
    var selectedDate by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

    val weekDays = remember(state.dailyStats) { weekSlots(state.dailyStats) }
    val missedDays = remember(weekDays) { weekDays.filter { it.missed > 0 } }
    val selectedDay = weekDays.firstOrNull { it.date == selectedDate }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        PageAtmosphere()
        when {
            state.loading && state.history.isEmpty() && state.missedStats.isEmpty() -> LoadingBox()
            state.error != null && state.history.isEmpty() && state.missedStats.isEmpty() ->
                ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp)
            ) {
                item {
                    SubpageHeader(
                        title = if (pane == HistoryPane.MISSED) "漏服统计" else "服药记录",
                        subtitle = if (pane == HistoryPane.MISSED) "本周一至今" else "最近 ${state.days} 天",
                        onBack = onBack
                    )
                }

                if (!scopeLabel.isNullOrBlank()) {
                    item {
                        FamilyScopeBanner(ownerLabel = scopeLabel, ownerAvatarUrl = scopeAvatarUrl)
                        Spacer(Modifier.height(12.dp))
                    }
                }

                item {
                    PaneSwitch(
                        missed = pane == HistoryPane.MISSED,
                        onSelect = { pane = if (it) HistoryPane.MISSED else HistoryPane.RECORDS }
                    )
                    Spacer(Modifier.height(16.dp))
                }

                if (pane == HistoryPane.MISSED) {
                    item {
                        MissedSummary(
                            rate = state.onTimeRate.toFloat(),
                            taken = state.takenCount,
                            missed = state.missedCount,
                            total = state.totalCount
                        )
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = "本周每日",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(12.dp))
                        DayBars(
                            days = weekDays,
                            selectedDate = selectedDate,
                            onSelect = { selectedDate = if (selectedDate == it) null else it }
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = selectedDay?.let {
                                "${formatDayLabel(it.date)}  应服 ${it.total}  ·  已服 ${it.taken}  ·  漏服 ${it.missed}"
                            } ?: "点选柱形查看当天读数",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selectedDay != null) TextSecondary else TextTertiary
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    if (missedDays.isEmpty()) {
                        item {
                            EmptyState(
                                text = "本周没有漏服",
                                icon = Icons.Outlined.EventBusy
                            )
                        }
                    } else {
                        itemsIndexed(missedDays, key = { _, day -> day.date }) { index, day ->
                            if (index > 0) ThinDivider()
                            MissedDayRow(day)
                        }
                    }
                } else {
                    item {
                        RangeSwitch(
                            days = state.days,
                            onSelect = { viewModel.load(it) }
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "${state.history.size} 次打卡",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    if (state.history.isEmpty()) {
                        item {
                            EmptyState(
                                text = "暂无服药记录",
                                hint = "完成打卡后这里会显示历史",
                                icon = Icons.Outlined.History
                            )
                        }
                    } else {
                        itemsIndexed(state.history, key = { _, row -> historyKey(row) }) { index, row ->
                            if (index > 0) ThinDivider()
                            HistoryRow(row)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaneSwitch(missed: Boolean, onSelect: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .padding(4.dp)
    ) {
        PaneTab("记录", selected = !missed, modifier = Modifier.weight(1f)) { onSelect(false) }
        PaneTab("漏服", selected = missed, modifier = Modifier.weight(1f)) { onSelect(true) }
    }
}

@Composable
private fun PaneTab(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) BrandTint else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) Brand else TextSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@Composable
private fun RangeSwitch(days: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .padding(4.dp)
    ) {
        PaneTab("近 7 天", selected = days == 7, modifier = Modifier.weight(1f)) { onSelect(7) }
        PaneTab("近 30 天", selected = days == 30, modifier = Modifier.weight(1f)) { onSelect(30) }
    }
}

@Composable
private fun MissedSummary(rate: Float, taken: Int, missed: Int, total: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RateRing(rate = rate, unknown = total == 0)
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("本周按时率", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CountCell("已服", taken.toString(), Success)
                CountCell("漏服", missed.toString(), Danger)
                CountCell("应服", total.toString(), Brand)
            }
        }
    }
}

/** 环形按时率。进度从顶部顺时针画出。本周没有应服时不画进度。 */
@Composable
private fun RateRing(rate: Float, unknown: Boolean = false) {
    val clamped = if (unknown) 0f else rate.coerceIn(0f, 100f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(640),
        label = "rate-ring"
    )
    Box(modifier = Modifier.size(92.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = BrandTint,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (!unknown) {
                drawArc(
                    color = Brand,
                    startAngle = -90f,
                    sweepAngle = 360f * (animated / 100f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Text(
            text = if (unknown) "--" else "${animated.toInt()}%",
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
            color = TextPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun CountCell(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
    }
}

@Composable
private fun DayBars(
    days: List<DayStat>,
    selectedDate: String?,
    onSelect: (String) -> Unit
) {
    val max = (days.maxOfOrNull { it.total } ?: 0).coerceAtLeast(1)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(118.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        days.forEach { day ->
            val selected = day.date == selectedDate
            val upcoming = runCatching { LocalDate.parse(day.date) }.getOrNull()?.isAfter(LocalDate.now()) == true
            val fraction = (day.total / max.toFloat()).coerceAtLeast(if (day.total == 0) 0.10f else 0.16f)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = !upcoming) { onSelect(day.date) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(if (selected) 0.72f else 0.58f)
                            .fillMaxHeight(fraction)
                            .clip(RoundedCornerShape(6.dp))
                    ) {
                        if (day.missed > 0) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .weight(day.missed.toFloat())
                                    .background(Danger)
                            )
                        }
                        if (day.taken > 0 || day.total == 0) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .weight(if (day.total == 0) 1f else day.taken.toFloat().coerceAtLeast(0.01f))
                                    .background(
                                        when {
                                            upcoming -> BrandTint.copy(alpha = 0.45f)
                                            day.total == 0 -> BrandTint
                                            else -> Brand
                                        }
                                    )
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = weekdayLabel(day.date),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) Brand else TextTertiary,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun MissedDayRow(day: DayStat) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(Danger.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = day.missed.toString(),
                style = MaterialTheme.typography.titleMedium,
                color = Danger,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = formatDayLabel(day.date),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "应服 ${day.total} 次，已服 ${day.taken} 次",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
        PillTag(text = "漏服 ${day.missed}", color = Danger)
    }
}

@Composable
private fun HistoryRow(row: Map<String, Any?>) {
    val date = row["date"]?.toString() ?: "--"
    val medicineName = row["medicineName"]?.toString()?.takeIf { it.isNotBlank() } ?: "用药记录"
    val takenAt = formatTakenAt(row["takenAt"]?.toString())

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(Success.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = Success,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = medicineName,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = listOf(date, takenAt).filter { it.isNotBlank() }.joinToString("  "),
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
        PillTag(text = "已服", color = Success)
    }
}

/** 本周固定画出周一到周日；接口只给到今天，后面几天留空柱。 */
private fun weekSlots(stats: List<DayStat>): List<DayStat> {
    val today = LocalDate.now()
    val monday = today.minusDays(((today.dayOfWeek.value + 6) % 7).toLong())
    val byDate = stats.associateBy { it.date.take(10) }
    return (0..6).map { offset ->
        val day = monday.plusDays(offset.toLong()).toString()
        byDate[day] ?: DayStat(date = day, total = 0, taken = 0, missed = 0)
    }
}

private fun historyKey(row: Map<String, Any?>): String {
    return row["id"]?.toString()
        ?: "${row["reminderId"]}-${row["date"]}-${row["takenAt"]}"
}

private fun weekdayLabel(date: String): String {
    return runCatching {
        LocalDate.parse(date.take(10)).dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.CHINA)
    }.getOrDefault(date.takeLast(2))
}

private fun formatDayLabel(date: String): String {
    return runCatching {
        val day = LocalDate.parse(date.take(10))
        val week = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
        "${day.format(DateTimeFormatter.ofPattern("M月d日"))} $week"
    }.getOrDefault(date)
}

/** 打卡时间可能是 ISO 或 yyyy-MM-dd HH:mm:ss，只取时分。 */
private fun formatTakenAt(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val time = raw.substringAfter('T', raw).substringAfter(' ', "")
    return time.take(5)
}
