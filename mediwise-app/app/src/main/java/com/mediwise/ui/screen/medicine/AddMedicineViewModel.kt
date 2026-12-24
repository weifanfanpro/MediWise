package com.mediwise.ui.screen.medicine

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.MedicineRecipient
import com.mediwise.data.model.buildMedicineRecipients
import com.mediwise.data.remote.ApiException
import com.mediwise.data.remote.NetworkException
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.FamilyRepository
import com.mediwise.data.repository.MedicineRepository
import com.mediwise.ui.components.SuggestedTimeRange
import com.mediwise.ui.components.formatSuggestedSlots
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

/**
 * 手动录入表单状态。
 * medicines 药档字段 + user_medicines.rule（药箱个人备注，非 medicines 表字段）。
 * 仅药品名称必填，其余均可选。
 */
data class AddMedicineUiState(
    val name: String = "",
    val indication: String = "",
    val dosageSummary: String = "",
    val isQuantifiable: Boolean = false,
    val doseText: String = "",
    val totalAmountText: String = "",
    /** oral / topical / eye / nose / inhalation / injection / other；空表示未选 */
    val usageMethod: String = "",
    /** 每日次数文案，便于输入框编辑；空表示未填 */
    val dailyFrequencyText: String = "",
    /** none / before / after / empty */
    val mealTiming: String = "none",
    /** 建议时段区间列表，提交时拼成 `08:00-09:00,...` 写入 medicines.suggested_slots */
    val suggestedSlotRanges: List<SuggestedTimeRange> = emptyList(),
    val warnings: String = "",
    val contraindications: String = "",
    /** 写入 user_medicines.rule */
    val rule: String = "",
    val saving: Boolean = false,
    val error: String? = null,
    val unauthorized: Boolean = false,
    val savedId: Long? = null,
    val savedTargetUserId: String? = null,
    val recipients: List<MedicineRecipient> = listOf(MedicineRecipient(null, "我自己")),
    val selectedRecipientId: String? = null
) {
    val canSave: Boolean get() = name.isNotBlank() && !saving

    /** 解析每日次数；非法输入视为未填 */
    val dailyFrequency: Int?
        get() = dailyFrequencyText.trim().toIntOrNull()?.takeIf { it in 1..24 }
}

class AddMedicineViewModel(
    private val repository: MedicineRepository,
    private val familyRepository: FamilyRepository,
    private val selfUserId: String? = null,
    initialRecipientId: String? = null,
    initialRecipientLabel: String? = null
) : ViewModel() {

    private val _state = MutableStateFlow(
        AddMedicineUiState(
            selectedRecipientId = initialRecipientId,
            recipients = if (initialRecipientId.isNullOrBlank()) {
                listOf(MedicineRecipient(null, "我自己"))
            } else {
                listOf(
                    MedicineRecipient(null, "我自己"),
                    MedicineRecipient(
                        initialRecipientId,
                        initialRecipientLabel?.takeIf { it.isNotBlank() } ?: "家人"
                    )
                )
            }
        )
    )
    val state: StateFlow<AddMedicineUiState> = _state.asStateFlow()

    init {
        loadRecipients()
    }

    private fun loadRecipients() {
        viewModelScope.launch {
            val relations = runCatching { familyRepository.relations() }.getOrNull() ?: return@launch
            val options = buildMedicineRecipients(selfUserId, relations)
            _state.update { current ->
                val validSelected = options.any { it.userId == current.selectedRecipientId }
                current.copy(
                    recipients = options,
                    selectedRecipientId = if (validSelected) current.selectedRecipientId else null
                )
            }
        }
    }

    fun onRecipientSelect(option: MedicineRecipient) =
        _state.update { it.copy(selectedRecipientId = option.userId) }

    fun onNameChange(v: String) = _state.update { it.copy(name = v, error = null) }
    fun onIndicationChange(v: String) = _state.update { it.copy(indication = v) }
    fun onDosageSummaryChange(v: String) = _state.update { it.copy(dosageSummary = v) }
    fun onQuantifiableChange(v: Boolean) = _state.update { it.copy(isQuantifiable = v) }
    fun onDoseTextChange(v: String) = _state.update { it.copy(doseText = v) }
    fun onTotalAmountChange(v: String) = _state.update { it.copy(totalAmountText = v) }
    fun onUsageMethodChange(v: String) = _state.update {
        // 再次点击已选项则取消
        it.copy(usageMethod = if (it.usageMethod == v) "" else v)
    }
    fun onDailyFrequencyTextChange(v: String) = _state.update {
        it.copy(dailyFrequencyText = v.filter { ch -> ch.isDigit() }.take(2))
    }
    fun onDailyFrequencySelect(n: Int) = _state.update { it.copy(dailyFrequencyText = n.toString()) }
    fun onMealTimingChange(v: String) = _state.update { it.copy(mealTiming = v) }
    fun onSuggestedSlotsChange(ranges: List<SuggestedTimeRange>) = _state.update {
        it.copy(suggestedSlotRanges = ranges)
    }
    fun onWarningsChange(v: String) = _state.update { it.copy(warnings = v) }
    fun onContraindicationsChange(v: String) = _state.update { it.copy(contraindications = v) }
    fun onRuleChange(v: String) = _state.update { it.copy(rule = v) }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val created = repository.add(
                    name = s.name.trim(),
                    indication = s.indication.trim().ifEmpty { null },
                    dosageSummary = s.dosageSummary.trim().ifEmpty { null },
                    isQuantifiable = s.isQuantifiable,
                    doseText = s.doseText.trim().ifEmpty { null },
                    totalAmountText = if (s.isQuantifiable) {
                        s.totalAmountText.trim().ifEmpty { null }
                    } else {
                        null
                    },
                    usageMethod = s.usageMethod.ifEmpty { null },
                    dailyFrequency = s.dailyFrequency,
                    mealTiming = s.mealTiming.ifEmpty { null },
                    suggestedSlots = formatSuggestedSlots(s.suggestedSlotRanges),
                    warnings = s.warnings.trim().ifEmpty { null },
                    contraindications = s.contraindications.trim().ifEmpty { null },
                    rule = s.rule.trim().ifEmpty { null },
                    targetUserId = s.selectedRecipientId
                )
                _state.update {
                    it.copy(
                        saving = false,
                        savedId = created.id,
                        savedTargetUserId = s.selectedRecipientId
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
}
