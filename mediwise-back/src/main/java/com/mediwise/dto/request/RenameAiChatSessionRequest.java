package com.mediwise.dto.request;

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

    @NotBlank(message = "标题不能为空")
    @Size(max = 40, message = "标题最多 40 个字")
    private String title;
}
