package com.mediwise.dto.request;

import lombok.Data;

/**
 * App 端更新个人资料请求。
 * <p>未传的字段（null）保持不变；手机号、邮箱传空串表示清空对应联系方式（入库前 trim）。
 * 更新成功后清理 Redis 用户资料缓存；接口未加 Bean Validation，长度与格式需调用方约束。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Data
public class UpdateProfileRequest {

    /** 昵称；为 null 保持不变，非 null 时更新 */
    private String nickName;

    /** 头像地址（一般由上传接口回写，这里保留兼容）；为 null 保持不变 */
    private String avatarUrl;

    /** 性别：0 未知 1 男 2 女；为 null 保持不变 */
    private Integer gender;

    /** 手机号；为 null 保持不变，传空串表示清空 */
    private String phone;

    /** 邮箱；为 null 保持不变，传空串表示清空 */
    private String email;
}
