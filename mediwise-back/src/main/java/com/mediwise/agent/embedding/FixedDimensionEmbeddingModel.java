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

    private final EmbeddingModel delegate;
    private final int dimensions;

    public FixedDimensionEmbeddingModel(EmbeddingModel delegate, int dimensions) {
        this.delegate = delegate;
        this.dimensions = dimensions;
    }

    @Override
    public Response<List<Embedding>> embedAll(List<TextSegment> segments) {
        return delegate.embedAll(segments);
    }

    @Override
    public int dimension() {
        return dimensions;
    }
}
