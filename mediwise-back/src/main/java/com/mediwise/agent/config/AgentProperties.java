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

    /** RAG 向量检索与分块参数。 */
    private Rag rag = new Rag();

    /** Qdrant 向量库连接参数。 */
    private Qdrant qdrant = new Qdrant();

    /** Embedding 模型接入参数。 */
    private Embedding embedding = new Embedding();

    /**
     * RAG 向量写入与检索参数。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    @Data
    public static class Rag {
        /** 真正启用向量写入/检索前需为 true，且 embedding.api-key 已配置。 */
        private boolean enabled = false;

        /** Qdrant collection（集合）名称。 */
        private String collectionName = "ini_medicine_kb";

        /** 单次语义检索返回的最大分块条数。 */
        private int topK = 5;

        /** Qdrant 原生 cosine 相似度阈值（0~1，低于该值的分块不返回）。 */
        private double similarityThreshold = 0.45;

        /** 非结构化文档分块单块最大长度（无外部 tokenizer 时按字符估算）。 */
        private int chunkTokenSize = 600;

        /** 非结构化文档相邻分块重叠长度（自动收敛为不超过块长一半）。 */
        private int chunkOverlapTokens = 80;

        /** 装配向量存储 Bean 时是否自动检查并按需创建 Qdrant collection。 */
        private boolean initializeSchema = true;
    }

    /**
     * Qdrant 服务端连接参数。
     *
     * @author mediwise
     * @date 2026/12/29
     */
    @Data
    public static class Qdrant {
        /** Qdrant 服务主机地址。 */
        private String host = "127.0.0.1";

        /** HTTP REST 端口，用于管理端探测、分页查询与删除。 */
        private int httpPort = 6333;

        /** gRPC 端口，用于 LangChain4j 向量读写与检索。 */
        private int grpcPort = 6334;

        /** Qdrant API Key；为空字符串时不发送 api-key 请求头。 */
        private String apiKey = "";

        /** 是否启用 TLS（HTTP 走 https，gRPC 走加密通道）。 */
        private boolean useTls = false;
    }

    /**
     * Embedding 向量化模型参数（OpenAI 兼容接口）。
     *
     * @author mediwise
     * @date 2026/12/29
     */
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
