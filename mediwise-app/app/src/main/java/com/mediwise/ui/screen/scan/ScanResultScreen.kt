package com.mediwise.ui.screen.scan

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mediwise.data.model.MedicineInfo
import com.mediwise.data.model.MedicineRecipient
import com.mediwise.data.model.MedicineSuggestion
import com.mediwise.data.model.WebSearchHit
import com.mediwise.data.model.applySuggestion
import com.mediwise.data.model.buildMedicineRecipients
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.FamilyRepository
import com.mediwise.data.repository.MedicineRepository
import com.mediwise.data.repository.RecognizeRepository
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.components.MedicineRecipientSelector
import com.mediwise.ui.components.PageAtmosphere
import com.mediwise.ui.components.SuggestedSlotsPicker
import com.mediwise.ui.components.SuggestedTimeRange
import com.mediwise.ui.components.ThinDivider
import com.mediwise.ui.components.formatSuggestedSlots
import com.mediwise.ui.components.parseSuggestedSlots
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.Success
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextSecondary
import com.mediwise.ui.theme.TextTertiary
import com.mediwise.ui.theme.Warning
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

private val USAGE_OPTIONS = listOf(
    "oral" to "口服",
    "topical" to "外用",
    "eye" to "滴眼",
    "nose" to "滴鼻",
    "inhalation" to "吸入",
    "injection" to "注射",
    "other" to "其他"
)

private val MEAL_OPTIONS = listOf(
    "none" to "不限",
    "before" to "餐前",
    "after" to "餐后",
    "empty" to "空腹"
)

private val FREQUENCY_QUICK = listOf(1, 2, 3, 4)

private val DATE_PATTERN = Regex("""\d{4}-\d{2}-\d{2}""")

/** 扫描结果编辑草稿：字段对齐 medicines 档案，保存后回写识别结果。 */
data class ScanArchiveDraft(
    val name: String = "",
    val tradeName: String = "",
    val genericName: String = "",
    val indication: String = "",
    val category: String = "",
    val dosageSummary: String = "",
    val doseText: String = "",
    val totalAmountText: String = "",
    val usageMethod: String = "",
    val dailyFrequencyText: String = "",
    val mealTiming: String = "",
    val suggestedSlotRanges: List<SuggestedTimeRange> = emptyList(),
    /** null 表示识别时未给出，开关未拨动则保存时仍保持未知 */
    val isQuantifiable: Boolean? = null,
    val warnings: String = "",
    val contraindications: String = "",
    val manufacturer: String = "",
    val approvalNumber: String = "",
    val isNationalDrug: Boolean? = null,
    val productionBatch: String = "",
    val productionDate: String = "",
    val expiryDate: String = ""
) {
    val canSave: Boolean get() = name.isNotBlank()
    val dailyFrequency: Int?
        get() = dailyFrequencyText.trim().toIntOrNull()?.takeIf { it in 1..24 }
}

data class ScanResultUiState(
    val loading: Boolean = true,
    val medicine: MedicineInfo? = null,
    val verifying: Boolean = false,
    val webHits: List<WebSearchHit> = emptyList(),
    val suggestion: MedicineSuggestion? = null,
    val selectedHitIndex: Int? = null,
    val applying: Boolean = false,
    val adding: Boolean = false,
    val discarding: Boolean = false,
    /** 作废成功后由页面消费并返回扫药页 */
    val discarded: Boolean = false,
    val addedUserMedicineId: Long? = null,
    val editing: Boolean = false,
    val draft: ScanArchiveDraft = ScanArchiveDraft(),
    val savingEdit: Boolean = false,
    val error: String? = null,
    val toast: String? = null,
    val unauthorized: Boolean = false,
    val recipients: List<MedicineRecipient> = listOf(MedicineRecipient(null, "我自己")),
    val selectedRecipientId: String? = null,
    /** 上一次已入箱对应的接收人 id（null 表示我本人） */
    val addedRecipientId: String? = null,
    /** 本次扫描是否已加入过任一药箱；加入后档案被引用，不能再作废 */
    val hasAddedInSession: Boolean = false
)

class ScanResultViewModel(
    private val medicineId: Long,
    private val recognizeRepository: RecognizeRepository,
    private val medicineRepository: MedicineRepository,
    private val familyRepository: FamilyRepository,
    private val selfUserId: String? = null
) : ViewModel() {

    private val _state = MutableStateFlow(ScanResultUiState())
    val state: StateFlow<ScanResultUiState> = _state.asStateFlow()

    init {
        load()
        loadRecipients()
    }

    private fun loadRecipients() {
        viewModelScope.launch {
            val relations = runCatching { familyRepository.relations() }.getOrDefault(emptyList())
            _state.update { it.copy(recipients = buildMedicineRecipients(selfUserId, relations)) }
        }
    }

    fun onRecipientSelect(option: MedicineRecipient) {
        _state.update { current ->
            if (current.selectedRecipientId == option.userId) {
                current
            } else {
                current.copy(
                    selectedRecipientId = option.userId,
                    addedUserMedicineId = null
                )
            }
        }
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val info = recognizeRepository.getMedicine(medicineId)
                _state.update {
                    it.copy(
                        loading = false,
                        medicine = info,
                        draft = if (it.editing) it.draft else info.toDraft()
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_SCAN_RESULT_FAILED))
                }
            }
        }
    }

    fun startEdit() {
        val medicine = _state.value.medicine ?: return
        if (_state.value.adding || _state.value.discarding || _state.value.savingEdit) return
        _state.update { it.copy(editing = true, draft = medicine.toDraft(), error = null) }
    }

    fun cancelEdit() {
        val medicine = _state.value.medicine
        _state.update {
            it.copy(
                editing = false,
                savingEdit = false,
                draft = medicine?.toDraft() ?: ScanArchiveDraft(),
                error = null
            )
        }
    }

    fun onDraftName(v: String) = updateDraft { copy(name = v) }
    fun onDraftTradeName(v: String) = updateDraft { copy(tradeName = v) }
    fun onDraftGenericName(v: String) = updateDraft { copy(genericName = v) }
    fun onDraftIndication(v: String) = updateDraft { copy(indication = v) }
    fun onDraftCategory(v: String) = updateDraft { copy(category = v) }
    fun onDraftDosageSummary(v: String) = updateDraft { copy(dosageSummary = v) }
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
    fun onDraftSuggestedSlots(ranges: List<SuggestedTimeRange>) = updateDraft {
        copy(suggestedSlotRanges = ranges)
    }
    fun onDraftQuantifiable(v: Boolean) = updateDraft { copy(isQuantifiable = v) }
    fun onDraftWarnings(v: String) = updateDraft { copy(warnings = v) }
    fun onDraftContraindications(v: String) = updateDraft { copy(contraindications = v) }
    fun onDraftManufacturer(v: String) = updateDraft { copy(manufacturer = v) }
    fun onDraftApprovalNumber(v: String) = updateDraft { copy(approvalNumber = v) }
    fun onDraftNationalDrug(v: Boolean) = updateDraft {
        copy(isNationalDrug = if (isNationalDrug == v) null else v)
    }
    fun onDraftProductionBatch(v: String) = updateDraft { copy(productionBatch = v) }
    fun onDraftProductionDate(v: String) = updateDraft { copy(productionDate = v.take(10)) }
    fun onDraftExpiryDate(v: String) = updateDraft { copy(expiryDate = v.take(10)) }

    /** 手动改完识别字段后回写 medicines。已入箱时不走药箱更新接口，避免包装字段被冲掉。 */
    fun saveEdit() {
        val current = _state.value.medicine ?: return
        val draft = _state.value.draft
        if (!draft.canSave || _state.value.savingEdit) return
        val dateError = draft.dateError()
        if (dateError != null) {
            _state.update { it.copy(toast = dateError) }
            return
        }
        _state.update { it.copy(savingEdit = true, error = null) }
        viewModelScope.launch {
            try {
                val saved = recognizeRepository.updateArchive(draft.toInfo(current.id))
                val alreadyInBox = (_state.value.addedUserMedicineId ?: 0L) > 0L
                _state.update {
                    it.copy(
                        savingEdit = false,
                        editing = false,
                        medicine = saved,
                        draft = saved.toDraft(),
                        toast = if (alreadyInBox) {
                            "识别结果已保存，药箱记录可在药品详情中再改"
                        } else {
                            "识别结果已保存"
                        }
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(savingEdit = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(savingEdit = false, toast = e.toUserMessage(ErrorMessageConstants.SAVE_FAILED))
                }
            }
        }
    }

    /** DeepSeek 网页搜索复查。 */
    fun webVerify() {
        if (_state.value.verifying || _state.value.editing) return
        _state.update { it.copy(verifying = true, error = null) }
        viewModelScope.launch {
            try {
                val result = recognizeRepository.webVerify(medicineId)
                _state.update {
                    it.copy(
                        verifying = false,
                        webHits = result.results,
                        suggestion = result.suggestion,
                        selectedHitIndex = result.results.indices.firstOrNull(),
                        toast = if (result.results.isEmpty()) "未搜到相关网页" else "已获取联网参考"
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(verifying = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(verifying = false, toast = e.toUserMessage(ErrorMessageConstants.WEB_VERIFY_FAILED))
                }
            }
        }
    }

    fun selectHit(index: Int) {
        _state.update { it.copy(selectedHitIndex = index) }
    }

    /** 采用联网字段建议并回写档案。 */
    fun applySuggestion() {
        val current = _state.value.medicine ?: return
        val suggestion = _state.value.suggestion ?: return
        if (_state.value.applying || _state.value.editing) return
        _state.update { it.copy(applying = true) }
        viewModelScope.launch {
            try {
                val merged = current.applySuggestion(suggestion)
                val saved = recognizeRepository.updateArchive(merged)
                _state.update {
                    it.copy(
                        applying = false,
                        medicine = saved,
                        draft = saved.toDraft(),
                        toast = "已采用联网建议"
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(applying = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(applying = false, toast = e.toUserMessage(ErrorMessageConstants.SAVE_FAILED))
                }
            }
        }
    }

    fun ensureInBox(onReady: (Long) -> Unit) {
        val recipientUserId = _state.value.selectedRecipientId
        val recipientLabel = _state.value.recipients
            .firstOrNull { it.userId == recipientUserId }?.label ?: "家人"
        val existing = _state.value.addedUserMedicineId
        if (existing != null && existing > 0L && _state.value.addedRecipientId == recipientUserId) {
            onReady(existing)
            return
        }
        if (_state.value.editing) {
            _state.update { it.copy(toast = "请先保存修改") }
            return
        }
        val info = _state.value.medicine ?: return
        if (_state.value.adding || _state.value.discarding) return
        val name = info.name.trim()
        if (name.isEmpty()) {
            _state.update { it.copy(toast = "药品名称缺失") }
            return
        }
        _state.update { it.copy(adding = true) }
        viewModelScope.launch {
            try {
                val created = medicineRepository.add(
                    name = name,
                    medicineId = info.id.takeIf { it > 0L },
                    isQuantifiable = info.isQuantifiable,
                    doseText = info.doseText ?: info.dosageSummary,
                    totalAmountText = info.totalAmountText,
                    indication = info.indication,
                    dosageSummary = info.dosageSummary,
                    usageMethod = info.usageMethod,
                    dailyFrequency = info.dailyFrequency,
                    mealTiming = info.mealTiming,
                    suggestedSlots = info.suggestedSlots,
                    warnings = info.warnings,
                    contraindications = info.contraindications,
                    rule = info.dosageSummary,
                    targetUserId = recipientUserId
                )
                _state.update {
                    it.copy(
                        adding = false,
                        addedUserMedicineId = created.id,
                        addedRecipientId = recipientUserId,
                        hasAddedInSession = true,
                        toast = if (recipientUserId == null) "已加入我的药箱" else "已加入${recipientLabel}的药箱"
                    )
                }
                onReady(created.id)
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(adding = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(adding = false, toast = e.toUserMessage(ErrorMessageConstants.ADD_FAILED)) }
            }
        }
    }

    /** 作废本次扫药结果：未入箱则删档案，已入箱则仅提示。 */
    fun discard(onDone: () -> Unit) {
        if (_state.value.discarding || _state.value.adding || _state.value.editing) return
        if (_state.value.hasAddedInSession) {
            _state.update { it.copy(toast = "药品已加入药箱，无法作废本次结果") }
            return
        }
        val id = _state.value.medicine?.id ?: return
        _state.update { it.copy(discarding = true) }
        viewModelScope.launch {
            try {
                if (id > 0L) {
                    recognizeRepository.discardArchive(id)
                }
                _state.update { it.copy(discarding = false, discarded = true) }
                onDone()
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(discarding = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(discarding = false, toast = e.toUserMessage(ErrorMessageConstants.DISCARD_FAILED))
                }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }

    private fun updateDraft(block: ScanArchiveDraft.() -> ScanArchiveDraft) {
        _state.update { it.copy(draft = it.draft.block()) }
    }
}

/**
 * 扫药结果页：先核对关键用法，再看其余档案；识别不准时可手动改完再入箱。
 */
@Composable
fun ScanResultScreen(
    viewModel: ScanResultViewModel,
    onBack: () -> Unit,
    onOpenReminder: (Long) -> Unit,
    onLoggedOut: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.unauthorized) {
        if (state.unauthorized) onLoggedOut()
    }
    state.toast?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(1800)
            viewModel.consumeToast()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        PageAtmosphere()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                AppHeader(
                    title = if (state.editing) "编辑结果" else "扫描结果",
                    subtitle = if (state.editing) "名称必填，改完后保存" else "先核对用法，不准可手动改",
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.medicine != null && !state.loading) {
                                if (state.editing) {
                                    TextButton(onClick = viewModel::cancelEdit) {
                                        Text("取消", color = TextTertiary)
                                    }
                                } else {
                                    TextButton(onClick = viewModel::startEdit) {
                                        Text("编辑", color = Brand)
                                    }
                                }
                            }
                            TextButton(
                                onClick = {
                                    if (state.editing) viewModel.cancelEdit() else onBack()
                                }
                            ) {
                                Text("返回", color = TextTertiary)
                            }
                        }
                    }
                )
            }

            when {
                state.loading -> LoadingBox()
                state.error != null && state.medicine == null ->
                    ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
                else -> {
                    val medicine = state.medicine!!
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                    ) {
                        if (state.editing) {
                            ScanEditForm(
                                draft = state.draft,
                                viewModel = viewModel,
                                saving = state.savingEdit
                            )
                        } else {
                            ScanResultBody(
                                medicine = medicine,
                                state = state,
                                viewModel = viewModel,
                                onOpenReminder = onOpenReminder,
                                onBack = onBack
                            )
                        }
                        Spacer(Modifier.height(28.dp))
                    }
                }
            }
        }

        state.toast?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TextPrimary.copy(alpha = 0.92f))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

@Composable
private fun ScanResultBody(
    medicine: MedicineInfo,
    state: ScanResultUiState,
    viewModel: ScanResultViewModel,
    onOpenReminder: (Long) -> Unit,
    onBack: () -> Unit
) {
    Text(
        text = medicine.name.ifBlank { "未识别到药名" },
        style = MaterialTheme.typography.headlineLarge,
        color = TextPrimary,
        fontWeight = FontWeight.Bold
    )
    val meta = identityMeta(medicine)
    if (meta.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = meta,
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary
        )
    }

    Spacer(Modifier.height(20.dp))
    SectionLabel("用法核对")
    KeyFactGrid(medicine)

    medicine.indication?.trim()?.takeIf { it.isNotEmpty() }?.let { indication ->
        Spacer(Modifier.height(18.dp))
        SectionLabel("适应症")
        Text(
            text = indication,
            style = MaterialTheme.typography.bodyLarge,
            color = TextPrimary
        )
    }

    val warnings = medicine.warnings?.trim().orEmpty()
    val contraindications = medicine.contraindications?.trim().orEmpty()
    Spacer(Modifier.height(18.dp))
    SectionLabel("安全提示")
    if (warnings.isEmpty() && contraindications.isEmpty()) {
        Text(
            text = "未识别到注意事项和禁忌，入箱前建议核对说明书",
            style = MaterialTheme.typography.bodyMedium,
            color = TextTertiary
        )
    } else {
        if (warnings.isNotEmpty()) {
            SafetyBlock("注意事项", warnings)
        }
        if (warnings.isNotEmpty() && contraindications.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
        }
        if (contraindications.isNotEmpty()) {
            SafetyBlock("禁忌", contraindications)
        }
    }

    val extraRows = extraArchiveRows(medicine)
    if (extraRows.isNotEmpty()) {
        Spacer(Modifier.height(18.dp))
        SectionLabel("其他信息")
        extraRows.forEachIndexed { index, (label, value) ->
            if (index > 0) ThinDivider()
            ResultField(label, value)
        }
    }

    val packRows = packagingRows(medicine)
    if (packRows.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        PackagingSection(packRows)
    }

    val unknownCount = unknownFieldCount(medicine)
    if (unknownCount > 0) {
        Spacer(Modifier.height(12.dp))
        Text(
            text = "还有 ${unknownCount} 项未识别，可点右上角编辑补全",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )
    }

    Spacer(Modifier.height(8.dp))
    WebVerifySection(
        medicine = medicine,
        verifying = state.verifying,
        hits = state.webHits,
        suggestion = state.suggestion,
        selectedIndex = state.selectedHitIndex,
        applying = state.applying,
        onVerify = viewModel::webVerify,
        onSelect = viewModel::selectHit,
        onApply = viewModel::applySuggestion
    )
    Spacer(Modifier.height(20.dp))
    MedicineRecipientSelector(
        recipients = state.recipients,
        selectedUserId = state.selectedRecipientId,
        onSelect = viewModel::onRecipientSelect
    )
    Spacer(Modifier.height(14.dp))
    ActionBar(
        adding = state.adding,
        discarding = state.discarding,
        alreadyInBox = state.addedUserMedicineId != null &&
            state.addedRecipientId == state.selectedRecipientId,
        recipientLabel = state.recipients.firstOrNull { it.userId == state.selectedRecipientId }?.label
            .takeIf { state.selectedRecipientId != null },
        onAddOnly = { viewModel.ensureInBox { } },
        onAddAndRemind = {
            viewModel.ensureInBox { id -> onOpenReminder(id) }
        },
        onDiscard = {
            viewModel.discard(onDone = onBack)
        }
    )
}

/** 用法四要素：入箱前最先核对的信息，字号高于其余字段。 */
@Composable
private fun KeyFactGrid(info: MedicineInfo) {
    val facts = listOf(
        "用法" to usageMethodLabel(info.usageMethod),
        "每次用量" to displayOrUnknown(info.doseText),
        "每日次数" to (info.dailyFrequency?.takeIf { it > 0 }?.let { "${it}次" } ?: "未识别"),
        "餐时" to mealTimingLabel(info.mealTiming)
    )
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        facts.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth()) {
                pair.forEach { (label, value) ->
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = value,
                            style = MaterialTheme.typography.titleLarge,
                            color = if (value == "未识别") TextTertiary else TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SafetyBlock(label: String, value: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = Danger
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = value,
        style = MaterialTheme.typography.bodyLarge,
        color = Danger
    )
}

@Composable
private fun PackagingSection(rows: List<Pair<String, String>>) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(vertical = 10.dp)
            .semantics {
                contentDescription = if (expanded) "收起包装与批号" else "展开包装与批号"
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "包装与批号",
            style = MaterialTheme.typography.labelMedium,
            color = TextTertiary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = if (expanded) "收起" else "展开",
            style = MaterialTheme.typography.labelMedium,
            color = Brand
        )
    }
    AnimatedVisibility(
        visible = expanded,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Column {
            rows.forEachIndexed { index, (label, value) ->
                if (index > 0) ThinDivider()
                ResultField(label, value)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanEditForm(
    draft: ScanArchiveDraft,
    viewModel: ScanResultViewModel,
    saving: Boolean
) {
    SectionLabel("基本信息")
    FormField(draft.name, viewModel::onDraftName, "药品名称 *", "例如：复方感冒灵颗粒", singleLine = true)
    Spacer(Modifier.height(12.dp))
    FormField(draft.tradeName, viewModel::onDraftTradeName, "商品名称（选填）", "与包装上的商品名一致", singleLine = true)
    Spacer(Modifier.height(12.dp))
    FormField(draft.genericName, viewModel::onDraftGenericName, "通用名称（选填）", "例如：复方感冒灵颗粒", singleLine = true)
    Spacer(Modifier.height(12.dp))
    FormField(draft.indication, viewModel::onDraftIndication, "适应症（选填）", "例如：用于感冒引起的头痛发热", minLines = 2)
    Spacer(Modifier.height(12.dp))
    FormField(draft.category, viewModel::onDraftCategory, "分类（选填）", "例如：感冒用药", singleLine = true)

    Spacer(Modifier.height(20.dp))
    ThinDivider()
    Spacer(Modifier.height(16.dp))

    SectionLabel("用法用量")
    FormField(draft.dosageSummary, viewModel::onDraftDosageSummary, "用法用量摘要（选填）", "例如：开水冲服，一次 1 袋，一日 3 次", minLines = 2)
    Spacer(Modifier.height(12.dp))
    FormField(draft.doseText, viewModel::onDraftDoseText, "单次用量（选填）", "例如：每次 1 袋", singleLine = true)
    Spacer(Modifier.height(12.dp))
    FormField(draft.totalAmountText, viewModel::onDraftTotalAmount, "总量（选填）", "例如：10 袋", singleLine = true)

    Spacer(Modifier.height(14.dp))
    FieldHint("给药方式（选填）")
    Spacer(Modifier.height(8.dp))
    ChipFlow(USAGE_OPTIONS, draft.usageMethod, viewModel::onDraftUsageMethod)

    Spacer(Modifier.height(14.dp))
    FieldHint("每日次数（选填）")
    Spacer(Modifier.height(8.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        FREQUENCY_QUICK.forEach { n ->
            ChoiceChip(
                label = "${n}次",
                selected = draft.dailyFrequencyText == n.toString(),
                onClick = { viewModel.onDraftDailyFrequencySelect(n) },
                modifier = Modifier.padding(end = 8.dp)
            )
        }
        OutlinedTextField(
            value = draft.dailyFrequencyText,
            onValueChange = viewModel::onDraftDailyFrequencyText,
            label = { Text("自定义") },
            placeholder = { Text("1-24") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Next
            ),
            colors = fieldColors(),
            modifier = Modifier.weight(1f)
        )
    }

    Spacer(Modifier.height(14.dp))
    FieldHint("餐时（选填）")
    Spacer(Modifier.height(8.dp))
    MealTimingRow(selected = draft.mealTiming, onSelect = viewModel::onDraftMealTiming)

    Spacer(Modifier.height(14.dp))
    SuggestedSlotsPicker(
        ranges = draft.suggestedSlotRanges,
        onChange = viewModel::onDraftSuggestedSlots
    )

    Spacer(Modifier.height(14.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "记录余量",
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "开启后打卡可自动扣减",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
        }
        Switch(
            checked = draft.isQuantifiable == true,
            onCheckedChange = viewModel::onDraftQuantifiable,
            colors = SwitchDefaults.colors(checkedTrackColor = Brand)
        )
    }

    Spacer(Modifier.height(20.dp))
    ThinDivider()
    Spacer(Modifier.height(16.dp))

    SectionLabel("安全信息")
    FormField(draft.warnings, viewModel::onDraftWarnings, "注意事项（选填）", "例如：服药期间忌烟酒", minLines = 2)
    Spacer(Modifier.height(12.dp))
    FormField(draft.contraindications, viewModel::onDraftContraindications, "禁忌（选填）", "例如：对本品过敏者禁用", minLines = 2)

    Spacer(Modifier.height(20.dp))
    ThinDivider()
    Spacer(Modifier.height(16.dp))

    SectionLabel("包装与批号")
    FormField(draft.manufacturer, viewModel::onDraftManufacturer, "生产单位（选填）", "例如：某某制药", singleLine = true)
    Spacer(Modifier.height(12.dp))
    FormField(draft.approvalNumber, viewModel::onDraftApprovalNumber, "批准文号（选填）", "例如：国药准字 Z20000000", singleLine = true)
    Spacer(Modifier.height(14.dp))
    FieldHint("是否国药（选填）")
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceChip(
            label = "是",
            selected = draft.isNationalDrug == true,
            onClick = { viewModel.onDraftNationalDrug(true) }
        )
        ChoiceChip(
            label = "否",
            selected = draft.isNationalDrug == false,
            onClick = { viewModel.onDraftNationalDrug(false) }
        )
    }
    Spacer(Modifier.height(12.dp))
    FormField(draft.productionBatch, viewModel::onDraftProductionBatch, "生产批号（选填）", "包装上的批号", singleLine = true)
    Spacer(Modifier.height(12.dp))
    FormField(draft.productionDate, viewModel::onDraftProductionDate, "生产日期（选填）", "YYYY-MM-DD", singleLine = true)
    Spacer(Modifier.height(12.dp))
    FormField(draft.expiryDate, viewModel::onDraftExpiryDate, "有效期至（选填）", "YYYY-MM-DD", singleLine = true)

    Spacer(Modifier.height(20.dp))
    Button(
        onClick = viewModel::saveEdit,
        enabled = draft.canSave && !saving,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .semantics { contentDescription = "保存识别结果" },
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Brand,
            contentColor = Color.White,
            disabledContainerColor = Brand.copy(alpha = 0.35f)
        )
    ) {
        Text(
            text = if (saving) "保存中…" else "保存修改",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun WebVerifySection(
    medicine: MedicineInfo,
    verifying: Boolean,
    hits: List<WebSearchHit>,
    suggestion: MedicineSuggestion?,
    selectedIndex: Int?,
    applying: Boolean,
    onVerify: () -> Unit,
    onSelect: (Int) -> Unit,
    onApply: () -> Unit
) {
    // 点选参考条目后弹出详情，不只高亮列表项
    var detailHit by remember { mutableStateOf<WebSearchHit?>(null) }
    // 搜索参考默认收起，避免结果页过长
    var hitsExpanded by remember { mutableStateOf(false) }

    Spacer(Modifier.height(18.dp))
    ThinDivider()
    Spacer(Modifier.height(16.dp))
    SectionLabel("联网复查")
    Text(
        text = "搜索公开网页，结果仅供参考",
        style = MaterialTheme.typography.labelSmall,
        color = TextTertiary
    )
    Spacer(Modifier.height(12.dp))
    OutlinedButton(
        onClick = onVerify,
        enabled = !verifying,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics { contentDescription = "联网复查" },
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Brand),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Brand)
    ) {
        if (verifying) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Brand
            )
            Spacer(Modifier.width(8.dp))
            Text("搜索中…")
        } else {
            Text(if (hits.isEmpty()) "开始联网复查" else "重新联网复查")
        }
    }

    if (hits.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { hitsExpanded = !hitsExpanded }
                .padding(vertical = 10.dp)
                .semantics {
                    contentDescription = if (hitsExpanded) "收起搜索参考" else "展开搜索参考"
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "搜索参考（${hits.size}）",
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (hitsExpanded) "收起" else "展开",
                style = MaterialTheme.typography.labelMedium,
                color = Brand
            )
        }
        AnimatedVisibility(
            visible = hitsExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column {
                hits.forEachIndexed { index, hit ->
                    if (index > 0) ThinDivider()
                    SearchHitRow(
                        hit = hit,
                        selected = selectedIndex == index,
                        onClick = {
                            onSelect(index)
                            detailHit = hit
                        }
                    )
                }
            }
        }
    }

    suggestion?.let { suggested ->
        val diffs = suggestionDiffs(medicine, suggested)
        Spacer(Modifier.height(12.dp))
        SectionLabel("联网整理建议")
        if (diffs.isEmpty()) {
            Text(
                text = "建议与当前识别结果一致",
                style = MaterialTheme.typography.bodyMedium,
                color = TextTertiary
            )
        } else {
            Text(
                text = "只列出和当前结果不同的字段",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )
            diffs.forEachIndexed { index, (label, value) ->
                if (index > 0) ThinDivider()
                ResultField(label, value, if (label == "注意事项" || label == "禁忌") Warning else TextPrimary)
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onApply,
            enabled = !applying,
            modifier = Modifier.fillMaxWidth().height(44.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Brand)
        ) {
            if (applying) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
            } else {
                Text("采用此建议更新上方信息")
            }
        }
    }

    detailHit?.let { hit ->
        SearchHitDetailDialog(
            hit = hit,
            onDismiss = { detailHit = null }
        )
    }
}

/** 搜索参考详情弹窗：展示完整标题 / 摘要 / 来源，可跳转原文。 */
@Composable
private fun SearchHitDetailDialog(
    hit: WebSearchHit,
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val body = hit.summary?.takeIf { it.isNotBlank() }
        ?: hit.snippet?.takeIf { it.isNotBlank() }
        ?: "暂无详细摘要"

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = Color.White,
        title = {
            Column {
                Text(
                    text = hit.title ?: "参考详情",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                val meta = listOfNotNull(
                    hit.siteName?.takeIf { it.isNotBlank() },
                    hit.date?.takeIf { it.isNotBlank() }?.take(10),
                    hit.authority?.takeIf { it >= 3 }?.let { "权威来源" }
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                hit.snippet?.takeIf {
                    it.isNotBlank() && !body.contains(it.take(40))
                }?.let { snip ->
                    Spacer(Modifier.height(12.dp))
                    Text("摘录", style = MaterialTheme.typography.labelMedium, color = TextTertiary)
                    Spacer(Modifier.height(4.dp))
                    Text(snip, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                hit.url?.takeIf { it.isNotBlank() }?.let { url ->
                    Spacer(Modifier.height(12.dp))
                    Text("来源链接", style = MaterialTheme.typography.labelMedium, color = TextTertiary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = url,
                        style = MaterialTheme.typography.bodySmall,
                        color = Brand,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        confirmButton = {
            val url = hit.url?.takeIf { it.isNotBlank() }
            if (url != null) {
                TextButton(
                    onClick = {
                        runCatching { uriHandler.openUri(url) }
                        onDismiss()
                    }
                ) {
                    Text("打开原文", color = Brand)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", color = TextTertiary)
            }
        }
    )
}

@Composable
private fun SearchHitRow(
    hit: WebSearchHit,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = hit.title ?: "无标题",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) Brand else TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            hit.authority?.takeIf { it >= 3 }?.let {
                Spacer(Modifier.width(6.dp))
                Text(
                    "权威",
                    style = MaterialTheme.typography.labelSmall,
                    color = Success,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        hit.siteName?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = hit.snippet?.takeIf { it.isNotBlank() }
                ?: hit.summary?.take(160).orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ActionBar(
    adding: Boolean,
    discarding: Boolean,
    alreadyInBox: Boolean,
    recipientLabel: String?,
    onAddOnly: () -> Unit,
    onAddAndRemind: () -> Unit,
    onDiscard: () -> Unit
) {
    val busy = adding || discarding
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (recipientLabel != null) {
            Button(
                onClick = onAddOnly,
                enabled = !busy && !alreadyInBox,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .semantics { contentDescription = "添加到${recipientLabel}的药箱" },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Brand)
            ) {
                if (adding) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                } else {
                    Text(
                        text = if (alreadyInBox) "已加入${recipientLabel}的药箱" else "添加到${recipientLabel}的药箱",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Button(
                onClick = onAddAndRemind,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .semantics { contentDescription = "加入药箱并设置提醒" },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Brand)
            ) {
                if (adding) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                } else {
                    Icon(Icons.Filled.Alarm, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("加入药箱并设置提醒", fontWeight = FontWeight.SemiBold)
                }
            }
            OutlinedButton(
                onClick = onAddOnly,
                enabled = !busy && !alreadyInBox,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, BrandLight),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Brand)
            ) {
                Text(if (alreadyInBox) "已加入药箱" else "仅加入药箱")
            }
        }
        TextButton(
            onClick = onDiscard,
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .semantics { contentDescription = "取消并作废扫描结果" }
        ) {
            if (discarding) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = TextTertiary
                )
            } else {
                Text("取消（作废本次结果）", color = TextTertiary)
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = TextTertiary
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun FieldHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = TextSecondary,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun ResultField(label: String, value: String, valueColor: Color = TextPrimary) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor
        )
    }
}

@Composable
private fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    singleLine: Boolean = false,
    minLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Brand,
    unfocusedBorderColor = AppBorder,
    focusedLabelColor = Brand,
    cursorColor = Brand,
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White
)

@Composable
private fun MealTimingRow(
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        MEAL_OPTIONS.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) BrandTint else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(vertical = 10.dp)
                    .semantics { contentDescription = "餐时$label" },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) Brand else TextSecondary,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipFlow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            ChoiceChip(
                label = label,
                selected = value == selected,
                onClick = { onSelect(value) }
            )
        }
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) BrandTint else Color.White)
            .border(
                width = 1.dp,
                color = if (selected) Brand else AppBorder,
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Brand else TextSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

private fun identityMeta(info: MedicineInfo): String {
    val parts = mutableListOf<String>()
    val generic = info.genericName?.trim().orEmpty()
    if (generic.isNotEmpty() && generic != info.name) parts += generic
    info.category?.trim()?.takeIf { it.isNotEmpty() }?.let { parts += it }
    when (info.isNationalDrug) {
        true -> parts += "国药"
        false -> parts += "非国药"
        null -> Unit
    }
    return parts.joinToString(" · ")
}

private fun extraArchiveRows(info: MedicineInfo): List<Pair<String, String>> = buildList {
    info.dosageSummary?.trim()?.takeIf { it.isNotEmpty() }?.let { add("用量概要" to it) }
    info.totalAmountText?.trim()?.takeIf { it.isNotEmpty() }?.let { add("总量" to it) }
    parseSuggestedSlots(info.suggestedSlots)
        .joinToString("、") { it.label }
        .takeIf { it.isNotEmpty() }
        ?.let { add("建议时段" to it) }
    when (info.isQuantifiable) {
        true -> add("可计量" to "是")
        false -> add("可计量" to "否")
        null -> Unit
    }
}

private fun packagingRows(info: MedicineInfo): List<Pair<String, String>> = buildList {
    info.manufacturer?.trim()?.takeIf { it.isNotEmpty() }?.let { add("生产单位" to it) }
    info.approvalNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { add("批准文号" to it) }
    info.productionBatch?.trim()?.takeIf { it.isNotEmpty() }?.let { add("生产批号" to it) }
    info.productionDate?.trim()?.takeIf { it.isNotEmpty() }?.let { add("生产日期" to it.take(10)) }
    info.expiryDate?.trim()?.takeIf { it.isNotEmpty() }?.let { add("有效期至" to it.take(10)) }
}

private fun unknownFieldCount(info: MedicineInfo): Int {
    var count = 0
    if (info.genericName.isNullOrBlank()) count++
    if (info.indication.isNullOrBlank()) count++
    if (info.dosageSummary.isNullOrBlank()) count++
    if (info.doseText.isNullOrBlank()) count++
    if (info.usageMethod.isNullOrBlank()) count++
    if (info.dailyFrequency == null || info.dailyFrequency <= 0) count++
    if (info.mealTiming.isNullOrBlank()) count++
    if (info.warnings.isNullOrBlank()) count++
    if (info.contraindications.isNullOrBlank()) count++
    if (info.manufacturer.isNullOrBlank()) count++
    if (info.approvalNumber.isNullOrBlank()) count++
    if (info.expiryDate.isNullOrBlank()) count++
    return count
}

/** 联网建议只展示与当前档案不一致的字段，避免整页重复。 */
private fun suggestionDiffs(
    current: MedicineInfo,
    suggestion: MedicineSuggestion
): List<Pair<String, String>> = buildList {
    fun addIfChanged(label: String, suggested: String?, existing: String?) {
        val next = suggested?.trim().orEmpty()
        if (next.isNotEmpty() && next != existing?.trim().orEmpty()) add(label to next)
    }
    addIfChanged("商品名称", suggestion.tradeName ?: suggestion.name, current.tradeName ?: current.name)
    addIfChanged("通用名称", suggestion.genericName, current.genericName)
    addIfChanged("适应症", suggestion.indication, current.indication)
    addIfChanged("用量概要", suggestion.dosageSummary, current.dosageSummary)
    addIfChanged("每次用量", suggestion.doseText, current.doseText)
    addIfChanged("总量", suggestion.totalAmountText, current.totalAmountText)
    val suggestedUsage = usageMethodLabel(suggestion.usageMethod)
    if (suggestedUsage != "未识别" && suggestedUsage != usageMethodLabel(current.usageMethod)) {
        add("用法" to suggestedUsage)
    }
    suggestion.dailyFrequency?.takeIf { it > 0 && it != current.dailyFrequency }?.let {
        add("每日次数" to "${it}次")
    }
    val suggestedMeal = mealTimingLabel(suggestion.mealTiming)
    if (suggestedMeal != "未识别" && suggestedMeal != mealTimingLabel(current.mealTiming)) {
        add("餐时" to suggestedMeal)
    }
    addIfChanged("建议使用时段", suggestion.suggestedSlots, current.suggestedSlots)
    addIfChanged("注意事项", suggestion.warnings, current.warnings)
    addIfChanged("禁忌", suggestion.contraindications, current.contraindications)
    addIfChanged("生产单位", suggestion.manufacturer, current.manufacturer)
    addIfChanged("批准文号", suggestion.approvalNumber, current.approvalNumber)
    addIfChanged("分类", suggestion.category, current.category)
    addIfChanged("生产批号", suggestion.productionBatch, current.productionBatch)
    addIfChanged("生产日期", suggestion.productionDate, current.productionDate)
    addIfChanged("有效期至", suggestion.expiryDate, current.expiryDate)
}

private fun displayOrUnknown(value: String?): String =
    value?.trim()?.takeIf { it.isNotEmpty() } ?: "未识别"

private fun usageMethodLabel(value: String?): String {
    val raw = value?.trim().orEmpty()
    return when (raw.lowercase()) {
        "oral" -> "口服"
        "topical" -> "外用"
        "eye" -> "滴眼"
        "nose" -> "滴鼻"
        "inhalation" -> "吸入"
        "injection" -> "注射"
        "other" -> "其他"
        "" -> "未识别"
        else -> raw
    }
}

private fun mealTimingLabel(value: String?): String {
    val raw = value?.trim().orEmpty()
    return when (raw.lowercase()) {
        "before" -> "餐前"
        "after" -> "餐后"
        "empty" -> "空腹"
        "none" -> "无要求"
        "" -> "未识别"
        else -> raw
    }
}

private fun MedicineInfo.toDraft() = ScanArchiveDraft(
    name = name,
    tradeName = tradeName.orEmpty(),
    genericName = genericName.orEmpty(),
    indication = indication.orEmpty(),
    category = category.orEmpty(),
    dosageSummary = dosageSummary.orEmpty(),
    doseText = doseText.orEmpty(),
    totalAmountText = totalAmountText.orEmpty(),
    usageMethod = usageMethod.orEmpty(),
    dailyFrequencyText = dailyFrequency?.toString().orEmpty(),
    mealTiming = mealTiming.orEmpty(),
    suggestedSlotRanges = parseSuggestedSlots(suggestedSlots),
    isQuantifiable = isQuantifiable,
    warnings = warnings.orEmpty(),
    contraindications = contraindications.orEmpty(),
    manufacturer = manufacturer.orEmpty(),
    approvalNumber = approvalNumber.orEmpty(),
    isNationalDrug = isNationalDrug,
    productionBatch = productionBatch.orEmpty(),
    productionDate = productionDate?.take(10).orEmpty(),
    expiryDate = expiryDate?.take(10).orEmpty()
)

private fun ScanArchiveDraft.toInfo(id: Long): MedicineInfo {
    val displayName = name.trim()
    val trade = tradeName.trim().ifEmpty { displayName }
    return MedicineInfo(
        id = id,
        tradeName = trade,
        genericName = genericName.trim().ifEmpty { null },
        name = displayName,
        indication = indication.trim().ifEmpty { null },
        dosageSummary = dosageSummary.trim().ifEmpty { null },
        isQuantifiable = isQuantifiable,
        doseText = doseText.trim().ifEmpty { null },
        totalAmountText = totalAmountText.trim().ifEmpty { null },
        usageMethod = usageMethod.ifEmpty { null },
        dailyFrequency = dailyFrequency,
        mealTiming = mealTiming.ifEmpty { null },
        suggestedSlots = formatSuggestedSlots(suggestedSlotRanges),
        warnings = warnings.trim().ifEmpty { null },
        contraindications = contraindications.trim().ifEmpty { null },
        manufacturer = manufacturer.trim().ifEmpty { null },
        approvalNumber = approvalNumber.trim().ifEmpty { null },
        category = category.trim().ifEmpty { null },
        isNationalDrug = isNationalDrug,
        productionBatch = productionBatch.trim().ifEmpty { null },
        productionDate = productionDate.trim().ifEmpty { null },
        expiryDate = expiryDate.trim().ifEmpty { null }
    )
}

private fun ScanArchiveDraft.dateError(): String? {
    fun invalid(value: String) = value.isNotBlank() && !DATE_PATTERN.matches(value.trim())
    return when {
        invalid(productionDate) -> "生产日期请按 YYYY-MM-DD 填写"
        invalid(expiryDate) -> "有效期请按 YYYY-MM-DD 填写"
        else -> null
    }
}
