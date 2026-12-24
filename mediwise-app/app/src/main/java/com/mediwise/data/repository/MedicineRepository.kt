package com.mediwise.data.repository

import com.mediwise.data.local.TokenStore
import com.mediwise.data.model.AddMedicineRequest
import com.mediwise.data.model.CreateReminderPlanRequest
import com.mediwise.data.model.PointsLog
import com.mediwise.data.model.PointsWallet
import com.mediwise.data.model.Reminder
import com.mediwise.data.model.UpdateUserMedicineRequest
import com.mediwise.data.model.UserMedicine
import com.mediwise.data.model.UserMedicineDetail
import com.mediwise.data.remote.ApiService
import com.mediwise.data.remote.apiCall

/** 组合了药箱、提醒、积分的聚合仓库，便于注入到各 ViewModel。 */
class MedicineHub(
    val medicines: MedicineRepository,
    val reminders: ReminderRepository,
    val points: PointsRepository
)

/**
 * 我的药箱：药品的增删改查。
 */
class MedicineRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    suspend fun list(targetUserId: String? = null): List<UserMedicine> =
        apiCall(tokenStore) { api.listMedicines(targetUserId) }

    suspend fun get(id: Long): UserMedicineDetail = apiCall(tokenStore) { api.getMedicine(id) }

    /**
     * 加入药箱。手动录入时请尽量传齐 medicines 业务字段；
     * medicineId 为空时由后端新建药品档案。
     */
    suspend fun add(
        name: String,
        isQuantifiable: Boolean? = null,
        doseText: String? = null,
        totalAmountText: String? = null,
        rule: String? = null,
        medicineId: Long? = null,
        indication: String? = null,
        dosageSummary: String? = null,
        usageMethod: String? = null,
        dailyFrequency: Int? = null,
        mealTiming: String? = null,
        suggestedSlots: String? = null,
        warnings: String? = null,
        contraindications: String? = null,
        targetUserId: String? = null
    ): UserMedicine = apiCall(tokenStore) {
        api.addMedicine(
            AddMedicineRequest(
                name = name,
                medicineId = medicineId,
                indication = indication,
                dosageSummary = dosageSummary,
                isQuantifiable = isQuantifiable,
                doseText = doseText,
                totalAmountText = totalAmountText,
                usageMethod = usageMethod,
                dailyFrequency = dailyFrequency,
                mealTiming = mealTiming,
                suggestedSlots = suggestedSlots,
                warnings = warnings,
                contraindications = contraindications,
                rule = rule,
                targetUserId = targetUserId
            )
        )
    }

    /** 更新药箱条目及关联 medicines 药档。 */
    suspend fun update(id: Long, body: UpdateUserMedicineRequest): UserMedicineDetail =
        apiCall(tokenStore) { api.updateMedicine(id, body) }

    suspend fun delete(id: Long) {
        apiCall(tokenStore) { api.deleteMedicine(id) }
    }
}

/**
 * 提醒计划。
 */
class ReminderRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    suspend fun list(): List<Reminder> = apiCall(tokenStore) { api.listReminders() }

    suspend fun get(id: Long): Reminder = apiCall(tokenStore) { api.getReminder(id) }

    suspend fun listByMedicine(userMedicineId: Long): List<Reminder> =
        apiCall(tokenStore) { api.getRemindersByMedicine(userMedicineId) }

    suspend fun delete(id: Long) {
        apiCall(tokenStore) { api.deleteReminder(id) }
    }

    /**
     * 保存提醒计划。后端语义为「全量覆盖」：先删除该药品的旧提醒再按 times 重建，
     * 因此传入的 times 即为最终提醒时间点集合。
     */
    suspend fun savePlan(
        userMedicineId: Long,
        frequency: Int,
        times: List<String>,
        doseValue: String? = null,
        doseUnit: String? = null,
        doseText: String? = null,
        repeatMode: String = "everyday",
        mealTiming: String = "none",
        customWeekdays: List<String>? = null
    ): List<Reminder> = apiCall(tokenStore) {
        api.createPlan(
            CreateReminderPlanRequest(
                userMedicineId = userMedicineId,
                frequency = frequency,
                times = times,
                doseValue = doseValue,
                doseUnit = doseUnit,
                doseText = doseText,
                repeatMode = repeatMode,
                customWeekdays = customWeekdays,
                mealTiming = mealTiming
            )
        )
    }

    /** 按药品分组：userMedicineId -> 该药品的所有提醒时间点。 */
    suspend fun groupedByMedicine(): Map<Long, List<Reminder>> =
        list().groupBy { it.userMedicineId ?: -1L }
}

/**
 * 积分。
 */
class PointsRepository(private val api: ApiService, private val tokenStore: TokenStore) {

    suspend fun wallet(): PointsWallet = apiCall(tokenStore) { api.wallet() }

    suspend fun logs(): List<PointsLog> = apiCall(tokenStore) { api.pointsLogs() }
}