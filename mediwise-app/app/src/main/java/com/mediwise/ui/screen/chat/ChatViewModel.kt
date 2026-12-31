package com.mediwise.ui.screen.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mediwise.data.local.ChatCacheStore
import com.mediwise.data.local.ChatPinStore
import com.mediwise.data.model.UserMedicine
import com.mediwise.data.model.AiChatMessageDto
import com.mediwise.data.model.AiChatSendRequest
import com.mediwise.data.model.AiChatSession
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.ChatStreamClient
import com.mediwise.data.remote.ChatStreamEvent
import com.mediwise.data.remote.DrugCardData
import com.mediwise.data.remote.QuickReplyOption
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.remote.apiCall
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.toSafeErrorMessage
import com.mediwise.data.remote.ErrorMessageConstants

/** 一条聊天消息。 */
data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val role: Role,
    val content: String,
    val reasoning: String? = null,
    val isError: Boolean = false,
    /** 工作流下发的药品小卡片（药品咨询板块） */
    val drugCard: DrugCardData? = null,
    /** 工作流下发的引导选项（健康知识板块），点选后作为用户消息回流 */
    val quickReplyQuestion: String? = null,
    val quickReplies: List<QuickReplyOption>? = null,
    /** 用户在本消息的选项中选中的标签（选择态展示） */
    val selectedReplyLabel: String? = null
) {
    enum class Role { USER, ASSISTANT }
}

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val sending: Boolean = false,
    val sessionId: Long? = null,
    val sessionTitle: String? = null,
    val deepThinking: Boolean = false,
    val webSearch: Boolean = false,
    val sessions: List<AiChatSession> = emptyList(),
    val pinnedIds: Set<Long> = emptySet(),
    val sessionsLoading: Boolean = false,
    val loadingOlder: Boolean = false,
    val hasOlderMessages: Boolean = false,
    val loadedMessageCount: Int = 0,
    val sessionLoading: Boolean = false,
    val sessionError: String? = null,
    val boxMedicines: List<UserMedicine> = emptyList(),
    val boxLoading: Boolean = false,
    val showHistory: Boolean = false,
    val toast: String? = null,
    val unauthorized: Boolean = false
) {
    val canSend: Boolean get() = input.isNotBlank() && !sending
    val showQuickPrompts: Boolean get() = messages.isEmpty() && !sending
}

/**
 * 依尼用药咨询：会话发送 + 历史侧栏（搜索 / 置顶 / 批量删除）。
 */
class ChatViewModel(
    private val api: ApiService,
    private val pinStore: ChatPinStore,
    private val streamClient: ChatStreamClient,
    private val cacheStore: ChatCacheStore,
    private val onRemindersChanged: () -> Unit = {}
) : ViewModel() {

    private val gson = Gson()
    private var streamJob: Job? = null
    /** 从药品卡片进入设置提醒时携带的药品库 id */
    private var pendingLibraryId: Long? = null

    private val _state = MutableStateFlow(
        ChatUiState(
            messages = emptyList(),
            pinnedIds = pinStore.getPinnedIds()
        )
    )
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    fun onInputChange(v: String) = _state.update { it.copy(input = v) }

    fun toggleDeepThinking() = _state.update { it.copy(deepThinking = !it.deepThinking) }

    fun toggleWebSearch() = _state.update { it.copy(webSearch = !it.webSearch) }

    fun consumeToast() = _state.update { it.copy(toast = null) }

    fun showToast(message: String) = _state.update { it.copy(toast = message) }

    /** 候选确认失败时的替代入口：打开药箱选药。 */
    fun loadMedicineBox() {
        viewModelScope.launch {
            _state.update { it.copy(boxLoading = true) }
            try {
                val list = apiCall { api.listMedicines() }
                _state.update { it.copy(boxMedicines = list, boxLoading = false) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(boxLoading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(boxLoading = false, toast = e.toUserMessage(ErrorMessageConstants.LOAD_MEDICINE_BOX_FAILED)) }
            }
        }
    }

    private fun saveCache(sessionId: Long?, messages: List<ChatMessage>) {
        if (sessionId == null) return
        val dtos = messages.map { m ->
            AiChatMessageDto(
                role = if (m.role == ChatMessage.Role.USER) "user" else "assistant",
                content = m.content,
                drugCard = m.drugCard,
                quickReplyQuestion = m.quickReplyQuestion,
                quickReplies = m.quickReplies
            )
        }
        cacheStore.save(sessionId, dtos)
    }

    fun openHistory() {
        _state.update { it.copy(showHistory = true) }
        loadSessions()
    }

    fun closeHistory() = _state.update { it.copy(showHistory = false) }

    fun newChat() {
        stopGenerating()
        _state.update {
            it.copy(
                messages = emptyList(),
                sessionId = null,
                sessionTitle = null,
                input = "",
                sending = false,
                loadingOlder = false,
                hasOlderMessages = false,
                loadedMessageCount = 0,
                showHistory = false
            )
        }
    }

    /** 主动停止流式生成：取消协程即刻断流，已输出的内容保留在消息列表。 */
    fun stopGenerating() {
        streamJob?.cancel()
        streamJob = null
        _state.update { state ->
            // 若还没收到任何正文/思考，清理掉空的占位气泡
            val cleaned = state.messages.filterNot {
                it.role == ChatMessage.Role.ASSISTANT &&
                    it.content.isBlank() &&
                    it.reasoning.isNullOrBlank() &&
                    !it.isError
            }
            state.copy(sending = false, messages = cleaned)
        }
    }

    fun sendQuickPrompt(text: String) {
        _state.update { it.copy(input = text) }
        send()
    }

    /** 药品卡片「设置用药提醒」：带上药品库 id 进入提醒 Agent，后端会自动加药箱。 */
    fun startReminderFromCard(drugName: String, libraryId: String?) {
        pendingLibraryId = libraryId?.toLongOrNull()
        _state.update { it.copy(input = "帮我设置「$drugName」的用药提醒") }
        send()
    }

    /** 药品卡片「加入药箱」。 */
    fun addDrugToBox(libraryId: String?, drugName: String) {
        val id = libraryId?.toLongOrNull()
        if (id == null) {
            _state.update { it.copy(toast = "该药品暂不支持直接加入药箱") }
            return
        }
        viewModelScope.launch {
            try {
                val added = apiCall { api.addMedicineFromLibrary(id) }
                _state.update { it.copy(toast = "已加入药箱：${added.name ?: drugName}") }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(toast = e.toUserMessage(ErrorMessageConstants.ADD_TO_BOX_FAILED)) }
            }
        }
    }

    /** 点选引导选项：先记录选择态，再把 option.value 作为用户消息发送。 */
    fun pickQuickReply(label: String, value: String) {
        _state.update { state ->
            val targetId = state.messages.lastOrNull { it.role == ChatMessage.Role.ASSISTANT }?.id
            state.copy(
                messages = state.messages.map { m ->
                    if (m.id == targetId && m.selectedReplyLabel == null) {
                        m.copy(selectedReplyLabel = label)
                    } else m
                },
                input = value
            )
        }
        send()
    }

    /** 加载更早的历史消息（滚动到顶部触发）。 */
    fun loadOlderMessages() {
        val s = _state.value
        val sid = s.sessionId ?: return
        if (s.loadingOlder || !s.hasOlderMessages) return
        viewModelScope.launch {
            _state.update { it.copy(loadingOlder = true) }
            try {
                val page = apiCall { api.chatMessages(sid, s.loadedMessageCount, PAGE_SIZE) }
                val older = page.messages.orEmpty().mapNotNull { dtoToMessage(it) }
                _state.update { state ->
                    if (state.sessionId != sid) return@update state
                    state.copy(
                        messages = older + state.messages,
                        hasOlderMessages = page.hasMore,
                        loadedMessageCount = state.loadedMessageCount + page.messages.orEmpty().size,
                        loadingOlder = false
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loadingOlder = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loadingOlder = false, toast = e.toUserMessage(ErrorMessageConstants.LOAD_CHAT_HISTORY_FAILED)) }
            }
        }
    }

    fun send() {
        val s = _state.value
        if (!s.canSend) return
        val text = s.input.trim()
        val libraryId = pendingLibraryId
        pendingLibraryId = null
        val assistantMsgId = java.util.UUID.randomUUID().toString()

        _state.update {
            it.copy(
                messages = it.messages +
                    ChatMessage(role = ChatMessage.Role.USER, content = text) +
                    ChatMessage(id = assistantMsgId, role = ChatMessage.Role.ASSISTANT, content = ""),
                input = "",
                sending = true
            )
        }

        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            val req = AiChatSendRequest(
                sessionId = s.sessionId,
                message = text,
                deepThinking = s.deepThinking,
                webSearch = s.webSearch,
                libraryId = libraryId
            )
            streamClient.stream(req).collect { event ->
                when (event) {
                    is ChatStreamEvent.Ready -> {
                        if (event.sessionId != null) {
                            _state.update { it.copy(sessionId = event.sessionId) }
                        }
                    }
                    is ChatStreamEvent.ThinkDelta -> {
                        _state.update { state ->
                            state.copy(
                                messages = state.messages.map { m ->
                                    if (m.id == assistantMsgId) {
                                        m.copy(reasoning = (m.reasoning ?: "") + event.text)
                                    } else m
                                }
                            )
                        }
                    }
                    is ChatStreamEvent.ContentDelta -> {
                        _state.update { state ->
                            state.copy(
                                messages = state.messages.map { m ->
                                    if (m.id == assistantMsgId) {
                                        m.copy(content = m.content + event.text)
                                    } else m
                                }
                            )
                        }
                    }
                    is ChatStreamEvent.DrugCard -> {
                        _state.update { state ->
                            val targetId = state.messages.lastOrNull { it.role == ChatMessage.Role.ASSISTANT }?.id
                            state.copy(
                                messages = state.messages.map { m ->
                                    if (m.id == targetId) m.copy(drugCard = event.card) else m
                                }
                            )
                        }
                    }
                    is ChatStreamEvent.QuickReply -> {
                        _state.update { state ->
                            val targetId = state.messages.lastOrNull { it.role == ChatMessage.Role.ASSISTANT }?.id
                            state.copy(
                                messages = state.messages.map { m ->
                                    if (m.id == targetId) {
                                        m.copy(quickReplyQuestion = event.question, quickReplies = event.options)
                                    } else m
                                }
                            )
                        }
                    }
                    is ChatStreamEvent.Title -> {
                        _state.update { it.copy(sessionTitle = event.title) }
                    }
                    is ChatStreamEvent.Unauthorized -> {
                        _state.update { it.copy(sending = false, unauthorized = true) }
                    }
                    is ChatStreamEvent.Error -> {
                        _state.update { state ->
                            state.copy(
                                sending = false,
                                messages = state.messages.map { m ->
                                    if (m.id == assistantMsgId && m.content.isBlank()) {
                                        m.copy(content = event.message.toSafeErrorMessage(ErrorMessageConstants.CHAT_REPLY_FAILED), isError = true)
                                    } else m
                                }
                            )
                        }
                    }
                    is ChatStreamEvent.ReminderChanged -> {
                        onRemindersChanged()
                    }
                    is ChatStreamEvent.Finished -> {
                        _state.update { state ->
                            val updated = state.messages.map { m ->
                                if (m.id == assistantMsgId && m.content.isBlank() && !m.isError) {
                                    m.copy(content = "抱歉，我没有理解你的问题。")
                                } else m
                            }
                            state.copy(sending = false, messages = updated)
                        }
                    }
                }
            }
            // 流正常结束兜底复位 sending
            _state.update { if (it.sending) it.copy(sending = false) else it }
            saveCache(_state.value.sessionId, _state.value.messages)
            streamJob = null
        }
    }

    fun loadSessions() {
        viewModelScope.launch {
            _state.update { it.copy(sessionsLoading = true) }
            try {
                val list = apiCall { api.chatSessions() }
                _state.update {
                    it.copy(
                        sessions = list.sortedByDescending { s -> s.updatedAt ?: s.createdAt },
                        pinnedIds = pinStore.getPinnedIds(),
                        sessionsLoading = false
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(sessionsLoading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        sessionsLoading = false,
                        toast = e.toUserMessage(ErrorMessageConstants.LOAD_SESSIONS_FAILED)
                    )
                }
            }
        }
    }

    fun openSession(sessionId: Long) {
        viewModelScope.launch {
            _state.update { it.copy(sending = true, showHistory = false, sessionLoading = true, sessionError = null) }
            try {
                val session = apiCall { api.chatSession(sessionId) }
                val page = apiCall { api.chatMessages(sessionId, 0, PAGE_SIZE) }
                val msgs = page.messages.orEmpty().mapNotNull { dtoToMessage(it) }
                val finalMsgs = msgs
                _state.update {
                    it.copy(
                        sending = false,
                        sessionLoading = false,
                        sessionError = null,
                        sessionId = session.id,
                        sessionTitle = session.title,
                        messages = finalMsgs,
                        hasOlderMessages = page.hasMore,
                        loadedMessageCount = page.messages.orEmpty().size,
                        loadingOlder = false
                    )
                }
                saveCache(session.id, finalMsgs)
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(sending = false, sessionLoading = false, unauthorized = true) }
            } catch (e: Exception) {
                // 离线兜底：读取本地缓存
                val cached = cacheStore.load(sessionId).mapNotNull { dtoToMessage(it) }
                _state.update {
                    it.copy(
                        sending = false,
                        sessionLoading = false,
                        sessionError = e.toUserMessage(ErrorMessageConstants.OPEN_SESSION_FAILED),
                        sessionId = sessionId,
                        messages = if (cached.isEmpty()) it.messages else cached,
                        toast = if (cached.isEmpty()) e.toUserMessage(ErrorMessageConstants.OPEN_SESSION_FAILED) else "当前网络不可用，已展示本地缓存"
                    )
                }
            }
        }
    }

    fun deleteSession(sessionId: Long) {
        deleteSessions(setOf(sessionId))
    }

    /** 重命名历史会话；若正在查看该会话，同步顶栏标题。 */
    fun renameSession(sessionId: Long, title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            try {
                val updated = apiCall {
                    api.renameChatSession(sessionId, mapOf("title" to trimmed.take(40)))
                }
                val newTitle = updated.title?.takeIf { it.isNotBlank() } ?: trimmed
                _state.update { state ->
                    state.copy(
                        sessions = state.sessions.map {
                            if (it.id == sessionId) it.copy(title = newTitle) else it
                        },
                        sessionTitle = if (state.sessionId == sessionId) newTitle else state.sessionTitle,
                        toast = "已重命名"
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(toast = e.toUserMessage(ErrorMessageConstants.RENAME_FAILED)) }
            }
        }
    }

    /** 批量删除；同时清掉本地置顶标记。 */
    fun deleteSessions(ids: Set<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            try {
                ids.forEach { id -> apiCall { api.deleteChatSession(id) } }
                pinStore.unpin(ids)
                _state.update { state ->
                    val cleared = if (state.sessionId != null && state.sessionId in ids) {
                        state.copy(
                            sessionId = null,
                            sessionTitle = null,
                            messages = emptyList()
                        )
                    } else state
                    cleared.copy(
                        sessions = cleared.sessions.filterNot { it.id in ids },
                        pinnedIds = pinStore.getPinnedIds(),
                        toast = if (ids.size == 1) "已删除会话" else "已删除 ${ids.size} 个会话"
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(toast = e.toUserMessage(ErrorMessageConstants.DELETE_FAILED)) }
            }
        }
    }

    /**
     * 管理模式底部「置顶」：
     * - 若选中项尚未全部置顶 → 置顶；
     * - 若已全部置顶 → 取消置顶。
     */
    fun pinOrUnpinSessions(ids: Set<Long>) {
        if (ids.isEmpty()) return
        val current = pinStore.getPinnedIds()
        if (ids.all { it in current }) {
            pinStore.unpin(ids)
        } else {
            pinStore.pin(ids)
        }
        _state.update { it.copy(pinnedIds = pinStore.getPinnedIds()) }
    }

    private fun dtoToMessage(dto: AiChatMessageDto): ChatMessage? {
        val content = dto.content?.takeIf { it.isNotBlank() } ?: return null
        val role = when (dto.role?.lowercase()) {
            "user" -> ChatMessage.Role.USER
            "assistant" -> ChatMessage.Role.ASSISTANT
            else -> return null
        }
        return ChatMessage(
            role = role,
            content = content,
            drugCard = dto.drugCard,
            quickReplyQuestion = dto.quickReplyQuestion,
            quickReplies = dto.quickReplies
        )
    }

    private fun parseMessages(raw: String?): List<ChatMessage> {
        if (raw.isNullOrBlank() || raw == "[]") return emptyList()
        return try {
            val type = object : TypeToken<List<AiChatMessageDto>>() {}.type
            val list: List<AiChatMessageDto> = gson.fromJson(raw, type) ?: emptyList()
            list.mapNotNull { dto ->
                val content = dto.content?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val role = when (dto.role?.lowercase()) {
                    "user" -> ChatMessage.Role.USER
                    "assistant" -> ChatMessage.Role.ASSISTANT
                    else -> return@mapNotNull null
                }
                ChatMessage(
                    role = role,
                    content = content,
                    drugCard = dto.drugCard,
                    quickReplyQuestion = dto.quickReplyQuestion,
                    quickReplies = dto.quickReplies
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val PAGE_SIZE = 20

        val quickPrompts = listOf(
            "999复方感冒灵颗粒怎么服用？",
            "感冒发烧期间要注意什么？",
            "帮我设置用药提醒",
            "你好，介绍一下你自己"
        )

        fun welcomeMessage() = ChatMessage(
            role = ChatMessage.Role.ASSISTANT,
            content = "你好，我是「依尼」，你的用药咨询助手。\n\n可以问我用法用量、漏服处理、药物相互作用或注意事项。我会尽量基于可靠资料回答；若资料不足，我会如实说明。\n\n提醒：建议仅供参考，不能替代医生或药师的面诊。"
        )
    }
}
