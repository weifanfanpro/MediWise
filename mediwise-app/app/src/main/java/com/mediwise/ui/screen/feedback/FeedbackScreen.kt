package com.mediwise.ui.screen.feedback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mediwise.data.remote.UnauthorizedException
import com.mediwise.data.repository.FeedbackRepository
import com.mediwise.ui.components.AppCard
import com.mediwise.ui.components.AppHeader
import com.mediwise.ui.theme.AppBackground
import com.mediwise.ui.theme.Brand
import com.mediwise.ui.theme.Danger
import com.mediwise.ui.theme.TextPrimary
import com.mediwise.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.mediwise.data.remote.toUserMessage
import com.mediwise.data.remote.ErrorMessageConstants

data class FeedbackUiState(
    val content: String = "",
    val submitting: Boolean = false,
    val error: String? = null,
    val toast: String? = null,
    val submitted: Boolean = false,
    val unauthorized: Boolean = false
) {
    val canSubmit: Boolean get() = content.isNotBlank() && content.length <= MAX_LEN && !submitting
    val remaining: Int get() = (MAX_LEN - content.length).coerceAtLeast(0)

    companion object {
        /** 后端 VARCHAR(500) */
        const val MAX_LEN = 500
    }
}

class FeedbackViewModel(private val repository: FeedbackRepository) : ViewModel() {

    private val _state = MutableStateFlow(FeedbackUiState())
    val state: StateFlow<FeedbackUiState> = _state.asStateFlow()

    fun onContentChange(v: String) {
        if (v.length > FeedbackUiState.MAX_LEN) return
        _state.update { it.copy(content = v, error = null) }
    }

    fun submit() {
        val s = _state.value
        if (!s.canSubmit) return
        _state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            try {
                repository.submit(s.content.trim())
                _state.update {
                    it.copy(submitting = false, submitted = true, content = "", toast = "反馈已提交，感谢你的建议")
                }
            } catch (e: UnauthorizedException) {
                _state.update { it.copy(submitting = false, unauthorized = true) }
            } catch (e: Exception) {
                _state.update { it.copy(submitting = false, error = e.toUserMessage(ErrorMessageConstants.SUBMIT_FAILED)) }
            }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null, submitted = false) }
}

/**
 * 意见反馈。对应小程序 pages/about 中的反馈区块。
 */
@Composable
fun FeedbackScreen(
    viewModel: FeedbackViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.unauthorized) { if (state.unauthorized) onBack() }

    // 提交成功 1.8s 后自动清除提示
    LaunchedEffect(state.toast) {
        if (state.toast != null) {
            delay(1800)
            viewModel.consumeToast()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            AppHeader(
                title = "意见反馈",
                subtitle = "你的建议会帮助我们把产品做得更好",
                trailing = { TextButton(onClick = onBack) { Text("返回", color = TextTertiary) } }
            )

            AppCard {
                OutlinedTextField(
                    value = state.content,
                    onValueChange = viewModel::onContentChange,
                    label = { Text("反馈内容") },
                    placeholder = { Text("请描述你遇到的问题或建议…") },
                    minLines = 5,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End
                ) {
                    Text(
                        text = "${state.content.length}/${FeedbackUiState.MAX_LEN}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.content.length >= FeedbackUiState.MAX_LEN) Danger else TextTertiary
                    )
                }

                state.error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = Danger)
                }

                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = viewModel::submit,
                    enabled = state.canSubmit,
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
                        text = if (state.submitting) "提交中…" else "提交反馈",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "也可以在「关于」页查看版本信息与产品说明。",
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary
            )

            Spacer(Modifier.height(32.dp))
        }

        // 提交成功提示
        state.toast?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 40.dp)
                    .background(TextPrimary.copy(alpha = 0.9f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }
    }
}
