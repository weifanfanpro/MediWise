package com.mediwise.ui.screen.medicine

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.mediwise.data.model.Reminder
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.PillTag
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.theme.AccentGradient
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.Success
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

/** 重复模式的中文标签。 */
private fun repeatLabel(mode: String?): String = when (mode) {
    "everyday" -> "每天"
    "weekday" -> "工作日"
    "custom" -> "自定义"
    else -> "每天"
}

private fun mealLabel(timing: String?): String = when (timing) {
    "before" -> "餐前"
    "after" -> "餐后"
    "empty" -> "空腹"
    else -> "不限"
}

/**
 * 药品详情。对应小程序 pages/drug-detail。
 */
@Composable
fun MedicineDetailScreen(
    viewModel: MedicineDetailViewModel,
    onBack: () -> Unit,
    onEditReminder: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }
    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            state.loading -> LoadingBox()
            state.error != null && state.medicine == null ->
                ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                AppHeader(
                    title = "药品详情",
                    trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
                )

                // 药品概要
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AccentGradient, RoundedCornerShape(20.dp))
                        .padding(20.dp)
                ) {
                    Column {
                        Text(
                            text = state.medicine?.name ?: "",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = state.medicine?.rule ?: state.medicine?.doseText ?: "未设置用法用量",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        if (state.medicine?.isQuantifiable == true) {
                            Spacer(Modifier.height(10.dp))
                            PillTag(
                                text = "剩余 ${state.medicine?.totalAmountText ?: "未知"}",
                                color = Color.White,
                                background = Color.White.copy(alpha = 0.22f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                SectionTitle(
                    text = "提醒时间",
                    action = "编辑",
                    onActionClick = onEditReminder
                )
                Spacer(Modifier.height(8.dp))

                AppCard {
                    if (state.reminders.isEmpty()) {
                        EmptyState(
                            text = "还未设置提醒",
                            hint = "点击右上角「编辑」添加服药提醒"
                        )
                    } else {
                        state.reminders.forEachIndexed { index, reminder ->
                            ReminderRow(reminder)
                            if (index != state.reminders.lastIndex) {
                                ThinDivider(Modifier.padding(vertical = 8.dp))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = onEditReminder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Brand, contentColor = Color.White)
                ) {
                    Text(
                        text = if (state.reminders.isEmpty()) "设置提醒" else "修改提醒",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Spacer(Modifier.height(10.dp))

                TextButton(
                    onClick = viewModel::delete,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("删除该药品", color = Danger, style = MaterialTheme.typography.labelMedium)
                }

                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun ReminderRow(reminder: Reminder) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(Brand.copy(alpha = 0.10f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = reminder.time ?: "--:--",
                style = MaterialTheme.typography.labelSmall,
                color = Brand,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${reminder.doseValue ?: "1"}${reminder.doseUnit ?: ""} · ${mealLabel(reminder.mealTiming)}",
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = repeatLabel(reminder.repeatMode),
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
        PillTag(
            text = if (reminder.notifyWechat == true) "已开启" else "已关闭",
            color = if (reminder.notifyWechat == true) Success else TextSecondary
        )
    }
}
