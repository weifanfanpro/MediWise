package com.mediwise.ui.screen.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mediwise.data.model.AiChatMessageDto
import com.mediwise.data.model.AiChatSendRequest
import com.mediwise.data.model.AiChatSession
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.remote.apiCall
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 一条聊天消息。 */
data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val role: Role,
    val content: String,
    val reasoning: String? = null,
    val isError: Boolean = false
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
    val sessionsLoading: Boolean = false,
    val showHistory: Boolean = false,
    val toast: String? = null,
    val unauthorized: Boolean = false
) {
    val canSend: Boolean get() = input.isNotBlank() && !sending
    val showQuickPrompts: Boolean get() = messages.size <= 1 && !sending
}

/**
 * 依尼用药咨询：会话发送 + 历史会话管理。
 * 后端 ai-chat 接口为非流式。
 */
class ChatViewModel(private val api: ApiService) : ViewModel() {

    private val gson = Gson()

    private val _state = MutableStateFlow(
        ChatUiState(messages = listOf(welcomeMessage()))
    )
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    fun onInputChange(v: String) = _state.update { it.copy(input = v) }

    fun toggleDeepThinking() = _state.update { it.copy(deepThinking = !it.deepThinking) }

    fun toggleWebSearch() = _state.update { it.copy(webSearch = !it.webSearch) }

    fun consumeToast() = _state.update { it.copy(toast = null) }

    fun openHistory() {
        _state.update { it.copy(showHistory = true) }
        loadSessions()
    }

    fun closeHistory() = _state.update { it.copy(showHistory = false) }

    fun newChat() {
        _state.update {
            it.copy(
                messages = listOf(welcomeMessage()),
                sessionId = null,
                sessionTitle = null,
                input = "",
                sending = false,
                showHistory = false
            )
        }
    }

    fun sendQuickPrompt(text: String) {
        _state.update { it.copy(input = text) }
        send()
    }

    fun send() {
        val s = _state.value
        if (!s.canSend) return
        val text = s.input.trim()

        _state.update {
            it.copy(
                messages = it.messages + ChatMessage(role = ChatMessage.Role.USER, content = text),
                input = "",
                sending = true
            )
        }

        viewModelScope.launch {
            try {
                val resp = apiCall {
                    api.sendChat(
                        AiChatSendRequest(
                            sessionId = s.sessionId,
                            message = text,
                            deepThinking = s.deepThinking,
                            webSearch = s.webSearch
                        )
                    )
                }
                val content = resp.content?.takeIf { it.isNotBlank() } ?: "抱歉，我没有理解你的问题。"
                _state.update {
                    it.copy(
                        sending = false,
                        sessionId = resp.sessionId ?: it.sessionId,
                        sessionTitle = resp.title ?: it.sessionTitle,
                        messages = it.messages + ChatMessage(
                            role = ChatMessage.Role.ASSISTANT,
                            content = content,
                            reasoning = resp.reasoning?.takeIf { r -> r.isNotBlank() }
                        )
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(sending = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        sending = false,
                        messages = it.messages + ChatMessage(
                            role = ChatMessage.Role.ASSISTANT,
                            content = "请求失败：${e.message ?: "请稍后重试"}",
                            isError = true
                        )
                    )
                }
            }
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
                        sessionsLoading = false
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(sessionsLoading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        sessionsLoading = false,
                        toast = e.message ?: "加载会话失败"
                    )
                }
            }
        }
    }

    fun openSession(sessionId: Long) {
        viewModelScope.launch {
            _state.update { it.copy(sending = true, showHistory = false) }
            try {
                val session = apiCall { api.chatSession(sessionId) }
                val msgs = parseMessages(session.messages)
                _state.update {
                    it.copy(
                        sending = false,
                        sessionId = session.id,
                        sessionTitle = session.title,
                        messages = if (msgs.isEmpty()) listOf(welcomeMessage()) else msgs
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(sending = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        sending = false,
                        toast = e.message ?: "打开会话失败"
                    )
                }
            }
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            try {
                apiCall { api.deleteChatSession(sessionId) }
                _state.update { state ->
                    val cleared = if (state.sessionId == sessionId) {
                        state.copy(
                            sessionId = null,
                            sessionTitle = null,
                            messages = listOf(welcomeMessage())
                        )
                    } else state
                    cleared.copy(
                        sessions = cleared.sessions.filterNot { it.id == sessionId },
                        toast = "已删除会话"
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(toast = e.message ?: "删除失败") }
            }
        }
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
                ChatMessage(role = role, content = content)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        val quickPrompts = listOf(
            "漏服一次药怎么办？",
            "饭前饭后怎么吃更合适？",
            "两种药能一起吃吗？",
            "常见感冒药要注意什么？"
        )

        fun welcomeMessage() = ChatMessage(
            role = ChatMessage.Role.ASSISTANT,
            content = "你好，我是「依尼」，你的用药咨询助手。\n\n可以问我用法用量、漏服处理、药物相互作用或注意事项。我会尽量基于可靠资料回答；若资料不足，我会如实说明。\n\n提醒：建议仅供参考，不能替代医生或药师的面诊。"
        )
    }
}
