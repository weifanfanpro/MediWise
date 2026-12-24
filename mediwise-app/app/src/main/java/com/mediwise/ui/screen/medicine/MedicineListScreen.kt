package com.mediwise.ui.screen.medicine

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.model.UserMedicine
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.FamilyScopeBanner
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.PageAtmosphere
import com.mediwise.ui.components.SubpageHeader
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.theme.AccentGradient
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextTertiary

/**
 * 我的药品。对应小程序 pages/medicine-list。
 *
 * 不用 Scaffold，避免系统栏 inset 和标题栏 statusBarsPadding 叠两次，把整页顶下去。
 */
@Composable
fun MedicineListScreen(
    viewModel: MedicineListViewModel,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    scopeLabel: String? = null,
    scopeAvatarUrl: String? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isFamilyScope = !scopeLabel.isNullOrBlank()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        PageAtmosphere()
        when {
            state.loading && state.medicines.isEmpty() -> LoadingBox()
            state.error != null && state.medicines.isEmpty() ->
                ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp, top = 4.dp, bottom = 108.dp
                )
            ) {
                item {
                    SubpageHeader(
                        title = if (isFamilyScope) "${scopeLabel}的药品" else "我的药品",
                        subtitle = "共 ${state.medicines.size} 种",
                        onBack = onBack,
                        trailing = {
                            TextButton(onClick = { viewModel.load() }) {
                                Text("刷新", color = Brand)
                            }
                        }
                    )
                }

                scopeLabel?.let { label ->
                    item {
                        FamilyScopeBanner(
                            ownerLabel = label,
                            ownerAvatarUrl = scopeAvatarUrl,
                            hint = "仅查看药箱与提醒，添加药品请使用下方按钮"
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }

                if (state.medicines.isEmpty()) {
                    item {
                        EmptyState(
                            text = "还没有药品",
                            hint = "点右下角添加药品",
                            icon = Icons.Outlined.Medication
                        )
                    }
                } else {
                    itemsIndexed(state.medicines, key = { _, medicine -> medicine.id }) { index, medicine ->
                        if (index > 0) ThinDivider()
                        MedicineRow(
                            medicine = medicine,
                            deleting = state.deletingId == medicine.id,
                            readOnly = isFamilyScope,
                            onClick = { onOpenDetail(medicine.id) },
                            onDelete = { viewModel.delete(medicine.id) }
                        )
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = onAdd,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 16.dp),
            containerColor = Brand,
            contentColor = Color.White,
            shape = RoundedCornerShape(18.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("添加药品", fontWeight = FontWeight.SemiBold)
        }

        state.toast?.let { msg ->
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(1600)
                viewModel.consumeToast()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 90.dp)
                    .background(TextPrimary.copy(alpha = 0.9f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

@Composable
private fun MedicineRow(
    medicine: UserMedicine,
    deleting: Boolean,
    readOnly: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val subtitle = medicine.rule?.takeIf { it.isNotBlank() }
        ?: medicine.doseText?.takeIf { it.isNotBlank() }
        ?: "未设置用法"
    val stockText = medicine.totalAmountText?.takeIf { it.isNotBlank() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AccentGradient),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = medicine.name.take(1),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = medicine.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                // 余量文案可能很长，单独占一行，避免把药名挤成竖排
                if (medicine.isQuantifiable == true) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "余量 ${stockText ?: "未知"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Brand,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.size(20.dp)
            )
        }
        if (!readOnly) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDelete, enabled = !deleting) {
                    Text(
                        text = if (deleting) "删除中…" else "删除",
                        style = MaterialTheme.typography.labelSmall,
                        color = Danger
                    )
                }
            }
        }
    }
}
