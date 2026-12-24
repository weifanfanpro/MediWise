package com.mediwise.ui.screen.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.MedicineLibraryItem
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.LibraryRepository
import com.mediwise.data.repository.MedicineRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

data class LibraryUiState(
    val loading: Boolean = true,
    val items: List<MedicineLibraryItem> = emptyList(),
    val keyword: String = "",
    val page: Int = 1,
    val total: Long = 0,
    val hasMore: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val unauthorized: Boolean = false,
    val toast: String? = null,
    val addingId: Long? = null
)

class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val medicineRepository: MedicineRepository
) : ViewModel() {

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    fun onKeywordChange(v: String) {
        _state.update { it.copy(keyword = v) }
    }

    fun search() {
        _state.update { it.copy(loading = true, page = 1, error = null) }
        viewModelScope.launch {
            try {
                val s = _state.value
                val result = if (s.keyword.isBlank()) {
                    libraryRepository.list(1, PAGE_SIZE)
                } else {
                    libraryRepository.search(s.keyword.trim(), 1, PAGE_SIZE)
                }
                _state.update {
                    it.copy(
                        loading = false,
                        items = result.records,
                        page = 1,
                        total = result.total,
                        hasMore = result.records.size.toLong() < result.total
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loadingMore || !s.hasMore) return
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            try {
                val next = s.page + 1
                val result = if (s.keyword.isBlank()) {
                    libraryRepository.list(next, PAGE_SIZE)
                } else {
                    libraryRepository.search(s.keyword.trim(), next, PAGE_SIZE)
                }
                val merged = s.items + result.records
                _state.update {
                    it.copy(
                        loadingMore = false,
                        items = merged,
                        page = next,
                        hasMore = merged.size.toLong() < result.total
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(loadingMore = false) }
            }
        }
    }

    /** 从药品库一键加入我的药箱。 */
    fun addToMyMedicines(item: MedicineLibraryItem) {
        if (_state.value.addingId != null) return
        _state.update { it.copy(addingId = item.id) }
        viewModelScope.launch {
            try {
                // 药品库条目无 medicines.id；带齐字段由后端新建档案并入箱
                medicineRepository.add(
                    name = item.displayName,
                    isQuantifiable = item.isQuantifiable == true,
                    doseText = item.doseText ?: item.dosageSummary,
                    totalAmountText = item.totalAmountText,
                    indication = item.indication,
                    dosageSummary = item.dosageSummary,
                    usageMethod = item.usageMethod,
                    dailyFrequency = item.dailyFrequency,
                    mealTiming = item.mealTiming,
                    suggestedSlots = item.suggestedSlots,
                    warnings = item.warnings,
                    contraindications = item.contraindications
                )
                _state.update { it.copy(addingId = null, toast = "已加入我的药箱") }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(addingId = null, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(addingId = null, toast = e.toUserMessage(ErrorMessageConstants.ADD_FAILED)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }

    private companion object {
        const val PAGE_SIZE = 20
    }
}
