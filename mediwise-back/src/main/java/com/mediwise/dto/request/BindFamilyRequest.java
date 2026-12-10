package com.mediwise.dto.request;

import lombok.Data;

/**
 * 发起家人绑定请求（填写对方用户 id）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class BindFamilyRequest {
    private String targetUserId;
}
