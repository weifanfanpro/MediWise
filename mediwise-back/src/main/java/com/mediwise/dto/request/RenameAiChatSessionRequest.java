package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 重命名 AI 历史会话请求。
 * <p>{@code @NotBlank} 或 {@code @Size} 校验失败返回业务码 2001；仅允许重命名本人会话。</p>
 *
 * @author mediwise
 * @date 2026/12/12
 */
@Data
public class RenameAiChatSessionRequest {

    /** 新的会话标题；必填且最长 40 字符（{@code @NotBlank} + {@code @Size(max=40)}） */
    @NotBlank(message = ExceptionMessageConstants.TITLE_REQUIRED)
    @Size(max = 40, message = ExceptionMessageConstants.TITLE_MAX_40)
    private String title;
}
