package com.mediwise.ui.screen.reminder

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.notification.ReminderScheduler
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.components.TimeHmWheelDialog
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

private val WEEKDAY_LABELS = listOf(
    1 to "一",
    2 to "二",
    3 to "三",
    4 to "四",
    5 to "五",
    6 to "六",
    7 to "日"
)

/**
 * 提醒设置：时间滚轮、剂量、餐时、重复（含自定义星期），
 * 保存后写入系统闹钟并返回上一页。
 */
@Composable
fun ReminderSettingScreen(
    viewModel: ReminderSettingViewModel,
    onBack: () -> Unit,
    onSaved: () -> Unit = onBack
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editingTimeIndex by remember { mutableStateOf<Int?>(null) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 未授权时仍可保存计划，到点可能弹不出通知 */ }

    LaunchedEffect(Unit) {
        viewModel.load()
        ReminderScheduler.ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ReminderScheduler.hasNotificationPermission(context)
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }
    LaunchedEffect(state.saved) {
        if (state.saved) {
            // 稍等 toast 可读，再离开页面
            kotlinx.coroutines.delay(600)
            onSaved()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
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

                AlarmHintCard(
                    canExact = ReminderScheduler.canScheduleExact(context),
                    hasNotify = ReminderScheduler.hasNotificationPermission(context),
                    onOpenExactSettings = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                            )
                        }
                    },
                    onRequestNotify = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )

                Spacer(Modifier.height(14.dp))
                SectionTitle(text = "每日提醒时间")
                Spacer(Modifier.height(8.dp))
                AppCard {
                    state.times.forEachIndexed { index, time ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, Brand.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                                    .clickable { editingTimeIndex = index }
                                    .padding(horizontal = 14.dp, vertical = 14.dp)
                                    .semantics { contentDescription = "选择第${index + 1}次提醒时间" },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.AccessTime,
                                    contentDescription = null,
                                    tint = Brand,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "第 ${index + 1} 次",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextTertiary
                                    )
                                    Text(
                                        time,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text("滚轮选择", style = MaterialTheme.typography.labelSmall, color = Brand)
                            }
                            Spacer(Modifier.width(4.dp))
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
                        options = listOf(
                            "none" to "不限",
                            "before" to "餐前",
                            "after" to "餐后",
                            "empty" to "空腹"
                        ),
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
                    if (state.repeatMode == "custom") {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "选择重复的星期",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            WEEKDAY_LABELS.forEach { (day, label) ->
                                val selected = day in state.customWeekdays
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) Brand else BrandTint)
                                        .clickable { viewModel.toggleWeekday(day) }
                                        .semantics { contentDescription = "周$label" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) Color.White else TextSecondary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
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
                        .height(50.dp)
                        .semantics { contentDescription = "保存提醒" },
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
                    text = "保存后将覆盖该药品原有提醒，并注册到系统闹钟；到点会通知你服药。",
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

    editingTimeIndex?.let { index ->
        val current = state.times.getOrNull(index) ?: "08:00"
        TimeHmWheelDialog(
            title = "选择第 ${index + 1} 次提醒时间",
            initial = current,
            minuteStep = 1,
            onDismiss = { editingTimeIndex = null },
            onConfirm = { picked ->
                viewModel.updateTime(index, picked)
                editingTimeIndex = null
            }
        )
    }
}

@Composable
private fun AlarmHintCard(
    canExact: Boolean,
    hasNotify: Boolean,
    onOpenExactSettings: () -> Unit,
    onRequestNotify: () -> Unit
) {
    if (canExact && hasNotify) return
    AppCard {
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.NotificationsActive, null, tint = Brand, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "系统闹钟提醒",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                if (!hasNotify) {
                    Text(
                        "尚未开启通知权限，到点可能无法弹出提醒。",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    TextButton(onClick = onRequestNotify) {
                        Text("开启通知", color = Brand)
                    }
                }
                if (!canExact) {
                    Text(
                        "精确闹钟未授权，提醒时间可能略有偏差。",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    TextButton(onClick = onOpenExactSettings) {
                        Text("开启精确闹钟", color = Brand)
                    }
                }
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
