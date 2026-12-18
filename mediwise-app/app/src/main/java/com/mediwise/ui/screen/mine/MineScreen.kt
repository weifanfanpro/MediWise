package com.mediwise.ui.screen.mine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.mediwise.common.MediaUrls
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.FluidGlassBackground
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.BrandLighter
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import com.mediwise.ui.theme.Warning

private const val ENTER_MS = 420
private const val ENTER_STAGGER_MS = 70

/**
 * 我的：账号信息、功能入口、退出登录。
 * Material 3：图标菜单行 + 渐变资料卡，去掉 emoji。
 */
@Composable
fun MineScreen(
    viewModel: MineViewModel,
    onLoggedOut: () -> Unit,
    onOpenMedicineList: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPoints: () -> Unit,
    onOpenMall: () -> Unit,
    onOpenAddress: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenFamily: () -> Unit,
    onOpenPharmacy: () -> Unit,
    onOpenStock: () -> Unit,
    onOpenFeedback: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val enterState = remember { MutableTransitionState(false).apply { targetState = true } }

    LaunchedEffect(Unit) { viewModel.load() }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        // 与首页一致的顶部渐变 + 右上氛围光斑
        MineAtmosphere()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            EnterItem(enterState, 0) {
                Column {
                    AppHeader(title = "我的")

                    // 视角切换条
                    ViewScopeBar(
                        viewingFamily = state.viewingFamily,
                        viewLabel = state.viewLabel,
                        onClick = viewModel::openViewDialog
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            EnterItem(enterState, 1) {
                // 用户资料卡（展示头像 / 昵称 / 积分）
                ProfileHeroCard(
                    nickName = state.nickName,
                    accountId = state.accountId,
                    avatarUrl = state.avatarUrl,
                    points = state.points,
                    onClick = onOpenProfile
                )
            }

            Spacer(Modifier.height(20.dp))

            EnterItem(enterState, 2) {
                MenuGroup(
                    title = "用药管理",
                    items = listOf(
                        MineMenuItem(Icons.Filled.Medication, "我的药品", "管理家庭药箱", onOpenMedicineList),
                        MineMenuItem(Icons.Filled.History, "服药记录", "查看历史打卡", onOpenHistory),
                        MineMenuItem(Icons.Outlined.BarChart, "漏服统计", "用药依从性分析", onOpenHistory),
                        MineMenuItem(Icons.Filled.Inventory2, "药品余量监控", "按用量估算可用天数", onOpenStock)
                    )
                )
            }

            Spacer(Modifier.height(18.dp))

            EnterItem(enterState, 3) {
                MenuGroup(
                    title = "生活与服务",
                    items = listOf(
                        MineMenuItem(Icons.Filled.FamilyRestroom, "家庭关怀", "绑定家人远程查看", onOpenFamily),
                        MineMenuItem(Icons.Filled.LocalPharmacy, "附近药店", "查找周边药店", onOpenPharmacy),
                        MineMenuItem(Icons.Filled.CardGiftcard, "积分商城", "兑换健康好物", onOpenMall),
                        MineMenuItem(Icons.Filled.LocationOn, "收货地址", "管理配送地址", onOpenAddress)
                    )
                )
            }

            Spacer(Modifier.height(18.dp))

            EnterItem(enterState, 4) {
                MenuGroup(
                    title = "支持与关于",
                    items = listOf(
                        MineMenuItem(Icons.AutoMirrored.Filled.HelpOutline, "帮助中心", "常见问题与用药提示", onOpenHelp),
                        MineMenuItem(Icons.Filled.Feedback, "意见反馈", "告诉我们你的建议", onOpenFeedback),
                        MineMenuItem(Icons.Filled.Info, "关于我们", "MediWise 智药助理", onOpenAbout)
                    )
                )
            }

            Spacer(Modifier.height(22.dp))

            EnterItem(enterState, 5) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .border(1.dp, AppBorder, RoundedCornerShape(16.dp))
                        .clickable {
                            viewModel.logout()
                            onLoggedOut()
                        }
                        .semantics { contentDescription = "退出登录" },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "退出登录",
                        style = MaterialTheme.typography.titleSmall,
                        color = Danger,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = "MediWise 智药助理",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            Spacer(Modifier.height(32.dp))
        }

        if (state.showViewDialog) {
            ViewSwitchDialog(
                options = state.viewOptions,
                currentUserId = state.viewOptions.firstOrNull { it.label == state.viewLabel }?.userId,
                onSelect = viewModel::selectView,
                onDismiss = viewModel::dismissViewDialog
            )
        }

        state.toast?.let { msg ->
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(1600)
                viewModel.consumeToast()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 100.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TextPrimary.copy(alpha = 0.92f))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

/** 当前视角切换条。 */
@Composable
private fun ViewScopeBar(
    viewingFamily: Boolean,
    viewLabel: String,
    onClick: () -> Unit
) {
    val tint = if (viewingFamily) Warning else Brand
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.85f))
            .border(1.dp, AppBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics { contentDescription = "切换查看视角" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (viewingFamily) Icons.Filled.FamilyRestroom else Icons.Filled.Person,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = "当前视角",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = viewLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = if (viewingFamily) Warning else TextPrimary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Filled.SwapHoriz,
            contentDescription = null,
            tint = Brand,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** 液态流体资料卡：背景为原生 OpenGL 流体层，点击卡片进入个人资料编辑。 */
@Composable
private fun ProfileHeroCard(
    nickName: String,
    accountId: String,
    avatarUrl: String?,
    points: Int?,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 14.dp,
                shape = RoundedCornerShape(22.dp),
                ambientColor = Brand.copy(alpha = 0.20f),
                spotColor = Brand.copy(alpha = 0.30f)
            )
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Brand, BrandLight)))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "编辑个人资料" }
    ) {
        FluidGlassBackground(modifier = Modifier.matchParentSize())
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Brand.copy(alpha = 0.12f),
                            Color.Transparent
                        )
                    )
                )
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(20.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                val resolvedAvatar = MediaUrls.resolve(avatarUrl)
                if (resolvedAvatar != null) {
                    AsyncImage(
                        model = resolvedAvatar,
                        contentDescription = "头像",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Text(
                        text = nickName.take(1).ifEmpty { "用" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = nickName,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = accountId,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.82f)
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = points?.toString() ?: "--",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "积分",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }
    }
}

private data class MineMenuItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val onClick: () -> Unit
)

@Composable
private fun MenuGroup(title: String, items: List<MineMenuItem>) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = TextSecondary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        AppCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            items.forEachIndexed { index, item ->
                if (index > 0) {
                    ThinDivider(modifier = Modifier.padding(start = 34.dp))
                }
                MenuRow(
                    icon = item.icon,
                    title = item.title,
                    subtitle = item.subtitle,
                    onClick = item.onClick
                )
            }
        }
    }
}

/** 清爽图标菜单行：无重色底块，热区 ≥ 56dp。 */
@Composable
private fun MenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Brand,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** 与首页一致的柔和氛围：顶部浅蓝渐变 + 右上径向光斑。 */
@Composable
private fun MineAtmosphere() {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(BrandLighter.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(240.dp)
                .align(Alignment.TopEnd)
                .offset(x = 80.dp, y = (-70).dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(listOf(BrandLight.copy(alpha = 0.28f), Color.Transparent))
                )
        )
    }
}

/** 与首页一致的分区错落上滑入场（淡入 + 轻微上浮）。 */
@Composable
private fun EnterItem(
    enterState: MutableTransitionState<Boolean>,
    index: Int,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visibleState = enterState,
        enter = fadeIn(
            animationSpec = tween(ENTER_MS, delayMillis = index * ENTER_STAGGER_MS)
        ) + slideInVertically(
            animationSpec = tween(ENTER_MS, delayMillis = index * ENTER_STAGGER_MS),
            initialOffsetY = { it / 10 }
        )
    ) {
        content()
    }
}
