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
 *
 * @author mediwise
 * @date 2026/12/10
 */
@RestController
@RequestMapping("/api/admin/agent/knowledge")
@RequiredArgsConstructor
public class AdminKnowledgeController {

    private final KnowledgeBaseService knowledgeBaseService;

    @GetMapping("/status")
    public R<KnowledgeStatusVO> status() {
        return R.ok(knowledgeBaseService.status());
    }

    /** 全量文档列表（Qdrant 按 doc_id 聚合分块）。 */
    @GetMapping("/docs")
    public R<List<KnowledgeDocVO>> listDocs() {
        return R.ok(knowledgeBaseService.listDocuments());
    }

    /** 按文档 ID 删除全部切分块（仅操作向量库，不影响药品库）。 */
    @DeleteMapping("/docs")
    public R<Map<String, Object>> deleteDoc(@RequestParam("docId") String docId) {
        return R.ok(knowledgeBaseService.deleteDocument(docId));
    }

    /** 非结构化长文本分块入库。 */
    @PostMapping("/ingest/text")
    public R<Map<String, Object>> ingestText(@Valid @RequestBody KnowledgeIngestRequest request) {
        return R.ok(knowledgeBaseService.ingestText(request));
    }
}
