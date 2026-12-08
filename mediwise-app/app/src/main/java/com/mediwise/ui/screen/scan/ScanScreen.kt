package com.mediwise.ui.screen.scan

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.mediwise.ui.components.SectionTitle
import com.mediwise.ui.theme.Brand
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

data class ScanUiState(
    val recognizing: Boolean = false,
    val imageUri: String? = null,
    val result: MedicineInfo? = null,
    val error: String? = null,
    val unauthorized: Boolean = false,
    val toast: String? = null,
    val adding: Boolean = false
)

class ScanViewModel(
    private val recognizeRepository: RecognizeRepository,
    private val medicineRepository: MedicineRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ScanUiState())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    /**
     * 识别药品：读取图片 → 压缩 → 上传后端 OCR。
     * 使用系统相册选择器，避免申请相机权限。
     */
    fun recognize(bytes: ByteArray, uriString: String) {
        _state.update {
            it.copy(recognizing = true, imageUri = uriString, result = null, error = null)
        }
        viewModelScope.launch {
            try {
                val compressed = withContext(Dispatchers.Default) { ImageUtil.compress(bytes) }
                val info = recognizeRepository.recognize(compressed)
                _state.update { it.copy(recognizing = false, result = info) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(recognizing = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        recognizing = false,
                        error = e.message ?: "识别失败，请换一张更清晰的图片"
                    )
                }
            }
        }
    }

    /** 把识别结果加入我的药箱。 */
    fun addToMyMedicines() {
        val info = _state.value.result ?: return
        if (_state.value.adding) return
        _state.update { it.copy(adding = true) }
        viewModelScope.launch {
            try {
                medicineRepository.add(
                    name = info.name,
                    isQuantifiable = info.isQuantifiable,
                    doseText = info.doseText ?: info.dosageSummary,
                    totalAmountText = info.totalAmountText,
                    rule = info.dosageSummary
                )
                _state.update { it.copy(adding = false, toast = "已加入我的药箱") }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(adding = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(adding = false, toast = e.message ?: "添加失败") }
            }
        }
    }

    fun reset() = _state.update {
        it.copy(result = null, error = null, imageUri = null)
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}

/**
 * 扫药识别。对应小程序 tab-panel-scan / pages/scan / pages/scan-result。
 *
 * 两条通道：相机拍照 / 相册选图，图片压缩后上传后端 OCR（/api/medicine/recognize），
 * 由后端提取药品信息入库并返回结构化结果。
 */
@Composable
fun ScanScreen(
    viewModel: ScanViewModel,
    onOpenLibrary: () -> Unit,
    onOpenCamera: () -> Unit,
    onLoggedOut: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val bytes = ImageUtil.loadCompressed(context, uri)
            if (bytes != null) {
                viewModel.recognize(bytes, uri.toString())
            }
        }
    }

    // 识别或入库时 token 失效：交给外层统一跳回登录页
    LaunchedEffect(state.unauthorized) {
        if (state.unauthorized) onLoggedOut()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        AppHeader(title = "扫药", subtitle = "拍照识别药盒与说明书")

        // 预览 / 识别占位
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .background(BrandTint, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            when {
                state.recognizing -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Brand, strokeWidth = 3.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "正在识别…",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                state.imageUri != null -> AsyncImage(
                    model = state.imageUri,
                    contentDescription = "待识别图片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .background(Brand, RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("⊞", fontSize = 30.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "拍照或选择药盒照片",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 通道一：相机拍照（推荐，取景更准）
        Button(
            onClick = onOpenCamera,
            enabled = !state.recognizing,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Brand)
        ) {
            Text("拍照识别", style = MaterialTheme.typography.labelLarge)
        }

        Spacer(Modifier.height(10.dp))

        // 通道二：相册选图 / 通道三：药品库导入
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                enabled = !state.recognizing,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandTint,
                    contentColor = Brand
                )
            ) {
                Text("相册选图", style = MaterialTheme.typography.labelMedium)
            }
            Button(
                onClick = onOpenLibrary,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandTint,
                    contentColor = Brand
                )
            ) {
                Text("药品库选择", style = MaterialTheme.typography.labelMedium)
            }
        }

        state.error?.let { err ->
            Spacer(Modifier.height(12.dp))
            AppCard {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = Danger
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = viewModel::reset) {
                    Text("重新选择", color = Brand, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        state.result?.let { info ->
            Spacer(Modifier.height(16.dp))
            SectionTitle(text = "识别结果")
            Spacer(Modifier.height(8.dp))
            AppCard {
                Text(
                    text = info.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                info.dosageSummary?.takeIf { it.isNotBlank() }?.let {
                    InfoLine("用法用量", it)
                }
                info.indication?.takeIf { it.isNotBlank() }?.let {
                    InfoLine("适应症", it)
                }
                info.warnings?.takeIf { it.isNotBlank() }?.let {
                    InfoLine("注意事项", it, Danger)
                }
                info.contraindications?.takeIf { it.isNotBlank() }?.let {
                    InfoLine("禁忌", it, Danger)
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = viewModel::addToMyMedicines,
                    enabled = !state.adding,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Brand)
                ) {
                    Text(
                        text = if (state.adding) "添加中…" else "加入我的药箱",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "识别结果由后端 OCR 提取，仅供参考，请以药品说明书为准。",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
            textAlign = TextAlign.Start
        )

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun InfoLine(label: String, value: String, color: Color = TextSecondary) {
    Row(modifier = Modifier.padding(vertical = 3.dp)) {
        Text(
            text = "$label：",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = color
        )
    }
}
