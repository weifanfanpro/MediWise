package com.mediwise.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 家人绑定关系，对应表 {@code family_relations}。
 * <p>一方与另一方组成双向家人访问对，唯一键为（owner_user_id, member_user_id）；解绑为物理删除。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@TableName("family_relations")
public class FamilyRelation {

    /** 自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关系发起方（主账号）用户 id；当前解绑接口仅允许该方操作 */
    private String ownerUserId;

    /** 被绑定成员用户 id；与 ownerUserId 不能相同，权限校验对两方双向生效 */
    private String memberUserId;

    /** 绑定状态：accepted 已绑定生效 / pending 待确认（预留）；默认 accepted，仅 accepted 授予家人代管权限 */
    private String status;

    /** 关系创建时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;

    /** 关系最近更新时间（MySQL DATETIME，格式 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime updatedAt;
}
