package com.mediwise.agent.embedding;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/**
 * 包装 EmbeddingModel：对外固定 dimensions（供 Qdrant 建库），
 * 避免把 dimensions 塞进上游请求体（硅基 BAAI/bge-m3 会 400 / code=20015）。
 *
 * @author mediwise
 * @date 2026/12/10
 */
public class FixedDimensionEmbeddingModel implements EmbeddingModel {

    private final EmbeddingModel delegate;
    private final int dimensions;

    public FixedDimensionEmbeddingModel(EmbeddingModel delegate, int dimensions) {
        this.delegate = delegate;
        this.dimensions = dimensions;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        return delegate.call(request);
    }

    @Override
    public float[] embed(Document document) {
        return delegate.embed(document);
    }

    @Override
    public int dimensions() {
        return dimensions;
    }
}