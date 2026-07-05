package com.example.agentbackend.rag.rerank;

import java.util.List;

public interface RerankModelClient {

    List<RerankResult> rerank(RerankRequest request);
}
