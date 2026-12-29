package com.mediwise.controller.admin;

import com.mediwise.agent.config.AgentPromptProperties;
import com.mediwise.agent.config.AgentProperties;
import com.mediwise.agent.workflow.WorkflowProperties;
import com.mediwise.config.AiProperties;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 管理端工作流只读画布数据结构校验。
 *
 * @author mediwise
 * @date 2026/12/29
 */
class AdminWorkflowControllerTest {

    /**
     * 验证只读画布图数据中所有边的起止节点均存在，且药品咨询轨道与向量检索轨道严格隔离、健康问答轨道可达 RAG 检索节点。
     */
    @Test
    @SuppressWarnings("unchecked")
    void graph_matches_dual_track_boundaries_and_has_valid_edges() {
        // 获取画布节点与边，并建立节点 ID 索引
        AdminWorkflowController controller = new AdminWorkflowController(
                new WorkflowProperties(), new AgentProperties(), new AgentPromptProperties(), new AiProperties());
        Map<String, Object> data = (Map<String, Object>) controller.graph().getData();

        List<Map<String, Object>> nodes = (List<Map<String, Object>>) data.get("nodes");
        List<Map<String, Object>> edges = (List<Map<String, Object>>) data.get("edges");
        Map<String, Map<String, Object>> byId = new HashMap<>();
        for (Map<String, Object> n : nodes) {
            byId.put((String) n.get("id"), n);
        }

        // 校验每条边的 source 与 target 都能指向已定义的节点
        for (Map<String, Object> e : edges) {
            assertTrue(byId.containsKey(e.get("source")), "边起点不存在: " + e.get("source"));
            assertTrue(byId.containsKey(e.get("target")), "边终点不存在: " + e.get("target"));
        }

        // 药品咨询分支不可达任何向量检索节点
        Set<String> drugReachable = reachableFrom("drug_handler", edges);
        for (String id : drugReachable) {
            assertNotEquals("retrieval", byId.get(id).get("type"), "药品轨道不应包含向量检索节点: " + id);
        }
        assertTrue(drugReachable.contains("drug_mysql"));
        assertFalse(drugReachable.contains("health_rag"));

        // 健康问答分支包含 health_rag 检索节点
        assertTrue(reachableFrom("health_handler", edges).contains("health_rag"));
    }

    /**
     * 使用广度优先遍历计算从指定起点沿有向边可达的全部节点 ID 集合。
     *
     * @param start 起始节点 ID
     * @param edges 图的有向边列表，每条边包含 source 与 target 键
     * @return 包含起点自身在内的所有可达节点 ID 集合
     */
    private Set<String> reachableFrom(String start, List<Map<String, Object>> edges) {
        Set<String> visited = new HashSet<>();
        ArrayDeque<String> queue = new ArrayDeque<>();
        queue.add(start);
        visited.add(start);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            for (Map<String, Object> e : edges) {
                if (cur.equals(e.get("source")) && visited.add((String) e.get("target"))) {
                    queue.add((String) e.get("target"));
                }
            }
        }
        return visited;
    }
}
