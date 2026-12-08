package com.mediwise.service;

import com.mediwise.dto.request.AddMedicineRequest;
import com.mediwise.entity.UserMedicine;

import java.util.List;

public interface UserMedicineService {
    UserMedicine add(String userId, AddMedicineRequest request);
    List<UserMedicine> list(String userId, String targetUserId);
    UserMedicine getById(Long id);

    /** 带归属校验的查询：仅本人或已绑定家人可访问。 */
    UserMedicine getById(String userId, Long id);

    void update(String userId, Long id, java.util.Map<String, Object> fields);
    void delete(String userId, Long id);
}
