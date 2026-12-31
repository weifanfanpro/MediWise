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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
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
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import com.mediwise.common.MediaUrls
import com.mediwise.data.remote.DrugCardData
import com.mediwise.data.remote.QuickReplyOption
import com.mediwise.ui.animation.StackedSideDrawer
import com.mediwise.ui.components.ChatErrorState
import com.mediwise.ui.components.ChatLoadingState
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
import kotlinx.coroutines.launch

/** 咨询页氛围色：顶到底一条柔和蓝，避免「白顶栏 + 蓝底」断层。 */
private val ChatSkyTop = Color(0xFFD7EBFF)
private val ChatSkyMid = Color(0xFFEAF4FF)
private val ChatSkyBottom = Color(0xFFF3F8FF)
private val ComposerChipIdle = Color(0xFFF2F4F7)

/** 最后一项已露出底部，且超出视口底部的距离不超过阈值，视为「停留在最低端」。 */
private fun LazyListState.isNearBottom(thresholdPx: Int): Boolean {
    val info = layoutInfo
    if (info.totalItemsCount == 0) return true
    val lastVisible = info.visibleItemsInfo.lastOrNull() ?: return true
    if (lastVisible.index < info.totalItemsCount - 1) return false
    val overflow = (lastVisible.offset + lastVisible.size) - info.viewportEndOffset
    return overflow <= thresholdPx
}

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
    var showBoxPicker by remember { mutableStateOf(false) }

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

    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val bottomThresholdPx = with(density) { 64.dp.roundToPx() }
    val isAtBottom by remember(bottomThresholdPx) {
        derivedStateOf { listState.isNearBottom(bottomThresholdPx) }
    }
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    var wasAtBottomBeforeIme by remember { mutableStateOf(true) }

    fun scrollToLatest(animate: Boolean) {
        coroutineScope.launch {
            val lastIndex = listState.layoutInfo.totalItemsCount - 1
            if (lastIndex < 0) return@launch
            if (animate) listState.animateScrollToItem(lastIndex) else listState.scrollToItem(lastIndex)
        }
    }

    // 键盘收起期间持续记录是否位于底部（弹出动画会压缩视口高度，必须用弹出前的位置判断）
    LaunchedEffect(isImeVisible) {
        if (!isImeVisible) {
            snapshotFlow { isAtBottom }.collect { wasAtBottomBeforeIme = it }
        }
    }

    // 点击输入框弹出键盘：原本滑到最低端才把内容顶上去；翻阅中间/更早内容时不跳走
    LaunchedEffect(isImeVisible) {
        if (isImeVisible && wasAtBottomBeforeIme) {
            val lastIndex = listState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) {
                listState.animateScrollToItem(lastIndex)
                delay(280)
                if (wasAtBottomBeforeIme && isImeVisible) {
                    listState.scrollToItem(lastIndex)
                }
            }
        }
    }

    val lastContentLen = state.messages.lastOrNull()?.content?.length ?: 0
    val lastReasoningLen = state.messages.lastOrNull()?.reasoning?.length ?: 0
    val lastMessageId = state.messages.lastOrNull()?.id

    // 发送新消息或打开会话时定位到最新一条
    LaunchedEffect(lastMessageId) {
        if (lastMessageId != null) {
            val lastIndex = listState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) listState.scrollToItem(lastIndex)
        }
    }
    // 流式增长时仅在用户停留在底部附近才跟随，避免把向上翻阅的用户拽回底部
    LaunchedEffect(lastContentLen, lastReasoningLen, state.sending) {
        if (listState.isNearBottom(bottomThresholdPx)) {
            val lastIndex = listState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) listState.scrollToItem(lastIndex)
        }
    }
    // 滚动到顶部时加载更早历史消息
    val firstVisible = listState.firstVisibleItemIndex
    LaunchedEffect(firstVisible, state.hasOlderMessages) {
        if (firstVisible <= 1 && state.hasOlderMessages && !state.loadingOlder) {
            viewModel.loadOlderMessages()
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
                    if (state.sessionLoading) {
                        item(key = "session_loading") { ChatLoadingState("正在加载会话…") }
                    }
                    state.sessionError?.let { err ->
                        item(key = "session_error") {
                            ChatErrorState(
                                message = err,
                                onRetry = state.sessionId?.let { sid ->
                                    { viewModel.openSession(sid) }
                                }
                            )
                        }
                    }

                    if (state.hasOlderMessages || state.loadingOlder) {
                        item(key = "load_older") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (state.loadingOlder) "正在加载更早的消息…" else "上滑加载更早的消息",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextTertiary
                                )
                            }
                        }
                    }

                    items(state.messages, key = { it.id }) { message ->
                        MessageBubble(
                            message = message,
                            streaming = state.sending && message.id == state.messages.lastOrNull()?.id,
                            interactive = !state.sending && message.id == state.messages.lastOrNull()?.id,
                            onQuickReply = viewModel::pickQuickReply,
                            onCardReminder = viewModel::startReminderFromCard,
                            onAddToBox = viewModel::addDrugToBox,
                            onPickFromBox = {
                                viewModel.loadMedicineBox()
                                showBoxPicker = true
                            },
                            onPhotoSearch = {
                                viewModel.showToast("请前往「扫药」页拍照识别后再回来咨询")
                            }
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
                    onInputFocus = {
                        if (isAtBottom) scrollToLatest(animate = true)
                    },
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

            if (showBoxPicker) {
                AlertDialog(
                    onDismissRequest = { showBoxPicker = false },
                    title = { Text("从药箱选择药品", fontWeight = FontWeight.SemiBold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.boxLoading) {
                                ChatLoadingState("正在读取药箱…")
                            } else if (state.boxMedicines.isEmpty()) {
                                Text("药箱里还没有药品，可以先去「扫药」或手动添加。", color = TextSecondary)
                            } else {
                                state.boxMedicines.forEach { med ->
                                    Surface(
                                        onClick = {
                                            showBoxPicker = false
                                            viewModel.pickQuickReply(med.name, med.name)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = BrandTint,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = med.name,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Brand,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showBoxPicker = false }) { Text("关闭") }
                    }
                )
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

@Composable
private fun WelcomeCard(onPick: (String) -> Unit) {
    val promptIcons = listOf(
        Icons.Filled.Search,
        Icons.Filled.Favorite,
        Icons.Filled.Notifications,
        Icons.Filled.Psychology
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(26.dp), ambientColor = Brand.copy(alpha = 0.08f))
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color.White, Color(0xFFF4F9FF))
                )
            )
            .border(1.dp, Color.White, RoundedCornerShape(26.dp))
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Brush.linearGradient(listOf(Brand, BrandLighter))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Psychology,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(25.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = "MEDIWISE AI ASSISTANT",
                    style = MaterialTheme.typography.labelSmall,
                    color = Brand,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "你好，我是依尼",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "药品咨询 · 健康知识 · 用药提醒\n也可以随时和我聊聊",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            lineHeight = 22.sp
        )
        Spacer(Modifier.height(18.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.86f))
                .border(1.dp, AppBorder.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            ChatViewModel.quickPrompts.forEachIndexed { index, prompt ->
                Surface(
                    onClick = { onPick(prompt) },
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "快捷问法：$prompt" }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(BrandTint),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = promptIcons[index % promptIcons.size],
                                contentDescription = null,
                                tint = Brand,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Spacer(Modifier.width(11.dp))
                        Text(
                            text = prompt,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(
                            imageVector = Icons.Filled.ArrowForward,
                            contentDescription = null,
                            tint = TextTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    streaming: Boolean = false,
    interactive: Boolean = true,
    onQuickReply: (String, String) -> Unit = { _, _ -> },
    onCardReminder: (String, String?) -> Unit = { _, _ -> },
    onAddToBox: (String?, String) -> Unit = { _, _ -> },
    onPickFromBox: () -> Unit = {},
    onPhotoSearch: () -> Unit = {}
) {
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
                    else -> {
                        message.drugCard?.let { card ->
                            DrugCardView(
                                card = card,
                                onSetReminder = { drugName -> onCardReminder(drugName, card.libraryId) },
                                onAddToBox = { drugName -> onAddToBox(card.libraryId, drugName) }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        if (message.content.isNotBlank()) {
                            MarkdownContent(
                                markdown = message.content,
                                textColor = TextPrimary
                            )
                        }
                        if (message.interrupted) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "回复已中断，以上内容不完整",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                        message.quickReplies?.takeIf { it.isNotEmpty() }?.let { options ->
                            Spacer(Modifier.height(8.dp))
                            QuickReplyChips(
                                question = message.quickReplyQuestion,
                                options = options,
                                enabled = interactive && !streaming && message.selectedReplyLabel == null,
                                selectedLabel = message.selectedReplyLabel,
                                onPick = onQuickReply,
                                onPickFromBox = onPickFromBox,
                                onPhotoSearch = onPhotoSearch
                            )
                        }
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

/** 小卡片无图兜底图标。 */
@Composable
private fun DrugCardIconFallback() {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White)
            .border(1.dp, Brand.copy(alpha = 0.15f), RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = null,
            tint = Brand,
            modifier = Modifier.size(22.dp)
        )
    }
}

/** 药品小卡片：审核标识、名称层级与说明书摘要分区展示。 */
@Composable
private fun DrugCardView(
    card: DrugCardData,
    onSetReminder: (String) -> Unit = {},
    onAddToBox: (String) -> Unit = {}
) {
    var expanded by remember(card.name) { mutableStateOf(false) }
    val shownText = if (expanded) (card.detail ?: card.summary) else card.summary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(22.dp), ambientColor = Brand.copy(alpha = 0.10f))
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White)
            .border(1.dp, Brand.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(BrandTint.copy(alpha = 0.82f), Color.White)
                    )
                )
                .padding(horizontal = 16.dp, vertical = 15.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val cardImage = MediaUrls.resolve(card.imageUrl)
                if (cardImage != null) {
                    SubcomposeAsyncImage(
                        model = cardImage,
                        contentDescription = card.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(Color.White)
                            .border(1.dp, Brand.copy(alpha = 0.15f), RoundedCornerShape(13.dp))
                    ) {
                        when (painter.state) {
                            is AsyncImagePainter.State.Success -> SubcomposeAsyncImageContent()
                            else -> DrugCardIconFallback()
                        }
                    }
                } else {
                    DrugCardIconFallback()
                }
                Spacer(Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.name ?: "药品信息",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "药品说明书资料",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
            }
            Spacer(Modifier.height(11.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = Brand,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "系统已审核收录",
                    style = MaterialTheme.typography.labelSmall,
                    color = Brand,
                    fontWeight = FontWeight.SemiBold
                )
                card.section?.takeIf { it.isNotBlank() }?.let { section ->
                    Spacer(Modifier.width(8.dp))
                    Surface(shape = RoundedCornerShape(999.dp), color = Color.White.copy(alpha = 0.9f)) {
                        Text(
                            text = section,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            val sub = listOfNotNull(
                card.tradeName?.takeIf { it.isNotBlank() && it != card.name },
                card.genericName?.takeIf { it.isNotBlank() && it != card.name }
            ).distinct().joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(10.dp))
            }
            shownText?.takeIf { it.isNotBlank() }?.let { summary ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFF6F8FB))
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "药品资料",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        (card.detail ?: card.summary)?.takeIf { it.isNotBlank() && it != card.summary }?.let {
                            Surface(
                                onClick = { expanded = !expanded },
                                shape = RoundedCornerShape(999.dp),
                                color = BrandTint
                            ) {
                                Text(
                                    text = if (expanded) "收起" else "展开全部",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Brand,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        lineHeight = 20.sp
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = { onSetReminder(card.name ?: "") },
                    shape = RoundedCornerShape(12.dp),
                    color = Brand,
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Notifications,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "设置用药提醒",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Surface(
                    onClick = { onAddToBox(card.name ?: "") },
                    shape = RoundedCornerShape(12.dp),
                    color = BrandTint,
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = Brand,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "加入药箱",
                            style = MaterialTheme.typography.labelMedium,
                            color = Brand,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "详细解答见下方 · 用药请遵医嘱",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
    }
}

/** 引导选项卡片：清晰的选项列表，点选后作为用户消息回流工作流。 */
@Composable
private fun QuickReplyChips(
    question: String?,
    options: List<QuickReplyOption>,
    enabled: Boolean,
    selectedLabel: String? = null,
    onPick: (String, String) -> Unit,
    onPickFromBox: () -> Unit = {},
    onPhotoSearch: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.94f))
            .border(1.dp, AppBorder.copy(alpha = 0.75f), RoundedCornerShape(20.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(BrandTint),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Psychology,
                    contentDescription = null,
                    tint = Brand,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(9.dp))
            Text(
                text = question ?: "请选择一项继续",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 19.sp
            )
        }
        selectedLabel?.let { selected ->
            Spacer(Modifier.height(10.dp))
            Surface(shape = RoundedCornerShape(999.dp), color = BrandTint) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = Brand,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "已选择：$selected",
                        style = MaterialTheme.typography.labelMedium,
                        color = Brand,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { index, option ->
                val label = option.label ?: option.value ?: return@forEachIndexed
                val isSelected = selectedLabel != null && label == selectedLabel
                val itemEnabled = enabled && selectedLabel == null
                val highlighted = itemEnabled || isSelected
                Surface(
                    onClick = { onPick(label, option.value ?: label) },
                    enabled = itemEnabled,
                    shape = RoundedCornerShape(14.dp),
                    color = if (highlighted) Color(0xFFF4F8FE) else Color(0xFFF7F8FA),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (isSelected) Brand else if (highlighted) Brand.copy(alpha = 0.16f) else AppBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "选项：$label" }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (highlighted) BrandTint else ComposerChipIdle),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isSelected) "✓" else "${index + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (highlighted) Brand else TextTertiary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = label,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (highlighted) TextPrimary else TextTertiary,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        )
                        Icon(
                            imageVector = Icons.Filled.ArrowForward,
                            contentDescription = null,
                            tint = if (highlighted) Brand.copy(alpha = 0.7f) else TextTertiary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
        // 药品候选确认失败时的替代入口
        if (options.any { it.value == "都不是，换个药品" }) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = onPickFromBox,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White,
                    border = androidx.compose.foundation.BorderStroke(1.dp, Brand.copy(alpha = 0.22f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "从药箱选药",
                        style = MaterialTheme.typography.labelMedium,
                        color = Brand,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp)
                    )
                }
                Surface(
                    onClick = onPhotoSearch,
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White,
                    border = androidx.compose.foundation.BorderStroke(1.dp, Brand.copy(alpha = 0.22f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "拍照/拼音说明",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = Brand,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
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
    onInputFocus: () -> Unit,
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
                    .onFocusChanged { if (it.isFocused) onInputFocus() }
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
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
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
                }
                Spacer(Modifier.width(8.dp))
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
