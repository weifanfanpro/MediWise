package com.mediwise.ui.screen.medicine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.components.SuggestedSlotsPicker
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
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
    onSaved: (Long) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }
    LaunchedEffect(state.savedId) { state.savedId?.let(onSaved) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        // 顶栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.semantics { contentDescription = "返回" }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    tint = TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "手动录入",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "全面建档，选填也可随时补全",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextTertiary
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            // 英雄提示条
            AddHeroBanner()

            Spacer(Modifier.height(18.dp))

            // ---------- 基本信息 ----------
            SectionTitle(text = "基本信息")
            Spacer(Modifier.height(8.dp))
            FormSectionCard(icon = Icons.Default.Medication, title = "药品档案") {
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
            }

            Spacer(Modifier.height(18.dp))

            // ---------- 用法用量 ----------
            SectionTitle(text = "用法用量")
            Spacer(Modifier.height(8.dp))
            FormSectionCard(icon = Icons.Default.Schedule, title = "怎么吃") {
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
            }

            Spacer(Modifier.height(18.dp))

            // ---------- 余量 ----------
            SectionTitle(text = "余量管理")
            Spacer(Modifier.height(8.dp))
            FormSectionCard(icon = Icons.Default.Inventory2, title = "药箱库存") {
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
            }

            Spacer(Modifier.height(18.dp))

            // ---------- 安全信息 ----------
            SectionTitle(text = "安全信息")
            Spacer(Modifier.height(8.dp))
            FormSectionCard(icon = Icons.Default.WarningAmber, title = "注意与禁忌") {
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
            }

            Spacer(Modifier.height(18.dp))

            // ---------- 药箱备注：存 user_medicines.rule，非 medicines 表 ----------
            SectionTitle(text = "药箱备注")
            Spacer(Modifier.height(8.dp))
            FormSectionCard(icon = Icons.Default.EditNote, title = "仅对本药箱生效") {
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
            }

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
                    text = if (state.saving) "保存中…" else "保存到药箱",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "带 * 为必填；其余均可选填，保存后会同步建立药品档案。",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(36.dp))
        }
    }
}

/** 顶部氛围条：强调「全面建档」第一印象。 */
@Composable
private fun AddHeroBanner() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Brand, BrandLight)
                )
            )
            .padding(18.dp)
    ) {
        Column {
            Text(
                text = "建立完整药档",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "名称必填；适应症、用法、餐时、注意禁忌等均可填写，越完整后续提醒越准。",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.92f)
            )
        }
    }
}

/** 分节卡片：图标圆点 + 标题 + 表单内容。 */
@Composable
private fun FormSectionCard(
    icon: ImageVector,
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(BrandTint),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Brand,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(14.dp))
        content()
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
    cursorColor = Brand
)

/** 餐时四选一横排。 */
@Composable
private fun MealTimingRow(
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MEAL_OPTIONS.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) Brand else BrandTint)
                    .clickable { onSelect(value) }
                    .padding(vertical = 10.dp)
                    .semantics { contentDescription = "餐时$label" },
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
            .background(if (selected) Brand else Color.Transparent)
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
            color = if (selected) Color.White else TextSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
