package com.mediwise.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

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
                        TimeHmWheel(
                            hour = startHour,
                            minute = startMinute,
                            minuteStep = 5,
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
                        TimeHmWheel(
                            hour = endHour,
                            minute = endMinute,
                            minuteStep = 5,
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

private fun normalizeTime(raw: String): String {
    val (h, m) = parseHm(raw)
    return formatHm(h, m)
}

private fun toMinutes(time: String): Int {
    val (h, m) = parseHm(time)
    return h * 60 + m
}

private fun addMinutes(time: String, delta: Int): String {
    val total = (toMinutes(time) + delta).coerceIn(0, 23 * 60 + 59)
    return formatHm(total / 60, total % 60)
}
