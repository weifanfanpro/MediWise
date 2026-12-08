package com.mediwise.ui.screen.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.mediwise.common.ImageUtil
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.AuthRepository
import com.mediwise.data.repository.UserRepository
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextTertiary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileEditUiState(
    val nickName: String = "",
    val accountId: String = "",
    val avatarUrl: String? = null,
    /** 本地新选的头像，选中后立即上传，用于即时预览 */
    val pendingAvatar: Uri? = null,
    val uploadingAvatar: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val toast: String? = null,
    val saved: Boolean = false,
    val unauthorized: Boolean = false
)

class ProfileEditViewModel(
    private val userRepository: UserRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow(
        ProfileEditUiState(
            nickName = authRepository.nickName ?: "",
            accountId = authRepository.accountId ?: "",
            avatarUrl = authRepository.avatarUrl
        )
    )
    val state: StateFlow<ProfileEditUiState> = _state.asStateFlow()

    fun onNickNameChange(v: String) = _state.update { it.copy(nickName = v) }

    /**
     * 选择头像后立即上传，成功后刷新本地缓存的头像地址。
     */
    fun uploadAvatar(bytes: ByteArray, previewUri: Uri) {
        if (_state.value.uploadingAvatar) return
        _state.update { it.copy(uploadingAvatar = true, pendingAvatar = previewUri, error = null) }
        viewModelScope.launch {
            try {
                val url = userRepository.uploadAvatar(bytes)
                authRepository.refreshProfile()
                _state.update {
                    it.copy(
                        uploadingAvatar = false,
                        avatarUrl = url,
                        toast = "头像已更新"
                    )
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(uploadingAvatar = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        uploadingAvatar = false,
                        pendingAvatar = null,
                        error = e.message ?: "头像上传失败"
                    )
                }
            }
        }
    }

    fun save() {
        val s = _state.value
        if (s.saving || s.nickName.isBlank()) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                userRepository.updateNickName(s.nickName.trim())
                authRepository.refreshProfile()
                _state.update { it.copy(saving = false, saved = true) }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(saving = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = e.message ?: "保存失败") }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }
}

/**
 * 个人信息：头像上传 + 昵称修改。
 * 对应小程序 pages/profile-edit。
 */
@Composable
fun ProfileEditScreen(
    viewModel: ProfileEditViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }
    LaunchedEffect(state.saved) { if (state.saved) onBack() }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            // 头像不需要高分辨率，长边 800px 足够
            val bytes = ImageUtil.loadCompressed(context, uri, maxSide = 800, quality = 90)
            if (bytes != null) viewModel.uploadAvatar(bytes, uri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        AppHeader(
            title = "个人信息",
            trailing = { TextButton(onClick = onBack) { Text("取消", color = TextTertiary) } }
        )

        // 头像
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "头像",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                AvatarPicker(
                    state = state,
                    onPick = {
                        picker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        AppCard {
            OutlinedTextField(
                value = state.nickName,
                onValueChange = viewModel::onNickNameChange,
                label = { Text("昵称") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "账号",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = state.accountId,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary
                )
            }

            state.error?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = Danger)
            }

            Spacer(Modifier.height(18.dp))

            Button(
                onClick = viewModel::save,
                enabled = !state.saving && state.nickName.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Brand,
                    contentColor = Color.White,
                    disabledContainerColor = Brand.copy(alpha = 0.35f)
                )
            ) {
                Text(
                    text = if (state.saving) "保存中…" else "保存",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = "点击头像可从相册选择新图片，上传后即时生效。",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun AvatarPicker(
    state: ProfileEditUiState,
    onPick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .border(1.dp, Brand.copy(alpha = 0.25f), CircleShape)
            .background(Color.White, CircleShape)
            .clickable(enabled = !state.uploadingAvatar, onClick = onPick),
        contentAlignment = Alignment.Center
    ) {
        val model: Any? = state.pendingAvatar ?: state.avatarUrl
        when {
            state.uploadingAvatar -> CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
                color = Brand
            )
            model != null -> AsyncImage(
                model = model,
                contentDescription = "头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(64.dp)
                    .background(Color.White, CircleShape)
            )
            else -> Text(
                text = (state.nickName.ifBlank { "药" }).take(1),
                style = MaterialTheme.typography.titleLarge,
                color = Brand,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
