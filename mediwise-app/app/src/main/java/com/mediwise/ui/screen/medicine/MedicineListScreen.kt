package com.mediwise.ui.screen.medicine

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.model.UserMedicine
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.theme.AccentGradient
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

/**
 * 我的药箱：药品列表。
 * 对应小程序 pages/medicine-list。
 */
@Composable
fun MedicineListScreen(
    viewModel: MedicineListViewModel,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpenDetail: (Long) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

    Scaffold(
        containerColor = AppBackground,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                containerColor = Brand,
                contentColor = Color.White
            ) {
                Text("＋ 添加药品")
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                state.loading && state.medicines.isEmpty() -> LoadingBox()
                state.error != null && state.medicines.isEmpty() ->
                    ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        AppHeader(
                            title = "我的药箱",
                            subtitle = "共 ${state.medicines.size} 种药品",
                            trailing = {
                                TextButton(onClick = { viewModel.load() }) {
                                    Text("刷新", color = Brand)
                                }
                            }
                        )
                    }

                    if (state.medicines.isEmpty()) {
                        item {
                            AppCard {
                                EmptyState(
                                    text = "药箱还是空的",
                                    hint = "点击右下角「添加药品」开始管理家庭用药"
                                )
                            }
                        }
                    } else {
                        items(state.medicines, key = { it.id }) { medicine ->
                            MedicineCard(
                                medicine = medicine,
                                deleting = state.deletingId == medicine.id,
                                onClick = { onOpenDetail(medicine.id) },
                                onDelete = { viewModel.delete(medicine.id) }
                            )
                        }
                    }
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
                        .padding(bottom = 90.dp)
                        .background(TextPrimary.copy(alpha = 0.9f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun MedicineCard(
    medicine: UserMedicine,
    deleting: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    // 余量文案可能很长：禁止塞进同行标签，否则会把标题列挤成竖排
    val subtitle = medicine.rule?.takeIf { it.isNotBlank() }
        ?: medicine.doseText?.takeIf { it.isNotBlank() }
        ?: "未设置用法"
    val stockText = medicine.totalAmountText?.takeIf { it.isNotBlank() }

    AppCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(AccentGradient, RoundedCornerShape(14.dp)),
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
                    maxLines = 2,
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
                if (medicine.isQuantifiable == true) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "余量 ${stockText ?: "未知"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Brand,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = onDelete,
                enabled = !deleting
            ) {
                Text(
                    text = if (deleting) "删除中…" else "删除",
                    style = MaterialTheme.typography.labelSmall,
                    color = Danger
                )
            }
        }
    }
}
