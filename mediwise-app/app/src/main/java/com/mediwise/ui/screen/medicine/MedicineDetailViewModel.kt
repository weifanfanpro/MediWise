package com.mediwise.ui.screen.medicine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.Reminder
import com.mediwise.data.model.UserMedicine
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

data class MedicineDetailUiState(
    val loading: Boolean = true,
    val medicine: UserMedicine? = null,
    val reminders: List<Reminder> = emptyList(),
    val error: String? = null,
    val unauthorized: Boolean = false,
    val deleted: Boolean = false
)

class MedicineDetailViewModel(
    private val medicineId: Long,
    private val medicineRepository: MedicineRepository,
    private val reminderRepository: ReminderRepository,
    private val notifier: ReminderNotifier? = null
) : ViewModel() {

    private val _state = MutableStateFlow(MedicineDetailUiState())
    val state: StateFlow<MedicineDetailUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val medicineDeferred = async { medicineRepository.get(medicineId) }
                val remindersDeferred = async { reminderRepository.list() }
                val medicine = medicineDeferred.await()
                val reminders = remindersDeferred.await().filter { it.userMedicineId == medicineId }
                _state.update { it.copy(loading = false, medicine = medicine, reminders = reminders) }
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

    fun delete() {
        viewModelScope.launch {
            try {
                // 先取到关联提醒 id，删除后一并取消本地闹钟
                val reminderIds = _state.value.reminders.map { it.id }
                medicineRepository.delete(medicineId)
                reminderIds.forEach { notifier?.onReminderDeleted(it) }
                _state.update { it.copy(deleted = true) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "删除失败") }
            }
        }
    }
}
