package com.mediwise.ui.screen.stock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.repository.LowStockItem
import com.mediwise.data.repository.StockLevel
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.PillTag
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.AccentGradient
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.Success
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import com.mediwise.ui.theme.Warning

/**
 * 药品余量监控。对应小程序 pages/stock-monitor。
 *
 * 后端按「剩余量 ÷ 每日用量」估算可用天数，此处按等级着色提醒。
 */
@Composable
fun StockScreen(
    viewModel: StockViewModel,
    onBack: () -> Unit,
    onOpenMedicine: (Long) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        when {
            state.loading -> LoadingBox()
            state.error != null && state.items.isEmpty() ->
                ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    AppHeader(
                        title = "药品余量监控",
                        subtitle = "按每日用量估算可用天数",
                        trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
                    )
                }

                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AccentGradient, RoundedCornerShape(20.dp))
                            .padding(20.dp)
                    ) {
                        Column {
                            Text(
                                text = "需补货提醒",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = state.warningCount.toString(),
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = " 种药品余量不足 ${state.thresholdDays} 天",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                            }
                        }
                    }
                }

                item { SectionTitle(text = "余量明细（${state.items.size}）") }

                if (state.items.isEmpty()) {
                    item {
                        AppCard {
                            EmptyState(
                                text = "余量都还充足",
                                hint = "在添加药品时开启「记录余量」，打卡后会自动扣减"
                            )
                        }
                    }
                } else {
                    items(state.items, key = { it.id }) { item ->
                        StockCard(item = item, onClick = { onOpenMedicine(item.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun StockCard(item: LowStockItem, onClick: () -> Unit) {
    val color = when (item.level) {
        StockLevel.LOW -> Danger
        StockLevel.WARNING -> Warning
        StockLevel.ENOUGH -> Success
        StockLevel.UNKNOWN -> TextSecondary
    }

    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(color.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.name.take(1),
                    style = MaterialTheme.typography.titleMedium,
                    color = color,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = buildString {
                        append(item.totalAmountText ?: "余量未知")
                        if (item.daysLeft != null) {
                            append("  ·  约可用 ${item.daysLeft} 天")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            }
            PillTag(text = item.level.text, color = color)
        }

        if (item.level == StockLevel.LOW || item.level == StockLevel.WARNING) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "建议尽快补货",
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onClick) {
                    Text("查看药品", color = Brand, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
