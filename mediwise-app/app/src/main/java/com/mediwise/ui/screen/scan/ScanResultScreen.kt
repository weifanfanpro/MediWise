package com.mediwise.ui.screen.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.model.MedicineInfo
import com.mediwise.data.model.MedicineSuggestion
import com.mediwise.data.model.WebSearchHit
import com.mediwise.data.model.applySuggestion
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.MedicineRepository
import com.mediwise.data.repository.RecognizeRepository
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.BrandLighter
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
    val error: String? = null,
    val toast: String? = null,
    val unauthorized: Boolean = false
)

class ScanResultViewModel(
    private val medicineId: Long,
    private val recognizeRepository: RecognizeRepository,
    private val medicineRepository: MedicineRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ScanResultUiState())
    val state: StateFlow<ScanResultUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val info = recognizeRepository.getMedicine(medicineId)
                _state.update { it.copy(loading = false, medicine = info) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(loading = false, error = e.message ?: "加载识别结果失败")
                }
            }
        }
    }

    /** DeepSeek 网页搜索复查。 */
    fun webVerify() {
        if (_state.value.verifying) return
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
                    it.copy(verifying = false, toast = e.message ?: "联网复查失败")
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
        if (_state.value.applying) return
        _state.update { it.copy(applying = true) }
        viewModelScope.launch {
            try {
                val merged = current.applySuggestion(suggestion)
                val saved = recognizeRepository.updateArchive(merged)
                _state.update {
                    it.copy(
                        applying = false,
                        medicine = saved,
                        toast = "已采用联网建议"
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(applying = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(applying = false, toast = e.message ?: "保存失败")
                }
            }
        }
    }

    fun ensureInBox(onReady: (Long) -> Unit) {
        val existing = _state.value.addedUserMedicineId
        if (existing != null && existing > 0L) {
            onReady(existing)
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
                    rule = info.dosageSummary
                )
                _state.update {
                    it.copy(
                        adding = false,
                        addedUserMedicineId = created.id,
                        toast = "已加入我的药箱"
                    )
                }
                onReady(created.id)
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(adding = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(adding = false, toast = e.message ?: "添加失败") }
            }
        }
    }

    /** 作废本次扫药结果：未入箱则删档案，已入箱则仅提示。 */
    fun discard(onDone: () -> Unit) {
        if (_state.value.discarding || _state.value.adding) return
        if (_state.value.addedUserMedicineId != null) {
            _state.update { it.copy(toast = "已加入药箱，无法作废，可直接返回") }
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
                    it.copy(discarding = false, toast = e.message ?: "作废失败")
                }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}

/**
 * 扫药结果页：展示识别字段 + 联网复查参考 + 入箱 / 设提醒。
 * Material 3 蓝白品牌风，独立于扫药拍照页。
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        // 顶部氛围渐变，避免整页纯平铺底色
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Brand.copy(alpha = 0.14f), BrandLighter.copy(alpha = 0.08f), Color.Transparent)
                    )
                )
        )
        Column(modifier = Modifier.fillMaxSize()) {
            ResultTopBar(
                title = state.medicine?.name?.takeIf { it.isNotBlank() } ?: "识别结果",
                onBack = onBack
            )

            when {
                state.loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Brand)
                    }
                }
                state.error != null && state.medicine == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(state.error!!, color = Danger)
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = viewModel::load) {
                            Text("重试", color = Brand)
                        }
                    }
                }
                else -> {
                    val medicine = state.medicine!!
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                    ) {
                        HeroCard(name = medicine.name)
                        Spacer(Modifier.height(14.dp))
                        FieldSection(medicine)
                        Spacer(Modifier.height(14.dp))
                        WebVerifySection(
                            verifying = state.verifying,
                            hits = state.webHits,
                            suggestion = state.suggestion,
                            selectedIndex = state.selectedHitIndex,
                            applying = state.applying,
                            onVerify = viewModel::webVerify,
                            onSelect = viewModel::selectHit,
                            onApply = viewModel::applySuggestion
                        )
                        Spacer(Modifier.height(18.dp))
                        ActionBar(
                            adding = state.adding,
                            discarding = state.discarding,
                            alreadyInBox = state.addedUserMedicineId != null,
                            onAddOnly = { viewModel.ensureInBox { } },
                            onAddAndRemind = {
                                viewModel.ensureInBox { id -> onOpenReminder(id) }
                            },
                            onDiscard = {
                                viewModel.discard(onDone = onBack)
                            }
                        )
                        Spacer(Modifier.height(36.dp))
                    }
                }
            }
        }

        state.toast?.let { msg ->
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp),
                shape = RoundedCornerShape(24.dp),
                color = TextPrimary.copy(alpha = 0.92f),
                shadowElevation = 6.dp
            ) {
                Text(
                    text = msg,
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun ResultTopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.semantics { contentDescription = "返回" }
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = TextPrimary)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun HeroCard(name: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(Brand, BrandLight, BrandLighter)
                )
            )
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Medication,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    "扫药识别完成",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.9f)
                )
                Text(
                    name.ifBlank { "未识别到药名" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    "可核对信息，或联网复查后参考采用",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun FieldSection(info: MedicineInfo) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        tonalElevation = 0.dp,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "识别到的药品信息",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Spacer(Modifier.height(10.dp))
            ResultField("商品名称", displayOrUnknown(info.tradeName ?: info.name))
            ResultField("通用名称", displayOrUnknown(info.genericName))
            ResultField("适应症", displayOrUnknown(info.indication))
            ResultField("用量概要", displayOrUnknown(info.dosageSummary))
            ResultField("每次用量", displayOrUnknown(info.doseText))
            ResultField("总量", displayOrUnknown(info.totalAmountText))
            ResultField("用法", usageMethodLabel(info.usageMethod))
            ResultField(
                "每日次数",
                info.dailyFrequency?.takeIf { it > 0 }?.let { "${it}次" } ?: "未识别"
            )
            ResultField("餐食", mealTimingLabel(info.mealTiming))
            ResultField("建议使用时段", displayOrUnknown(info.suggestedSlots))
            ResultField(
                "可计量",
                when (info.isQuantifiable) {
                    true -> "是"
                    false -> "否"
                    null -> "未识别"
                }
            )
            ResultField("注意事项", displayOrUnknown(info.warnings), Danger)
            ResultField("禁忌", displayOrUnknown(info.contraindications), Danger)
            ResultField("生产单位", displayOrUnknown(info.manufacturer))
            ResultField("批准文号", displayOrUnknown(info.approvalNumber))
            ResultField("分类", displayOrUnknown(info.category))
            ResultField(
                "是否国药",
                when (info.isNationalDrug) {
                    true -> "是"
                    false -> "否"
                    null -> "未识别"
                }
            )
            ResultField("生产批号", displayOrUnknown(info.productionBatch))
            ResultField("生产日期", displayOrUnknown(info.productionDate))
            ResultField("有效期至", displayOrUnknown(info.expiryDate))
        }
    }
}

@Composable
private fun WebVerifySection(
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

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.TravelExplore, null, tint = Brand, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "联网复查",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Text(
                        "用 DeepSeek 搜索公开网页，结果仅供参考",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary
                    )
                }
            }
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
                    Icon(Icons.Filled.Language, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (hits.isEmpty()) "开始联网复查" else "重新联网复查")
                }
            }

            if (hits.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { hitsExpanded = !hitsExpanded }
                        .padding(vertical = 6.dp)
                        .semantics {
                            contentDescription = if (hitsExpanded) "收起搜索参考" else "展开搜索参考"
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "搜索参考（${hits.size}）· 点选查看",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (hitsExpanded) "收起" else "展开",
                        style = MaterialTheme.typography.labelMedium,
                        color = Brand
                    )
                    Icon(
                        imageVector = if (hitsExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = Brand,
                        modifier = Modifier.size(20.dp)
                    )
                }
                AnimatedVisibility(
                    visible = hitsExpanded,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        hits.forEachIndexed { index, hit ->
                            SearchHitCard(
                                hit = hit,
                                selected = selectedIndex == index,
                                onClick = {
                                    onSelect(index)
                                    detailHit = hit
                                }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }

            suggestion?.let {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BrandTint,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                null,
                                tint = Brand,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "联网整理建议",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        ResultField("商品名称", displayOrUnknown(it.tradeName ?: it.name))
                        ResultField("通用名称", displayOrUnknown(it.genericName))
                        ResultField("适应症", displayOrUnknown(it.indication))
                        ResultField("用量概要", displayOrUnknown(it.dosageSummary))
                        ResultField(
                            "可计量",
                            when (it.isQuantifiable) {
                                true -> "是"
                                false -> "否"
                                null -> "未识别"
                            }
                        )
                        ResultField("每次用量", displayOrUnknown(it.doseText))
                        ResultField("总量", displayOrUnknown(it.totalAmountText))
                        ResultField("用法", usageMethodLabel(it.usageMethod))
                        ResultField(
                            "每日次数",
                            it.dailyFrequency?.takeIf { n -> n > 0 }?.let { n -> "${n}次" } ?: "未识别"
                        )
                        ResultField("餐食", mealTimingLabel(it.mealTiming))
                        ResultField("建议使用时段", displayOrUnknown(it.suggestedSlots))
                        ResultField("注意事项", displayOrUnknown(it.warnings), Warning)
                        ResultField("禁忌", displayOrUnknown(it.contraindications), Danger)
                        ResultField("生产单位", displayOrUnknown(it.manufacturer))
                        ResultField("批准文号", displayOrUnknown(it.approvalNumber))
                        ResultField("分类", displayOrUnknown(it.category))
                        ResultField("生产批号", displayOrUnknown(it.productionBatch))
                        ResultField("生产日期", displayOrUnknown(it.productionDate))
                        ResultField("有效期至", displayOrUnknown(it.expiryDate))
                        Spacer(Modifier.height(8.dp))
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
                }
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
private fun SearchHitCard(
    hit: WebSearchHit,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) BrandTint else AppBackground,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) Modifier.border(1.dp, Brand, RoundedCornerShape(14.dp))
                else Modifier
            )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = hit.title ?: "无标题",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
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
}

@Composable
private fun ActionBar(
    adding: Boolean,
    discarding: Boolean,
    alreadyInBox: Boolean,
    onAddOnly: () -> Unit,
    onAddAndRemind: () -> Unit,
    onDiscard: () -> Unit
) {
    val busy = adding || discarding
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
private fun ResultField(label: String, value: String, valueColor: Color = TextSecondary) {
    Row(modifier = Modifier.padding(vertical = 5.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextTertiary,
            modifier = Modifier.width(78.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor,
            modifier = Modifier.weight(1f)
        )
    }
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
