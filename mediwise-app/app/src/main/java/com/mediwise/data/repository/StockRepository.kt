package com.mediwise.data.repository

import com.mediwise.data.local.TokenStore
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.apiCall

/** 余量监控条目。 */
data class LowStockItem(
    val id: Long,
    val name: String,
    val totalAmountText: String?,
    val daysLeft: Int?
) {
    /** 余量等级：<=3 天紧急，<=7 天偏低，其余充足 */
    val level: StockLevel
        get() = when {
            daysLeft == null -> StockLevel.UNKNOWN
            daysLeft <= 3 -> StockLevel.LOW
            daysLeft <= 7 -> StockLevel.WARNING
            else -> StockLevel.ENOUGH
        }
}

enum class StockLevel(val text: String) {
    LOW("余量紧急"),
    WARNING("余量偏低"),
    ENOUGH("余量充足"),
    UNKNOWN("无法估算")
}

/**
 * 药品余量监控。对应小程序 pages/stock-monitor。
 *
 * 数据来自后端 /api/app/dashboard/low-stock，后端按「剩余量 ÷ 每日用量」计算可用天数。
 */
class StockRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    /** 预警汇总：阈值天数、预警条数、Top 明细。 */
    suspend fun summary(targetUserId: String? = null): Pair<Int, Int> {
        val data = apiCall(tokenStore) { api.lowStockSummary(targetUserId) }
        val threshold = (data["thresholdDays"] as? Number)?.toInt() ?: 3
        val count = (data["count"] as? Number)?.toInt() ?: 0
        return threshold to count
    }

    /** 低余量药品明细。 */
    suspend fun list(targetUserId: String? = null): List<LowStockItem> {
        val raw = apiCall(tokenStore) { api.lowStock(targetUserId) }
        return raw.mapNotNull { map ->
            val id = (map["id"] as? Number)?.toLong() ?: return@mapNotNull null
            LowStockItem(
                id = id,
                name = map["name"]?.toString() ?: "未命名药品",
                totalAmountText = map["totalAmountText"]?.toString(),
                daysLeft = (map["daysLeft"] as? Number)?.toInt()
            )
        }
    }
}
