package com.mediwise.controller.admin;

import com.mediwise.agent.dto.KnowledgeDocVO;
import com.mediwise.agent.dto.KnowledgeIngestRequest;
import com.mediwise.agent.dto.KnowledgeStatusVO;
import com.mediwise.agent.service.KnowledgeBaseService;
import com.mediwise.common.result.R;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理端：非结构化健康知识库运维入口（状态 / 文档列表 / 长文本分块入库 / 删除）。
 * <p>统一前缀 {@code /api/admin/agent/knowledge}；仅操作 Qdrant 向量知识库，不影响 MySQL 药品库。</p>
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin/agent/knowledge")
@RequiredArgsConstructor
public class AdminKnowledgeController {

    /** 向量知识库管理与检索服务（Qdrant） */
    private final KnowledgeBaseService knowledgeBaseService;

    /**
     * 查询知识库运行状态（开关、集合、文档与分块规模等）。
     *
     * @return {@code data} 为知识库状态信息
     */
    @GetMapping("/status")
    public R<KnowledgeStatusVO> status() {
        return R.ok(knowledgeBaseService.status());
    }

    /**
     * 全量文档列表（Qdrant 按 doc_id 聚合分块）。
     *
     * @return 文档维度列表（由向量库分块聚合，非 MySQL 表数据）
     */
    @GetMapping("/docs")
    public R<List<KnowledgeDocVO>> listDocs() {
        return R.ok(knowledgeBaseService.listDocuments());
    }

    /**
     * 按文档 ID 删除全部切分块（仅操作向量库，不影响药品库）。
     *
     * @param docId 查询参数：文档唯一标识
     * @return {@code data} 含删除结果统计信息
     */
    @DeleteMapping("/docs")
    public R<Map<String, Object>> deleteDoc(@RequestParam("docId") String docId) {
        return R.ok(knowledgeBaseService.deleteDocument(docId));
    }

    /**
     * 非结构化长文本分块入库（递归切分、向量化后写入 Qdrant，并触发相似度检索可用）。
     *
     * @param request 入库请求体：标题、正文、知识分类等（经 {@code @Valid} 校验）
     * @return {@code data} 含入库结果统计（如分块数量、文档标识等）
     */
    @PostMapping("/ingest/text")
    public R<Map<String, Object>> ingestText(@Valid @RequestBody KnowledgeIngestRequest request) {
        return R.ok(knowledgeBaseService.ingestText(request));
    }
}
