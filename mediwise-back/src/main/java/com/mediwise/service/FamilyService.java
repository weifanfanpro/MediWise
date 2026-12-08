package com.mediwise.service;

import com.mediwise.dto.request.CreatePendingRequest;
import com.mediwise.entity.FamilyPendingMedicine;
import com.mediwise.entity.FamilyRelation;
import com.mediwise.vo.FamilyRelationVO;

import java.util.List;

public interface FamilyService {
    void bind(String userId, String targetUserId);
    List<FamilyRelationVO> getRelations(String userId);
    void unbind(String userId, Long relationId);
    void createPending(String userId, CreatePendingRequest request);
    List<FamilyPendingMedicine> getInbox(String userId);
    List<FamilyPendingMedicine> getSent(String userId);
    void activatePending(String userId, Long id);
    void ignorePending(String userId, Long id);
    void ensureAccepted(String actorUserId, String ownerUserId);
}
