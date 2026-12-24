package com.mediwise.dto.request;

import com.mediwise.common.exception.ExceptionMessageConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 重命名 AI 历史会话。
 *
 * @author mediwise
 * @date 2026/12/12
 */
@Data
public class RenameAiChatSessionRequest {

    @NotBlank(message = ExceptionMessageConstants.TITLE_REQUIRED)
    @Size(max = 40, message = ExceptionMessageConstants.TITLE_MAX_40)
    private String title;
}
