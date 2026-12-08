package com.mediwise.ui.screen.address

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.model.ShippingAddress
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.PillTag
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary

/** 收货地址列表。对应小程序 pages/address-list。 */
@Composable
fun AddressListScreen(
    viewModel: AddressListViewModel,
    onBack: () -> Unit,
    onAdd: () -> Unit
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
            ) { Text("＋ 新增地址") }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                state.loading -> LoadingBox()
                state.error != null && state.addresses.isEmpty() ->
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
                            title = "收货地址",
                            subtitle = "用于积分商城兑换配送",
                            trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
                        )
                    }
                    if (state.addresses.isEmpty()) {
                        item { AppCard { EmptyState(text = "还没有收货地址", hint = "点击右下角新增") } }
                    } else {
                        items(state.addresses, key = { it.addressId }) { addr ->
                            AddressCard(
                                address = addr,
                                deleting = state.deletingId == addr.addressId,
                                onSetDefault = { viewModel.setDefault(addr) },
                                onDelete = { viewModel.delete(addr) }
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
private fun AddressCard(
    address: ShippingAddress,
    deleting: Boolean,
    onSetDefault: () -> Unit,
    onDelete: () -> Unit
) {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = address.receiver ?: "未知",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = address.phone ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(Modifier.weight(1f))
            if (address.isDefault == true) {
                PillTag("默认", Brand)
            } else if (!address.tag.isNullOrEmpty()) {
                PillTag(address.tag, TextSecondary)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = address.fullAddress,
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            if (address.isDefault != true) {
                TextButton(onClick = onSetDefault) {
                    Text("设为默认", color = Brand, style = MaterialTheme.typography.labelSmall)
                }
            }
            TextButton(onClick = onDelete, enabled = !deleting) {
                Text(
                    if (deleting) "删除中…" else "删除",
                    color = Danger,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}
