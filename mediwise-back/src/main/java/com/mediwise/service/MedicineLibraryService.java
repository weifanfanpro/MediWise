package com.mediwise.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mediwise.entity.MedicineLibrary;

import java.util.List;

/**
 * 公共药品资料库：App 只读检索与管理端维护。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public interface MedicineLibraryService {

    /**
     * App：分页列出已启用药品。
     *
     * @param page 页码（从 1 起）
     * @param size 每页条数
     * @return 分页结果
     */
    Page<MedicineLibrary> list(int page, int size);

    /**
     * App：关键词搜索已启用药品。
     *
     * @param keyword 关键词，可空
     * @param page    页码
     * @param size    每页条数
     * @return 分页结果
     */
    Page<MedicineLibrary> search(String keyword, int page, int size);

    /**
     * App：按主键查看已启用条目详情。
     *
     * @param id 药品库主键
     * @return 药品实体
     * @throws com.mediwise.common.exception.BizException 不存在或已停用时抛出
     */
    MedicineLibrary getById(Long id);

    /**
     * 管理端：列出全部条目（含停用）。
     *
     * @return 药品列表
     */
    List<MedicineLibrary> listAll();

    /**
     * 管理端：新增或按 id 更新药品资料。
     *
     * @param body 药品实体（name 必填）
     * @throws com.mediwise.common.exception.BizException 名称为空时抛出
     */
    void save(MedicineLibrary body);

    /**
     * 管理端：上下架药品。
     *
     * @param id     药品主键
     * @param status enabled / disabled
     * @throws com.mediwise.common.exception.BizException 不存在或状态非法时抛出
     */
    void updateStatus(Long id, String status);

    /**
     * 管理端：按主键删除药品条目。
     *
     * @param id 药品主键
     */
    void delete(Long id);
}