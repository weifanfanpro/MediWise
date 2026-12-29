package com.mediwise.agent.workflow;

import com.mediwise.agent.workflow.service.DrugKnowledgeQueryService;
import com.mediwise.entity.MedicineLibrary;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 药品库只读查询工具（LangChain4j {@link Tool}），供大模型按药名查询结构化药品资料。
 * <p>所有查询委托 {@link DrugKnowledgeQueryService} 走 MyBatis-Plus 参数化查询，
 * 模型只能选择预定义方法与参数，严禁让其生成或执行原生 SQL。</p>
 * <p>查询异常在工具内部捕获并降级为提示文本返回，避免异常直接中断模型推理。</p>
 *
 * @author mediwise
 * @date 2026/12/29
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DrugLibraryTools {

    /** 药品知识结构化查询服务，封装 MySQL 参数化检索与详情格式化。 */
    private final DrugKnowledgeQueryService drugKnowledgeQueryService;

    /**
     * 按关键词召回候选药品。
     *
     * @param keyword 药名关键词（商品名或通用名）
     * @param limit   候选条数上限（1~20）
     * @return 候选药品摘要列表文本
     */
    @Tool("搜索平台药品库中的候选药品，返回 libraryId、商品名、通用名和适应症；按药名咨询时优先调用本工具确认药品")
    public String searchDrugCandidates(@P("药品名称关键词（商品名或通用名）") String keyword,
                                       @P("返回候选数量上限（1~20）") int limit) {
        try {
            List<MedicineLibrary> rows = drugKnowledgeQueryService.searchDrugCandidates(keyword, limit);
            if (rows.isEmpty()) {
                return "药品库中未找到与「" + keyword + "」匹配的药品，请让用户确认药品通用名或商品名。";
            }
            StringBuilder sb = new StringBuilder("找到以下候选药品（可再按 libraryId 或名称查询完整详情）：\n");
            for (MedicineLibrary row : rows) {
                sb.append("libraryId=").append(row.getId())
                        .append(" | 商品名称=").append(nullToEmpty(row.getTradeName()))
                        .append(" | 通用名称=").append(nullToEmpty(row.getGenericName()))
                        .append(" | 适应症=").append(truncate(row.getIndication(), 80))
                        .append('\n');
            }
            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("searchDrugCandidates 工具执行失败: {}", e.getMessage());
            return "查询药品候选失败，请稍后重试。";
        }
    }

    /**
     * 按药品库 id 查询最新完整字段。
     *
     * @param libraryId 药品库主键 id
     * @return 结构化药品详情文本
     */
    @Tool("根据药品库 libraryId 查询药品最新完整说明（适应症、用法用量、单次用量、每日次数、注意事项、禁忌等）")
    public String getDrugDetailById(@P("药品库主键 libraryId") Long libraryId) {
        try {
            MedicineLibrary row = drugKnowledgeQueryService.getDrugById(libraryId);
            return row == null ? "未找到 libraryId=" + libraryId + " 对应的药品记录。" : drugKnowledgeQueryService.formatDrugDetail(row);
        } catch (Exception e) {
            log.warn("getDrugDetailById 工具执行失败: {}", e.getMessage());
            return "查询药品详情失败，请稍后重试。";
        }
    }

    /**
     * 按药品名称查询最新完整字段。
     *
     * @param drugName 药品名称（商品名或通用名）
     * @return 结构化药品详情文本
     */
    @Tool("根据药品名称（商品名或通用名）查询药品最新完整说明（适应症、用法用量、单次用量、每日次数、注意事项、禁忌等）")
    public String getDrugDetailByName(@P("药品名称（商品名或通用名）") String drugName) {
        try {
            MedicineLibrary row = drugKnowledgeQueryService.getDrugByName(drugName);
            if (row == null) {
                return "药品库未收录「" + drugName + "」。为保证用药安全，请如实告知用户暂未查到该药资料，建议咨询医生或药师，不要编造剂量或禁忌。";
            }
            return drugKnowledgeQueryService.formatDrugDetail(row);
        } catch (Exception e) {
            log.warn("getDrugDetailByName 工具执行失败: {}", e.getMessage());
            return "查询药品详情失败，请稍后重试。";
        }
    }

    /**
     * 将药品文本字段转为去首尾空白的非 null 字符串。
     *
     * @param s 原始字段值，可为 null
     * @return 去除首尾空白后的文本；s 为 null 或纯空白时返回空字符串
     */
    private static String nullToEmpty(String s) {
        return StringUtils.hasText(s) ? s.trim() : "";
    }

    /**
     * 截断摘要字段，避免候选列表把过长适应症全文塞入模型上下文。
     *
     * @param s   原始文本，可为 null
     * @param max 最大保留字符数
     * @return 空白规整后的文本；超过 max 字符时截取前 max 个字符并追加省略号“…”
     */
    private static String truncate(String s, int max) {
        String v = nullToEmpty(s);
        return v.length() > max ? v.substring(0, max) + "…" : v;
    }
}
