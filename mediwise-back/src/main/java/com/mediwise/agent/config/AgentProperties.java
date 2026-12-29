package com.mediwise.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 依尼 Agent 连接与 RAG 参数，仅从 Nacos 加载
 *（Data ID：{@code mediwise-agent.yaml}；本地草稿见 {@code mediwise-back/nacos/}）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
@Data
@ConfigurationProperties(prefix = "mediwise.agent")
public class AgentProperties {

    /** 机器人对外名称。 */
    private String name = "依尼";

    /** Agent 模块总开关。 */
    private boolean enabled = true;

    private Rag rag = new Rag();
    private Qdrant qdrant = new Qdrant();
    private Embedding embedding = new Embedding();

    @Data
    public static class Rag {
        /** 真正启用向量写入/检索前需为 true，且 embedding.api-key 已配置。 */
        private boolean enabled = false;
        private String collectionName = "ini_medicine_kb";
        private int topK = 5;
        private double similarityThreshold = 0.45;
        /** 非结构化文档分块单块最大长度（无外部 tokenizer 时按字符估算）。 */
        private int chunkTokenSize = 600;
        /** 非结构化文档相邻分块重叠长度（自动收敛为不超过块长一半）。 */
        private int chunkOverlapTokens = 80;
        private boolean initializeSchema = true;
    }

    @Data
    public static class Qdrant {
        private String host = "127.0.0.1";
        private int httpPort = 6333;
        private int grpcPort = 6334;
        private String apiKey = "";
        private boolean useTls = false;
    }

    @Data
    public static class Embedding {
        /** 云厂商标识，当前固定硅基流动。 */
        private String provider = "siliconflow";
        /** OpenAI 兼容根地址（硅基：https://api.siliconflow.cn）。 */
        private String baseUrl = "https://api.siliconflow.cn";
        /** 硅基流动 API Key，由运维填写。 */
        private String apiKey = "";
        /** 硅基平台嵌入模型名。 */
        private String model = "BAAI/bge-m3";
        /** bge-m3 固定 1024；用于 Qdrant collection，勿与模型请求体强绑。 */
        private int dimensions = 1024;
    }
}
