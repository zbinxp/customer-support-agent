package com.example.agentbackend.rag.rewrite;

public interface QueryRewriteClient {

    QueryRewriteResult rewrite(QueryRewriteRequest request);
}
