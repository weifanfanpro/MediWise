package com.mediwise.service;

import com.mediwise.dto.request.AddMedicineRequest;
import com.mediwise.dto.request.UpdateUserMedicineRequest;
import com.mediwise.entity.UserMedicine;
import com.mediwise.vo.UserMedicineDetailVO;

import java.util.List;

public interface UserMedicineService {
    UserMedicine add(String userId, AddMedicineRequest request);
    List<UserMedicine> list(String userId, String targetUserId);
    UserMedicine getById(Long id);

    /** 带归属校验的查询：仅本人或已绑定家人可访问。 */
    UserMedicine getById(String userId, Long id);

    /** 药箱详情（含 medicines 药档字段）。 */
    UserMedicineDetailVO getDetail(String userId, Long id);

    /** 更新药箱条目并同步药档。 */
    UserMedicineDetailVO update(String userId, Long id, UpdateUserMedicineRequest request);

    void delete(String userId, Long id);
}
