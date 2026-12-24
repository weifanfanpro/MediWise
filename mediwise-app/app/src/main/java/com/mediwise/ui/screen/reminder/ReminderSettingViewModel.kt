package com.mediwise.ui.screen.reminder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.Reminder
import com.mediwise.data.model.UserMedicineDetail
import com.mediwise.data.remote.ApiException
import com.mediwise.data.remote.NetworkException
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.MedicineRepository
import com.mediwise.data.repository.ReminderRepository
import com.mediwise.notification.ReminderNotifier
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

data class ReminderSettingUiState(
    val loading: Boolean = true,
    val medicine: UserMedicineDetail? = null,
    val reminders: List<Reminder> = emptyList(),
    val times: List<String> = listOf("08:00"),
    val doseValue: String = "1",
    val doseUnit: String = "片",
    val mealTiming: String = "none",
    val repeatMode: String = "everyday",
    /** 自定义重复：ISO 星期 1=周一 … 7=周日 */
    val customWeekdays: Set<Int> = emptySet(),
    val saving: Boolean = false,
    val error: String? = null,
    val toast: String? = null,
    val unauthorized: Boolean = false,
    /** 保存成功，页面应返回上一页 */
    val saved: Boolean = false
)

class ReminderSettingViewModel(
    private val medicineId: Long,
    private val medicineRepository: MedicineRepository,
    private val reminderRepository: ReminderRepository,
    private val notifier: ReminderNotifier? = null
) : ViewModel() {

    private val _state = MutableStateFlow(ReminderSettingUiState())
    val state: StateFlow<ReminderSettingUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null, saved = false) }
        viewModelScope.launch {
            try {
                val medicineDeferred = async { medicineRepository.get(medicineId) }
                val remindersDeferred = async { reminderRepository.listByMedicine(medicineId) }
                val medicine = medicineDeferred.await()
                val existing = remindersDeferred.await()
                val first = existing.firstOrNull()
                _state.update {
                    it.copy(
                        loading = false,
                        medicine = medicine,
                        reminders = existing,
                        times = if (existing.isNotEmpty()) {
                            existing.mapNotNull { r -> r.time }.ifEmpty { it.times }
                        } else {
                            it.times
                        },
                        doseValue = first?.doseValue ?: it.doseValue,
                        doseUnit = first?.doseUnit ?: it.doseUnit,
                        mealTiming = first?.mealTiming ?: it.mealTiming,
                        repeatMode = first?.repeatMode ?: it.repeatMode,
                        customWeekdays = parseWeekdays(first?.customWeekdays)
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            } catch (e: NetworkException) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            }
        }
    }

    fun updateTime(index: Int, value: String) {
        _state.update { s ->
            val list = s.times.toMutableList()
            if (index in list.indices) {
                list[index] = value
                s.copy(times = list)
            } else s
        }
    }

    fun addTimeSlot() {
        _state.update {
            if (it.times.size >= 6) it else it.copy(times = it.times + "12:00")
        }
    }

    fun removeTimeSlot(index: Int) {
        _state.update { s ->
            if (s.times.size <= 1) s
            else s.copy(times = s.times.filterIndexed { i, _ -> i != index })
        }
    }

    fun setMealTiming(v: String) = _state.update { it.copy(mealTiming = v) }

    fun setRepeatMode(v: String) = _state.update { s ->
        // 切到自定义且尚未选日时，默认全选工作日，避免空规则导致闹钟永不触发
        val days = if (v == "custom" && s.customWeekdays.isEmpty()) {
            setOf(1, 2, 3, 4, 5)
        } else {
            s.customWeekdays
        }
        s.copy(repeatMode = v, customWeekdays = days)
    }

    fun toggleWeekday(day: Int) {
        if (day !in 1..7) return
        _state.update { s ->
            val next = s.customWeekdays.toMutableSet()
            if (!next.add(day)) next.remove(day)
            // 至少保留一天
            s.copy(customWeekdays = if (next.isEmpty()) setOf(day) else next)
        }
    }

    fun setDoseValue(v: String) = _state.update { it.copy(doseValue = v) }
    fun setDoseUnit(v: String) = _state.update { it.copy(doseUnit = v) }

    fun save() {
        val s = _state.value
        if (s.saving) return
        if (s.times.any { !TIME_REGEX.matches(it.trim()) }) {
            _state.update { it.copy(error = "请选择合法的提醒时间") }
            return
        }
        if (s.repeatMode == "custom" && s.customWeekdays.isEmpty()) {
            _state.update { it.copy(error = "自定义重复请至少选择一天") }
            return
        }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val previousIds = s.reminders.map { it.id }
                val weekdaysPayload = if (s.repeatMode == "custom") {
                    s.customWeekdays.sorted().map { it.toString() }
                } else {
                    null
                }
                val created = reminderRepository.savePlan(
                    userMedicineId = medicineId,
                    frequency = s.times.size,
                    times = s.times.map { it.trim() },
                    doseValue = s.doseValue,
                    doseUnit = s.doseUnit,
                    doseText = "${s.doseValue}${s.doseUnit}",
                    repeatMode = s.repeatMode,
                    mealTiming = s.mealTiming,
                    customWeekdays = weekdaysPayload
                )
                // 补药名后写入系统闹钟，保证通知标题可读
                val medicineName = s.medicine?.name ?: "用药提醒"
                val forAlarm = created.map { r ->
                    if (r.medicineName.isNullOrBlank()) r.copy(medicineName = medicineName) else r
                }
                notifier?.onPlanSaved(previousIds, forAlarm)

                _state.update {
                    it.copy(
                        saving = false,
                        toast = "提醒已保存，将按系统闹钟通知",
                        saved = true,
                        reminders = forAlarm
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(saving = false, unauthorized = true) }
            } catch (e: ApiException) {
                _state.update { it.copy(saving = false, error = e.toUserMessage(ErrorMessageConstants.SAVE_FAILED)) }
            } catch (e: NetworkException) {
                _state.update { it.copy(saving = false, error = e.toUserMessage(ErrorMessageConstants.SAVE_FAILED)) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = e.toUserMessage(ErrorMessageConstants.SAVE_FAILED)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }

    companion object {
        private val TIME_REGEX = Regex("""^([01]?\d|2[0-3]):[0-5]\d$""")

        /** 解析后端 JSON 数组或纯数字串，如 ["1","3","5"] / 135。 */
        fun parseWeekdays(raw: String?): Set<Int> {
            if (raw.isNullOrBlank()) return emptySet()
            return raw.filter { it.isDigit() }
                .map { it.digitToInt() }
                .filter { it in 1..7 }
                .toSet()
        }
    }
}
