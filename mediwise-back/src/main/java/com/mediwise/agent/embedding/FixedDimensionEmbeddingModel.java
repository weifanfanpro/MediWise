package com.mediwise.agent.embedding;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;

import java.util.List;

/**
 * 固定维度的 LangChain4j EmbeddingModel 包装：仅覆盖 {@link #dimension()} 返回值，
 * 供 Qdrant 建集合使用固定维度；上游请求不携带 {@code dimensions} 参数
 * （硅基流动 BAAI/bge-m3 收到 dimensions 会报 400 / code=20015）。
 *
 * @author mediwise
 * @date 2026/12/29
 */
public class FixedDimensionEmbeddingModel implements EmbeddingModel {

    /** 实际执行向量化请求的底层模型。 */
    private final EmbeddingModel delegate;

    /** 对外声明的固定向量维度，用于 Qdrant 建集合。 */
    private final int dimensions;

    /**
     * 构造固定维度包装器。
     *
     * @param delegate   底层 EmbeddingModel（负责真实向量化请求）
     * @param dimensions 固定向量维度
     */
    public FixedDimensionEmbeddingModel(EmbeddingModel delegate, int dimensions) {
        this.delegate = delegate;
        this.dimensions = dimensions;
    }

    /**
     * {@inheritDoc}
     * <p>实现：直接委托给底层模型批量向量化，请求体不附加 dimensions 参数。</p>
     */
    @Override
    public Response<List<Embedding>> embedAll(List<TextSegment> segments) {
        return delegate.embedAll(segments);
    }

    /**
     * {@inheritDoc}
     * <p>实现：直接返回预设的固定维度，不走接口默认的试算 {@code embed("test")} 逻辑，避免额外远程 Embedding 调用。</p>
     */
    @Override
    public int dimension() {
        return dimensions;
    }
}
