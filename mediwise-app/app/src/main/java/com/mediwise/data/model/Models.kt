package com.mediwise.data.model

import com.google.gson.annotations.SerializedName

/** App 登录请求：账号 + 密码。 */
data class AppLoginRequest(
    @SerializedName("account") val account: String,
    @SerializedName("password") val password: String
)

/** App 注册请求：账号 + 密码 + 可选昵称。 */
data class AppRegisterRequest(
    @SerializedName("account") val account: String,
    @SerializedName("password") val password: String,
    @SerializedName("nickName") val nickName: String? = null
)

/** 登录响应，对应后端 LoginResponse。 */
data class LoginResult(
    @SerializedName("token") val token: String,
    @SerializedName("expiresIn") val expiresIn: Long = 0L,
    @SerializedName("user") val user: UserInfo
)

data class UserInfo(
    @SerializedName("id") val id: String,
    @SerializedName("nickName") val nickName: String? = null,
    @SerializedName("avatarUrl") val avatarUrl: String? = null,
    @SerializedName("gender") val gender: Int = 0,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("email") val email: String? = null,
    /** 登录账号；/me 返回 User 实体时带此字段 */
    @SerializedName("account") val account: String? = null
)

/** 首页看板，对应后端 DashboardResponse。 */
data class Dashboard(
    @SerializedName("reminders") val reminders: List<ReminderItem> = emptyList(),
    @SerializedName("logs") val logs: List<LogItem> = emptyList(),
    @SerializedName("totalReminders") val totalReminders: Int = 0,
    @SerializedName("takenCount") val takenCount: Int = 0,
    @SerializedName("overdueCount") val overdueCount: Int = 0
)

data class ReminderItem(
    @SerializedName("id") val id: Long,
    @SerializedName("medicineName") val medicineName: String? = null,
    @SerializedName("time") val time: String? = null,
    @SerializedName("doseText") val doseText: String? = null,
    @SerializedName("status") val status: String? = null,
    @SerializedName("mealTiming") val mealTiming: String? = null,
    @SerializedName("repeatMode") val repeatMode: String? = null,
    @SerializedName("customWeekdays") val customWeekdays: String? = null
)

data class LogItem(
    @SerializedName("reminderId") val reminderId: Long? = null,
    @SerializedName("date") val date: String? = null,
    @SerializedName("takenAt") val takenAt: String? = null
)

/** 服药打卡请求。 */
data class TakeMedicineRequest(
    @SerializedName("reminderId") val reminderId: Long,
    @SerializedName("date") val date: String
)

/** 积分钱包（/api/points/wallet）。 */
data class PointsWallet(
    @SerializedName("userId") val userId: String? = null,
    @SerializedName("pointsBalance") val pointsBalance: Int = 0
)
