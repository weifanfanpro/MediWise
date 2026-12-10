package com.mediwise.ui.screen.medicine

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.model.Reminder
import com.mediwise.data.model.UserMedicineDetail
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.PillTag
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.components.SuggestedSlotsPicker
import com.mediwise.ui.components.parseSuggestedSlots
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.Success
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

private val USAGE_LABELS = mapOf(
    "oral" to "口服",
    "topical" to "外用",
    "eye" to "滴眼",
    "nose" to "滴鼻",
    "inhalation" to "吸入",
    "injection" to "注射",
    "other" to "其他"
)

private val USAGE_OPTIONS = USAGE_LABELS.toList()

private val MEAL_OPTIONS = listOf(
    "none" to "不限",
    "before" to "餐前",
    "after" to "餐后",
    "empty" to "空腹"
)

private val FREQUENCY_QUICK = listOf(1, 2, 3, 4)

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

private fun usageLabel(method: String?): String =
    method?.let { USAGE_LABELS[it] ?: it } ?: "未填写"

/**
 * 药品详情：药档全量展示 / 编辑；提醒计划仅保留底部一个入口。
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
    LaunchedEffect(state.toast) {
        state.toast?.let {
            kotlinx.coroutines.delay(1600)
            viewModel.consumeToast()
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
            else -> {
                val medicine = state.medicine
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                ) {
                    DetailTopBar(
                        editing = state.editing,
                        onBack = {
                            if (state.editing) viewModel.cancelEdit() else onBack()
                        },
                        onEdit = viewModel::startEdit,
                        onCancel = viewModel::cancelEdit
                    )

                    Spacer(Modifier.height(8.dp))

                    if (medicine != null && !state.editing) {
                        MedicineHeroCard(medicine)
                        Spacer(Modifier.height(14.dp))
                        MedicineArchiveSection(medicine)
                    }

                    if (state.editing) {
                        MedicineEditForm(
                            draft = state.draft,
                            viewModel = viewModel,
                            saving = state.saving,
                            error = state.error
                        )
                    } else {
                        Spacer(Modifier.height(18.dp))
                        SectionTitle(text = "提醒计划")
                        Spacer(Modifier.height(8.dp))

                        if (state.reminders.isEmpty()) {
                            AppCard {
                                EmptyState(
                                    text = "还未设置提醒",
                                    hint = "设置后会按时提醒你服药",
                                    icon = Icons.Outlined.AlarmOff
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                state.reminders.forEach { reminder ->
                                    ReminderTimelineCard(reminder)
                                }
                            }
                        }

                        Spacer(Modifier.height(20.dp))

                        // 唯一提醒入口
                        Button(
                            onClick = onEditReminder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .semantics {
                                    contentDescription =
                                        if (state.reminders.isEmpty()) "设置提醒" else "修改提醒"
                                },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Brand,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Alarm,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (state.reminders.isEmpty()) "设置提醒" else "修改提醒",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = viewModel::delete,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .semantics { contentDescription = "删除该药品" },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Danger.copy(alpha = 0.35f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Danger)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("删除该药品", style = MaterialTheme.typography.labelLarge)
                        }

                        state.error?.let { err ->
                            Spacer(Modifier.height(10.dp))
                            Text(err, style = MaterialTheme.typography.bodySmall, color = Danger)
                        }
                    }

                    Spacer(Modifier.height(32.dp))
                }
            }
        }

        state.toast?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 36.dp)
                    .background(TextPrimary.copy(alpha = 0.9f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

@Composable
private fun DetailTopBar(
    editing: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onCancel: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.semantics {
                contentDescription = if (editing) "取消编辑" else "返回"
            }
        ) {
            Icon(
                imageVector = if (editing) Icons.Filled.Close else Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = TextPrimary
            )
        }
        Text(
            text = if (editing) "编辑药档" else "药品详情",
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        if (!editing) {
            IconButton(
                onClick = onEdit,
                modifier = Modifier.semantics { contentDescription = "编辑药档" }
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = null,
                    tint = Brand
                )
            }
        } else {
            Text(
                text = "取消",
                style = MaterialTheme.typography.labelLarge,
                color = TextTertiary,
                modifier = Modifier
                    .clickable(onClick = onCancel)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            )
        }
    }
}

/** 渐变英雄卡。 */
@Composable
private fun MedicineHeroCard(medicine: UserMedicineDetail) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Brand, BrandLight)))
            .padding(20.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Medication,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = medicine.name,
                        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = medicine.dosageSummary?.takeIf { it.isNotBlank() }
                            ?: medicine.doseText?.takeIf { it.isNotBlank() }
                            ?: medicine.rule?.takeIf { it.isNotBlank() }
                            ?: "未设置用法用量",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroChip(usageLabel(medicine.usageMethod))
                HeroChip(mealLabel(medicine.mealTiming))
                medicine.dailyFrequency?.let { HeroChip("每日 ${it} 次") }
            }

            if (medicine.isQuantifiable == true) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.18f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Inventory2,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "剩余 ${medicine.totalAmountText ?: "未知"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroChip(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.2f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

/** 药档只读区块：对齐 medicines 业务字段。 */
@Composable
private fun MedicineArchiveSection(medicine: UserMedicineDetail) {
    SectionTitle(text = "药档信息")
    Spacer(Modifier.height(8.dp))
    AppCard {
        ArchiveGroup(icon = Icons.Filled.HealthAndSafety, title = "适应与用法") {
            InfoRow("适应症", medicine.indication)
            InfoRow("用法用量摘要", medicine.dosageSummary)
            InfoRow("单次用量", medicine.doseText)
            InfoRow("给药方式", usageLabel(medicine.usageMethod).takeIf {
                medicine.usageMethod != null
            })
            InfoRow(
                "每日次数",
                medicine.dailyFrequency?.let { "$it 次" }
            )
            InfoRow("餐时", mealLabel(medicine.mealTiming).takeIf {
                !medicine.mealTiming.isNullOrBlank()
            } ?: mealLabel(null))
            InfoRow(
                "建议时段",
                parseSuggestedSlots(medicine.suggestedSlots)
                    .joinToString("、") { it.label }
                    .ifBlank { null }
            )
        }

        Spacer(Modifier.height(8.dp))
        ThinRule()
        Spacer(Modifier.height(12.dp))

        ArchiveGroup(icon = Icons.Filled.Inventory2, title = "余量") {
            InfoRow(
                "余量监控",
                if (medicine.isQuantifiable == true) {
                    medicine.totalAmountText?.takeIf { it.isNotBlank() } ?: "已开启，余量未知"
                } else {
                    "未开启"
                }
            )
        }

        Spacer(Modifier.height(8.dp))
        ThinRule()
        Spacer(Modifier.height(12.dp))

        ArchiveGroup(icon = Icons.Filled.WarningAmber, title = "安全信息") {
            InfoRow("注意事项", medicine.warnings, emphasize = true)
            InfoRow("禁忌", medicine.contraindications, emphasize = true)
        }

        Spacer(Modifier.height(8.dp))
        ThinRule()
        Spacer(Modifier.height(12.dp))

        // rule 在 user_medicines，不属于 medicines 公共档案
        ArchiveGroup(icon = Icons.Filled.AccessTime, title = "药箱备注") {
            InfoRow("个人备注", medicine.rule)
        }
    }
}

@Composable
private fun ArchiveGroup(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(BrandTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Brand, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold
        )
    }
    Spacer(Modifier.height(10.dp))
    content()
}

@Composable
private fun InfoRow(
    label: String,
    value: String?,
    emphasize: Boolean = false
) {
    val display = value?.takeIf { it.isNotBlank() } ?: "未填写"
    val empty = value.isNullOrBlank()
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        Spacer(Modifier.height(2.dp))
        Text(
            text = display,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                empty -> TextTertiary
                emphasize -> Danger
                else -> TextPrimary
            },
            fontWeight = if (empty) FontWeight.Normal else FontWeight.Medium
        )
    }
}

@Composable
private fun ThinRule() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(BrandTint)
    )
}

/** 编辑表单：与手动录入字段一致。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicineEditForm(
    draft: MedicineEditDraft,
    viewModel: MedicineDetailViewModel,
    saving: Boolean,
    error: String?
) {
    SectionTitle(text = "基本信息")
    Spacer(Modifier.height(8.dp))
    AppCard {
        EditField(draft.name, viewModel::onDraftName, "药品名称 *", "例如：阿莫西林胶囊", singleLine = true)
        Spacer(Modifier.height(12.dp))
        EditField(draft.indication, viewModel::onDraftIndication, "适应症", "选填", minLines = 2)
    }

    Spacer(Modifier.height(16.dp))
    SectionTitle(text = "用法用量")
    Spacer(Modifier.height(8.dp))
    AppCard {
        EditField(draft.dosageSummary, viewModel::onDraftDosageSummary, "用法用量摘要", "选填", minLines = 2)
        Spacer(Modifier.height(12.dp))
        EditField(draft.doseText, viewModel::onDraftDoseText, "单次用量", "例如：每次 1 粒", singleLine = true)

        Spacer(Modifier.height(14.dp))
        Text("给药方式", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            USAGE_OPTIONS.forEach { (value, label) ->
                DetailChoiceChip(
                    label = label,
                    selected = draft.usageMethod == value,
                    onClick = { viewModel.onDraftUsageMethod(value) }
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("每日次数", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            FREQUENCY_QUICK.forEach { n ->
                DetailChoiceChip(
                    label = "${n}次",
                    selected = draft.dailyFrequencyText == n.toString(),
                    onClick = { viewModel.onDraftDailyFrequencySelect(n) },
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
            OutlinedTextField(
                value = draft.dailyFrequencyText,
                onValueChange = viewModel::onDraftDailyFrequencyText,
                label = { Text("自定义") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = detailFieldColors(),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(14.dp))
        Text("餐时", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MEAL_OPTIONS.forEach { (value, label) ->
                val selected = draft.mealTiming == value
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Brand else BrandTint)
                        .clickable { viewModel.onDraftMealTiming(value) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) Color.White else TextSecondary,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        SuggestedSlotsPicker(
            ranges = draft.suggestedSlotRanges,
            onChange = viewModel::onDraftSuggestedSlotsChange
        )
    }

    Spacer(Modifier.height(16.dp))
    SectionTitle(text = "余量管理")
    Spacer(Modifier.height(8.dp))
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("记录余量", style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Medium)
                Text("开启后打卡可自动扣减", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            }
            Switch(
                checked = draft.isQuantifiable,
                onCheckedChange = viewModel::onDraftQuantifiable,
                colors = SwitchDefaults.colors(checkedTrackColor = Brand)
            )
        }
        if (draft.isQuantifiable) {
            Spacer(Modifier.height(12.dp))
            EditField(
                draft.totalAmountText,
                viewModel::onDraftTotalAmount,
                "剩余数量",
                "例如：24粒",
                singleLine = true
            )
        }
    }

    Spacer(Modifier.height(16.dp))
    SectionTitle(text = "安全信息")
    Spacer(Modifier.height(8.dp))
    AppCard {
        EditField(draft.warnings, viewModel::onDraftWarnings, "注意事项", "选填", minLines = 2)
        Spacer(Modifier.height(12.dp))
        EditField(
            draft.contraindications,
            viewModel::onDraftContraindications,
            "禁忌",
            "选填",
            minLines = 2
        )
    }

    Spacer(Modifier.height(16.dp))
    SectionTitle(text = "药箱备注")
    Spacer(Modifier.height(8.dp))
    AppCard {
        EditField(
            draft.rule,
            viewModel::onDraftRule,
            "个人备注（仅本药箱）",
            "例如：饭后温水送服",
            minLines = 2
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "备注仅对本药箱生效，不会写入药品公共档案。",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )
    }

    error?.let {
        Spacer(Modifier.height(10.dp))
        Text(it, style = MaterialTheme.typography.bodySmall, color = Danger)
    }

    Spacer(Modifier.height(20.dp))
    Button(
        onClick = viewModel::save,
        enabled = draft.canSave && !saving,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .semantics { contentDescription = "保存药档" },
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Brand,
            contentColor = Color.White,
            disabledContainerColor = Brand.copy(alpha = 0.35f)
        )
    ) {
        Text(
            text = if (saving) "保存中…" else "保存药档",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun EditField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    singleLine: Boolean = false,
    minLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        colors = detailFieldColors(),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun detailFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Brand,
    unfocusedBorderColor = AppBorder,
    focusedLabelColor = Brand,
    cursorColor = Brand
)

@Composable
private fun DetailChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Brand else Color.Transparent)
            .border(1.dp, if (selected) Brand else AppBorder, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else TextSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

/** 单条提醒时间线卡片（只读展示）。 */
@Composable
private fun ReminderTimelineCard(reminder: Reminder) {
    val notifyOn = reminder.notifyWechat == true
    AppCard(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(BrandTint)
                    .border(1.dp, Brand.copy(alpha = 0.12f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = reminder.time ?: "--:--",
                    style = MaterialTheme.typography.titleMedium,
                    color = Brand,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PillTag(text = repeatLabel(reminder.repeatMode), color = Brand)
                    PillTag(text = mealLabel(reminder.mealTiming), color = TextSecondary)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Restaurant,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = buildString {
                            append(reminder.doseValue ?: "1")
                            append(reminder.doseUnit.orEmpty())
                            reminder.doseText?.takeIf { it.isNotBlank() }?.let {
                                append(" · ")
                                append(it)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (notifyOn) Success.copy(alpha = 0.12f) else TextTertiary.copy(alpha = 0.12f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (notifyOn) {
                        Icons.Filled.NotificationsActive
                    } else {
                        Icons.Filled.NotificationsOff
                    },
                    contentDescription = if (notifyOn) "通知已开启" else "通知已关闭",
                    tint = if (notifyOn) Success else TextTertiary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
