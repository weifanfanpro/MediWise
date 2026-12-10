package com.mediwise.controller.admin;

import com.mediwise.agent.dto.KnowledgeIngestRequest;
import com.mediwise.agent.dto.KnowledgeSearchRequest;
import com.mediwise.agent.dto.KnowledgeStatusVO;
import com.mediwise.agent.service.KnowledgeBaseService;
import com.mediwise.common.result.R;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理端：依尼药品知识库运维入口（状态 / 文本入库 / 检索试跑）。
 * <p>完整录入 UI 后续在 mediwise-web 迭代；此处先把后端框架打通。</p>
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

    @PostMapping("/ingest/text")
    public R<Map<String, Object>> ingestText(@Valid @RequestBody KnowledgeIngestRequest request) {
        return R.ok(knowledgeBaseService.ingestText(request));
    }

    @PostMapping("/search")
    public R<List<Map<String, Object>>> search(@Valid @RequestBody KnowledgeSearchRequest request) {
        return R.ok(knowledgeBaseService.search(request));
    }
}