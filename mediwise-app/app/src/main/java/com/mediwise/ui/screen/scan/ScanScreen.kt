package com.mediwise.ui.screen.scan

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.mediwise.common.ImageUtil
import com.mediwise.data.model.MedicineInfo
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.MedicineRepository
import com.mediwise.data.repository.RecognizeRepository
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.components.PillTag
import com.mediwise.ui.components.SectionTitle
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 待识别图片：预览模型 + 压缩后字节。 */
data class PendingScanImage(
    val preview: Any,
    val bytes: ByteArray
)

data class ScanUiState(
    val recognizing: Boolean = false,
    /** 待提交的多图队列 */
    val pendingImages: List<PendingScanImage> = emptyList(),
    val result: MedicineInfo? = null,
    /** 已加入药箱后的 user_medicine.id，用于继续设置提醒 */
    val addedUserMedicineId: Long? = null,
    val error: String? = null,
    val unauthorized: Boolean = false,
    val toast: String? = null,
    val adding: Boolean = false
) {
    val canRecognize: Boolean get() = pendingImages.isNotEmpty() && !recognizing
}

/** 与后端一致的多图上限。 */
const val MAX_SCAN_IMAGES = 6

class ScanViewModel(
    private val recognizeRepository: RecognizeRepository,
    private val medicineRepository: MedicineRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ScanUiState())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    /** 追加待识别图片（相机多拍 / 相册多选）。 */
    fun addImages(images: List<PendingScanImage>) {
        if (images.isEmpty()) return
        _state.update { s ->
            val room = (MAX_SCAN_IMAGES - s.pendingImages.size).coerceAtLeast(0)
            if (room == 0) {
                s.copy(toast = "最多选择 $MAX_SCAN_IMAGES 张图片", result = null, error = null)
            } else {
                s.copy(
                    pendingImages = s.pendingImages + images.take(room),
                    result = null,
                    error = null,
                    toast = if (images.size > room) "已达上限，仅加入前 $room 张" else null
                )
            }
        }
    }

    fun removeImage(index: Int) {
        _state.update { s ->
            if (index !in s.pendingImages.indices) s
            else s.copy(pendingImages = s.pendingImages.toMutableList().also { it.removeAt(index) })
        }
    }

    /** 将队列中全部图片一并交给后端识别。 */
    fun recognizePending() {
        val images = _state.value.pendingImages
        if (images.isEmpty() || _state.value.recognizing) return
        _state.update { it.copy(recognizing = true, result = null, error = null) }
        viewModelScope.launch {
            try {
                val compressed = withContext(Dispatchers.Default) {
                    images.map { img -> ImageUtil.compress(img.bytes) }
                }
                val info = recognizeRepository.recognize(compressed)
                // 识别成功后留在本页列出信息，不清导航；清待识队列避免重复提交
                _state.update {
                    it.copy(
                        recognizing = false,
                        result = info,
                        addedUserMedicineId = null,
                        pendingImages = emptyList(),
                        error = null
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(recognizing = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        recognizing = false,
                        error = e.message ?: "识别失败，请换更清晰的图片"
                    )
                }
            }
        }
    }

    /**
     * 相机回调兼容：直接追加多拍结果（不立即识别，由用户点「开始识别」）。
     */
    fun addCapturedShots(shots: List<ByteArray>) {
        addImages(shots.map { PendingScanImage(preview = it, bytes = it) })
    }

    /** 仅加入药箱，仍留在扫药结果列表。 */
    fun addToMyMedicines() {
        ensureInBox { /* 留在本页 */ }
    }

    /**
     * 确保已入箱后回调药箱条目 id（可继续设置提醒）。
     * 已入箱则直接复用 [ScanUiState.addedUserMedicineId]。
     */
    fun ensureInBox(onReady: (Long) -> Unit) {
        val existingId = _state.value.addedUserMedicineId
        if (existingId != null && existingId > 0L) {
            onReady(existingId)
            return
        }
        val info = _state.value.result ?: return
        if (_state.value.adding) return
        val name = info.name.trim()
        if (name.isEmpty()) {
            _state.update { it.copy(toast = "药品名称缺失，请重新识别") }
            return
        }
        _state.update { it.copy(adding = true) }
        viewModelScope.launch {
            try {
                val archiveId = info.id.takeIf { it > 0L }
                val created = medicineRepository.add(
                    name = name,
                    medicineId = archiveId,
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

    fun reset() = _state.update {
        it.copy(
            result = null,
            addedUserMedicineId = null,
            error = null,
            pendingImages = emptyList()
        )
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}

/**
 * 扫药页：支持多图拍摄 / 多选相册，一并提交识别。
 */
@Composable
fun ScanScreen(
    viewModel: ScanViewModel,
    onOpenLibrary: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenManualAdd: () -> Unit,
    /** 入箱后进入提醒设置（参数为 user_medicine.id） */
    onOpenReminder: (Long) -> Unit = {},
    onLoggedOut: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val multiPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_SCAN_IMAGES)
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val images = uris.mapNotNull { uri ->
            val bytes = ImageUtil.loadCompressed(context, uri) ?: return@mapNotNull null
            PendingScanImage(preview = uri, bytes = bytes)
        }
        viewModel.addImages(images)
    }

    LaunchedEffect(state.unauthorized) {
        if (state.unauthorized) onLoggedOut()
    }

    // 识别出结果后滚到信息列表，避免用户还停在拍照区
    LaunchedEffect(state.result?.id, state.result?.name) {
        if (state.result != null) {
            kotlinx.coroutines.delay(120)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    state.toast?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(1600)
            viewModel.consumeToast()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
        ) {
            AppHeader(title = "扫药", subtitle = "识别后先看信息，再加入药箱或设置提醒")

            ScanPreviewArea(
                state = state,
                onTapCamera = onOpenCamera,
                onRemove = viewModel::removeImage,
                onAddMore = {
                    if (state.pendingImages.size < MAX_SCAN_IMAGES) onOpenCamera()
                }
            )

            Spacer(Modifier.height(14.dp))

            // 有待识别图时展示「开始识别」
            if (state.pendingImages.isNotEmpty()) {
                Button(
                    onClick = viewModel::recognizePending,
                    enabled = state.canRecognize,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .semantics { contentDescription = "开始识别" },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Brand)
                ) {
                    if (state.recognizing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("识别中…", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Text(
                            "开始识别（${state.pendingImages.size} 张）",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            Button(
                onClick = onOpenCamera,
                enabled = !state.recognizing && state.pendingImages.size < MAX_SCAN_IMAGES,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .semantics { contentDescription = "拍照识别药品" },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.pendingImages.isEmpty()) Brand else BrandLight
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (state.pendingImages.isEmpty()) "拍照识别" else "继续拍照",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "其他方式",
                style = MaterialTheme.typography.titleSmall,
                color = TextSecondary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 2.dp, bottom = 8.dp)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EntryTile(
                    title = "相册多选",
                    subtitle = "一次最多${MAX_SCAN_IMAGES}张",
                    icon = Icons.Filled.PhotoLibrary,
                    enabled = !state.recognizing && state.pendingImages.size < MAX_SCAN_IMAGES,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        multiPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
                EntryTile(
                    title = "药品库",
                    subtitle = "检索后加入药箱",
                    icon = Icons.Filled.MedicalServices,
                    enabled = true,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenLibrary
                )
            }

            Spacer(Modifier.height(10.dp))
            ManualEntryBanner(
                enabled = !state.recognizing,
                onClick = onOpenManualAdd
            )

            state.error?.let { err ->
                Spacer(Modifier.height(14.dp))
                AppCard {
                    Text(err, style = MaterialTheme.typography.bodyMedium, color = Danger)
                    TextButton(onClick = viewModel::reset, modifier = Modifier.height(40.dp)) {
                        Text("重新选择", color = Brand, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            state.result?.let { info ->
                Spacer(Modifier.height(18.dp))
                SectionTitle(text = "识别到的药品信息")
                Spacer(Modifier.height(8.dp))
                RecognizeResultCard(
                    info = info,
                    adding = state.adding,
                    alreadyInBox = state.addedUserMedicineId != null,
                    onAdd = viewModel::addToMyMedicines,
                    onSetReminder = {
                        viewModel.ensureInBox { userMedicineId ->
                            onOpenReminder(userMedicineId)
                        }
                    },
                    onReset = viewModel::reset
                )
            }

            Spacer(Modifier.height(16.dp))
            TipsCard()
            Spacer(Modifier.height(28.dp))
        }

        state.toast?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TextPrimary.copy(alpha = 0.92f))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}

/** 取景区：空态 / 多图缩略 / 识别中。 */
@Composable
private fun ScanPreviewArea(
    state: ScanUiState,
    onTapCamera: () -> Unit,
    onRemove: (Int) -> Unit,
    onAddMore: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.35f)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Brand.copy(alpha = 0.12f),
                        BrandLighter.copy(alpha = 0.35f),
                        Color.White
                    )
                )
            )
            .clickable(
                enabled = !state.recognizing && state.pendingImages.isEmpty(),
                onClick = onTapCamera
            ),
        contentAlignment = Alignment.Center
    ) {
        if (state.pendingImages.isEmpty() && !state.recognizing) {
            ScanFrameOverlay(modifier = Modifier.fillMaxSize().padding(22.dp))
        }

        when {
            state.recognizing -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Brand, strokeWidth = 3.dp)
                Spacer(Modifier.height(12.dp))
                Text(
                    "正在识别 ${state.pendingImages.size} 张图片…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium
                )
            }
            state.pendingImages.isNotEmpty() -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "已选 ${state.pendingImages.size}/$MAX_SCAN_IMAGES 张",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.pendingImages.forEachIndexed { index, img ->
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, Brand.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
                        ) {
                            AsyncImage(
                                model = img.preview,
                                contentDescription = "待识别第${index + 1}张",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .clickable { onRemove(index) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "移除",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    if (state.pendingImages.size < MAX_SCAN_IMAGES) {
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(BrandTint)
                                .border(1.dp, Brand.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                                .clickable(onClick = onAddMore)
                                .semantics { contentDescription = "继续添加图片" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = Brand,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Brand, BrandLight))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DocumentScanner,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "对准药盒或说明书",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "支持连拍多张，一并识别更准确",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextTertiary
                )
            }
        }
    }
}

@Composable
private fun ScanFrameOverlay(modifier: Modifier = Modifier) {
    val brand = Brand
    Canvas(modifier = modifier) {
        val stroke = 2.dp.toPx()
        val corner = 18.dp.toPx()
        val arm = 28.dp.toPx()
        drawRoundRect(
            color = brand.copy(alpha = 0.35f),
            style = Stroke(
                width = stroke,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
            ),
            cornerRadius = CornerRadius(corner, corner)
        )
        val w = size.width
        val h = size.height
        val thick = 3.dp.toPx()
        drawLine(brand, Offset(0f, corner), Offset(0f, 0f + arm), thick)
        drawLine(brand, Offset(0f, 0f), Offset(arm, 0f), thick)
        drawLine(brand, Offset(w, corner), Offset(w, arm), thick)
        drawLine(brand, Offset(w, 0f), Offset(w - arm, 0f), thick)
        drawLine(brand, Offset(0f, h - corner), Offset(0f, h - arm), thick)
        drawLine(brand, Offset(0f, h), Offset(arm, h), thick)
        drawLine(brand, Offset(w, h - corner), Offset(w, h - arm), thick)
        drawLine(brand, Offset(w, h), Offset(w - arm, h), thick)
    }
}

@Composable
private fun EntryTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 16.dp)
            .semantics { contentDescription = title },
        horizontalAlignment = Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(BrandTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = Brand, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
    }
}

@Composable
private fun ManualEntryBanner(enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.horizontalGradient(
                    colors = listOf(Brand.copy(alpha = 0.10f), BrandLight.copy(alpha = 0.18f))
                )
            )
            .border(1.dp, Brand.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .semantics { contentDescription = "手动录入药品" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Brand),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.EditNote, null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("手动录入", style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
            Text("没有药盒照片？直接填写药名与用法", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Brand, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun RecognizeResultCard(
    info: MedicineInfo,
    adding: Boolean,
    alreadyInBox: Boolean,
    onAdd: () -> Unit,
    onSetReminder: () -> Unit,
    onReset: () -> Unit
) {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = info.name.ifBlank { "未识别到药名" },
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            PillTag(
                text = if (alreadyInBox) "已入箱" else "已识别",
                color = Success
            )
        }
        Spacer(Modifier.height(12.dp))
        // 固定字段逐条列出：未识别显示「未识别」，方便用户核对后再设提醒
        InfoLine("药品名称", displayOrUnknown(info.name))
        InfoLine("适应症", displayOrUnknown(info.indication))
        InfoLine("用量概要", displayOrUnknown(info.dosageSummary))
        InfoLine("每次用量", displayOrUnknown(info.doseText))
        InfoLine("总量", displayOrUnknown(info.totalAmountText))
        InfoLine("用法", usageMethodLabel(info.usageMethod))
        InfoLine(
            "每日次数",
            info.dailyFrequency?.takeIf { it > 0 }?.let { "${it}次" } ?: "未识别"
        )
        InfoLine("服药时机", mealTimingLabel(info.mealTiming))
        InfoLine(
            "可计量",
            when (info.isQuantifiable) {
                true -> "是"
                false -> "否"
                null -> "未识别"
            }
        )
        InfoLine("注意事项", displayOrUnknown(info.warnings), Danger)
        InfoLine("禁忌", displayOrUnknown(info.contraindications), Danger)

        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onSetReminder,
            enabled = !adding,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Brand)
        ) {
            if (adding) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
            } else {
                Text("设置用药提醒", style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onAdd,
            enabled = !adding && !alreadyInBox,
            modifier = Modifier.fillMaxWidth().height(44.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrandLight)
        ) {
            Text(
                if (alreadyInBox) "已加入药箱" else "仅加入药箱",
                style = MaterialTheme.typography.labelLarge
            )
        }
        TextButton(onClick = onReset, modifier = Modifier.align(Alignment.End).height(40.dp)) {
            Text("重新识别", color = TextTertiary, style = MaterialTheme.typography.labelMedium)
        }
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

@Composable
private fun TipsCard() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.7f))
            .padding(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(Icons.Filled.TipsAndUpdates, null, tint = Brand, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = "建议拍药盒正面、侧面与说明书关键信息；多图会一并交给 AI 综合识别，结果仅供参考。",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
            textAlign = TextAlign.Start
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String, color: Color = TextSecondary) {
    Row(modifier = Modifier.padding(vertical = 4.dp)) {
        Text("$label：", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        Text(value, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.weight(1f))
    }
}
