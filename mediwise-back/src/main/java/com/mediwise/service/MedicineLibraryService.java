package com.mediwise.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mediwise.entity.MedicineLibrary;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 公共药品资料库：App 只读检索与管理端维护。
 *
 * @author mediwise
 * @date 2026/12/11
 */
public interface MedicineLibraryService {

    /**
     * App：分页列出药品库。
     *
     * @param page 页码（从 1 起）
     * @param size 每页条数
     * @return 分页结果
     */
    Page<MedicineLibrary> list(int page, int size);

    /**
     * App：关键词搜索药品库。
     *
     * @param keyword 关键词，可空
     * @param page    页码
     * @param size    每页条数
     * @return 分页结果
     */
    Page<MedicineLibrary> search(String keyword, int page, int size);

    /**
     * App：按主键查看详情。
     *
     * @param id 药品库主键
     * @return 药品实体
     * @throws com.mediwise.common.exception.BizException 不存在时抛出
     */
    MedicineLibrary getById(Long id);

    /**
     * 管理端：列出全部条目。
     *
     * @return 药品列表
     */
    List<MedicineLibrary> listAll();

    /**
     * 管理端：新增或按 id 更新药品资料。
     *
     * @param body 药品实体（tradeName、approvalNumber 必填；分类/是否国药由文号推断）
     */
    void save(MedicineLibrary body);

    /**
     * 标记是否已写入知识库（维护 {@code status=in_kb/not_in_kb}）。
     *
     * @param id   药品主键
     * @param inKb true=已在知识库
     */
    void markKnowledgeBase(Long id, boolean inKb);

    /**
     * 管理端：按主键删除药品条目。
     *
     * @param id 药品主键
     */
    void delete(Long id);

    /**
     * 管理端：Excel 批量导入药品库。
     * <p>表头支持中文列名（商品名称必填）。</p>
     *
     * @param file xlsx/xls
     * @return success / failed / errors
     */
    Map<String, Object> importExcel(MultipartFile file);
}
