package com.mediwise.ui.screen.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.theme.AccentGradient
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import com.mediwise.ui.theme.Warning

/**
 * 我的：账号信息、积分、退出登录。
 * 对应小程序 tab-panel-mine。
 */
@Composable
fun MineScreen(
    viewModel: MineViewModel,
    onLoggedOut: () -> Unit,
    onOpenMedicineList: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPoints: () -> Unit,
    onOpenMall: () -> Unit,
    onOpenAddress: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenFamily: () -> Unit,
    onOpenPharmacy: () -> Unit,
    onOpenStock: () -> Unit,
    onOpenFeedback: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        AppHeader(title = "我的")

        // 视角切换条：当前查看的是自己还是某位家人
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (state.viewingFamily) Warning.copy(alpha = 0.12f) else Brand.copy(alpha = 0.08f),
                    RoundedCornerShape(12.dp)
                )
                .clickable(onClick = viewModel::openViewDialog)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (state.viewingFamily) "👨‍👩‍👧" else "🧑",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.size(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "当前视角：${state.viewLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                if (state.viewingFamily) {
                    Text(
                        text = "正在查看家人的用药数据",
                        style = MaterialTheme.typography.labelSmall,
                        color = Warning
                    )
                }
            }
            Text(
                text = "切换 ›",
                style = MaterialTheme.typography.labelSmall,
                color = Brand
            )
        }

        Spacer(Modifier.height(12.dp))

        // 用户卡片
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(AccentGradient, RoundedCornerShape(20.dp))
                .clickable(onClick = onOpenProfile)
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .background(Color.White.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = state.nickName.take(1),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.size(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.nickName,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = state.accountId,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = state.points?.toString() ?: "--",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "积分",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        AppCard {
            MenuRow("我的药品", "管理家庭药箱", onOpenMedicineList)
            ThinDivider(Modifier.padding(vertical = 4.dp))
            MenuRow("服药记录", "查看历史打卡", onOpenHistory)
            ThinDivider(Modifier.padding(vertical = 4.dp))
            MenuRow("漏服统计", "用药依从性分析", onOpenHistory)
            ThinDivider(Modifier.padding(vertical = 4.dp))
            MenuRow("药品余量监控", "按用量估算可用天数", onOpenStock)
            ThinDivider(Modifier.padding(vertical = 4.dp))
            MenuRow("家庭关怀", "绑定家人远程查看", onOpenFamily)
            ThinDivider(Modifier.padding(vertical = 4.dp))
            MenuRow("附近药店", "查找周边药店", onOpenPharmacy)
        }

        Spacer(Modifier.height(12.dp))

        AppCard {
            MenuRow("积分商城", "兑换健康好物", onOpenMall)
            ThinDivider(Modifier.padding(vertical = 4.dp))
            MenuRow("收货地址", "管理配送地址", onOpenAddress)
            ThinDivider(Modifier.padding(vertical = 4.dp))
            MenuRow("帮助中心", "常见问题与用药提示", onOpenHelp)
            ThinDivider(Modifier.padding(vertical = 4.dp))
            MenuRow("意见反馈", "告诉我们你的建议", onOpenFeedback)
            ThinDivider(Modifier.padding(vertical = 4.dp))
            MenuRow("关于我们", "MediWise 智药助理", onOpenAbout)
        }

        Spacer(Modifier.height(20.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(14.dp))
                .clickable {
                    viewModel.logout()
                    onLoggedOut()
                }
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "退出登录",
                style = MaterialTheme.typography.labelLarge,
                color = Danger
            )
        }

        Spacer(Modifier.height(32.dp))
    }

    // 视角切换对话框
    if (state.showViewDialog) {
        ViewSwitchDialog(
            options = state.viewOptions,
            currentUserId = state.viewOptions.firstOrNull { it.label == state.viewLabel }?.userId,
            onSelect = viewModel::selectView,
            onDismiss = viewModel::dismissViewDialog
        )
    }

    // 轻提示（叠加在页面之上）
    state.toast?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(1600)
            viewModel.consumeToast()
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 100.dp)
                .background(TextPrimary.copy(alpha = 0.9f), RoundedCornerShape(20.dp))
                .padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
        }
    }
    }
}

@Composable
private fun MenuRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
        Text(
            text = "›",
            style = MaterialTheme.typography.titleLarge,
            color = TextSecondary
        )
    }
}
