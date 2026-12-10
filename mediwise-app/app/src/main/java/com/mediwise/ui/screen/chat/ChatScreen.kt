package com.mediwise.ui.screen.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.model.AiChatSession
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.BrandLighter
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.CardBackground
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import com.mediwise.ui.theme.Warning
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 咨询页氛围色：顶到底一条柔和蓝，避免「白顶栏 + 蓝底」断层。 */
private val ChatSkyTop = Color(0xFFD7EBFF)
private val ChatSkyMid = Color(0xFFEAF4FF)
private val ChatSkyBottom = Color(0xFFF3F8FF)
private val ChatComposerBg = Color(0xF2F7FBFF)

/**
 * 依尼用药咨询：全屏沉浸 + 侧栏历史。
 * 边缘返回优先关侧栏，再退回进入咨询前的 Tab（不直接出桌面）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onLoggedOut: () -> Unit,
    onClose: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // 用 current 避免抽屉动画中 isOpen 抖动导致 BackHandler 误伤
    val drawerOpen = drawerState.currentValue == DrawerValue.Open

    fun openDrawer() {
        viewModel.openHistory()
        scope.launch { drawerState.open() }
    }

    fun closeDrawer() {
        scope.launch { drawerState.close() }
        viewModel.closeHistory()
    }

    // 只拦截「关侧栏」；离开咨询页交给 MainScreen，避免双 BackHandler 把事件漏给系统 finish
    BackHandler(enabled = drawerOpen) {
        closeDrawer()
    }

    LaunchedEffect(state.unauthorized) {
        if (state.unauthorized) onLoggedOut()
    }

    LaunchedEffect(state.toast) {
        if (state.toast != null) {
            delay(2200)
            viewModel.consumeToast()
        }
    }

    LaunchedEffect(state.messages.size, state.sending) {
        val target = state.messages.size + if (state.sending) 1 else 0
        if (target > 0) {
            listState.animateScrollToItem((target - 1).coerceAtLeast(0))
        }
    }

    // 仅侧栏已打开时允许手势关闭，避免左缘滑开侧栏抢走系统返回手势
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerOpen,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(320.dp),
                drawerContainerColor = CardBackground,
                drawerTonalElevation = 0.dp
            ) {
                SessionHistoryDrawer(
                    sessions = state.sessions,
                    loading = state.sessionsLoading,
                    currentSessionId = state.sessionId,
                    onOpen = { id ->
                        viewModel.openSession(id)
                        closeDrawer()
                    },
                    onDelete = viewModel::deleteSession,
                    onNewChat = {
                        viewModel.newChat()
                        closeDrawer()
                    },
                    onClose = { closeDrawer() }
                )
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(ChatSkyTop, ChatSkyMid, ChatSkyBottom)
                    )
                )
                .navigationBarsPadding()
                .imePadding()
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                BrandLighter.copy(alpha = 0.55f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Column(modifier = Modifier.fillMaxSize()) {
                IniChatHeader(
                    sessionTitle = state.sessionTitle,
                    onOpenDrawer = { openDrawer() },
                    onClose = onClose,
                    onNewChat = viewModel::newChat
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (state.showQuickPrompts) {
                        item {
                            WelcomeCard(onPick = viewModel::sendQuickPrompt)
                        }
                    }

                    items(state.messages, key = { it.id }) { message ->
                        MessageBubble(message)
                    }

                    if (state.sending) {
                        item { TypingIndicator() }
                    }
                }

                ChatComposer(
                    input = state.input,
                    canSend = state.canSend,
                    deepThinking = state.deepThinking,
                    webSearch = state.webSearch,
                    onInputChange = viewModel::onInputChange,
                    onToggleDeepThinking = viewModel::toggleDeepThinking,
                    onToggleWebSearch = viewModel::toggleWebSearch,
                    onSend = viewModel::send
                )
            }

            AnimatedVisibility(
                visible = state.toast != null,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 120.dp),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = TextPrimary.copy(alpha = 0.92f),
                    shadowElevation = 4.dp
                ) {
                    Text(
                        text = state.toast.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun IniChatHeader(
    sessionTitle: String?,
    onOpenDrawer: () -> Unit,
    onClose: () -> Unit,
    onNewChat: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onOpenDrawer,
            modifier = Modifier.semantics { contentDescription = "历史会话侧栏" }
        ) {
            Icon(Icons.Filled.Menu, contentDescription = null, tint = TextPrimary)
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Brand, BrandLight))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.MedicalServices,
                contentDescription = "依尼",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "依尼",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = sessionTitle?.takeIf { it.isNotBlank() } ?: "用药咨询助手",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onNewChat,
            modifier = Modifier.semantics { contentDescription = "新对话" }
        ) {
            Icon(Icons.Filled.AddComment, contentDescription = null, tint = Brand)
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.semantics { contentDescription = "返回" }
        ) {
            Icon(Icons.Filled.Close, contentDescription = null, tint = TextSecondary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WelcomeCard(onPick: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.72f))
            .border(1.dp, AppBorder, RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) {
        Text(
            text = "今天想了解什么？",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "点选快捷问法，或直接在下方输入",
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary
        )
        Spacer(Modifier.height(14.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChatViewModel.quickPrompts.forEach { prompt ->
                Surface(
                    onClick = { onPick(prompt) },
                    shape = RoundedCornerShape(999.dp),
                    color = BrandTint,
                    modifier = Modifier.semantics { contentDescription = "快捷问法：$prompt" }
                ) {
                    Text(
                        text = prompt,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = Brand,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isUser = message.role == ChatMessage.Role.USER
    var reasoningOpen by remember(message.id) { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isUser) {
            IniAvatar()
            Spacer(Modifier.width(8.dp))
        }

        Column(
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            if (!isUser) {
                Text(
                    text = "依尼",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
            }

            Box(
                modifier = Modifier
                    .clip(
                        RoundedCornerShape(
                            topStart = if (isUser) 18.dp else 6.dp,
                            topEnd = if (isUser) 6.dp else 18.dp,
                            bottomStart = 18.dp,
                            bottomEnd = 18.dp
                        )
                    )
                    .background(
                        when {
                            isUser -> Brand
                            message.isError -> Danger.copy(alpha = 0.08f)
                            else -> Color.White.copy(alpha = 0.88f)
                        }
                    )
                    .then(
                        if (!isUser) Modifier.border(
                            1.dp,
                            if (message.isError) Danger.copy(alpha = 0.25f) else AppBorder,
                            RoundedCornerShape(
                                topStart = 6.dp,
                                topEnd = 18.dp,
                                bottomStart = 18.dp,
                                bottomEnd = 18.dp
                            )
                        ) else Modifier
                    )
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        isUser -> Color.White
                        message.isError -> Danger
                        else -> TextPrimary
                    }
                )
            }

            if (!message.reasoning.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Warning.copy(alpha = 0.12f))
                        .clickable { reasoningOpen = !reasoningOpen }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .semantics { contentDescription = "展开思考过程" },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Psychology,
                        contentDescription = null,
                        tint = Warning,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (reasoningOpen) "收起思考过程" else "查看思考过程",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        fontWeight = FontWeight.Medium
                    )
                    Icon(
                        imageVector = if (reasoningOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                AnimatedVisibility(
                    visible = reasoningOpen,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Text(
                        text = message.reasoning.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.9f))
                            .border(1.dp, AppBorder, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun IniAvatar() {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Brand, BrandLight))),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.MedicalServices,
            contentDescription = "依尼",
            tint = Color.White,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun TypingIndicator() {
    Row(
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IniAvatar()
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.88f))
                .border(1.dp, AppBorder, RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = Brand
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "依尼正在认真分析…",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun ChatComposer(
    input: String,
    canSend: Boolean,
    deepThinking: Boolean,
    webSearch: Boolean,
    onInputChange: (String) -> Unit,
    onToggleDeepThinking: () -> Unit,
    onToggleWebSearch: () -> Unit,
    onSend: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        ChatComposerBg
                    )
                )
            )
            .background(ChatComposerBg)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = deepThinking,
                onClick = onToggleDeepThinking,
                label = { Text("深度思考") },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Psychology,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = BrandTint,
                    selectedLabelColor = Brand,
                    selectedLeadingIconColor = Brand
                )
            )
            FilterChip(
                selected = webSearch,
                onClick = onToggleWebSearch,
                label = { Text("联网检索") },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Language,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = BrandTint,
                    selectedLabelColor = Brand,
                    selectedLeadingIconColor = Brand
                )
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.Bottom) {
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                placeholder = {
                    Text(
                        "描述你的用药问题…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextTertiary
                    )
                },
                shape = RoundedCornerShape(18.dp),
                maxLines = 4,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Brand,
                    unfocusedBorderColor = AppBorder,
                    cursorColor = Brand,
                    focusedContainerColor = Color.White.copy(alpha = 0.92f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.85f)
                )
            )
            Spacer(Modifier.width(10.dp))
            FilledIconButton(
                onClick = onSend,
                enabled = canSend,
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "发送消息" },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Brand,
                    contentColor = Color.White,
                    disabledContainerColor = Brand.copy(alpha = 0.35f),
                    disabledContentColor = Color.White.copy(alpha = 0.85f)
                )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "建议仅供参考，不能替代医生或药师诊断",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SessionHistoryDrawer(
    sessions: List<AiChatSession>,
    loading: Boolean,
    currentSessionId: Long?,
    onOpen: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onNewChat: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "历史会话",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "继续上次咨询，或开启新对话",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.semantics { contentDescription = "关闭侧栏" }
            ) {
                Icon(Icons.Filled.Close, contentDescription = null, tint = TextTertiary)
            }
        }

        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = onNewChat,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "开启新对话" }
        ) {
            Icon(
                Icons.Filled.AddComment,
                contentDescription = null,
                tint = Brand,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("新对话", color = Brand, fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.height(4.dp))
        HorizontalDivider(color = AppBorder)
        Spacer(Modifier.height(8.dp))

        when {
            loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Brand, strokeWidth = 2.dp)
                }
            }
            sessions.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Filled.History,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("还没有历史会话", color = TextSecondary)
                    Text(
                        "和依尼聊几句后会出现在这里",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(sessions, key = { it.id }) { session ->
                        val selected = session.id == currentSessionId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) BrandTint else Color.Transparent)
                                .clickable { onOpen(session.id) }
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                .semantics {
                                    contentDescription = "打开会话 ${session.title ?: session.id}"
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = session.title?.takeIf { it.isNotBlank() } ?: "未命名会话",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = session.updatedAt ?: session.createdAt ?: "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onDelete(session.id) },
                                modifier = Modifier.semantics { contentDescription = "删除会话" }
                            ) {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = null,
                                    tint = TextTertiary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
