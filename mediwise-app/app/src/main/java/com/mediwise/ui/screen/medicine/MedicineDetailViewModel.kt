package com.mediwise.ui.screen.medicine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.Reminder
import com.mediwise.data.model.UpdateUserMedicineRequest
import com.mediwise.data.model.UserMedicineDetail
import com.mediwise.data.remote.ApiException
import com.mediwise.data.remote.NetworkException
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.MedicineRepository
import com.mediwise.data.repository.ReminderRepository
import com.mediwise.notification.ReminderNotifier
import com.mediwise.ui.components.SuggestedTimeRange
import com.mediwise.ui.components.formatSuggestedSlots
import com.mediwise.ui.components.parseSuggestedSlots
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

/** 详情页编辑草稿：药档字段 + 药箱备注(rule)。 */
data class MedicineEditDraft(
    val name: String = "",
    val indication: String = "",
    val dosageSummary: String = "",
    val isQuantifiable: Boolean = false,
    val doseText: String = "",
    val totalAmountText: String = "",
    val usageMethod: String = "",
    val dailyFrequencyText: String = "",
    val mealTiming: String = "none",
    val suggestedSlotRanges: List<SuggestedTimeRange> = emptyList(),
    val warnings: String = "",
    val contraindications: String = "",
    /** user_medicines.rule，非 medicines 表字段 */
    val rule: String = ""
) {
    val canSave: Boolean get() = name.isNotBlank()
    val dailyFrequency: Int?
        get() = dailyFrequencyText.trim().toIntOrNull()?.takeIf { it in 1..24 }
}

data class MedicineDetailUiState(
    val loading: Boolean = true,
    val medicine: UserMedicineDetail? = null,
    val reminders: List<Reminder> = emptyList(),
    val editing: Boolean = false,
    val draft: MedicineEditDraft = MedicineEditDraft(),
    val saving: Boolean = false,
    val error: String? = null,
    val toast: String? = null,
    val unauthorized: Boolean = false,
    val deleted: Boolean = false,
    /** 非本人药箱（查看绑定家人）时只读展示 */
    val readOnly: Boolean = false
)

class MedicineDetailViewModel(
    private val medicineId: Long,
    private val medicineRepository: MedicineRepository,
    private val reminderRepository: ReminderRepository,
    private val notifier: ReminderNotifier? = null,
    private val currentUserId: String? = null
) : ViewModel() {

    private val _state = MutableStateFlow(MedicineDetailUiState())
    val state: StateFlow<MedicineDetailUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val medicineDeferred = async { medicineRepository.get(medicineId) }
                val remindersDeferred = async { reminderRepository.listByMedicine(medicineId) }
                val medicine = medicineDeferred.await()
                val reminders = remindersDeferred.await()
                val readOnly = currentUserId != null &&
                    medicine.ownerUserId != null &&
                    medicine.ownerUserId != currentUserId
                _state.update {
                    it.copy(
                        loading = false,
                        medicine = medicine,
                        reminders = reminders,
                        readOnly = readOnly,
                        // 非编辑态时用最新数据刷新草稿底稿
                        draft = if (it.editing) it.draft else medicine.toDraft()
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

    fun startEdit() {
        if (_state.value.readOnly) return
        val med = _state.value.medicine ?: return
        _state.update { it.copy(editing = true, draft = med.toDraft(), error = null) }
    }

    fun cancelEdit() {
        val med = _state.value.medicine
        _state.update {
            it.copy(
                editing = false,
                draft = med?.toDraft() ?: MedicineEditDraft(),
                error = null
            )
        }
    }

    fun onDraftName(v: String) = updateDraft { copy(name = v) }
    fun onDraftIndication(v: String) = updateDraft { copy(indication = v) }
    fun onDraftDosageSummary(v: String) = updateDraft { copy(dosageSummary = v) }
    fun onDraftQuantifiable(v: Boolean) = updateDraft { copy(isQuantifiable = v) }
    fun onDraftDoseText(v: String) = updateDraft { copy(doseText = v) }
    fun onDraftTotalAmount(v: String) = updateDraft { copy(totalAmountText = v) }
    fun onDraftUsageMethod(v: String) = updateDraft {
        copy(usageMethod = if (usageMethod == v) "" else v)
    }
    fun onDraftDailyFrequencyText(v: String) = updateDraft {
        copy(dailyFrequencyText = v.filter { ch -> ch.isDigit() }.take(2))
    }
    fun onDraftDailyFrequencySelect(n: Int) = updateDraft {
        copy(dailyFrequencyText = n.toString())
    }
    fun onDraftMealTiming(v: String) = updateDraft { copy(mealTiming = v) }
    fun onDraftSuggestedSlotsChange(ranges: List<SuggestedTimeRange>) = updateDraft {
        copy(suggestedSlotRanges = ranges)
    }
    fun onDraftWarnings(v: String) = updateDraft { copy(warnings = v) }
    fun onDraftContraindications(v: String) = updateDraft { copy(contraindications = v) }
    fun onDraftRule(v: String) = updateDraft { copy(rule = v) }

    fun save() {
        val s = _state.value
        val draft = s.draft
        if (s.readOnly || !draft.canSave || s.saving) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val updated = medicineRepository.update(
                    medicineId,
                    UpdateUserMedicineRequest(
                        name = draft.name.trim(),
                        indication = draft.indication.trim().ifEmpty { null },
                        dosageSummary = draft.dosageSummary.trim().ifEmpty { null },
                        isQuantifiable = draft.isQuantifiable,
                        doseText = draft.doseText.trim().ifEmpty { null },
                        totalAmountText = if (draft.isQuantifiable) {
                            draft.totalAmountText.trim().ifEmpty { null }
                        } else {
                            null
                        },
                        usageMethod = draft.usageMethod.ifEmpty { null },
                        dailyFrequency = draft.dailyFrequency,
                        mealTiming = draft.mealTiming.ifEmpty { null },
                        suggestedSlots = formatSuggestedSlots(draft.suggestedSlotRanges),
                        warnings = draft.warnings.trim().ifEmpty { null },
                        contraindications = draft.contraindications.trim().ifEmpty { null },
                        rule = draft.rule.trim().ifEmpty { null }
                    )
                )
                _state.update {
                    it.copy(
                        saving = false,
                        editing = false,
                        medicine = updated,
                        draft = updated.toDraft(),
                        toast = "药档已保存"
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

    fun delete() {
        if (_state.value.readOnly) return
        viewModelScope.launch {
            try {
                val reminderIds = _state.value.reminders.map { it.id }
                medicineRepository.delete(medicineId)
                reminderIds.forEach { notifier?.onReminderDeleted(it) }
                _state.update { it.copy(deleted = true) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.toUserMessage(ErrorMessageConstants.DELETE_FAILED)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }

    private fun updateDraft(block: MedicineEditDraft.() -> MedicineEditDraft) {
        _state.update { it.copy(draft = it.draft.block()) }
    }

    private fun UserMedicineDetail.toDraft() = MedicineEditDraft(
        name = name,
        indication = indication.orEmpty(),
        dosageSummary = dosageSummary.orEmpty(),
        isQuantifiable = isQuantifiable == true,
        doseText = doseText.orEmpty(),
        totalAmountText = totalAmountText.orEmpty(),
        usageMethod = usageMethod.orEmpty(),
        dailyFrequencyText = dailyFrequency?.toString().orEmpty(),
        mealTiming = mealTiming?.takeIf { it.isNotBlank() } ?: "none",
        suggestedSlotRanges = parseSuggestedSlots(suggestedSlots),
        warnings = warnings.orEmpty(),
        contraindications = contraindications.orEmpty(),
        rule = rule.orEmpty()
    )
}
