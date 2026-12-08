package com.mediwise.ui.screen.points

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
import com.mediwise.data.model.PointsLog
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.theme.AccentGradient
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.Success
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextTertiary
import java.util.Locale

/** 积分原因的中文映射。 */
private fun reasonLabel(reason: String?): String = when (reason) {
    "takeMedicine" -> "服药打卡"
    "newUser" -> "新人奖励"
    "order" -> "兑换商品"
    "signIn" -> "每日签到"
    else -> reason ?: "积分变动"
}

/** ISO 时间转成可读格式，失败则原样返回。 */
private fun formatTime(raw: String?): String {
    if (raw.isNullOrEmpty()) return ""
    return try {
        val normalized = raw.replace('T', ' ')
        if (normalized.length >= 16) normalized.substring(0, 16) else normalized
    } catch (_: Exception) {
        String.format(Locale.CHINA, "%s", raw)
    }
}

/**
 * 积分中心：余额与流水明细。对应小程序 pages/points-mall 的积分展示部分。
 * 商品浏览与兑换见 [com.mediwise.ui.screen.mall.MallScreen]。
 */
@Composable
fun PointsScreen(
    viewModel: PointsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            state.loading -> LoadingBox()
            state.error != null && state.wallet == null ->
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
                        title = "我的积分",
                        subtitle = "服药打卡即可累积",
                        trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
                    )
                }

                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AccentGradient, RoundedCornerShape(20.dp))
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "可用积分",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = (state.wallet?.pointsBalance ?: 0).toString(),
                                style = MaterialTheme.typography.headlineLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "每次服药打卡 +1 积分",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                item { SectionTitle(text = "积分明细") }

                if (state.logs.isEmpty()) {
                    item {
                        AppCard { EmptyState(text = "还没有积分记录") }
                    }
                } else {
                    items(state.logs) { log ->
                        PointsLogRow(log)
                    }
                }

                item {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "到「积分商城」可用积分兑换商品。",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun PointsLogRow(log: PointsLog) {
    val positive = log.pointsDelta >= 0
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(
                        (if (positive) Success else Danger).copy(alpha = 0.12f),
                        RoundedCornerShape(11.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (positive) "＋" else "－",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (positive) Success else Danger,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = reasonLabel(log.reason),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = formatTime(log.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            }
            Text(
                text = "${if (positive) "+" else ""}${log.pointsDelta}",
                style = MaterialTheme.typography.titleMedium,
                color = if (positive) Success else Danger,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
