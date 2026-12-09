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

data class ReminderSettingUiState(
    val loading: Boolean = true,
    val medicine: UserMedicineDetail? = null,
    val reminders: List<Reminder> = emptyList(),
    val times: List<String> = listOf("08:00"),
    val doseValue: String = "1",
    val doseUnit: String = "片",
    val mealTiming: String = "none",
    val repeatMode: String = "everyday",
    val saving: Boolean = false,
    val error: String? = null,
    val toast: String? = null,
    val unauthorized: Boolean = false,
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
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val medicineDeferred = async { medicineRepository.get(medicineId) }
                val remindersDeferred = async { reminderRepository.list() }
                val medicine = medicineDeferred.await()
                val existing = remindersDeferred.await().filter { it.userMedicineId == medicineId }
                _state.update {
                    it.copy(
                        loading = false,
                        medicine = medicine,
                        reminders = existing,
                        times = if (existing.isNotEmpty()) existing.mapNotNull { r -> r.time } else it.times,
                        doseValue = existing.firstOrNull()?.doseValue ?: it.doseValue,
                        doseUnit = existing.firstOrNull()?.doseUnit ?: it.doseUnit,
                        mealTiming = existing.firstOrNull()?.mealTiming ?: it.mealTiming,
                        repeatMode = existing.firstOrNull()?.repeatMode ?: it.repeatMode
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            } catch (e: NetworkException) {
                _state.update { it.copy(loading = false, error = e.message) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "加载失败") }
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
    fun setRepeatMode(v: String) = _state.update { it.copy(repeatMode = v) }
    fun setDoseValue(v: String) = _state.update { it.copy(doseValue = v) }
    fun setDoseUnit(v: String) = _state.update { it.copy(doseUnit = v) }

    fun save() {
        val s = _state.value
        if (s.saving) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val previousIds = s.reminders.map { it.id }
                val created = reminderRepository.savePlan(
                    userMedicineId = medicineId,
                    frequency = s.times.size,
                    times = s.times,
                    doseValue = s.doseValue,
                    doseUnit = s.doseUnit,
                    doseText = "${s.doseValue}${s.doseUnit}",
                    repeatMode = s.repeatMode,
                    mealTiming = s.mealTiming
                )
                // 同步本地闹钟：清掉旧提醒，按新计划重建
                notifier?.onPlanSaved(previousIds, created)

                _state.update { it.copy(saving = false, toast = "提醒已保存", saved = true) }
                load()
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(saving = false, unauthorized = true) }
            } catch (e: ApiException) {
                _state.update { it.copy(saving = false, error = e.message) }
            } catch (e: NetworkException) {
                _state.update { it.copy(saving = false, error = e.message) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = e.message ?: "保存失败") }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}
