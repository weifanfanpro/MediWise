# 依尼 Agent 配置（Nacos）

与主配置 `mediwise.yaml` **分离**，请单独发布，不要把 Agent 项塞回主配置。

| Data ID | 用途 |
|---------|------|
| `mediwise-agent.yaml` | Qdrant、Embedding、RAG 开关与切分参数 |
| `mediwise-agent-prompts.yaml` | 依尼人设与 RAG 提示词 |

Group：`DEFAULT_GROUP`  
Namespace：与现网一致（见 `bootstrap.yml`）

## 发布后

1. 取消 `bootstrap.yml` 里 `extension-configs` 注释并重启。
2. 填好 `embedding.api-key` / `base-url` 后，将 `mediwise.agent.rag.enabled` 改为 `true`。
3. 管理端调用 `GET /api/admin/agent/knowledge/status` 验收 Qdrant。

## Qdrant 快速验收（HTTP 6333）

```bash
curl http://<host>:6333/
curl http://<host>:6333/collections
```

向量写入走 gRPC **6334**（Spring AI `QdrantVectorStore`）。
