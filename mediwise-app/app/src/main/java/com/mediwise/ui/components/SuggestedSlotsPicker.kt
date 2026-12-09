package com.mediwise.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 建议服药时段区间：HH:mm-HH:mm。
 * 存库用逗号拼接，例如 `08:00-09:00,12:00-13:00`。
 */
data class SuggestedTimeRange(
    val start: String,
    val end: String
) {
    val label: String get() = "$start-$end"

    fun isValid(): Boolean = toMinutes(start) < toMinutes(end)
}

private val TIME_PATTERN = Regex("""\d{1,2}:\d{2}""")
private val RANGE_PATTERN = Regex("""(\d{1,2}:\d{2})\s*[-~～到至]\s*(\d{1,2}:\d{2})""")

/** 解析 suggested_slots：支持区间 `08:00-09:00`，兼容旧单点 `08:00`（当作 1 小时窗）。 */
fun parseSuggestedSlots(raw: String?): List<SuggestedTimeRange> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.split(',', '，', ';', '；')
        .map { it.trim() }
        .mapNotNull { token ->
            val range = RANGE_PATTERN.find(token)
            if (range != null) {
                SuggestedTimeRange(normalizeTime(range.groupValues[1]), normalizeTime(range.groupValues[2]))
            } else if (token.matches(TIME_PATTERN)) {
                val start = normalizeTime(token)
                SuggestedTimeRange(start, addMinutes(start, 60))
            } else {
                null
            }
        }
        .filter { it.isValid() }
        .distinctBy { it.label }
        .sortedBy { toMinutes(it.start) }
}

fun formatSuggestedSlots(ranges: List<SuggestedTimeRange>): String? =
    ranges.filter { it.isValid() }
        .distinctBy { it.label }
        .sortedBy { toMinutes(it.start) }
        .takeIf { it.isNotEmpty() }
        ?.joinToString(",") { it.label }

/** 建议时段：列表展示 + 滚动选择起止时间添加区间。 */
@Composable
fun SuggestedSlotsPicker(
    ranges: List<SuggestedTimeRange>,
    onChange: (List<SuggestedTimeRange>) -> Unit,
    modifier: Modifier = Modifier
) {
    var showDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "建议时段（选填）",
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = "选择开始～结束时间，可添加多段",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )
        Spacer(Modifier.height(10.dp))

        ranges.forEach { range ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BrandTint)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${range.start}  —  ${range.end}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { onChange(ranges - range) },
                    modifier = Modifier
                        .semantics { contentDescription = "删除时段 ${range.label}" }
                ) {
                    Icon(Icons.Filled.Close, null, tint = TextTertiary)
                }
            }
        }

        TextButton(
            onClick = { showDialog = true },
            modifier = Modifier.semantics { contentDescription = "添加时段区间" }
        ) {
            Icon(Icons.Filled.Add, null, tint = Brand, modifier = Modifier.padding(end = 4.dp))
            Text("添加时段", color = Brand, fontWeight = FontWeight.SemiBold)
        }
    }

    if (showDialog) {
        TimeRangeWheelDialog(
            onDismiss = { showDialog = false },
            onConfirm = { start, end ->
                val next = SuggestedTimeRange(start, end)
                if (next.isValid() && ranges.none { it.label == next.label }) {
                    onChange((ranges + next).sortedBy { toMinutes(it.start) })
                }
                showDialog = false
            }
        )
    }
}

@Composable
private fun TimeRangeWheelDialog(
    onDismiss: () -> Unit,
    onConfirm: (start: String, end: String) -> Unit
) {
    var startHour by remember { mutableIntStateOf(8) }
    var startMinute by remember { mutableIntStateOf(0) }
    var endHour by remember { mutableIntStateOf(9) }
    var endMinute by remember { mutableIntStateOf(0) }

    val start = formatHm(startHour, startMinute)
    val end = formatHm(endHour, endMinute)
    val valid = toMinutes(start) < toMinutes(end)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text("选择时段区间", fontWeight = FontWeight.Bold, color = TextPrimary)
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("开始", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Spacer(Modifier.height(6.dp))
                        TimeWheel(
                            hour = startHour,
                            minute = startMinute,
                            onHourChange = { startHour = it },
                            onMinuteChange = { startMinute = it }
                        )
                    }
                    Text(
                        text = "至",
                        style = MaterialTheme.typography.titleMedium,
                        color = Brand,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("结束", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Spacer(Modifier.height(6.dp))
                        TimeWheel(
                            hour = endHour,
                            minute = endMinute,
                            onHourChange = { endHour = it },
                            onMinuteChange = { endMinute = it }
                        )
                    }
                }
                if (!valid) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "结束时间需晚于开始时间",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFF6B6B)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(start, end) },
                enabled = valid
            ) {
                Text("添加", color = if (valid) Brand else TextTertiary, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = TextTertiary)
            }
        }
    )
}

/** 时 / 分双列滚动选择（分钟步进 5）。 */
@Composable
private fun TimeWheel(
    hour: Int,
    minute: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        WheelColumn(
            values = (0..23).map { "%02d".format(it) },
            selectedIndex = hour.coerceIn(0, 23),
            onSelected = { onHourChange(it) }
        )
        Text(
            ":",
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        WheelColumn(
            values = (0..11).map { "%02d".format(it * 5) },
            selectedIndex = (minute / 5).coerceIn(0, 11),
            onSelected = { onMinuteChange(it * 5) }
        )
    }
}

@Composable
private fun WheelColumn(
    values: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit
) {
    val itemHeight = 36.dp
    val visibleCount = 3
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    val fling = rememberSnapFlingBehavior(lazyListState = listState)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val itemPx = with(density) { itemHeight.toPx() }

    LaunchedEffect(selectedIndex) {
        if (listState.firstVisibleItemIndex != selectedIndex) {
            listState.scrollToItem(selectedIndex)
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            val offset = listState.firstVisibleItemScrollOffset
            val idx = listState.firstVisibleItemIndex + if (offset > itemPx / 2) 1 else 0
            idx.coerceIn(0, values.lastIndex)
        }
            .distinctUntilChanged()
            .collect { onSelected(it) }
    }

    Box(
        modifier = Modifier
            .width(56.dp)
            .height(itemHeight * visibleCount)
            .clip(RoundedCornerShape(12.dp))
            .background(BrandTint)
            .border(1.dp, AppBorder, RoundedCornerShape(12.dp))
    ) {
        // 中间高亮条
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(itemHeight)
                .background(Brand.copy(alpha = 0.12f))
                .border(1.dp, Brand.copy(alpha = 0.25f))
        )
        LazyColumn(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = itemHeight),
            modifier = Modifier.fillMaxWidth().height(itemHeight * visibleCount),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items(values.size) { index ->
                val selected = index == selectedIndex
                Text(
                    text = values[index],
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight)
                        .clickable {
                            scope.launch { listState.animateScrollToItem(index) }
                            onSelected(index)
                        }
                        .padding(vertical = 6.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) Brand else TextTertiary,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
        // 上下渐隐
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.85f), Color.Transparent))
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.85f)))
                )
        )
    }
}

private fun normalizeTime(raw: String): String {
    val parts = raw.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 0
    val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
    return formatHm(h, m)
}

private fun formatHm(h: Int, m: Int): String = "%02d:%02d".format(h, m)

private fun toMinutes(time: String): Int {
    val parts = time.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: 0
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
    return h * 60 + m
}

private fun addMinutes(time: String, delta: Int): String {
    val total = (toMinutes(time) + delta).coerceIn(0, 23 * 60 + 59)
    return formatHm(total / 60, total % 60)
}
