package com.mediwise.dto.request;

import lombok.Data;

/**
 * 发起家人绑定请求（填写对方用户 ID）。
 * <p>绑定后关系直接置为已生效（{@code accepted}），无需对方确认；
 * 绑定本人、目标用户不存在或已存在绑定关系时抛出业务异常（业务码 3001）。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
public class BindFamilyRequest {
    /** 对方用户 ID（users.id）；必填业务参数（接口未加 Bean Validation 注解，由 Service 校验存在性、非本人及非重复绑定） */
    private String targetUserId;
}
