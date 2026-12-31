package com.mediwise.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mediwise.data.model.AiChatMessageDto

/**
 * 会话消息本地缓存：断网或接口失败时可展示最近一次加载/生成的会话。
 */
class ChatCacheStore(context: Context) {
    private val prefs = context.getSharedPreferences("chat_cache", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun save(sessionId: Long, messages: List<AiChatMessageDto>) {
        prefs.edit().putString("session_$sessionId", gson.toJson(messages)).apply()
    }

    fun load(sessionId: Long): List<AiChatMessageDto> {
        val raw = prefs.getString("session_$sessionId", null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<AiChatMessageDto>>() {}.type
            gson.fromJson(raw, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** 删除指定会话的本地缓存（删除会话或清理隐私数据时同步调用）。 */
    fun delete(sessionId: Long) {
        prefs.edit().remove("session_$sessionId").apply()
    }

    /** 清空全部会话本地缓存（如退出登录时调用）。 */
    fun clearAll() {
        prefs.edit().clear().apply()
    }
}
