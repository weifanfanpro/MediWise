package com.mediwise.data.repository

import com.mediwise.data.local.TokenStore
import com.mediwise.data.model.BindFamilyRequest
import com.mediwise.data.model.FamilyPendingMedicine
import com.mediwise.data.model.FamilyRelation
import com.mediwise.data.model.MedicineInfo
import com.mediwise.data.model.MedicineLibraryItem
import com.mediwise.data.model.PageResult
import com.mediwise.data.model.Pharmacy
import com.mediwise.data.model.WebVerifyResult
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.apiCall
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

/** 家庭关怀：成员绑定与待激活药品。 */
class FamilyRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    suspend fun relations(): List<FamilyRelation> = apiCall(tokenStore) { api.familyRelations() }

    suspend fun bind(targetUserId: String) {
        apiCall(tokenStore) { api.bindFamily(BindFamilyRequest(targetUserId.trim())) }
    }

    suspend fun unbind(relationId: Long) {
        apiCall(tokenStore) { api.unbindFamily(relationId) }
    }

    suspend fun inbox(): List<FamilyPendingMedicine> = apiCall(tokenStore) { api.pendingInbox() }

    suspend fun sent(): List<FamilyPendingMedicine> = apiCall(tokenStore) { api.pendingSent() }

    suspend fun activate(id: Long) {
        apiCall(tokenStore) { api.activatePending(id) }
    }

    suspend fun ignore(id: Long) {
        apiCall(tokenStore) { api.ignorePending(id) }
    }
}

/** 药品库：浏览与搜索。 */
class LibraryRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    suspend fun list(page: Int = 1, size: Int = 20): PageResult<MedicineLibraryItem> =
        apiCall(tokenStore) { api.libraryList(page, size) }

    suspend fun search(keyword: String, page: Int = 1, size: Int = 20): PageResult<MedicineLibraryItem> =
        apiCall(tokenStore) { api.librarySearch(keyword, page, size) }

    suspend fun get(id: Long): MedicineLibraryItem = apiCall(tokenStore) { api.libraryItem(id) }
}

/** 附近药店（基于经纬度查询）。 */
class PharmacyRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    suspend fun nearby(lat: Double, lng: Double, radius: Int = 3000): List<Pharmacy> {
        val raw = apiCall(tokenStore) { api.nearbyPharmacies(lat, lng, radius) }
        return raw.map { Pharmacy.fromMap(it) }
    }
}

/** 药品拍照识别（后端 DeepSeek OCR + 结构化）。 */
class RecognizeRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    /**
     * 上传多张图片一并识别药品。
     * @param images 图片字节列表（建议 1～6 张）
     */
    suspend fun recognize(images: List<ByteArray>): MedicineInfo {
        require(images.isNotEmpty()) { "请至少选择一张图片" }
        // 压缩结果固定为 JPEG；勿用 image/*，否则后端拼 data URL 会被模型拒识
        val jpeg = "image/jpeg".toMediaTypeOrNull()
        val parts = images.mapIndexed { index, bytes ->
            MultipartBody.Part.createFormData(
                "files",
                "medicine_$index.jpg",
                bytes.toRequestBody(jpeg)
            )
        }
        return apiCall(tokenStore) { api.recognizeMedicine(parts) }
    }

    /** 单图识别（内部转多图接口）。 */
    suspend fun recognize(bytes: ByteArray): MedicineInfo = recognize(listOf(bytes))

    suspend fun getMedicine(id: Long): MedicineInfo =
        apiCall(tokenStore) { api.getMedicineArchive(id) }

    /** 联网复查：DeepSeek /v1/tools/search + 字段建议。 */
    suspend fun webVerify(medicineId: Long): WebVerifyResult =
        apiCall(tokenStore) { api.webVerifyMedicine(medicineId) }

    /** 采用建议后回写 medicines 档案。 */
    suspend fun updateArchive(info: MedicineInfo): MedicineInfo =
        apiCall(tokenStore) { api.updateMedicineArchive(info.id, info) }

    /** 作废扫药结果：删除尚未入箱的 medicines 档案。 */
    suspend fun discardArchive(medicineId: Long) {
        apiCall(tokenStore) { api.discardMedicineArchive(medicineId) }
    }
}