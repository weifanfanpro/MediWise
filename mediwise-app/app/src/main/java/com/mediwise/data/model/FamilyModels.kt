package com.mediwise.data.model

import com.google.gson.annotations.SerializedName

/** 家庭成员关系，对应后端 FamilyRelationVO。 */
data class FamilyRelation(
    @SerializedName("id") val id: Long,
    @SerializedName("ownerUserId") val ownerUserId: String? = null,
    @SerializedName("memberUserId") val memberUserId: String? = null,
    @SerializedName("status") val status: String? = null,
    @SerializedName("nickName") val nickName: String? = null,
    @SerializedName("avatarUrl") val avatarUrl: String? = null
) {
    val displayName: String get() = nickName?.takeIf { it.isNotBlank() } ?: memberUserId ?: "家人"
    val accepted: Boolean get() = status == "accepted"
}

/** 待激活药品（家人代添加），对应后端 FamilyPendingMedicine。 */
data class FamilyPendingMedicine(
    @SerializedName("id") val id: Long,
    @SerializedName("ownerUserId") val ownerUserId: String? = null,
    @SerializedName("actorUserId") val actorUserId: String? = null,
    @SerializedName("name") val name: String = "",
    @SerializedName("rule") val rule: String? = null,
    @SerializedName("isQuantifiable") val isQuantifiable: Boolean? = null,
    @SerializedName("doseText") val doseText: String? = null,
    @SerializedName("totalAmountText") val totalAmountText: String? = null,
    @SerializedName("draftPlan") val draftPlan: String? = null,
    @SerializedName("status") val status: String? = null,
    @SerializedName("userMedicineId") val userMedicineId: Long? = null,
    @SerializedName("createdAt") val createdAt: String? = null
)

/** 绑定家人请求。 */
data class BindFamilyRequest(
    @SerializedName("targetUserId") val targetUserId: String
)

/** 家人代添加药品请求。 */
data class CreatePendingRequest(
    @SerializedName("ownerUserId") val ownerUserId: String,
    @SerializedName("name") val name: String,
    @SerializedName("isQuantifiable") val isQuantifiable: Boolean? = null,
    @SerializedName("doseText") val doseText: String? = null,
    @SerializedName("totalAmountText") val totalAmountText: String? = null,
    @SerializedName("rule") val rule: String? = null
)

/** 药品库条目，对应后端 MedicineLibrary。 */
data class MedicineLibraryItem(
    @SerializedName("id") val id: Long,
    @SerializedName("name") val name: String = "",
    @SerializedName("indication") val indication: String? = null,
    @SerializedName("dosageSummary") val dosageSummary: String? = null,
    @SerializedName("ruleHint") val ruleHint: String? = null,
    @SerializedName("usageMethod") val usageMethod: String? = null,
    @SerializedName("mealTiming") val mealTiming: String? = null,
    @SerializedName("dailyFrequency") val dailyFrequency: Int? = null,
    @SerializedName("warnings") val warnings: String? = null,
    @SerializedName("contraindications") val contraindications: String? = null,
    @SerializedName("manufacturer") val manufacturer: String? = null,
    @SerializedName("approvalNumber") val approvalNumber: String? = null,
    @SerializedName("category") val category: String? = null,
    @SerializedName("price") val price: Double? = null,
    @SerializedName("stock") val stock: Int? = null,
    @SerializedName("status") val status: String? = null
)

/** MyBatis-Plus 分页结构。 */
data class PageResult<T>(
    @SerializedName("records") val records: List<T> = emptyList(),
    @SerializedName("total") val total: Long = 0,
    @SerializedName("size") val size: Long = 20,
    @SerializedName("current") val current: Long = 1,
    @SerializedName("pages") val pages: Long = 0
)

/** 识别后的药品信息，对应后端 Medicine。 */
data class MedicineInfo(
    @SerializedName("id") val id: Long = 0L,
    @SerializedName("name") val name: String = "",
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
    @SerializedName("contraindications") val contraindications: String? = null
)

/** 附近药店。后端返回 List<Map>，字段按常见键名兜底。 */
data class Pharmacy(
    val name: String? = null,
    val address: String? = null,
    val distance: Double? = null,
    val telephone: String? = null,
    val lat: Double? = null,
    val lng: Double? = null
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): Pharmacy = Pharmacy(
            name = map["name"]?.toString()?.takeIf { it.isNotBlank() },
            address = map["address"]?.toString()?.takeIf { it.isNotBlank() },
            distance = (map["distance"] as? Number)?.toDouble(),
            telephone = (map["telephone"] ?: map["phone"])?.toString()?.takeIf { it.isNotBlank() },
            lat = (map["lat"] as? Number)?.toDouble(),
            lng = (map["lng"] ?: map["lon"])?.let { (it as? Number)?.toDouble() }
        )
    }
}
