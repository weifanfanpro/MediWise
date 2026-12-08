package com.mediwise.data.repository

import com.mediwise.data.local.TokenStore
import com.mediwise.data.local.ViewScopeStore
import com.mediwise.data.model.Dashboard
import com.mediwise.data.model.PointsWallet
import com.mediwise.data.model.TakeMedicineRequest
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.apiCall
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 首页看板与服药打卡。
 *
 * 传入 [viewScopeStore] 后，查询会带上家庭代看的 targetUserId，
 * 使首页随视角切换展示对应家人的数据。
 */
class HomeRepository(
    private val api: ApiService,
    private val tokenStore: TokenStore,
    private val viewScopeStore: ViewScopeStore? = null
) {

    /** 当前应该传给后端的 targetUserId；本人视角返回 null。 */
    private fun target(): String? =
        viewScopeStore?.targetUserId(tokenStore.accountId)

    suspend fun loadDashboard(): Dashboard =
        apiCall(tokenStore) { api.dashboard(target()) }

    suspend fun loadMissedStats(): Map<String, Any?> =
        apiCall(tokenStore) { api.missedStats(target()) }

    suspend fun loadLowStockSummary(): Map<String, Any?> =
        apiCall(tokenStore) { api.lowStockSummary(target()) }

    suspend fun loadHistory(days: Int? = null): List<Map<String, Any?>> =
        apiCall(tokenStore) { api.history(days, target()) }

    suspend fun loadWallet(): PointsWallet = apiCall(tokenStore) { api.wallet() }

    /** 服药打卡。日期格式 yyyy-MM-dd，与后端 ReminderLog.date 一致。 */
    suspend fun takeMedicine(reminderId: Long): Map<String, Any> {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
        return apiCall(tokenStore) { api.takeMedicine(TakeMedicineRequest(reminderId, today)) }
    }
}
