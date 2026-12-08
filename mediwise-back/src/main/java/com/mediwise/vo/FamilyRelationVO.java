package com.mediwise.vo;

import lombok.Builder;
import lombok.Data;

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
