package com.mediwise.ui.screen.stock

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.repository.LowStockItem
import com.mediwise.data.repository.StockLevel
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
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.Success
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextTertiary
import com.mediwise.ui.theme.Warning

/**
 * 药品余量监控。对应小程序 pages/stock-monitor。
 *
 * 列表接口只返回低于预警线的药品。条形长度按 14 天封顶，方便比较。
 */
@Composable
fun StockScreen(
    viewModel: StockViewModel,
    onBack: () -> Unit,
    onOpenMedicine: (Long) -> Unit,
    scopeLabel: String? = null,
    scopeAvatarUrl: String? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        PageAtmosphere()
        when {
            state.loading && state.items.isEmpty() && state.error == null -> LoadingBox()
            state.error != null && state.items.isEmpty() ->
                ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp)
            ) {
                item {
                    SubpageHeader(
                        title = "药品余量监控",
                        subtitle = "按每日用量估算可用天数",
                        onBack = onBack
                    )
                }

                if (!scopeLabel.isNullOrBlank()) {
                    item {
                        FamilyScopeBanner(
                            ownerLabel = scopeLabel,
                            ownerAvatarUrl = scopeAvatarUrl,
                            hint = "仅查看该家人的药品余量估算"
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }

                item {
                    StockSummary(
                        warningCount = state.warningCount,
                        thresholdDays = state.thresholdDays
                    )
                    Spacer(Modifier.height(8.dp))
                }

                if (state.items.isEmpty()) {
                    item {
                        EmptyState(
                            text = "余量都还充足",
                            hint = "添加药品时开启记录余量，打卡后会自动扣减",
                            icon = Icons.Outlined.Inventory2
                        )
                    }
                } else {
                    itemsIndexed(state.items, key = { _, item -> item.id }) { index, item ->
                        if (index > 0) ThinDivider()
                        StockRow(item = item, onClick = { onOpenMedicine(item.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun StockSummary(warningCount: Int, thresholdDays: Int) {
    val alert = warningCount > 0
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = warningCount.toString(),
            style = MaterialTheme.typography.displaySmall,
            color = if (alert) Danger else Brand,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (alert) "种不足 $thresholdDays 天" else "种不足 $thresholdDays 天，当前没有预警",
            style = MaterialTheme.typography.bodyMedium,
            color = TextTertiary,
            modifier = Modifier.padding(bottom = 8.dp)
        )
    }
}

@Composable
private fun StockRow(item: LowStockItem, onClick: () -> Unit) {
    val color = when (item.level) {
        StockLevel.LOW -> Danger
        StockLevel.WARNING -> Warning
        StockLevel.ENOUGH -> Success
        StockLevel.UNKNOWN -> Brand
    }
    // 14 天视为满格，超过也画满，避免长余量把短余量压成看不见
    val target = if (item.daysLeft == null) 0f else (item.daysLeft / 14f).coerceIn(0f, 1f)
    val fraction by animateFloatAsState(
        targetValue = if (item.daysLeft == null) 0f else target.coerceAtLeast(0.04f),
        animationSpec = tween(520),
        label = "stock-bar"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(color.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.name.take(1),
                    style = MaterialTheme.typography.titleMedium,
                    color = color,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = item.totalAmountText ?: "余量未知",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            }
            PillTag(text = item.level.text, color = color)
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(color.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(99.dp))
                        .background(color)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = item.daysLeft?.let { "$it 天" } ?: "--",
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
