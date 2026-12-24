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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.MedicineRecipientSelector
import com.mediwise.ui.components.PageAtmosphere
import com.mediwise.ui.components.SuggestedSlotsPicker
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

/** 给药方式选项：value → 展示文案 */
private val USAGE_OPTIONS = listOf(
    "oral" to "口服",
    "topical" to "外用",
    "eye" to "滴眼",
    "nose" to "滴鼻",
    "inhalation" to "吸入",
    "injection" to "注射",
    "other" to "其他"
)

/** 餐时选项 */
private val MEAL_OPTIONS = listOf(
    "none" to "不限",
    "before" to "餐前",
    "after" to "餐后",
    "empty" to "空腹"
)

/** 常用每日次数快捷项 */
private val FREQUENCY_QUICK = listOf(1, 2, 3, 4)

/**
 * 手动录入药品：对齐 medicines 全业务字段，仅名称必填，其余选填但均可填写。
 */
@Composable
fun AddMedicineScreen(
    viewModel: AddMedicineViewModel,
    onBack: () -> Unit,
    onSaved: (id: Long, targetUserId: String?, targetLabel: String?) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recipientLabel = state.recipients.firstOrNull { it.userId == state.selectedRecipientId }?.label

    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }
    LaunchedEffect(state.savedId) {
        state.savedId?.let { id ->
            val label = state.recipients.firstOrNull { it.userId == state.savedTargetUserId }?.label
            onSaved(id, state.savedTargetUserId, label)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        PageAtmosphere()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                AppHeader(
                    title = "手动录入",
                    subtitle = "名称必填，其余可以后补",
                    trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                MedicineRecipientSelector(
                    recipients = state.recipients,
                    selectedUserId = state.selectedRecipientId,
                    onSelect = viewModel::onRecipientSelect
                )
                Spacer(Modifier.height(20.dp))

                SectionLabel("基本信息")
                FormField(
                    value = state.name,
                    onValueChange = viewModel::onNameChange,
                    label = "药品名称 *",
                    placeholder = "例如：阿莫西林胶囊",
                    singleLine = true,
                    imeAction = ImeAction.Next
                )
                Spacer(Modifier.height(12.dp))
                FormField(
                    value = state.indication,
                    onValueChange = viewModel::onIndicationChange,
                    label = "适应症（选填）",
                    placeholder = "例如：用于敏感菌所致的感染",
                    minLines = 2,
                    imeAction = ImeAction.Next
                )

                Spacer(Modifier.height(20.dp))
                ThinDivider()
                Spacer(Modifier.height(16.dp))

                SectionLabel("用法用量")
                FormField(
                    value = state.dosageSummary,
                    onValueChange = viewModel::onDosageSummaryChange,
                    label = "用法用量摘要（选填）",
                    placeholder = "例如：口服，一次 0.5g，一日 3 次",
                    minLines = 2,
                    imeAction = ImeAction.Next
                )
                Spacer(Modifier.height(12.dp))
                FormField(
                    value = state.doseText,
                    onValueChange = viewModel::onDoseTextChange,
                    label = "单次用量（选填）",
                    placeholder = "例如：每次 1 粒",
                    singleLine = true,
                    imeAction = ImeAction.Next
                )

                Spacer(Modifier.height(14.dp))
                FieldHint(text = "给药方式（选填）")
                Spacer(Modifier.height(8.dp))
                ChipFlow(
                    options = USAGE_OPTIONS,
                    selected = state.usageMethod,
                    onSelect = viewModel::onUsageMethodChange
                )

                Spacer(Modifier.height(14.dp))
                FieldHint(text = "每日次数（选填）")
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FREQUENCY_QUICK.forEach { n ->
                        val selected = state.dailyFrequencyText == n.toString()
                        ChoiceChip(
                            label = "${n}次",
                            selected = selected,
                            onClick = { viewModel.onDailyFrequencySelect(n) },
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    OutlinedTextField(
                        value = state.dailyFrequencyText,
                        onValueChange = viewModel::onDailyFrequencyTextChange,
                        label = { Text("自定义") },
                        placeholder = { Text("1-24") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next
                        ),
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(14.dp))
                FieldHint(text = "餐时（选填）")
                Spacer(Modifier.height(8.dp))
                MealTimingRow(
                    selected = state.mealTiming,
                    onSelect = viewModel::onMealTimingChange
                )

                Spacer(Modifier.height(14.dp))
                SuggestedSlotsPicker(
                    ranges = state.suggestedSlotRanges,
                    onChange = viewModel::onSuggestedSlotsChange
                )

                Spacer(Modifier.height(20.dp))
                ThinDivider()
                Spacer(Modifier.height(16.dp))

                SectionLabel("余量管理")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "记录余量",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "开启后打卡可自动扣减",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                    }
                    Switch(
                        checked = state.isQuantifiable,
                        onCheckedChange = viewModel::onQuantifiableChange,
                        colors = SwitchDefaults.colors(checkedTrackColor = Brand)
                    )
                }
                if (state.isQuantifiable) {
                    Spacer(Modifier.height(12.dp))
                    FormField(
                        value = state.totalAmountText,
                        onValueChange = viewModel::onTotalAmountChange,
                        label = "剩余数量（选填）",
                        placeholder = "例如：24粒",
                        singleLine = true,
                        imeAction = ImeAction.Next
                    )
                }

                Spacer(Modifier.height(20.dp))
                ThinDivider()
                Spacer(Modifier.height(16.dp))

                SectionLabel("安全信息")
                FormField(
                    value = state.warnings,
                    onValueChange = viewModel::onWarningsChange,
                    label = "注意事项（选填）",
                    placeholder = "例如：肾功能不全者慎用",
                    minLines = 2,
                    imeAction = ImeAction.Next
                )
                Spacer(Modifier.height(12.dp))
                FormField(
                    value = state.contraindications,
                    onValueChange = viewModel::onContraindicationsChange,
                    label = "禁忌（选填）",
                    placeholder = "例如：对本品过敏者禁用",
                    minLines = 2,
                    imeAction = ImeAction.Next
                )

                Spacer(Modifier.height(20.dp))
                ThinDivider()
                Spacer(Modifier.height(16.dp))

                // 药箱备注存 user_medicines.rule，不写进药品公共档案
                SectionLabel("药箱备注")
                FormField(
                    value = state.rule,
                    onValueChange = viewModel::onRuleChange,
                    label = "个人备注（选填）",
                    placeholder = "例如：饭后温水送服，漏服勿加倍",
                    minLines = 2,
                    imeAction = ImeAction.Done
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "备注保存在「我的药箱」，不会写入药品公共档案。",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )

                state.error?.let { err ->
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = Danger
                    )
                }

                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = viewModel::save,
                    enabled = state.canSave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .semantics { contentDescription = "保存药品" },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Brand,
                        contentColor = Color.White,
                        disabledContainerColor = Brand.copy(alpha = 0.35f)
                    )
                ) {
                    Text(
                        text = when {
                            state.saving -> "保存中…"
                            state.selectedRecipientId != null && recipientLabel != null ->
                                "保存到${recipientLabel}的药箱"
                            else -> "保存到药箱"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (state.selectedRecipientId != null && recipientLabel != null) {
                        "药品将直接加入「${recipientLabel}」的药箱，不会出现在你自己的药箱中。"
                    } else {
                        "带 * 为必填；其余均可选填，保存后会同步建立药品档案。"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = TextTertiary
    )
    Spacer(Modifier.height(10.dp))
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
private fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    singleLine: Boolean = false,
    minLines: Int = 1,
    imeAction: ImeAction = ImeAction.Next
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Brand,
    unfocusedBorderColor = AppBorder,
    focusedLabelColor = Brand,
    cursorColor = Brand,
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White
)

/** 餐时四选一横排。 */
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
                    .padding(vertical = 10.dp)
                    .semantics { contentDescription = "餐时$label" },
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

/** 给药方式等可选 Chip 流式布局。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipFlow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            ChoiceChip(
                label = label,
                selected = value == selected,
                onClick = { onSelect(value) }
            )
        }
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) BrandTint else Color.White)
            .border(
                width = 1.dp,
                color = if (selected) Brand else AppBorder,
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics { contentDescription = label },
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
