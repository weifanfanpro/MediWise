package com.mediwise.ui.screen.family

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.mediwise.common.MediaUrls
import com.mediwise.data.model.FamilyPendingMedicine
import com.mediwise.data.model.FamilyRelation
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.EmptyState
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.FluidGlassBackground
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.PillTag
import com.mediwise.ui.components.ThinDivider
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
import com.mediwise.ui.theme.Warning

/**
 * 家庭关怀：二维码 / 账号绑定、扫码绑定、成员列表、代添加药品确认。
 */
@Composable
fun FamilyScreen(
    viewModel: FamilyViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var relationToUnbind by remember { mutableStateOf<FamilyRelation?>(null) }

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        when {
            state.loading -> LoadingBox()
            state.error != null && state.relations.isEmpty() && state.inbox.isEmpty() ->
                ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    AppHeader(
                        title = "家庭关怀",
                        subtitle = "和家人互相照看用药",
                        trailing = {
                            IconButton(onClick = onBack) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "返回",
                                    tint = TextSecondary
                                )
                            }
                        }
                    )
                }

                // 邀请二维码卡片：与“我的”页同款的流光背景，账号为主视觉层级
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(Brush.linearGradient(listOf(Brand, BrandLight)))
                    ) {
                        FluidGlassBackground(modifier = Modifier.matchParentSize())
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color(0xFF1F6FE0).copy(alpha = 0.48f),
                                            Color(0xFF2B8AEE).copy(alpha = 0.18f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(20.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                // 一级：小标签胶囊
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.22f))
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .background(Color.White, CircleShape)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "家庭专属邀请卡",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Spacer(Modifier.height(14.dp))
                                // 二级：弱标签
                                Text(
                                    text = "我的账号 ID",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                                Spacer(Modifier.height(3.dp))
                                // 三级：核心账号大字
                                Text(
                                    text = state.myAccountId.ifEmpty { "—" },
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(16.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Color.White.copy(alpha = 0.22f))
                                        .clickable {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("accountId", state.myAccountId))
                                            Toast.makeText(context, "账号已复制", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.ContentCopy,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "复制账号",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            Spacer(Modifier.width(16.dp))
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color.White,
                                shadowElevation = 8.dp,
                                modifier = Modifier.clickable { viewModel.openQrDialog() }
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 8.dp)
                                ) {
                                    QrBitmapImage(accountId = state.myAccountId, sizeDp = 110.dp)
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "点击放大 · 扫码加我",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Brand,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                // 扫码绑定 + 手动输入
                item {
                    AppCard(contentPadding = PaddingValues(16.dp)) {
                        Button(
                            onClick = viewModel::openScanner,
                            enabled = !state.binding,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Brand),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(
                                Icons.Filled.QrCodeScanner,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (state.binding) "绑定中…" else "扫码绑定家人",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "或输入对方账号",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = state.bindInput,
                                onValueChange = viewModel::onBindInputChange,
                                placeholder = {
                                    Text("输入对方账号 ID", style = MaterialTheme.typography.bodySmall)
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Brand,
                                    unfocusedBorderColor = AppBorder
                                ),
                                modifier = Modifier.weight(1f).height(56.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Button(
                                onClick = viewModel::bind,
                                enabled = !state.binding && state.bindInput.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Brand),
                                modifier = Modifier.height(56.dp)
                            ) {
                                Text("绑定", style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }

                // 待确认的药品
                if (state.pendingInbox.isNotEmpty()) {
                    item { GroupLabel("待确认的药品 · ${state.pendingInbox.size}") }
                    items(state.pendingInbox, key = { "pending-${it.id}" }) { pending ->
                        PendingCard(
                            pending = pending,
                            busy = state.pendingActionId == pending.id,
                            onActivate = { viewModel.activate(pending) },
                            onIgnore = { viewModel.ignore(pending) }
                        )
                    }
                }

                // 我的家人
                item { GroupLabel("我的家人 · ${state.relations.size}") }
                if (state.relations.isEmpty()) {
                    item {
                        AppCard {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier.size(48.dp).background(BrandTint, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.FamilyRestroom,
                                        contentDescription = null,
                                        tint = Brand,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "还没有绑定家人",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "扫描对方的邀请二维码，或输入账号即可绑定",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextTertiary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    items(state.relations, key = { "rel-${it.id}" }) { relation ->
                        RelationCard(relation = relation, onUnbind = { relationToUnbind = relation })
                    }
                }

                // 我代家人添加的药品
                if (state.sent.isNotEmpty()) {
                    item { GroupLabel("我代家人添加的药品") }
                    items(state.sent, key = { "sent-${it.id}" }) { sent ->
                        AppCard(contentPadding = PaddingValues(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sent.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "给 ${sent.ownerUserId ?: "家人"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextTertiary
                                    )
                                }
                                PillTag(
                                    text = when (sent.status) {
                                        "activated" -> "已激活"
                                        "ignored" -> "已忽略"
                                        else -> "待确认"
                                    },
                                    color = when (sent.status) {
                                        "activated" -> Success
                                        "ignored" -> TextSecondary
                                        else -> Warning
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 二维码放大弹窗
        if (state.showQrDialog) {
            Dialog(
                onDismissRequest = viewModel::closeQrDialog,
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.White,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "我的绑定二维码",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "让家人使用「扫码绑定」识别",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary
                        )
                        Spacer(Modifier.height(20.dp))
                        QrBitmapImage(accountId = state.myAccountId, sizeDp = 236.dp)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = state.myAccountId,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(20.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            TextButton(onClick = viewModel::closeQrDialog) {
                                Text("关闭", color = TextSecondary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Button(
                                onClick = {
                                    val bmp = FamilyQr.renderBitmap(FamilyQr.payload(state.myAccountId), 720)
                                    val ok = FamilyQr.saveToGallery(context, bmp)
                                    Toast.makeText(context, if (ok) "已保存到相册" else "保存失败", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Brand)
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("保存到相册")
                            }
                        }
                    }
                }
            }
        }

        // 解绑确认
        relationToUnbind?.let { target ->
            AlertDialog(
                onDismissRequest = { relationToUnbind = null },
                title = { Text("解除家人绑定") },
                text = { Text("确定解除与「${target.displayName}」的绑定吗？") },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.unbind(target)
                        relationToUnbind = null
                    }) { Text("解绑", color = Danger) }
                },
                dismissButton = {
                    TextButton(onClick = { relationToUnbind = null }) {
                        Text("取消", color = TextSecondary)
                    }
                }
            )
        }

        // 全屏扫码
        if (state.showScanner) {
            QrScannerOverlay(
                onScanned = viewModel::onQrScanned,
                onClose = viewModel::closeScanner
            )
        }

        state.toast?.let { msg ->
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(2000)
                viewModel.consumeToast()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 32.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TextPrimary.copy(alpha = 0.92f))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = TextSecondary,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun RelationCard(relation: FamilyRelation, onUnbind: () -> Unit) {
    AppCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(46.dp).clip(CircleShape).background(BrandTint),
                contentAlignment = Alignment.Center
            ) {
                val avatar = MediaUrls.resolve(relation.avatarUrl)
                if (avatar != null) {
                    AsyncImage(
                        model = avatar,
                        contentDescription = relation.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                } else {
                    Text(
                        text = relation.displayName.take(1).ifEmpty { "家" },
                        style = MaterialTheme.typography.titleMedium,
                        color = Brand,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = relation.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Medium
                    )
                    if (!relation.accepted) {
                        Spacer(Modifier.width(6.dp))
                        PillTag(text = "待接受", color = Warning)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "账号 ${relation.memberUserId ?: ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            }
            Text(
                text = "解绑",
                style = MaterialTheme.typography.labelMedium,
                color = TextTertiary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onUnbind)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun PendingCard(
    pending: FamilyPendingMedicine,
    busy: Boolean,
    onActivate: () -> Unit,
    onIgnore: () -> Unit
) {
    AppCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier.size(38.dp).background(BrandTint, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Medication,
                    contentDescription = null,
                    tint = Brand,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pending.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "由 ${pending.actorUserId ?: "家人"} 代添加",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
                if (!pending.rule.isNullOrEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = pending.rule,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        ThinDivider()
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onIgnore, enabled = !busy) {
                Text("忽略", color = TextTertiary, style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.size(8.dp))
            Button(
                onClick = onActivate,
                enabled = !busy,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Brand)
            ) {
                Text(
                    text = if (busy) "处理中…" else "收下并加入药箱",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
