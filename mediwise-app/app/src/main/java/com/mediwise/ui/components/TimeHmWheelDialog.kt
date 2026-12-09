package com.mediwise.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextTertiary
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 时:分滚轮选择弹窗。
 * @param minuteStep 分钟步进，提醒页用 1，时段区间可用 5
 */
@Composable
fun TimeHmWheelDialog(
    title: String = "选择时间",
    initial: String = "08:00",
    minuteStep: Int = 1,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val (initH, initM) = parseHm(initial)
    val step = minuteStep.coerceIn(1, 30)
    var hour by remember { mutableIntStateOf(initH) }
    var minute by remember { mutableIntStateOf((initM / step) * step) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = Color.White,
        title = {
            Text(title, fontWeight = FontWeight.Bold, color = TextPrimary)
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                TimeHmWheel(
                    hour = hour,
                    minute = minute,
                    minuteStep = step,
                    onHourChange = { hour = it },
                    onMinuteChange = { minute = it }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = formatHm(hour, minute),
                    style = MaterialTheme.typography.titleLarge,
                    color = Brand,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(formatHm(hour, minute)) }) {
                Text("确定", color = Brand, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = TextTertiary)
            }
        }
    )
}

@Composable
fun TimeHmWheel(
    hour: Int,
    minute: Int,
    minuteStep: Int = 1,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit
) {
    val step = minuteStep.coerceIn(1, 30)
    val minuteValues = (0 until 60 step step).map { "%02d".format(it) }
    val minuteIndex = (minute / step).coerceIn(0, minuteValues.lastIndex)

    Row(verticalAlignment = Alignment.CenterVertically) {
        WheelColumn(
            values = (0..23).map { "%02d".format(it) },
            selectedIndex = hour.coerceIn(0, 23),
            onSelected = onHourChange
        )
        Text(
            ":",
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        WheelColumn(
            values = minuteValues,
            selectedIndex = minuteIndex,
            onSelected = { onMinuteChange(it * step) }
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
            .width(64.dp)
            .height(itemHeight * visibleCount)
            .clip(RoundedCornerShape(12.dp))
            .background(BrandTint)
            .border(1.dp, AppBorder, RoundedCornerShape(12.dp))
    ) {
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
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight * visibleCount),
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

fun parseHm(raw: String): Pair<Int, Int> {
    val parts = raw.trim().split(":")
    val h = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 8
    val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
    return h to m
}

fun formatHm(h: Int, m: Int): String = "%02d:%02d".format(h.coerceIn(0, 23), m.coerceIn(0, 59))
