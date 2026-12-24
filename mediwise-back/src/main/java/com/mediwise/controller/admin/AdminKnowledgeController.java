package com.mediwise.controller.admin;

import com.mediwise.agent.dto.KnowledgeDocVO;
import com.mediwise.agent.dto.KnowledgeIngestRequest;
import com.mediwise.agent.dto.KnowledgeStatusVO;
import com.mediwise.agent.service.KnowledgeBaseService;
import com.mediwise.common.exception.BizException;
import com.mediwise.common.result.R;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

import static com.mediwise.common.exception.ExceptionMessageConstants.*;

/**
 * 管理端：依尼药品知识库运维入口（状态 / 列表 / 文本入库）。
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

    /** 全量文档列表（Qdrant 按 doc_id 聚合）。 */
    @GetMapping("/docs")
    public R<List<KnowledgeDocVO>> listDocs() {
        return R.ok(knowledgeBaseService.listDocuments());
    }

    /** 按文档 ID 删除（去掉全部切分段；关联药品库则回退未进库标记）。 */
    @DeleteMapping("/docs")
    public R<Map<String, Object>> deleteDoc(@RequestParam("docId") String docId) {
        return R.ok(knowledgeBaseService.deleteDocument(docId));
    }

    @PostMapping("/ingest/text")
    public R<Map<String, Object>> ingestText(@Valid @RequestBody KnowledgeIngestRequest request) {
        return R.ok(knowledgeBaseService.ingestText(request));
    }

    /** 从药品库多选批量写入知识库。 */
    @PostMapping("/ingest/from-library")
    public R<Map<String, Object>> ingestFromLibrary(@RequestBody Map<String, Object> body) {
        Object raw = body.get("ids");
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new BizException(IMPORT_MEDICINES_REQUIRED);
        }
        List<Long> ids = list.stream()
                .map(v -> Long.valueOf(String.valueOf(v)))
                .toList();
        return R.ok(knowledgeBaseService.ingestFromLibraryIds(ids));
    }
}
