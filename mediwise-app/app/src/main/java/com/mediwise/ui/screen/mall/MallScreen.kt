package com.mediwise.ui.screen.mall

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalMall
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import com.mediwise.common.MediaUrls
import com.mediwise.data.model.MallOrder
import com.mediwise.data.model.MallProduct
import com.mediwise.data.model.orderStatusLabel
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.PageAtmosphere
import com.mediwise.ui.components.PillTag
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLighter
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.CardBackground
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.Success
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import com.mediwise.ui.theme.Warning

/**
 * 积分商城：可用积分直接铺在页面上，商品双列、订单按行展示。
 */
@Composable
fun MallScreen(
    viewModel: MallViewModel,
    onBack: () -> Unit,
    onOpenAddress: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) } // 0=商品 1=订单

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }
    LaunchedEffect(state.needAddress) { if (state.needAddress) onOpenAddress() }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        PageAtmosphere()
        when {
            state.loading -> LoadingBox()
            state.error != null && state.products.isEmpty() ->
                ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(span = { GridItemSpan(2) }) {
                    AppHeader(
                        title = "积分商城",
                        subtitle = "兑换会扣减可用积分",
                        trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
                    )
                }

                item(span = { GridItemSpan(2) }) {
                    // 未送达都算待处理：待支付、打包、配送中
                    PointsBalance(
                        points = state.points,
                        pendingOrders = state.orders.count { it.status != "delivered" },
                        onOpenOrders = { tab = 1 }
                    )
                }

                item(span = { GridItemSpan(2) }) {
                    MallTabs(tab = tab, onSelect = { tab = it })
                }

                if (tab == 0) {
                    if (state.products.isEmpty()) {
                        item(span = { GridItemSpan(2) }) {
                            EmptyState(
                                text = "暂无商品上架",
                                hint = "上架后会出现在这里",
                                icon = Icons.Outlined.LocalMall
                            )
                        }
                    } else {
                        items(state.products, key = { it.productId }) { product ->
                            ProductTile(
                                product = product,
                                myPoints = state.points,
                                redeeming = state.redeemingProductId == product.productId,
                                onRedeem = { viewModel.redeem(product) }
                            )
                        }
                    }
                } else {
                    if (state.orders.isEmpty()) {
                        item(span = { GridItemSpan(2) }) {
                            EmptyState(
                                text = "还没有兑换记录",
                                hint = "兑换成功后可在这里查看进度",
                                icon = Icons.Outlined.Inventory2
                            )
                        }
                    } else {
                        items(
                            items = state.orders,
                            key = { it.orderId },
                            span = { GridItemSpan(2) }
                        ) { order ->
                            Column {
                                OrderRow(
                                    order = order,
                                    onAdvance = { viewModel.advance(order) },
                                    onDelete = { viewModel.deleteOrder(order) }
                                )
                                ThinDivider()
                            }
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
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TextPrimary.copy(alpha = 0.92f))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

/** 可用积分：大数字直接落在页面上，不套卡片。 */
@Composable
private fun PointsBalance(
    points: Int,
    pendingOrders: Int,
    onOpenOrders: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "可用积分",
                style = MaterialTheme.typography.labelMedium,
                color = TextTertiary
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = points.toString(),
                    style = MaterialTheme.typography.displaySmall,
                    color = Brand,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "分",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextTertiary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
        Column(
            modifier = Modifier
                .clickable(onClick = onOpenOrders)
                .padding(bottom = 6.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = "待处理订单",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = pendingOrders.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun MallTabs(tab: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .padding(4.dp)
    ) {
        MallTabItem("商品", selected = tab == 0, modifier = Modifier.weight(1f)) { onSelect(0) }
        MallTabItem("我的订单", selected = tab == 1, modifier = Modifier.weight(1f)) { onSelect(1) }
    }
}

@Composable
private fun MallTabItem(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) BrandTint else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Brand else TextSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@Composable
private fun ProductTile(
    product: MallProduct,
    myPoints: Int,
    redeeming: Boolean,
    onRedeem: () -> Unit
) {
    val affordable = myPoints >= product.pointsPrice
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(3.dp, RoundedCornerShape(18.dp), clip = false)
            .clip(RoundedCornerShape(18.dp))
            .background(CardBackground)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(BrandTint)
        ) {
            // MinIO 直链改写到 API 代理，否则 adb reverse 场景下封面空白
            val cover = MediaUrls.resolve(product.coverUrl)
            if (cover != null) {
                SubcomposeAsyncImage(
                    model = cover,
                    contentDescription = product.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                ) {
                    when (painter.state) {
                        is AsyncImagePainter.State.Success -> SubcomposeAsyncImageContent()
                        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.CardGiftcard,
                                contentDescription = null,
                                tint = BrandLighter,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.CardGiftcard,
                        contentDescription = null,
                        tint = BrandLighter,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
            if (product.stock <= 0) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "已售罄",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = product.name,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!product.description.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = product.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "${product.pointsPrice} 积分",
                style = MaterialTheme.typography.bodyMedium,
                color = Brand,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onRedeem,
                enabled = !redeeming && affordable && product.stock > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Brand,
                    contentColor = Color.White,
                    disabledContainerColor = Brand.copy(alpha = 0.28f),
                    disabledContentColor = Color.White.copy(alpha = 0.9f)
                )
            ) {
                Text(
                    text = when {
                        redeeming -> "兑换中…"
                        product.stock <= 0 -> "已售罄"
                        !affordable -> "积分不足"
                        else -> "立即兑换"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun OrderRow(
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "订单 ${order.orderId}",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = order.createdAt ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            }
            PillTag(orderStatusLabel(order.status), statusColor)
        }
        Spacer(Modifier.height(8.dp))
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
