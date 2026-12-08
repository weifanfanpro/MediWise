package com.mediwise.ui.screen.mall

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.model.MallOrder
import com.mediwise.data.model.MallProduct
import com.mediwise.data.model.orderStatusLabel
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
import com.mediwise.ui.theme.Warning

/**
 * 积分商城。对应小程序 pages/points-mall + points-order-list。
 * 商品兑换、订单列表、模拟支付推进均已接入。
 */
@Composable
fun MallScreen(
    viewModel: MallViewModel,
    onBack: () -> Unit,
    onOpenAddress: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) } // 0=商品 1=订单

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }
    LaunchedEffect(state.needAddress) { if (state.needAddress) onOpenAddress() }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            state.loading -> LoadingBox()
            state.error != null && state.products.isEmpty() ->
                ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    AppHeader(
                        title = "积分商城",
                        subtitle = "服药打卡攒积分，兑换健康好物",
                        trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(AccentGradient, RoundedCornerShape(16.dp))
                                .padding(16.dp)
                        ) {
                            Column {
                                Text(
                                    "我的积分",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    state.points.toString(),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(Color.White, RoundedCornerShape(16.dp))
                                .padding(16.dp)
                        ) {
                            Column {
                                Text(
                                    "待处理订单",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextTertiary
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    state.orders.count { it.status != "delivered" }.toString(),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TabChip("商品", tab == 0) { tab = 0 }
                        TabChip("我的订单", tab == 1) { tab = 1 }
                    }
                }

                if (tab == 0) {
                    if (state.products.isEmpty()) {
                        item { AppCard { EmptyState(text = "暂无商品上架") } }
                    } else {
                        items(state.products, key = { it.productId }) { product ->
                            ProductCard(
                                product = product,
                                myPoints = state.points,
                                redeeming = state.redeemingProductId == product.productId,
                                onRedeem = { viewModel.redeem(product) }
                            )
                        }
                    }
                } else {
                    if (state.orders.isEmpty()) {
                        item { AppCard { EmptyState(text = "还没有兑换记录") } }
                    } else {
                        items(state.orders, key = { it.orderId }) { order ->
                            OrderCard(
                                order = order,
                                onAdvance = { viewModel.advance(order) },
                                onDelete = { viewModel.deleteOrder(order) }
                            )
                        }
                    }
                }
            }
        }

        state.toast?.let { msg ->
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(1800)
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
private fun TabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(
                if (selected) Brand else Color.White,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else TextSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun ProductCard(
    product: MallProduct,
    myPoints: Int,
    redeeming: Boolean,
    onRedeem: () -> Unit
) {
    val affordable = myPoints >= product.pointsPrice
    AppCard {
        Row {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(AccentGradient, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = product.name.take(1),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = product.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                if (!product.description.isNullOrEmpty()) {
                    Text(
                        text = product.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                        maxLines = 2
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${product.pointsPrice} 积分",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Brand,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.size(8.dp))
                    if (product.stock <= 0) {
                        PillTag("已售罄", TextTertiary)
                    } else if (product.salesCount > 0) {
                        PillTag("已兑 ${product.salesCount}", TextSecondary)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = onRedeem,
            enabled = !redeeming && affordable && product.stock > 0,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Brand,
                contentColor = Color.White,
                disabledContainerColor = Brand.copy(alpha = 0.30f)
            )
        ) {
            Text(
                text = when {
                    redeeming -> "兑换中…"
                    product.stock <= 0 -> "已售罄"
                    !affordable -> "积分不足"
                    else -> "立即兑换"
                },
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun OrderCard(
    order: MallOrder,
    onAdvance: () -> Unit,
    onDelete: () -> Unit
) {
    val statusColor = when (order.status) {
        "delivered" -> Success
        "shipping" -> Brand
        "created" -> Warning
        else -> TextSecondary
    }
    val finished = order.status == "delivered"

    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "订单 ${order.orderId}",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = order.createdAt ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            }
            PillTag(orderStatusLabel(order.status), statusColor)
        }

        Spacer(Modifier.height(10.dp))
        ThinDivider()
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "消耗 ${order.pointsCost} 积分",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.weight(1f)
            )
            if (!finished) {
                TextButton(onClick = onAdvance) {
                    Text("推进状态", color = Brand, style = MaterialTheme.typography.labelSmall)
                }
            } else {
                TextButton(onClick = onDelete) {
                    Text("删除", color = Danger, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
