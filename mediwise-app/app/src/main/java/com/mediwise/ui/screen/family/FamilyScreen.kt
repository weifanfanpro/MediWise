package com.mediwise.ui.screen.family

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.mediwise.data.model.FamilyPendingMedicine
import com.mediwise.data.model.FamilyRelation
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
 * 家庭关怀。对应小程序 pages/family + family-bind + family-qrcode。
 *
 * 已迁移：成员绑定（输入账号）、解绑、待激活药品审批、我的二维码（账号展示）。
 * 说明：小程序用扫码绑定，Android 端改为「输入对方账号」直接绑定，更简单可靠。
 */
@Composable
fun FamilyScreen(
    viewModel: FamilyViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            state.loading -> LoadingBox()
            state.error != null && state.relations.isEmpty() && state.inbox.isEmpty() ->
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
                        title = "家庭关怀",
                        subtitle = "绑定家人，互相照看用药",
                        trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
                    )
                }

                // 我的账号（相当于小程序二维码内容）
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AccentGradient, RoundedCornerShape(18.dp))
                            .padding(18.dp)
                    ) {
                        Column {
                            Text(
                                text = "我的账号",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = state.myAccountId.ifEmpty { "—" },
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "把这个账号告诉家人，对方即可绑定你",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }
                    }
                }

                // 绑定输入
                item {
                    AppCard {
                        Text(
                            text = "绑定家人",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = state.bindInput,
                                onValueChange = viewModel::onBindInputChange,
                                placeholder = {
                                    Text("输入对方账号", style = MaterialTheme.typography.bodySmall)
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.size(8.dp))
                            Button(
                                onClick = viewModel::bind,
                                enabled = !state.binding && state.bindInput.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Brand)
                            ) {
                                Text(
                                    if (state.binding) "绑定中…" else "绑定",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                // 待处理（家人代我添加的药品）
                if (state.pendingInbox.isNotEmpty()) {
                    item { SectionTitle(text = "待确认的药品（${state.pendingInbox.size}）") }
                    items(state.pendingInbox, key = { "pending-${it.id}" }) { pending ->
                        PendingCard(
                            pending = pending,
                            busy = state.pendingActionId == pending.id,
                            onActivate = { viewModel.activate(pending) },
                            onIgnore = { viewModel.ignore(pending) }
                        )
                    }
                }

                // 家庭成员
                item { SectionTitle(text = "我的家人（${state.relations.size}）") }
                if (state.relations.isEmpty()) {
                    item { AppCard { EmptyState(text = "还没有绑定家人", hint = "输入对方账号即可绑定") } }
                } else {
                    items(state.relations, key = { "rel-${it.id}" }) { relation ->
                        RelationCard(relation = relation, onUnbind = { viewModel.unbind(relation) })
                    }
                }

                // 我发起的代添加
                if (state.sent.isNotEmpty()) {
                    item { SectionTitle(text = "我代家人添加的药品") }
                    items(state.sent, key = { "sent-${it.id}" }) { sent ->
                        AppCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sent.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "→ ${sent.ownerUserId ?: ""}",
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

        state.toast?.let { msg ->
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(1700)
                viewModel.consumeToast()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
                    .background(TextPrimary.copy(alpha = 0.9f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

@Composable
private fun RelationCard(relation: FamilyRelation, onUnbind: () -> Unit) {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(AccentGradient, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = relation.displayName.take(1),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = relation.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = relation.memberUserId ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            }
            PillTag(
                text = if (relation.accepted) "已绑定" else "待接受",
                color = if (relation.accepted) Success else Warning
            )
            Spacer(Modifier.size(6.dp))
            TextButton(onClick = onUnbind) {
                Text("解绑", color = Danger, style = MaterialTheme.typography.labelSmall)
            }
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
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pending.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "由 ${pending.actorUserId ?: "家人"} 添加",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
                if (!pending.rule.isNullOrEmpty()) {
                    Text(
                        text = pending.rule,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        ThinDivider()
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onIgnore, enabled = !busy) {
                Text("忽略", color = TextTertiary, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.size(4.dp))
            Button(
                onClick = onActivate,
                enabled = !busy,
                shape = RoundedCornerShape(10.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 16.dp, vertical = 6.dp
                ),
                colors = ButtonDefaults.buttonColors(containerColor = Brand)
            ) {
                Text(
                    text = if (busy) "处理中…" else "收下并加入药箱",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}
