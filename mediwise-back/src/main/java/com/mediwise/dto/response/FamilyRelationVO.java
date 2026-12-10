package com.mediwise.dto.response;

import lombok.Builder;
import lombok.Data;

/**
 * 家庭成员关系展示对象。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@Builder
public class FamilyRelationVO {
    private Long id;
    private String ownerUserId;
    private String memberUserId;
    private String status;
    private String nickName;
    private String avatarUrl;
}