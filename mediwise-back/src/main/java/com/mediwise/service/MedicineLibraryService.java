package com.mediwise.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mediwise.entity.MedicineLibrary;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 公共药品资料库服务：App 只读检索与管理端维护。
 * <p>公共资料库（{@code medicine_library}）与用户扫药档案（{@code medicines}）相互独立，App 只读不写；
 * 条目的知识库入驻状态 {@code status} 为 {@code in_kb}（已入知识库）或 {@code not_in_kb}（未入知识库），仅作标记维护。</p>
 *
 * @author mediwise
 * @date 2026/12/11
 */
public interface MedicineLibraryService {

    /**
     * App 端分页列出药品资料库条目（不区分是否已入驻知识库），按更新时间 {@code updatedAt} 倒序排列。
     *
     * @param page 页码，从 1 开始
     * @param size 每页条数
     * @return MyBatis-Plus 分页结果（含 records、total、current、size 等）
     */
    Page<MedicineLibrary> list(int page, int size);

    /**
     * App 端关键词分页搜索药品资料库，结果按更新时间倒序排列。
     * <p>{@code keyword} 去首尾空白后非空时，对商品名称、通用名称、适应症、批准文号、用法用量摘要 5 个字段做 OR 模糊匹配（LIKE %kw%）；
     * 为 null 或纯空白时等同查询全部。</p>
     *
     * @param keyword 搜索关键词，可为 null 或空白（表示不筛选）
     * @param page    页码，从 1 开始
     * @param size    每页条数
     * @return MyBatis-Plus 分页结果
     */
    Page<MedicineLibrary> search(String keyword, int page, int size);

    /**
     * App 端按自增主键查询药品资料详情。
     *
     * @param id 药品资料库自增主键（{@code medicine_library.id}）
     * @return 药品资料实体（非 null）
     * @throws com.mediwise.common.exception.BizException 指定主键的记录不存在（{@code LIBRARY_ITEM_NOT_FOUND}）时抛出
     */
    MedicineLibrary getById(Long id);

    /**
     * 管理端全量查询资料库所有条目（包含所有知识库入驻状态，不做筛选与显式排序，不分页）。
     *
     * @return 全部药品资料实体列表，空表时返回空列表
     */
    List<MedicineLibrary> listAll();

    /**
     * 管理端新增或按 id 更新药品资料（{@code body.id} 为 null 新增，非 null 更新），并原地修改入参实体字段。
     * <p>保存前强制由批准文号推断 {@code isNationalDrug}（是否国药）与 {@code category}（分类为空时回退为“其他”），不信任前端传入的推断值；
     * {@code isQuantifiable} 未传时默认 false，{@code genericName} 为 null 时归一为空串。更新分支强制保留库中原有的知识库入驻状态 {@code status}；
     * 新增分支未显式传 {@code status} 时默认 {@code not_in_kb}。本方法不执行向量库写入。</p>
     *
     * @param body 药品资料实体：{@code tradeName}（商品名称）与 {@code approvalNumber}（批准文号）必填非空白；{@code id} 非空表示更新已有记录
     * @throws com.mediwise.common.exception.BizException 商品名称为空白（{@code MEDICINE_PRODUCT_NAME_REQUIRED}）、批准文号为空白（{@code APPROVAL_NUMBER_REQUIRED}）或待更新 id 在库中不存在（{@code MEDICINE_NOT_FOUND}）时抛出
     */
    void save(MedicineLibrary body);

    /**
     * 标记药品资料是否已写入知识库：将 {@code status} 更新为 {@code in_kb} 或 {@code not_in_kb} 并刷新更新时间。
     * <p>副作用仅限数据库状态字段修改，本方法不执行 Qdrant 向量库的文档写入或删除。</p>
     *
     * @param id   药品资料库自增主键
     * @param inKb true 表示已在知识库（置为 {@code in_kb}），false 表示未在知识库（置为 {@code not_in_kb}）
     * @throws com.mediwise.common.exception.BizException 指定 id 的药品条目不存在（{@code MEDICINE_NOT_FOUND}）时抛出
     */
    void markKnowledgeBase(Long id, boolean inKb);

    /**
     * 管理端按自增主键物理删除药品资料条目；不联动删除外部向量知识库（Qdrant）中已写入的向量数据。
     *
     * @param id 药品资料库自增主键；id 不存在时静默忽略，不抛异常
     */
    void delete(Long id);

    /**
     * 管理端通过 Excel 文件批量导入药品资料库，逐行复用 {@link #save} 规则落库。
     * <p>使用 Hutool 读取首个 sheet（第 1 行为表头，支持“商品名称”等中文列名及兼容英文键名，商品名称与批准文号均必填）。
     * 单行数据校验失败或保存异常仅记入 {@code errors}（带 Excel 行号，从第 2 行起算）并继续处理后续行；
     * 本方法<b>未声明事务</b>，文件中途异常时此前已成功导入的行不会回滚。方法结束时自动关闭输入流。</p>
     *
     * @param file Excel 文件，不能为空，原始文件名后缀须为 {@code .xlsx} 或 {@code .xls}（不区分大小写）
     * @return 导入汇总 Map：{@code success}（成功条数）、{@code failed}（失败条数）、{@code errors}（失败原因字符串列表）
     * @throws com.mediwise.common.exception.BizException 文件为空（{@code EXCEL_FILE_REQUIRED}）、后缀非 xlsx/xls（{@code EXCEL_FORMAT_UNSUPPORTED}）、无数据行（{@code EXCEL_NO_ROWS}）或文件整体读取/解析失败（{@code EXCEL_PARSE_FAILED}）时抛出
     */
    Map<String, Object> importExcel(MultipartFile file);
}
