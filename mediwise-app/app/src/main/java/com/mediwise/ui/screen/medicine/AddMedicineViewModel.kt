package com.mediwise.ui.screen.medicine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.remote.ApiException
import com.mediwise.data.remote.NetworkException
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.MedicineRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddMedicineUiState(
    val name: String = "",
    val isQuantifiable: Boolean = false,
    val doseText: String = "",
    val totalAmountText: String = "",
    val saving: Boolean = false,
    val error: String? = null,
    val unauthorized: Boolean = false,
    val savedId: Long? = null
) {
    val canSave: Boolean get() = name.isNotBlank() && !saving
}

class AddMedicineViewModel(private val repository: MedicineRepository) : ViewModel() {

    private val _state = MutableStateFlow(AddMedicineUiState())
    val state: StateFlow<AddMedicineUiState> = _state.asStateFlow()

    fun onNameChange(v: String) = _state.update { it.copy(name = v) }
    fun onQuantifiableChange(v: Boolean) = _state.update { it.copy(isQuantifiable = v) }
    fun onDoseTextChange(v: String) = _state.update { it.copy(doseText = v) }
    fun onTotalAmountChange(v: String) = _state.update { it.copy(totalAmountText = v) }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val created = repository.add(
                    name = s.name.trim(),
                    isQuantifiable = s.isQuantifiable,
                    doseText = s.doseText.trim().ifEmpty { null },
                    totalAmountText = if (s.isQuantifiable) s.totalAmountText.trim().ifEmpty { null } else null
                )
                _state.update { it.copy(saving = false, savedId = created.id) }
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
}
