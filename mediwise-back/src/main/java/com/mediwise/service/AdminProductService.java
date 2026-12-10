package com.mediwise.service;

import com.mediwise.entity.MallProduct;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 管理端积分商城商品维护服务。
 */
public interface AdminProductService {

    List<MallProduct> list();

    void save(Map<String, Object> body);

    void delete(String productId);

    /** 上传商品封面到 MinIO，返回可访问 URL。 */
    String uploadCover(MultipartFile file);
}
