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

/** 药品接收人 / 用药查看范围选项；userId 为 null 表示我自己。 */
data class MedicineRecipient(
    val userId: String?,
    val label: String,
    val avatarUrl: String? = null
)

/** 由家人关系生成「我自己 + 已绑定家人」选项，双向去重且排除自己。 */
fun buildMedicineRecipients(
    selfUserId: String?,
    relations: List<FamilyRelation>
): List<MedicineRecipient> {
    val list = mutableListOf(MedicineRecipient(null, "我自己"))
    val seen = mutableSetOf<String>()
    relations.filter { it.status == null || it.accepted }.forEach { relation ->
        val other = when {
            selfUserId.isNullOrBlank() -> null
            relation.ownerUserId == selfUserId -> relation.memberUserId
            relation.memberUserId == selfUserId -> relation.ownerUserId
            else -> null
        }
        if (!other.isNullOrBlank() && other != selfUserId && seen.add(other)) {
            val label = relation.nickName?.takeIf { it.isNotBlank() } ?: "家人"
            val avatar = relation.avatarUrl?.takeIf { it.isNotBlank() }
            list.add(MedicineRecipient(other, label, avatar))
        }
    }
    return list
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
    @SerializedName("tradeName") val tradeName: String = "",
    @SerializedName("genericName") val genericName: String? = null,
    @SerializedName("approvalNumber") val approvalNumber: String? = null,
    @SerializedName("manufacturer") val manufacturer: String? = null,
    @SerializedName("indication") val indication: String? = null,
    @SerializedName("dosageSummary") val dosageSummary: String? = null,
    @SerializedName("dailyFrequency") val dailyFrequency: Int? = null,
    @SerializedName("doseText") val doseText: String? = null,
    @SerializedName("totalAmountText") val totalAmountText: String? = null,
    @SerializedName("usageMethod") val usageMethod: String? = null,
    @SerializedName("isQuantifiable") val isQuantifiable: Boolean? = null,
    @SerializedName("mealTiming") val mealTiming: String? = null,
    @SerializedName("suggestedSlots") val suggestedSlots: String? = null,
    @SerializedName("warnings") val warnings: String? = null,
    @SerializedName("contraindications") val contraindications: String? = null,
    @SerializedName("category") val category: String? = null,
    @SerializedName("isNationalDrug") val isNationalDrug: Boolean? = null,
    @SerializedName("status") val status: String? = null,
    @SerializedName("imageUrl") val imageUrl: String? = null
) {
    /** 列表/详情展示名：优先商品名，其次通用名。 */
    val displayName: String
        get() = tradeName.takeIf { it.isNotBlank() }
            ?: genericName?.takeIf { it.isNotBlank() }
            ?: "未命名药品"
}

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
    @SerializedName("tradeName") val tradeName: String? = null,
    @SerializedName("genericName") val genericName: String? = null,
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
    @SerializedName("contraindications") val contraindications: String? = null,
    @SerializedName("manufacturer") val manufacturer: String? = null,
    @SerializedName("approvalNumber") val approvalNumber: String? = null,
    @SerializedName("category") val category: String? = null,
    @SerializedName("isNationalDrug") val isNationalDrug: Boolean? = null,
    @SerializedName("productionBatch") val productionBatch: String? = null,
    @SerializedName("productionDate") val productionDate: String? = null,
    @SerializedName("expiryDate") val expiryDate: String? = null
)

/** DeepSeek 网页搜索单条结果。 */
data class WebSearchHit(
    @SerializedName("rerankScore") val rerankScore: Double? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("url") val url: String? = null,
    @SerializedName("snippet") val snippet: String? = null,
    @SerializedName("summary") val summary: String? = null,
    @SerializedName("siteName") val siteName: String? = null,
    @SerializedName("siteIcon") val siteIcon: String? = null,
    @SerializedName("date") val date: String? = null,
    @SerializedName("authority") val authority: Int? = null
)

/** 联网复查返回：搜索列表 + 可选字段建议。 */
data class WebVerifyResult(
    @SerializedName("query") val query: String? = null,
    @SerializedName("results") val results: List<WebSearchHit> = emptyList(),
    @SerializedName("suggestion") val suggestion: MedicineSuggestion? = null
)

/** 联网建议字段（与扫药字段对齐，不含 id）。 */
data class MedicineSuggestion(
    @SerializedName("tradeName") val tradeName: String? = null,
    @SerializedName("genericName") val genericName: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("indication") val indication: String? = null,
    @SerializedName("dosageSummary") val dosageSummary: String? = null,
    @SerializedName("isQuantifiable") val isQuantifiable: Boolean? = null,
    @SerializedName("doseText") val doseText: String? = null,
    @SerializedName("totalAmountText") val totalAmountText: String? = null,
    @SerializedName("usageMethod") val usageMethod: String? = null,
    @SerializedName("dailyFrequency") val dailyFrequency: Int? = null,
    @SerializedName("mealTiming") val mealTiming: String? = null,
    @SerializedName("warnings") val warnings: String? = null,
    @SerializedName("contraindications") val contraindications: String? = null,
    @SerializedName("suggestedSlots") val suggestedSlots: String? = null,
    @SerializedName("manufacturer") val manufacturer: String? = null,
    @SerializedName("approvalNumber") val approvalNumber: String? = null,
    @SerializedName("category") val category: String? = null,
    @SerializedName("isNationalDrug") val isNationalDrug: Boolean? = null,
    @SerializedName("productionBatch") val productionBatch: String? = null,
    @SerializedName("productionDate") val productionDate: String? = null,
    @SerializedName("expiryDate") val expiryDate: String? = null
)

/** 将联网建议合并进当前识别结果（建议为 null 的字段保留原值）。 */
fun MedicineInfo.applySuggestion(s: MedicineSuggestion): MedicineInfo = copy(
    tradeName = s.tradeName?.takeIf { it.isNotBlank() }
        ?: s.name?.takeIf { it.isNotBlank() }
        ?: tradeName,
    name = s.tradeName?.takeIf { it.isNotBlank() }
        ?: s.name?.takeIf { it.isNotBlank() }
        ?: name,
    genericName = s.genericName ?: genericName,
    indication = s.indication ?: indication,
    dosageSummary = s.dosageSummary ?: dosageSummary,
    isQuantifiable = s.isQuantifiable ?: isQuantifiable,
    doseText = s.doseText ?: doseText,
    totalAmountText = s.totalAmountText ?: totalAmountText,
    usageMethod = s.usageMethod ?: usageMethod,
    dailyFrequency = s.dailyFrequency ?: dailyFrequency,
    mealTiming = s.mealTiming ?: mealTiming,
    warnings = s.warnings ?: warnings,
    contraindications = s.contraindications ?: contraindications,
    suggestedSlots = s.suggestedSlots ?: suggestedSlots,
    manufacturer = s.manufacturer ?: manufacturer,
    approvalNumber = s.approvalNumber ?: approvalNumber,
    category = s.category ?: category,
    isNationalDrug = s.isNationalDrug ?: isNationalDrug,
    productionBatch = s.productionBatch ?: productionBatch,
    productionDate = s.productionDate ?: productionDate,
    expiryDate = s.expiryDate ?: expiryDate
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
