package com.mediwise.data.repository

import com.mediwise.data.local.TokenStore
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.apiCall

/**
 * 意见反馈。
 */
class FeedbackRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    /** 提交反馈内容（后端限制 500 字以内）。 */
    suspend fun submit(content: String) {
        apiCall(tokenStore) { api.submitFeedback(mapOf("content" to content)) }
    }
}
