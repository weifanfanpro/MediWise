package com.mediwise.ui.screen.reminder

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

/**
 * 提醒设置。对应小程序 pages/reminder-setting（小程序侧最复杂页面，928 行）。
 *
 * 已迁移核心能力：每日多次时间点、餐时、重复模式、剂量。
 * 未迁移：微信订阅消息推送（Android 将改为本地通知，属下一阶段）。
 */
@Composable
fun ReminderSettingScreen(
    viewModel: ReminderSettingViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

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
                    title = "提醒设置",
                    subtitle = state.medicine?.name ?: "用药提醒",
                    trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
                )

                SectionTitle(text = "每日提醒时间")
                Spacer(Modifier.height(8.dp))
                AppCard {
                    state.times.forEachIndexed { index, time ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = time,
                                onValueChange = { viewModel.updateTime(index, it) },
                                label = { Text("第 ${index + 1} 次") },
                                placeholder = { Text("08:00") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = { viewModel.removeTimeSlot(index) },
                                enabled = state.times.size > 1
                            ) {
                                Text("删除", color = if (state.times.size > 1) Danger else TextTertiary)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    TextButton(onClick = viewModel::addTimeSlot) {
                        Text("＋ 添加时间", color = Brand)
                    }
                }

                Spacer(Modifier.height(16.dp))
                SectionTitle(text = "剂量")
                Spacer(Modifier.height(8.dp))
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = state.doseValue,
                            onValueChange = viewModel::setDoseValue,
                            label = { Text("每次") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(10.dp))
                        OutlinedTextField(
                            value = state.doseUnit,
                            onValueChange = viewModel::setDoseUnit,
                            label = { Text("单位") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                SectionTitle(text = "服药时机")
                Spacer(Modifier.height(8.dp))
                AppCard {
                    SelectionRow(
                        options = listOf("none" to "不限", "before" to "餐前", "after" to "餐后", "empty" to "空腹"),
                        selected = state.mealTiming,
                        onSelect = viewModel::setMealTiming
                    )
                }

                Spacer(Modifier.height(16.dp))
                SectionTitle(text = "重复方式")
                Spacer(Modifier.height(8.dp))
                AppCard {
                    SelectionRow(
                        options = listOf(
                            "everyday" to "每天",
                            "weekday" to "工作日",
                            "custom" to "自定义"
                        ),
                        selected = state.repeatMode,
                        onSelect = viewModel::setRepeatMode
                    )
                }

                state.error?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = Danger)
                }

                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = viewModel::save,
                    enabled = !state.saving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Brand, contentColor = Color.White)
                ) {
                    Text(
                        text = if (state.saving) "保存中…" else "保存提醒",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "当前提醒：${state.reminders.size} 条。保存将覆盖该药品的原有提醒。",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )

                Spacer(Modifier.height(32.dp))
            }
        }

        state.toast?.let { msg ->
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(1600)
                viewModel.consumeToast()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 32.dp)
                    .background(TextPrimary.copy(alpha = 0.9f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

@Composable
private fun SelectionRow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(
                        if (isSelected) Brand else BrandTint,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelect(value) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) Color.White else TextSecondary,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}
