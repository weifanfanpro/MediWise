package com.mediwise.ui.screen.home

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import com.mediwise.data.model.ReminderItem
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.PillTag
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.theme.AccentGradient
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.Success
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import com.mediwise.ui.theme.Warning

/**
 * 首页：今日用药概览 + 提醒清单 + 打卡。
 * 对应小程序 tab-panel-home。
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onLoggedOut: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }

    LaunchedEffect(state.unauthorized) {
        if (state.unauthorized) onLoggedOut()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            state.loading && state.dashboard == null -> LoadingBox()
            state.error != null && state.dashboard == null -> ErrorBox(
                message = state.error!!,
                onRetry = { viewModel.load() }
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { AppHeader(title = "智药助理", subtitle = "今天也要按时吃药哦") }

                item { StatsCard(state) }

                item {
                    SectionTitle(
                        text = "今日提醒",
                        action = if (state.refreshing) "刷新中…" else "刷新",
                        onActionClick = { viewModel.load(isRefresh = true) }
                    )
                }

                if (state.reminders.isEmpty()) {
                    item {
                        AppCard {
                            EmptyState(
                                text = "今天还没有用药提醒",
                                hint = "在「扫药」中添加药品后即可设置提醒"
                            )
                        }
                    }
                } else {
                    items(state.reminders, key = { it.id }) { reminder ->
                        ReminderCard(
                            reminder = reminder,
                            taking = state.takingId == reminder.id,
                            onTake = { viewModel.takeMedicine(reminder.id) }
                        )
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
                    .background(TextPrimary.copy(alpha = 0.9f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun StatsCard(state: HomeUiState) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(AccentGradient, RoundedCornerShape(20.dp))
            .padding(20.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "今日用药",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Spacer(Modifier.weight(1f))
                if (state.wallet != null) {
                    PillTag(
                        text = "积分 ${state.wallet!!.pointsBalance}",
                        color = Color.White,
                        background = Color.White.copy(alpha = 0.22f)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatItem("已服", state.takenCount.toString(), "次")
                StatItem("待服", (state.totalCount - state.takenCount).coerceAtLeast(0).toString(), "次")
                StatItem("漏服", state.overdueCount.toString(), "次")
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String, unit: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.padding(bottom = 4.dp, start = 2.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun ReminderCard(
    reminder: ReminderItem,
    taking: Boolean,
    onTake: () -> Unit
) {
    val (statusText, statusColor) = when (reminder.status) {
        "taken" -> "已服" to Success
        "overdue" -> "已逾期" to Danger
        "due" -> "待服" to Warning
        else -> "未到时间" to TextTertiary
    }
    val taken = reminder.status == "taken"

    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = reminder.time ?: "--:--",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.size(8.dp))
                    PillTag(text = statusText, color = statusColor)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = reminder.medicineName ?: "未知药品",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium
                )
                if (!reminder.doseText.isNullOrEmpty()) {
                    Text(
                        text = "用量：${reminder.doseText}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary
                    )
                }
            }

            if (taken) {
                Text(
                    text = "✓ 已完成",
                    style = MaterialTheme.typography.labelMedium,
                    color = Success
                )
            } else {
                Button(
                    onClick = onTake,
                    enabled = !taking,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 18.dp, vertical = 8.dp
                    ),
                    colors = ButtonDefaults.buttonColors(containerColor = Brand)
                ) {
                    if (taking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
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
