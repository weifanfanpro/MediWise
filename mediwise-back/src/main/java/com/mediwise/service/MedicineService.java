package com.mediwise.service;

import com.mediwise.entity.Medicine;
import org.springframework.web.multipart.MultipartFile;

public interface MedicineService {
    Medicine recognize(String userId, MultipartFile file);
    String uploadImage(String userId, MultipartFile file);
    Medicine getById(Long id);
    Medicine getByName(String name);
}
