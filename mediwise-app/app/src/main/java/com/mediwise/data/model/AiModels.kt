package com.mediwise.data.model

import com.google.gson.annotations.SerializedName
import com.mediwise.data.remote.DrugCardData
import com.mediwise.data.remote.QuickReplyOption

/** AI 会话，对应后端 AiChatSession。 */
data class AiChatSession(
    @SerializedName("id") val id: Long,
    @SerializedName("userId") val userId: String? = null,
    @SerializedName("title") val title: String? = null,
    /** 后端存 JSON 字符串：[{role,content,drugCard?,quickReplies?}, ...]，不含 system。 */
    @SerializedName("messages") val messages: String? = null,
    @SerializedName("createdAt") val createdAt: String? = null,
    @SerializedName("updatedAt") val updatedAt: String? = null
)

/** 会话消息条目（解析 messages JSON 用）。 */
data class AiChatMessageDto(
    @SerializedName("role") val role: String? = null,
    @SerializedName("content") val content: String? = null,
    @SerializedName("drugCard") val drugCard: DrugCardData? = null,
    @SerializedName("quickReplyQuestion") val quickReplyQuestion: String? = null,
    @SerializedName("quickReplies") val quickReplies: List<QuickReplyOption>? = null,
    /** 服务端回写的用户在该卡片已选中的选项 label（持久化，刷新后仍显示已选择） */
    @SerializedName("selectedReplyLabel") val selectedReplyLabel: String? = null,
    /** 后端消息状态：COMPLETE / INTERRUPTED / FAILED */
    @SerializedName("status") val status: String? = null,
    @SerializedName("isError") val isError: Boolean? = null
)

/** 会话消息分页结果。 */
data class AiChatMessagePage(
    @SerializedName("messages") val messages: List<AiChatMessageDto>? = null,
    @SerializedName("total") val total: Int = 0,
    @SerializedName("hasMore") val hasMore: Boolean = false
)

/** 发送消息请求。 */
data class AiChatSendRequest(
    @SerializedName("sessionId") val sessionId: Long? = null,
    @SerializedName("message") val message: String,
    @SerializedName("deepThinking") val deepThinking: Boolean = false,
    @SerializedName("webSearch") val webSearch: Boolean = false,
    @SerializedName("consultMedicineId") val consultMedicineId: Long? = null,
    /** 从药品卡片进入时携带的平台药品库 id */
    @SerializedName("libraryId") val libraryId: Long? = null,
    /** 是否启用知识库 RAG 检索；null 时后端按默认策略处理，用户可在聊天页开关控制 */
    @SerializedName("useKnowledgeBase") val useKnowledgeBase: Boolean? = null
)

/** AI 回复。 */
data class AiChatResponse(
    @SerializedName("sessionId") val sessionId: Long? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("content") val content: String? = null,
    @SerializedName("reasoning") val reasoning: String? = null,
    @SerializedName("deepThinking") val deepThinking: Boolean? = null,
    @SerializedName("suggestion") val suggestion: Suggestion? = null
) {
    data class Suggestion(
        @SerializedName("reasonable") val reasonable: Boolean? = null,
        @SerializedName("summary") val summary: String? = null,
        @SerializedName("suggestedDailyFrequency") val suggestedDailyFrequency: Int? = null,
        @SerializedName("suggestedTimes") val suggestedTimes: List<String>? = null,
        @SerializedName("suggestedDoseText") val suggestedDoseText: String? = null,
        @SerializedName("suggestedMealTiming") val suggestedMealTiming: String? = null,
        @SerializedName("notes") val notes: String? = null
    )
}

/** 更新资料请求：未传字段保持不变，空串可清空电话/邮箱。 */
data class UpdateProfileRequest(
    @SerializedName("nickName") val nickName: String? = null,
    @SerializedName("avatarUrl") val avatarUrl: String? = null,
    @SerializedName("gender") val gender: Int? = null,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("email") val email: String? = null
)
