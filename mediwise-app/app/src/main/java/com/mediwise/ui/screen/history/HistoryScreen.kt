package com.mediwise.ui.screen.history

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

/**
 * 服药记录与依从性统计。合并了小程序 pages/history + pages/missed-stats。
 */
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        when {
            state.loading -> LoadingBox()
            state.error != null && state.history.isEmpty() ->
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
                        title = "服药记录",
                        subtitle = "最近 ${state.days} 天",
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
                                text = "用药依从性",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                StatBlock("按时率", "${state.onTimeRate.toInt()}%")
                                StatBlock("已服", state.takenCount.toString())
                                StatBlock("漏服", state.missedCount.toString())
                            }
                        }
                    }
                }

                item {
                    SectionTitle(
                        text = "时间范围",
                        action = if (state.days == 7) "查看 30 天" else "查看 7 天",
                        onActionClick = {
                            viewModel.load(if (state.days == 7) 30 else 7)
                        }
                    )
                }

                if (state.history.isEmpty()) {
                    item {
                        AppCard {
                            EmptyState(text = "暂无服药记录", hint = "完成打卡后这里会显示历史")
                        }
                    }
                } else {
                    items(state.history) { row ->
                        HistoryRow(row)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBlock(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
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
private fun HistoryRow(row: Map<String, Any?>) {
    val date = row["date"]?.toString() ?: "--"
    val medicineName = row["medicineName"]?.toString() ?: row["name"]?.toString() ?: "用药记录"
    val taken = row.entries.any { (k, v) ->
        k.equals("taken", true) && v.toString().equals("true", true)
    }
    val status = row["status"]?.toString()
    val isTaken = taken || status == "taken"

    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        (if (isTaken) Success else Danger).copy(alpha = 0.12f),
                        RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isTaken) "✓" else "!",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isTaken) Success else Danger,
                    fontWeight = FontWeight.Bold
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
                    text = date,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            }
            PillTag(
                text = if (isTaken) "已服" else "未服",
                color = if (isTaken) Success else Danger
            )
        }
    }
}
