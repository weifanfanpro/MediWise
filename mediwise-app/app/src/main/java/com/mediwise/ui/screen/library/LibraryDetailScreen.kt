package com.mediwise.ui.screen.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import com.mediwise.common.MediaUrls
import com.mediwise.data.model.MedicineLibraryItem
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.LibraryRepository
import com.mediwise.data.repository.MedicineRepository
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.ErrorBox
import com.mediwise.ui.components.LoadingBox
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextTertiary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

/** 无图详情头像兜底：白底药房图标。 */
@Composable
private fun LibraryHeroFallback() {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.LocalPharmacy,
            null,
            tint = Color.White,
            modifier = Modifier.size(28.dp)
        )
    }
}

data class LibraryDetailUiState(
    val loading: Boolean = true,
    val item: MedicineLibraryItem? = null,
    val adding: Boolean = false,
    val error: String? = null,
    val toast: String? = null,
    val unauthorized: Boolean = false,
    val added: Boolean = false
)

/**
 * 药品库详情：独立页面，只读展示药典信息 + 一键入箱。
 * 不复用「我的药箱」药品详情（无提醒计划 / 删除等药箱操作）。
 */
class LibraryDetailViewModel(
    private val libraryId: Long,
    private val libraryRepository: LibraryRepository,
    private val medicineRepository: MedicineRepository
) : ViewModel() {

    private val _state = MutableStateFlow(LibraryDetailUiState())
    val state: StateFlow<LibraryDetailUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val item = libraryRepository.get(libraryId)
                _state.update { it.copy(loading = false, item = item) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(loading = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toUserMessage(ErrorMessageConstants.LOAD_FAILED)) }
            }
        }
    }

    fun addToMyMedicines() {
        val item = _state.value.item ?: return
        if (_state.value.adding) return
        _state.update { it.copy(adding = true, error = null) }
        viewModelScope.launch {
            try {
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
                _state.update { it.copy(adding = false, toast = "已加入我的药箱", added = true) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(adding = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(adding = false, error = e.toUserMessage(ErrorMessageConstants.ADD_FAILED)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}

private fun mealLabel(timing: String?): String = when (timing) {
    "before" -> "餐前"
    "after" -> "餐后"
    "empty" -> "空腹"
    "none" -> "不限"
    else -> timing?.takeIf { it.isNotBlank() } ?: "未填写"
}

private fun usageLabel(method: String?): String = when (method) {
    "oral" -> "口服"
    "topical" -> "外用"
    "eye" -> "滴眼"
    "nose" -> "滴鼻"
    "inhalation" -> "吸入"
    "injection" -> "注射"
    "other" -> "其他"
    else -> method?.takeIf { it.isNotBlank() } ?: "未填写"
}

@Composable
fun LibraryDetailScreen(
    viewModel: LibraryDetailViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.load() }
    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }
    LaunchedEffect(state.toast) {
        state.toast?.let {
            kotlinx.coroutines.delay(1600)
            viewModel.consumeToast()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        when {
            state.loading -> LoadingBox()
            state.error != null && state.item == null ->
                ErrorBox(message = state.error!!, onRetry = { viewModel.load() })
            else -> {
                val item = state.item
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.semantics { contentDescription = "返回" }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = TextPrimary)
                        }
                        Text(
                            text = "药品百科",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    if (item != null) {
                        // 英雄卡
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(Brush.linearGradient(listOf(Brand, BrandLight)))
                                .padding(20.dp)
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val heroImage = MediaUrls.resolve(item.imageUrl)
                                    if (heroImage != null) {
                                        SubcomposeAsyncImage(
                                            model = heroImage,
                                            contentDescription = item.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                        ) {
                                            when (painter.state) {
                                                is AsyncImagePainter.State.Success -> SubcomposeAsyncImageContent()
                                                else -> LibraryHeroFallback()
                                            }
                                        }
                                    } else {
                                        LibraryHeroFallback()
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.displayName,
                                            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 22.sp),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                        val subtitle = listOfNotNull(
                                            item.genericName?.takeIf { it.isNotBlank() && it != item.tradeName },
                                            item.category?.takeIf { it.isNotBlank() },
                                            if (item.isNationalDrug == true) "国药" else null
                                        ).joinToString(" · ")
                                        if (subtitle.isNotBlank()) {
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White.copy(alpha = 0.9f)
                                            )
                                        }
                                    }
                                }
                                if (!item.manufacturer.isNullOrBlank()) {
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = item.manufacturer,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.88f)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        AppCard {
                            DetailLine("商品名称", item.tradeName)
                            DetailLine("通用名称", item.genericName)
                            DetailLine("批准文号", item.approvalNumber)
                            DetailLine("生产单位", item.manufacturer)
                            DetailLine("适应症", item.indication)
                            DetailLine("用法用量摘要", item.dosageSummary)
                            DetailLine("每日次数", item.dailyFrequency?.let { "$it 次" })
                            DetailLine("单次用量", item.doseText)
                            DetailLine("药品总量", item.totalAmountText)
                            DetailLine("用药方式", usageLabel(item.usageMethod))
                            DetailLine("能否量化", when (item.isQuantifiable) {
                                true -> "能"
                                false -> "不能"
                                null -> null
                            })
                            DetailLine("餐时", mealLabel(item.mealTiming))
                            DetailLine("建议使用时段", item.suggestedSlots)
                            DetailLine("分类", item.category)
                            DetailLine("是否国药", when (item.isNationalDrug) {
                                true -> "是"
                                false -> "否"
                                null -> null
                            })
                            DetailLine("注意事项", item.warnings, danger = true)
                            DetailLine("禁忌", item.contraindications, danger = true)
                        }

                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = viewModel::addToMyMedicines,
                            enabled = !state.adding,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .semantics { contentDescription = "加入我的药箱" },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Brand,
                                contentColor = Color.White,
                                disabledContainerColor = Brand.copy(alpha = 0.35f)
                            )
                        ) {
                            if (state.adding) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("添加中…")
                            } else {
                                Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("加入我的药箱", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        state.error?.let {
                            Spacer(Modifier.height(10.dp))
                            Text(it, style = MaterialTheme.typography.bodySmall, color = Danger)
                        }

                        Spacer(Modifier.height(28.dp))
                        Text(
                            text = "本页为官方药品资料（只读）。加入药箱后可在「我的药箱」中设置提醒，不能修改资料库内容。",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary
                        )
                        Spacer(Modifier.height(32.dp))
                    }
                }
            }
        }

        state.toast?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 36.dp)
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
private fun DetailLine(label: String, value: String?, danger: Boolean = false) {
    val display = value?.takeIf { it.isNotBlank() } ?: "未填写"
    val empty = value.isNullOrBlank()
    Column(modifier = Modifier.padding(bottom = 12.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        Spacer(Modifier.height(2.dp))
        Text(
            text = display,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                empty -> TextTertiary
                danger -> Danger
                else -> TextPrimary
            },
            fontWeight = if (empty) FontWeight.Normal else FontWeight.Medium
        )
    }
}
