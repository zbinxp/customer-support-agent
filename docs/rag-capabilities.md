# RAG 能力实现清单

对照 `docs/plan.md` 能力域 2「RAG 能力」的知识点拆解，标记本项目已支持与暂不支持的功能。

## ✅ 已支持

| 知识点 | 实现文件 | 说明 |
|---|---|---|
| **文档摄取**（PDF） | `rag/service/PdfDocumentTextExtractor.java` | 基于 Apache PDFBox |
| **文档摄取**（Word） | `rag/service/WordDocumentTextExtractor.java` | 基于 Apache POI |
| **文档摄取**（Markdown） | `rag/service/PlainTextDocumentTextExtractor.java` | 直接读取 |
| **文档摄取**（Text） | `rag/service/PlainTextDocumentTextExtractor.java` | 直接读取 |
| **文档清洗** | `rag/service/DocumentTextExtractor.java`（接口），各 extractor 内有去噪逻辑 | 去页眉页脚、保留标题层级 |
| **Chunking**（固定长度+overlap） | `rag/service/DocumentChunker.java` | `DEFAULT_CHUNK_SIZE=500`，`DEFAULT_OVERLAP=80`，按标题层级切分 |
| **Embedding**（向量化） | `rag/model/OllamaEmbeddingModelClient.java` | Ollama 本地（默认 `nomic-embed-text-v2-moe`，768 维） |
| **Embedding**（云端 API） | `rag/model/OpenAiCompatibleEmbeddingModelClient.java` | OpenAI-compatible，如 DeepSeek/text-embedding-3-small |
| **向量库**（pgvector） | `rag/store/JdbcDocumentChunkStore.java`（`findNearestEmbedded`） | 使用 `<=>` 余弦距离算子 |
| **检索策略**（topK） | `rag/service/KnowledgeBaseService.java:292-418` | 可配置 topK，默认 5 |
| **检索策略**（hybrid search） | `rag/service/KnowledgeBaseService.java` | Vector + keyword + title + metadata 加权混合 |
| **检索策略**（metadata filter） | `rag/store/JdbcDocumentChunkStore.java:139-147` | `WHERE tenant_id = ? AND knowledge_base_id = ?` |
| **Rerank** | `rag/rerank/HybridRerankModelClient.java` | 关键字 + 标题 + metadata 加权，非 ML reranker |
| **Query Rewrite**（LLM） | `rag/rewrite/ModelQueryRewriteClient.java` | DeepSeek 改写 query |
| **Query Rewrite**（规则兜底） | `rag/service/QueryRewriteService.java` | 触发词 + 扩展词规则 |
| **引用来源**（citation） | `workflow/support/RagAnswerGenerationNode.java` | 返回 documentId + chunkIndex |
| **引用来源**（前端展示） | `service/ConversationService.java:223`（`toCitation`） | 含 content 预览 |
| **RAG 评测**（数据集管理） | `rag/service/EvalDatasetService.java` | 创建/编辑/导入/导出 test cases |
| **RAG 评测**（自动生成 case） | `rag/service/EvalCaseGeneratorService.java` | 从 KB 文档自动生成 Q&A |
| **RAG 评测**（检索指标） | `rag/service/EvalMetricsCalculator.java` | Hit Rate, MRR, NDCG, Recall@K |
| **RAG 评测**（LLM Judge） | `rag/service/EvalJudgeService.java` | Faithfulness + Answer Relevance（1-5 分） |
| **RAG 评测**（运行编排） | `rag/service/EvalRunService.java` | 异步执行 + 实时进度 + 历史对比 |

## ❌ 暂不支持

| 知识点 | 缺少内容 | 优先级 | 备注 |
|---|---|---|---|
| **HTML 文档摄取** | 没有 `HtmlDocumentTextExtractor` | 低 | 枚举 `DocumentSourceType.HTML` 已定义 |
| **数据库记录导入** | 没有从数据库表直接导入文档 | 低 | 枚举 `DocumentSourceType.DATABASE_RECORD` 已定义 |
| **语义切分 / 递归切分** | 仅固定长度 + overlap 切分 | 中 | 超大文档效果不够好 |
| **Milvus / Qdrant / ES** | 仅 pgvector | 低 | 其他向量库未接入 |
| **相似度阈值过滤** | `findNearestEmbedded` 返回全部 topK，无 score 下限 | 低 | 低分结果也会返回 |
| **Context token budget** | 构建 prompt 前未做 token 预算计算 | 中 | 长文档可能超出上下文窗口 |
| **Prompt injection 防护** | `SensitiveDataSanitizer` 仅脱敏，无 injection 检测 | 中 | OWASP LLM Top 10 |
| **文档级权限过滤** | 仅 `tenantId` 级，无文档级别细粒度权限 | 低 | 同租户下所有文档可见 |
| **语义缓存** | 相同 query 每次都走完整链路 | 中 | 可缓存 embedding 检索结果 |
| **ML 模型 Reranker** | 当前是关键字规则 rerank | 中 | 可接入 BGE-reranker-v2-m3 等 |
