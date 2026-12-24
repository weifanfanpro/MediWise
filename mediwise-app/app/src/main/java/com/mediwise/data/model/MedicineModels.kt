package com.mediwise.data.model

import com.google.gson.annotations.SerializedName

/** 我的药箱条目，对应后端 UserMedicine（列表用）。 */
data class UserMedicine(
    @SerializedName("id") val id: Long,
    @SerializedName("ownerUserId") val ownerUserId: String? = null,
    @SerializedName("medicineId") val medicineId: Long? = null,
    @SerializedName("name") val name: String = "",
    @SerializedName("rule") val rule: String? = null,
    @SerializedName("isQuantifiable") val isQuantifiable: Boolean? = null,
    @SerializedName("doseText") val doseText: String? = null,
    @SerializedName("totalAmountText") val totalAmountText: String? = null,
    @SerializedName("createdAt") val createdAt: String? = null
)

/**
 * 药箱详情：聚合 user_medicines + medicines 药档。
 * GET/PUT /api/app/user-medicine/{id} 返回此结构。
 */
data class UserMedicineDetail(
    @SerializedName("id") val id: Long,
    @SerializedName("ownerUserId") val ownerUserId: String? = null,
    @SerializedName("medicineId") val medicineId: Long? = null,
    @SerializedName("name") val name: String = "",
    @SerializedName("rule") val rule: String? = null,
    @SerializedName("isQuantifiable") val isQuantifiable: Boolean? = null,
    @SerializedName("doseText") val doseText: String? = null,
    @SerializedName("totalAmountText") val totalAmountText: String? = null,
    @SerializedName("createdAt") val createdAt: String? = null,
    @SerializedName("indication") val indication: String? = null,
    @SerializedName("dosageSummary") val dosageSummary: String? = null,
    @SerializedName("usageMethod") val usageMethod: String? = null,
    @SerializedName("dailyFrequency") val dailyFrequency: Int? = null,
    @SerializedName("mealTiming") val mealTiming: String? = null,
    @SerializedName("suggestedSlots") val suggestedSlots: String? = null,
    @SerializedName("warnings") val warnings: String? = null,
    @SerializedName("contraindications") val contraindications: String? = null
)

/** 更新药箱 + 药档请求。 */
data class UpdateUserMedicineRequest(
    @SerializedName("name") val name: String,
    @SerializedName("indication") val indication: String? = null,
    @SerializedName("dosageSummary") val dosageSummary: String? = null,
    @SerializedName("isQuantifiable") val isQuantifiable: Boolean? = null,
    @SerializedName("doseText") val doseText: String? = null,
    @SerializedName("totalAmountText") val totalAmountText: String? = null,
    @SerializedName("usageMethod") val usageMethod: String? = null,
    @SerializedName("dailyFrequency") val dailyFrequency: Int? = null,
    @SerializedName("mealTiming") val mealTiming: String? = null,
    @SerializedName("suggestedSlots") val suggestedSlots: String? = null,
    @SerializedName("warnings") val warnings: String? = null,
    @SerializedName("contraindications") val contraindications: String? = null,
    @SerializedName("rule") val rule: String? = null
)

/**
 * 新增药品 / 手动录入请求。
 * 除 name 外均可选，字段对齐后端 medicines + user_medicines。
 */
data class AddMedicineRequest(
    @SerializedName("name") val name: String,
    @SerializedName("medicineId") val medicineId: Long? = null,
    @SerializedName("indication") val indication: String? = null,
    @SerializedName("dosageSummary") val dosageSummary: String? = null,
    @SerializedName("isQuantifiable") val isQuantifiable: Boolean? = null,
    @SerializedName("doseText") val doseText: String? = null,
    @SerializedName("totalAmountText") val totalAmountText: String? = null,
    @SerializedName("usageMethod") val usageMethod: String? = null,
    @SerializedName("dailyFrequency") val dailyFrequency: Int? = null,
    @SerializedName("mealTiming") val mealTiming: String? = null,
    @SerializedName("suggestedSlots") val suggestedSlots: String? = null,
    @SerializedName("warnings") val warnings: String? = null,
    @SerializedName("contraindications") val contraindications: String? = null,
    @SerializedName("rule") val rule: String? = null,
    @SerializedName("targetUserId") val targetUserId: String? = null
)

/** 提醒条目，对应后端 Reminder 实体。 */
data class Reminder(
    @SerializedName("id") val id: Long,
    @SerializedName("ownerUserId") val ownerUserId: String? = null,
    @SerializedName("userMedicineId") val userMedicineId: Long? = null,
    @SerializedName("medicineName") val medicineName: String? = null,
    @SerializedName("time") val time: String? = null,
    @SerializedName("startDate") val startDate: String? = null,
    @SerializedName("doseValue") val doseValue: String? = null,
    @SerializedName("doseUnit") val doseUnit: String? = null,
    @SerializedName("doseText") val doseText: String? = null,
    @SerializedName("repeatMode") val repeatMode: String? = null,
    @SerializedName("customWeekdays") val customWeekdays: String? = null,
    @SerializedName("mealTiming") val mealTiming: String? = null,
    @SerializedName("dailyFrequency") val dailyFrequency: Int? = null,
    @SerializedName("notifyWechat") val notifyWechat: Boolean? = null,
    @SerializedName("planId") val planId: String? = null
)

/** 创建提醒计划请求。 */
data class CreateReminderPlanRequest(
    @SerializedName("userMedicineId") val userMedicineId: Long,
    @SerializedName("frequency") val frequency: Int,
    @SerializedName("times") val times: List<String>,
    @SerializedName("doseValue") val doseValue: String? = null,
    @SerializedName("doseUnit") val doseUnit: String? = null,
    @SerializedName("doseText") val doseText: String? = null,
    @SerializedName("repeatMode") val repeatMode: String? = "everyday",
    @SerializedName("customWeekdays") val customWeekdays: List<String>? = null,
    @SerializedName("mealTiming") val mealTiming: String? = "none"
)

/** 积分流水，对应后端 UserPointsLog。 */
data class PointsLog(
    @SerializedName("id") val id: Long? = null,
    @SerializedName("userId") val userId: String? = null,
    @SerializedName("pointsDelta") val pointsDelta: Int = 0,
    @SerializedName("reason") val reason: String? = null,
    @SerializedName("refId") val refId: String? = null,
    @SerializedName("createdAt") val createdAt: String? = null
)
