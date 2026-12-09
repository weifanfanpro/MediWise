package com.mediwise.dto.request;

import lombok.Data;

/**
 * App 端更新个人资料请求。
 * <p>未传的字段保持不变；传空串表示清空对应联系方式。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
public class UpdateProfileRequest {

    /** 昵称 */
    private String nickName;

    /** 头像地址（一般由上传接口回写，这里保留兼容） */
    private String avatarUrl;

    /** 性别：0 未知 1 男 2 女 */
    private Integer gender;

    /** 手机号 */
    private String phone;

    /** 邮箱 */
    private String email;
}
