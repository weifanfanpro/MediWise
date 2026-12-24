package com.mediwise.ui.screen.medicine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.model.Reminder
import com.mediwise.data.model.UserMedicineDetail
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.FamilyScopeBanner
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.PageAtmosphere
import com.mediwise.ui.components.SuggestedSlotsPicker
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.components.parseSuggestedSlots
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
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
    onEditReminder: () -> Unit,
    scopeLabel: String? = null,
    scopeAvatarUrl: String? = null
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
        PageAtmosphere()
        when {
            state.loading -> LoadingBox()
            state.error != null && state.medicine == null ->
                ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
            else -> {
                val medicine = state.medicine
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .navigationBarsPadding()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        AppHeader(
                            title = if (state.editing) "编辑药档" else "药品详情",
                            subtitle = when {
                                state.editing -> "名称必填，其余可以后补"
                                state.readOnly -> "家人药箱中的药品"
                                else -> "药箱中的用法与提醒"
                            },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!state.readOnly && !state.editing) {
                                        TextButton(onClick = viewModel::startEdit) {
                                            Text("编辑", color = Brand)
                                        }
                                    } else {
                                        TextButton(onClick = viewModel::cancelEdit) {
                                            Text("取消", color = TextTertiary)
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            if (state.editing) viewModel.cancelEdit() else onBack()
                                        }
                                    ) {
                                        Text("返回", color = TextTertiary)
                                    }
                                }
                            }
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                    ) {
                        if (medicine != null && !state.editing) {
                            if (state.readOnly) {
                                FamilyScopeBanner(
                                    ownerLabel = scopeLabel?.takeIf { it.isNotBlank() } ?: "家人",
                                    ownerAvatarUrl = scopeAvatarUrl,
                                    hint = "仅查看药品详情与提醒计划，不会修改对方数据"
                                )
                                Spacer(Modifier.height(16.dp))
                            }
                            MedicineOverview(medicine)
                            Spacer(Modifier.height(20.dp))
                            MedicineArchiveSection(medicine)
                            Spacer(Modifier.height(20.dp))
                            ThinDivider()
                            Spacer(Modifier.height(16.dp))
                            ReminderSection(
                                reminders = state.reminders,
                                readOnly = state.readOnly,
                                onEditReminder = onEditReminder
                            )

                            if (!state.readOnly) {
                                Spacer(Modifier.height(8.dp))
                                TextButton(
                                    onClick = viewModel::delete,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .semantics { contentDescription = "删除该药品" }
                                ) {
                                    Text("删除该药品", color = Danger)
                                }
                            }

                            state.error?.let { err ->
                                Spacer(Modifier.height(8.dp))
                                Text(err, style = MaterialTheme.typography.bodySmall, color = Danger)
                            }
                        }

                        if (state.editing) {
                            MedicineEditForm(
                                draft = state.draft,
                                viewModel = viewModel,
                                saving = state.saving,
                                error = state.error
                            )
                        }

                        Spacer(Modifier.height(32.dp))
                    }
                }
            }
        }

        state.toast?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 36.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TextPrimary.copy(alpha = 0.92f))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

/** 药名与用法核对：详情页最先看到的信息。 */
@Composable
private fun MedicineOverview(medicine: UserMedicineDetail) {
    Text(
        text = medicine.name,
        style = MaterialTheme.typography.headlineLarge,
        color = TextPrimary,
        fontWeight = FontWeight.Bold
    )

    Spacer(Modifier.height(18.dp))
    SectionLabel("用法核对")
    val facts = buildList {
        add("用法" to usageLabel(medicine.usageMethod))
        add("每次用量" to (medicine.doseText?.takeIf { it.isNotBlank() } ?: "未填写"))
        add("每日次数" to (medicine.dailyFrequency?.let { "${it}次" } ?: "未填写"))
        add("餐时" to mealLabel(medicine.mealTiming))
        if (medicine.isQuantifiable == true) {
            add("剩余" to (medicine.totalAmountText?.takeIf { it.isNotBlank() } ?: "未知"))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        facts.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth()) {
                pair.forEach { (label, value) ->
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = value,
                            style = MaterialTheme.typography.titleLarge,
                            color = if (value == "未填写" || value == "未知") TextTertiary else TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** 药档只读区块：对齐 medicines 业务字段。 */
@Composable
private fun MedicineArchiveSection(medicine: UserMedicineDetail) {
    val indication = medicine.indication?.trim().orEmpty()
    if (indication.isNotEmpty()) {
        SectionLabel("适应症")
        Text(
            text = indication,
            style = MaterialTheme.typography.bodyLarge,
            color = TextPrimary
        )
        Spacer(Modifier.height(18.dp))
    }

    val warnings = medicine.warnings?.trim().orEmpty()
    val contraindications = medicine.contraindications?.trim().orEmpty()
    SectionLabel("安全提示")
    if (warnings.isEmpty() && contraindications.isEmpty()) {
        Text(
            text = "未填写注意事项和禁忌",
            style = MaterialTheme.typography.bodyMedium,
            color = TextTertiary
        )
    } else {
        if (warnings.isNotEmpty()) {
            SafetyBlock("注意事项", warnings)
        }
        if (warnings.isNotEmpty() && contraindications.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
        }
        if (contraindications.isNotEmpty()) {
            SafetyBlock("禁忌", contraindications)
        }
    }

    val extraRows = buildList {
        medicine.dosageSummary?.trim()?.takeIf { it.isNotEmpty() }?.let { add("用法用量摘要" to it) }
        parseSuggestedSlots(medicine.suggestedSlots)
            .joinToString("、") { it.label }
            .takeIf { it.isNotEmpty() }
            ?.let { add("建议时段" to it) }
        add(
            "余量监控" to if (medicine.isQuantifiable == true) {
                medicine.totalAmountText?.takeIf { it.isNotBlank() } ?: "已开启，余量未知"
            } else {
                "未开启"
            }
        )
        // rule 在 user_medicines，不属于 medicines 公共档案
        medicine.rule?.trim()?.takeIf { it.isNotEmpty() }?.let { add("药箱备注" to it) }
    }
    if (extraRows.isNotEmpty()) {
        Spacer(Modifier.height(18.dp))
        SectionLabel("其他信息")
        extraRows.forEachIndexed { index, (label, value) ->
            if (index > 0) ThinDivider()
            InfoRow(label, value)
        }
    }
}

@Composable
private fun ReminderSection(
    reminders: List<Reminder>,
    readOnly: Boolean,
    onEditReminder: () -> Unit
) {
    SectionLabel("提醒计划")
    if (reminders.isEmpty()) {
        Text(
            text = "还未设置提醒，设置后会按时提醒服药",
            style = MaterialTheme.typography.bodyMedium,
            color = TextTertiary
        )
    } else {
        reminders.forEachIndexed { index, reminder ->
            if (index > 0) ThinDivider()
            ReminderRow(reminder)
        }
    }

    if (readOnly) return

    Spacer(Modifier.height(16.dp))
    Button(
        onClick = onEditReminder,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .semantics {
                contentDescription = if (reminders.isEmpty()) "设置提醒" else "修改提醒"
            },
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Brand,
            contentColor = Color.White
        )
    ) {
        Text(
            text = if (reminders.isEmpty()) "设置提醒" else "修改提醒",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ReminderRow(reminder: Reminder) {
    val notifyOn = reminder.notifyWechat == true
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = reminder.time ?: "--:--",
            style = MaterialTheme.typography.titleLarge,
            color = Brand,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(72.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = buildString {
                    append(repeatLabel(reminder.repeatMode))
                    append(" · ")
                    append(mealLabel(reminder.mealTiming))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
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
        Text(
            text = if (notifyOn) "通知开" else "通知关",
            style = MaterialTheme.typography.labelSmall,
            color = if (notifyOn) Success else TextTertiary
        )
    }
}

@Composable
private fun SafetyBlock(label: String, value: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = Danger
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = value,
        style = MaterialTheme.typography.bodyLarge,
        color = Danger
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = TextTertiary
    )
    Spacer(Modifier.height(8.dp))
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
    SectionLabel("基本信息")
    EditField(draft.name, viewModel::onDraftName, "药品名称 *", "例如：阿莫西林胶囊", singleLine = true)
    Spacer(Modifier.height(12.dp))
    EditField(draft.indication, viewModel::onDraftIndication, "适应症（选填）", "选填", minLines = 2)

    Spacer(Modifier.height(20.dp))
    ThinDivider()
    Spacer(Modifier.height(16.dp))

    SectionLabel("用法用量")
    EditField(draft.dosageSummary, viewModel::onDraftDosageSummary, "用法用量摘要（选填）", "选填", minLines = 2)
    Spacer(Modifier.height(12.dp))
    EditField(draft.doseText, viewModel::onDraftDoseText, "单次用量（选填）", "例如：每次 1 粒", singleLine = true)

    Spacer(Modifier.height(14.dp))
    FieldHint("给药方式（选填）")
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
    FieldHint("每日次数（选填）")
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
    FieldHint("餐时（选填）")
    Spacer(Modifier.height(8.dp))
    MealTimingRow(
        selected = draft.mealTiming,
        onSelect = viewModel::onDraftMealTiming
    )

    Spacer(Modifier.height(14.dp))
    SuggestedSlotsPicker(
        ranges = draft.suggestedSlotRanges,
        onChange = viewModel::onDraftSuggestedSlotsChange
    )

    Spacer(Modifier.height(20.dp))
    ThinDivider()
    Spacer(Modifier.height(16.dp))

    SectionLabel("余量管理")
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
            "剩余数量（选填）",
            "例如：24粒",
            singleLine = true
        )
    }

    Spacer(Modifier.height(20.dp))
    ThinDivider()
    Spacer(Modifier.height(16.dp))

    SectionLabel("安全信息")
    EditField(draft.warnings, viewModel::onDraftWarnings, "注意事项（选填）", "选填", minLines = 2)
    Spacer(Modifier.height(12.dp))
    EditField(
        draft.contraindications,
        viewModel::onDraftContraindications,
        "禁忌（选填）",
        "选填",
        minLines = 2
    )

    Spacer(Modifier.height(20.dp))
    ThinDivider()
    Spacer(Modifier.height(16.dp))

    // 药箱备注存 user_medicines.rule，不写进药品公共档案
    SectionLabel("药箱备注")
    EditField(
        draft.rule,
        viewModel::onDraftRule,
        "个人备注（选填）",
        "例如：饭后温水送服",
        minLines = 2
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "备注保存在「我的药箱」，不会写入药品公共档案。",
        style = MaterialTheme.typography.labelSmall,
        color = TextTertiary
    )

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
private fun FieldHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = TextSecondary,
        fontWeight = FontWeight.Medium
    )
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
    cursorColor = Brand,
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White
)

@Composable
private fun MealTimingRow(
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        MEAL_OPTIONS.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) BrandTint else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) Brand else TextSecondary,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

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
            .background(if (selected) BrandTint else Color.White)
            .border(1.dp, if (selected) Brand else AppBorder, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Brand else TextSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
