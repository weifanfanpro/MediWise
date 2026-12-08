package com.mediwise.ui.screen.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.AiChatSendRequest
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
    val role: Role,
    val content: String,
    val reasoning: String? = null
) {
    enum class Role { USER, ASSISTANT }
}

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val sending: Boolean = false,
    val sessionId: Long? = null,
    val unauthorized: Boolean = false
) {
    val canSend: Boolean get() = input.isNotBlank() && !sending
}

/**
 * AI 用药咨询，对应后端 /api/ai-chat/send。
 * 后端为非流式接口：一次性返回完整回复。
 */
class ChatViewModel(private val api: ApiService) : ViewModel() {

    private val _state = MutableStateFlow(
        ChatUiState(
            messages = listOf(
                ChatMessage(
                    ChatMessage.Role.ASSISTANT,
                    "你好，我是智药助理的 AI 用药助手。可以问我用药方法、药物相互作用、服药注意事项等问题。\n\n注意：我的建议仅供参考，不能替代医生的诊断。"
                )
            )
        )
    )
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    fun onInputChange(v: String) = _state.update { it.copy(input = v) }

    fun send() {
        val s = _state.value
        if (!s.canSend) return
        val text = s.input.trim()

        _state.update {
            it.copy(
                messages = it.messages + ChatMessage(ChatMessage.Role.USER, text),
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
                            message = text
                        )
                    )
                }
                val content = resp.content?.takeIf { it.isNotBlank() } ?: "抱歉，我没有理解你的问题。"
                _state.update {
                    it.copy(
                        sending = false,
                        sessionId = resp.sessionId ?: it.sessionId,
                        messages = it.messages + ChatMessage(
                            ChatMessage.Role.ASSISTANT,
                            content,
                            resp.reasoning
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
                            ChatMessage.Role.ASSISTANT,
                            "请求失败：${e.message ?: "请稍后重试"}"
                        )
                    )
                }
            }
        }
    }
}
