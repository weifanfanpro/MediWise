package com.mediwise.ui.screen.scan

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.mediwise.common.ImageUtil
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.RecognizeRepository
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.AppBorder
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.BrandLight
import com.mediwise.ui.theme.BrandLighter
import com.mediwise.ui.theme.BrandTint
import com.mediwise.ui.theme.Danger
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
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

private const val ENTER_MS = 420
private const val ENTER_STAGGER_MS = 70

/** 待识别图片：预览模型 + 压缩后字节。 */
data class PendingScanImage(
    val preview: Any,
    val bytes: ByteArray
)

data class ScanUiState(
    val recognizing: Boolean = false,
    /** 待提交的多图队列 */
    val pendingImages: List<PendingScanImage> = emptyList(),
    /** 识别成功后一次性导航到结果页的 medicines.id */
    val navigateToResultId: Long? = null,
    val error: String? = null,
    val unauthorized: Boolean = false,
    val toast: String? = null
) {
    val canRecognize: Boolean get() = pendingImages.isNotEmpty() && !recognizing
}

/** 与后端一致的多图上限。 */
const val MAX_SCAN_IMAGES = 6

class ScanViewModel(
    private val recognizeRepository: RecognizeRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ScanUiState())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    /** 追加待识别图片（相机多拍 / 相册多选）。 */
    fun addImages(images: List<PendingScanImage>) {
        if (images.isEmpty()) return
        _state.update { s ->
            val room = (MAX_SCAN_IMAGES - s.pendingImages.size).coerceAtLeast(0)
            if (room == 0) {
                s.copy(toast = "最多选择 $MAX_SCAN_IMAGES 张图片", error = null)
            } else {
                s.copy(
                    pendingImages = s.pendingImages + images.take(room),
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

    /** 将队列中全部图片一并交给后端识别；成功后跳转结果页。 */
    fun recognizePending() {
        val images = _state.value.pendingImages
        if (images.isEmpty() || _state.value.recognizing) return
        _state.update { it.copy(recognizing = true, error = null, navigateToResultId = null) }
        viewModelScope.launch {
            try {
                val compressed = withContext(Dispatchers.Default) {
                    images.map { img -> ImageUtil.compress(img.bytes) }
                }
                val info = recognizeRepository.recognize(compressed)
                if (info.id <= 0L) {
                    _state.update {
                        it.copy(
                            recognizing = false,
                            error = "识别成功但未生成档案，请重试"
                        )
                    }
                    return@launch
                }
                _state.update {
                    it.copy(
                        recognizing = false,
                        pendingImages = emptyList(),
                        navigateToResultId = info.id,
                        error = null
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(recognizing = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        recognizing = false,
                        error = e.toUserMessage(ErrorMessageConstants.RECOGNIZE_FAILED_RETRY)
                    )
                }
            }
        }
    }

    fun addCapturedShots(shots: List<ByteArray>) {
        addImages(shots.map { PendingScanImage(preview = it, bytes = it) })
    }

    fun consumeNavigateToResult() = _state.update { it.copy(navigateToResultId = null) }

    fun reset() = _state.update {
        it.copy(
            navigateToResultId = null,
            error = null,
            pendingImages = emptyList()
        )
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}

/**
 * 扫药页：取景英雄卡 / 画册拼贴照片队列 + 单一主识别动作。
 */
@Composable
fun ScanScreen(
    viewModel: ScanViewModel,
    onOpenLibrary: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenManualAdd: () -> Unit,
    /** 识别成功 → 结果页（medicines.id） */
    onOpenResult: (Long) -> Unit,
    onLoggedOut: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val enterState = remember { MutableTransitionState(false).apply { targetState = true } }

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

    val canAdd = !state.recognizing && state.pendingImages.size < MAX_SCAN_IMAGES
    val launchGallery: () -> Unit = {
        if (canAdd) {
            multiPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
    }

    LaunchedEffect(state.unauthorized) {
        if (state.unauthorized) onLoggedOut()
    }
    LaunchedEffect(state.navigateToResultId) {
        val id = state.navigateToResultId ?: return@LaunchedEffect
        onOpenResult(id)
        viewModel.consumeNavigateToResult()
    }
    state.toast?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(1600)
            viewModel.consumeToast()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        ScanAtmosphere()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
        ) {
            EnterItem(enterState, 0) {
                AppHeader(
                    title = "扫药",
                    subtitle = "拍药盒或说明书，智能识别药品信息"
                )
            }

            // 保留最近一次非空照片快照，清空淡出期间也能正常渲染旧图而不越界
            var collageSnapshot by remember { mutableStateOf(state.pendingImages) }
            if (state.pendingImages.isNotEmpty()) {
                collageSnapshot = state.pendingImages
            }

            EnterItem(enterState, 1) {
                // 统一白卡片容器承载空态与照片态，高度与内容平滑过渡
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(
                            elevation = 6.dp,
                            shape = RoundedCornerShape(22.dp),
                            ambientColor = Brand.copy(alpha = 0.06f),
                            spotColor = Brand.copy(alpha = 0.10f)
                        )
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.White)
                ) {
                    AnimatedContent(
                        targetState = state.pendingImages.isEmpty(),
                        transitionSpec = {
                            (fadeIn(tween(240)) togetherWith fadeOut(tween(160))).using(
                                SizeTransform(
                                    clip = true,
                                    sizeAnimationSpec = { _, _ -> tween(320, easing = FastOutSlowInEasing) }
                                )
                            )
                        },
                        label = "scanDeckSwitch"
                    ) { isEmpty ->
                        if (isEmpty) {
                            EmptyScanDeckContent(onClick = onOpenCamera)
                        } else {
                            PhotoDeckCard(
                                images = collageSnapshot,
                                recognizing = state.recognizing,
                                onRemove = viewModel::removeImage,
                                onClear = viewModel::reset
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            EnterItem(enterState, 2) {
                // 主操作区：避免双主按钮竞争
                if (state.pendingImages.isEmpty()) {
                    Button(
                        onClick = onOpenCamera,
                        enabled = !state.recognizing,
                        modifier = Modifier.fillMaxWidth().height(54.dp)
                            .semantics { contentDescription = "拍照识别药品" },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp)
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("拍照识别", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = launchGallery,
                        enabled = canAdd,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Brand, containerColor = Color.White),
                        border = BorderStroke(1.dp, AppBorder)
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("从相册多选（最多 $MAX_SCAN_IMAGES 张）", style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    Button(
                        onClick = viewModel::recognizePending,
                        enabled = state.canRecognize,
                        modifier = Modifier.fillMaxWidth().height(54.dp)
                            .semantics { contentDescription = "开始识别" },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp)
                    ) {
                        if (state.recognizing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("正在识别…", style = MaterialTheme.typography.titleSmall)
                        } else {
                            Text(
                                "开始识别（${state.pendingImages.size} 张）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onOpenCamera,
                            enabled = canAdd,
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Brand, containerColor = Color.White)
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("继续拍照", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(
                            onClick = launchGallery,
                            enabled = canAdd,
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Brand, containerColor = Color.White)
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("相册补充", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                state.error?.let { err ->
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Danger.copy(alpha = 0.08f))
                            .border(1.dp, Danger.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = Danger,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "清空重选",
                            style = MaterialTheme.typography.labelMedium,
                            color = Brand,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = viewModel::reset)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            EnterItem(enterState, 3) {
                Spacer(Modifier.height(22.dp))
                Text(
                    text = "其他方式",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .padding(horizontal = 16.dp)
                ) {
                    OtherEntryRow(
                        icon = Icons.Filled.LocalPharmacy,
                        title = "药品库检索",
                        subtitle = "按药名搜索，直接加入药箱",
                        onClick = onOpenLibrary
                    )
                    Box(modifier = Modifier.fillMaxWidth().padding(start = 34.dp).height(1.dp).background(AppBorder))
                    OtherEntryRow(
                        icon = Icons.Filled.EditNote,
                        title = "手动录入药品",
                        subtitle = "没有照片时直接填写药名与用法",
                        onClick = onOpenManualAdd
                    )
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "拍摄小贴士：药盒正面 + 侧面成分 + 说明书一起拍，识别更准确；结果仅供参考。",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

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

/** 空态取景框：与蓝白主题一致的浅蓝取景内框。 */
@Composable
private fun EmptyScanDeckContent(onClick: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(248.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFFE9F3FF), Color(0xFFF5FAFF))
                    )
                )
                .border(1.dp, Brand.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(22.dp)) {
                val c = Brand
                val w = size.width
                val h = size.height
                val cornerR = 14.dp.toPx()
                drawRoundRect(
                    color = c.copy(alpha = 0.25f),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))),
                    cornerRadius = CornerRadius(cornerR, cornerR)
                )
                val arm = 24.dp.toPx()
                val thick = 3.dp.toPx()
                drawLine(c, Offset(0f, cornerR), Offset(0f, arm), thick)
                drawLine(c, Offset(0f, 0f), Offset(arm, 0f), thick)
                drawLine(c, Offset(w, cornerR), Offset(w, arm), thick)
                drawLine(c, Offset(w, 0f), Offset(w - arm, 0f), thick)
                drawLine(c, Offset(0f, h - cornerR), Offset(0f, h - arm), thick)
                drawLine(c, Offset(0f, h), Offset(arm, h), thick)
                drawLine(c, Offset(w, h - cornerR), Offset(w, h - arm), thick)
                drawLine(c, Offset(w, h), Offset(w - arm, h), thick)
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.offset(y = (-8).dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .border(1.dp, Brand.copy(alpha = 0.14f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.DocumentScanner,
                        contentDescription = null,
                        tint = Brand,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "对准药盒或说明书",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "支持连拍 / 多选最多 $MAX_SCAN_IMAGES 张一并识别",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(BrandTint)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = null, tint = Brand, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
                Text("轻点开启相机", style = MaterialTheme.typography.labelSmall, color = Brand)
            }
        }
    }
}

/** 已上传照片陈列：外层提供白卡容器，内部按 1~6 张定版排版。 */
@Composable
private fun PhotoDeckCard(
    images: List<PendingScanImage>,
    recognizing: Boolean,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit
) {
    if (images.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 12.dp)
        ) {
            Text(
                text = "待识别照片",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(BrandTint)
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "${images.size} / $MAX_SCAN_IMAGES",
                    style = MaterialTheme.typography.labelSmall,
                    color = Brand,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (!recognizing) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "清空",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextTertiary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClear)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .semantics { contentDescription = "清空待识别照片" }
                )
            }
        }

        Box {
            PhotoCollage(
                images = images,
                onRemove = onRemove
            )

            // 识别中保留照片陈列，叠加半透深色进度层
            if (recognizing) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0B2447).copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                            .padding(horizontal = 24.dp, vertical = 18.dp)
                    ) {
                        CircularProgressIndicator(color = Brand, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "正在综合分析 ${images.size} 张照片…",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                    }
                }
            }
        }
    }
}

/**
 * 1~6 张固定拼版，所有行均铺满、不留空位：
 * 1：整幅封面主图；2：左右双联；3：左大右二叠放；4：2×2 四宫格；5：上 2 宽图 + 下 3 方图；6：3+3 三列两行。
 */
@Composable
private fun PhotoCollage(
    images: List<PendingScanImage>,
    onRemove: (Int) -> Unit
) {
    val n = images.size
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (n) {
            1 -> {
                CollageTile(images[0], 0, Modifier.fillMaxWidth().height(188.dp), onRemove)
            }
            2 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(144.dp)) {
                    CollageTile(images[0], 0, Modifier.weight(1f).fillMaxHeight(), onRemove)
                    CollageTile(images[1], 1, Modifier.weight(1f).fillMaxHeight(), onRemove)
                }
            }
            3 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(170.dp)) {
                    CollageTile(images[0], 0, Modifier.weight(1.15f).fillMaxHeight(), onRemove)
                    Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CollageTile(images[1], 1, Modifier.weight(1f).fillMaxWidth(), onRemove)
                        CollageTile(images[2], 2, Modifier.weight(1f).fillMaxWidth(), onRemove)
                    }
                }
            }
            4 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(106.dp)) {
                    CollageTile(images[0], 0, Modifier.weight(1f).fillMaxHeight(), onRemove)
                    CollageTile(images[1], 1, Modifier.weight(1f).fillMaxHeight(), onRemove)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(106.dp)) {
                    CollageTile(images[2], 2, Modifier.weight(1f).fillMaxHeight(), onRemove)
                    CollageTile(images[3], 3, Modifier.weight(1f).fillMaxHeight(), onRemove)
                }
            }
            5 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(118.dp)) {
                    CollageTile(images[0], 0, Modifier.weight(1f).fillMaxHeight(), onRemove)
                    CollageTile(images[1], 1, Modifier.weight(1f).fillMaxHeight(), onRemove)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(108.dp)) {
                    CollageTile(images[2], 2, Modifier.weight(1f).fillMaxHeight(), onRemove)
                    CollageTile(images[3], 3, Modifier.weight(1f).fillMaxHeight(), onRemove)
                    CollageTile(images[4], 4, Modifier.weight(1f).fillMaxHeight(), onRemove)
                }
            }
            6 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(108.dp)) {
                    CollageTile(images[0], 0, Modifier.weight(1f).fillMaxHeight(), onRemove)
                    CollageTile(images[1], 1, Modifier.weight(1f).fillMaxHeight(), onRemove)
                    CollageTile(images[2], 2, Modifier.weight(1f).fillMaxHeight(), onRemove)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(108.dp)) {
                    CollageTile(images[3], 3, Modifier.weight(1f).fillMaxHeight(), onRemove)
                    CollageTile(images[4], 4, Modifier.weight(1f).fillMaxHeight(), onRemove)
                    CollageTile(images[5], 5, Modifier.weight(1f).fillMaxHeight(), onRemove)
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun CollageTile(
    image: PendingScanImage,
    index: Int,
    modifier: Modifier,
    onRemove: (Int) -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, label = "photoPress")
    val radius = 15.dp

    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(radius))
            .background(Color(0xFFE6F0FC))
            .border(1.dp, Color.White, RoundedCornerShape(radius))
    ) {
        AsyncImage(
            model = image.preview,
            contentDescription = "待识别照片第${index + 1}张",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // 底部微暗渐变，让序号和标签清晰
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(34.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))))
        )
        // 左上角序号 / 封面角标
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (index == 0) Brand else Color.Black.copy(alpha = 0.48f))
                .padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (index == 0) "封面 01" else String.format("%02d", index + 1),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp
            )
        }
        // 右上角删除按钮（扩大触控热区）
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(34.dp)
                .clickable { onRemove(index) },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Close, contentDescription = "移除第${index + 1}张", tint = Color.White, modifier = Modifier.size(13.dp))
            }
        }
    }
}

@Composable
private fun OtherEntryRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = title }
    ) {
        Icon(icon, contentDescription = null, tint = Brand, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(20.dp))
    }
}

/** 顶部浅蓝氛围光斑（简洁、无重卡片堆叠）。 */
@Composable
private fun ScanAtmosphere() {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(listOf(BrandLighter.copy(alpha = 0.24f), Color.Transparent))
                )
        )
        Box(
            modifier = Modifier
                .size(220.dp)
                .align(Alignment.TopEnd)
                .offset(x = 80.dp, y = (-70).dp)
                .background(Brush.radialGradient(listOf(BrandLight.copy(alpha = 0.22f), Color.Transparent)))
        )
    }
}

/** 与“我的”/首页一致的分区错落上滑淡入入场。 */
@Composable
private fun EnterItem(
    enterState: MutableTransitionState<Boolean>,
    index: Int,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visibleState = enterState,
        enter = fadeIn(
            animationSpec = tween(ENTER_MS, delayMillis = index * ENTER_STAGGER_MS)
        ) + slideInVertically(
            animationSpec = tween(ENTER_MS, delayMillis = index * ENTER_STAGGER_MS),
            initialOffsetY = { it / 10 }
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    }
}
