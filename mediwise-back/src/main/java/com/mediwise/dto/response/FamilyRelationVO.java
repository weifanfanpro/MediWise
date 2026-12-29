package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

/**
 * 家庭成员关系展示对象。
 * <p>当前接口仅返回当前用户已生效（{@code status=accepted}）的关系；
 * nickName / avatarUrl 展示的是「对方」用户（非当前登录用户一侧）的资料。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class FamilyRelationVO {
    /** 家庭关系主键（family_relations.id） */
    private Long id;

    /** 绑定发起方用户 ID（users.id） */
    private String ownerUserId;

    /** 被绑定成员用户 ID（users.id） */
    private String memberUserId;

    /** 关系状态：{@code accepted} 已生效（当前接口只返回该状态；字典另有 {@code pending} 待确认预留值） */
    private String status;

    /** 对方用户昵称（当前用户为 owner 时取 member 的昵称，反之取 owner 的昵称）；对方账号不存在时为空串 */
    private String nickName;

    /** 对方用户头像地址；对方账号不存在时为空串，未设置头像时可能为 null 或空串 */
    private String avatarUrl;
}