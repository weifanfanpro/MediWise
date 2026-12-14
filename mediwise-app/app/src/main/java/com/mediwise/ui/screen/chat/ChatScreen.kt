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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.ui.animation.StackedSideDrawer
import com.mediwise.ui.components.MarkdownContent
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLighter
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import com.mediwise.ui.theme.Warning
import kotlinx.coroutines.delay

/** 咨询页氛围色：顶到底一条柔和蓝，避免「白顶栏 + 蓝底」断层。 */
private val ChatSkyTop = Color(0xFFD7EBFF)
private val ChatSkyMid = Color(0xFFEAF4FF)
private val ChatSkyBottom = Color(0xFFF3F8FF)
private val ComposerChipIdle = Color(0xFFF2F4F7)

/**
 * 依尼用药咨询：全屏沉浸 + 层叠侧栏历史。
 * 边缘返回优先关侧栏，再退回进入咨询前的 Tab（不直接出桌面）。
 */
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onLoggedOut: () -> Unit,
    onClose: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var drawerOpen by remember { mutableStateOf(false) }

    fun openDrawer() {
        viewModel.openHistory()
        drawerOpen = true
    }

    fun closeDrawer() {
        drawerOpen = false
        viewModel.closeHistory()
    }

    // 侧栏打开时返回关侧栏；离开咨询页交给 MainScreen
    BackHandler(enabled = drawerOpen) {
        closeDrawer()
    }

    LaunchedEffect(drawerOpen) {
        if (drawerOpen) viewModel.openHistory()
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

    val lastContentLen = state.messages.lastOrNull()?.content?.length ?: 0
    LaunchedEffect(state.messages.size, lastContentLen, state.sending) {
        val target = state.messages.size
        if (target > 0) {
            listState.scrollToItem((target - 1).coerceAtLeast(0))
        }
    }

    StackedSideDrawer(
        open = drawerOpen,
        onOpenChange = { open ->
            if (open) openDrawer() else closeDrawer()
        },
        drawerContent = {
            ChatHistoryDrawer(
                sessions = state.sessions,
                pinnedIds = state.pinnedIds,
                loading = state.sessionsLoading,
                currentSessionId = state.sessionId,
                onOpen = { id ->
                    viewModel.openSession(id)
                    closeDrawer()
                },
                onPinOrUnpin = viewModel::pinOrUnpinSessions,
                onDelete = viewModel::deleteSessions,
                onRename = viewModel::renameSession
            )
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
                        MessageBubble(
                            message = message,
                            streaming = state.sending && message.id == state.messages.lastOrNull()?.id
                        )
                    }
                }

                ChatComposer(
                    input = state.input,
                    canSend = state.canSend,
                    sending = state.sending,
                    deepThinking = state.deepThinking,
                    webSearch = state.webSearch,
                    onInputChange = viewModel::onInputChange,
                    onToggleDeepThinking = viewModel::toggleDeepThinking,
                    onToggleWebSearch = viewModel::toggleWebSearch,
                    onSend = viewModel::send,
                    onStop = viewModel::stopGenerating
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
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onOpenDrawer,
            modifier = Modifier.semantics { contentDescription = "历史会话侧栏" }
        ) {
            Icon(Icons.Filled.Menu, contentDescription = null, tint = TextPrimary)
        }
        // 只展示会话标题，不再占位头像 / 「依尼」
        Text(
            text = sessionTitle?.takeIf { it.isNotBlank() } ?: "新对话",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 4.dp)
                .semantics { contentDescription = "会话标题" }
        )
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
private fun MessageBubble(message: ChatMessage, streaming: Boolean = false) {
    val isUser = message.role == ChatMessage.Role.USER
    var reasoningOpen by remember(message.id) { mutableStateOf(false) }

    // AI：无头像后正文居中栏宽，左右等边距；正文用 Markdown 渲染（支持代码块/表格/标题/列表）
    if (!isUser) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 520.dp)
            ) {
                if (!message.reasoning.isNullOrBlank()) {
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
                    Spacer(Modifier.height(8.dp))
                }

                when {
                    message.isError -> {
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyLarge,
                            color = Danger,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Danger.copy(alpha = 0.08f))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                    message.content.isBlank() && streaming -> {
                        TypingIndicator()
                    }
                    message.content.isNotBlank() -> {
                        MarkdownContent(
                            markdown = message.content,
                            textColor = TextPrimary
                        )
                    }
                }
            }
        }
        return
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 6.dp,
                        bottomStart = 18.dp,
                        bottomEnd = 18.dp
                    )
                )
                .background(Brand)
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White
            )
        }
    }
}

@Composable
private fun TypingIndicator() {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp)
                .padding(vertical = 4.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = Brand
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "正在思考…",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
    }
}

/**
 * 一体胶囊输入坞：上输入、下工具条，约束感对齐主流 AI 对话页。
 */
@Composable
private fun ChatComposer(
    input: String,
    canSend: Boolean,
    sending: Boolean,
    deepThinking: Boolean,
    webSearch: Boolean,
    onInputChange: (String) -> Unit,
    onToggleDeepThinking: () -> Unit,
    onToggleWebSearch: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val capsule = RoundedCornerShape(28.dp)
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // 发送后立刻收起键盘并清焦点，避免仍顶着输入区
    fun sendAndHideKeyboard() {
        if (!canSend) return
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        onSend()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 12.dp,
                    shape = capsule,
                    ambientColor = Brand.copy(alpha = 0.10f),
                    spotColor = Brand.copy(alpha = 0.16f)
                )
                .clip(capsule)
                .background(Color.White)
                .border(1.dp, AppBorder, capsule)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            BasicTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp, max = 120.dp)
                    .semantics { contentDescription = "输入用药问题" },
                textStyle = TextStyle(
                    color = TextPrimary,
                    fontSize = 16.sp,
                    lineHeight = 22.sp
                ),
                cursorBrush = SolidColor(Brand),
                maxLines = 5,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = { sendAndHideKeyboard() }
                ),
                decorationBox = { inner ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (input.isEmpty()) {
                            Text(
                                text = "描述你的用药问题…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextTertiary
                            )
                        }
                        inner()
                    }
                }
            )

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ComposerModeChip(
                    selected = deepThinking,
                    label = "深度思考",
                    icon = Icons.Filled.Psychology,
                    onClick = onToggleDeepThinking
                )
                Spacer(Modifier.width(8.dp))
                ComposerModeChip(
                    selected = webSearch,
                    label = "联网检索",
                    icon = Icons.Filled.Language,
                    onClick = onToggleWebSearch
                )
                Spacer(Modifier.weight(1f))
                if (sending) {
                    FilledIconButton(
                        onClick = onStop,
                        modifier = Modifier
                            .size(40.dp)
                            .semantics { contentDescription = "停止生成" },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = TextPrimary,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    FilledIconButton(
                        onClick = { sendAndHideKeyboard() },
                        enabled = canSend,
                        modifier = Modifier
                            .size(40.dp)
                            .semantics { contentDescription = "发送消息" },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Brand,
                            contentColor = Color.White,
                            disabledContainerColor = ComposerChipIdle,
                            disabledContentColor = TextTertiary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ComposerModeChip(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) BrandTint else ComposerChipIdle)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) Brand else TextSecondary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Brand else TextSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}
