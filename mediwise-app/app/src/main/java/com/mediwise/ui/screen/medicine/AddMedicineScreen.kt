package com.mediwise.ui.screen.medicine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextTertiary

/**
 * 添加药品。对应小程序 pages/add-medicine。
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
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        AppHeader(
            title = "添加药品",
            subtitle = "录入家庭药箱",
            trailing = {
                TextButton(onClick = onBack) { Text("取消", color = TextTertiary) }
            }
        )

        AppCard {
            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::onNameChange,
                label = { Text("药品名称 *") },
                placeholder = { Text("例如：阿莫西林胶囊") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(14.dp))

            OutlinedTextField(
                value = state.doseText,
                onValueChange = viewModel::onDoseTextChange,
                label = { Text("用法用量") },
                placeholder = { Text("例如：每次 1 粒，每日 3 次") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(16.dp))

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
                        text = "每次打卡自动扣减",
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
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = state.totalAmountText,
                    onValueChange = viewModel::onTotalAmountChange,
                    label = { Text("剩余数量") },
                    placeholder = { Text("例如：24粒") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            state.error?.let { err ->
                Spacer(Modifier.height(10.dp))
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
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Brand,
                    contentColor = Color.White,
                    disabledContainerColor = Brand.copy(alpha = 0.35f)
                )
            ) {
                Text(
                    text = if (state.saving) "保存中…" else "保存",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = "提示：可在「扫药」页拍照识别，或从「药品库」搜索后一键加入药箱。",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(32.dp))
    }
}
