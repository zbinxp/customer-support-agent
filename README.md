# Agent Backend Demo

Spring Boot based enterprise AI Agent backend demo. The project is built as a 30-day learning artifact for moving from Java backend engineering into production-oriented AI Agent development.

## Day 1 Scope

Day 1 establishes the backend shape before adding model calls or tools:

- Agent backend architecture draft
- Core domain model classes
- `AgentRun` lifecycle states
- Event names for future SSE streaming
- A README foundation for the portfolio project

## Day 2 Scope

Day 2 adds the first executable conversation flow:

- `ModelClient` abstraction
- `StubModelClient` for local development without an API key
- optional DeepSeek chat model through an OpenAI-compatible `/chat/completions` client
- `POST /api/conversations`
- `POST /api/conversations/{conversationId}/messages`
- `GET /api/agent-runs/{runId}`
- In-memory conversation and agent run stores
- Model usage recording with provider, model, input tokens, output tokens, and latency

Chat model configuration:

```properties
agent.model.chat.provider=${CHAT_MODEL_PROVIDER:stub}
agent.model.chat.base-url=${DEEPSEEK_BASE_URL:https://api.deepseek.com}
agent.model.chat.api-key=${DEEPSEEK_API_KEY:}
agent.model.chat.model=${DEEPSEEK_MODEL:deepseek-v4-flash}
agent.model.chat.timeout-ms=${CHAT_MODEL_TIMEOUT_MS:60000}
agent.model.chat.temperature=${CHAT_MODEL_TEMPERATURE:0.2}
agent.model.chat.max-tokens=${CHAT_MODEL_MAX_TOKENS:1024}
agent.model.chat.proxy-url=${HTTPS_PROXY:${https_proxy:}}
```

The default chat provider is still `stub` so tests and offline demos do not call an external model. To use DeepSeek locally, set environment variables before starting Spring Boot:

```powershell
$env:CHAT_MODEL_PROVIDER="deepseek"
$env:DEEPSEEK_API_KEY="sk-..."
$env:DEEPSEEK_MODEL="deepseek-v4-flash"
.\mvnw.cmd spring-boot:run
```

For jar startup:

```powershell
$env:CHAT_MODEL_PROVIDER="deepseek"
$env:DEEPSEEK_API_KEY="sk-..."
java -jar target\agent-backend-demo-0.0.1-SNAPSHOT.jar
```

Do not commit real API keys. Keep `DEEPSEEK_API_KEY` in the shell, IDE run configuration, Docker Compose environment, or a secret manager.

You can also put local values in `.env` and start the app through the helper script:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-with-env.ps1
```

Pass Spring Boot arguments through `-AppArgs`:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-with-env.ps1 -AppArgs "--server.port=18080"
```

Build the jar first and then run it:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-with-env.ps1 -Package
```

Use `.env.example` as the shareable template. The real `.env` is ignored by git.

## Day 3 Scope

Day 3 adds a first version of backend tool calling:

- `AgentTool<I, O>` interface
- `ToolRegistry` that discovers Spring-managed tool beans
- JSON input conversion into strongly typed tool input records
- Bean Validation before tool execution
- Permission checks before execution
- `get_current_user` read-only tool
- `search_order` read-only business query tool
- Tool inspection and execution APIs under `/api/tools`

## Day 4 Scope

Day 4 adds human approval for tools with side effects:

- `create_support_ticket` write tool
- direct execution is blocked for write tools
- approval request API for write tools
- `POST /api/agent-runs/{runId}/approve`
- `AgentRun` status moves through `NEED_HUMAN_APPROVAL` to `COMPLETED`
- approval is idempotent: approving an already completed run returns the completed run

## Day 5 Scope

Day 5 adds Server-Sent Events for agent run observability:

- `GET /api/agent-runs/{runId}/events`
- emits each `RunEvent` as an SSE event
- uses the `RunEventType` name as the SSE event name
- supports replaying recorded events for completed and approval-waiting runs
- provides the foundation for real-time token and tool-event streaming later

## Day 6 Scope

Day 6 adds tool permission auditing and basic safety controls:

- every tool keeps declaring `requiredPermissions()`
- `ToolRegistry` checks permissions before execution
- denied tool calls are rejected before tool logic runs
- tool calls are recorded into `AuditLog`
- audit status includes `SUCCEEDED`, `PERMISSION_DENIED`, `INVALID_INPUT`, and `APPROVAL_REQUIRED`
- audit details include `userId`, `runId`, `toolName`, `riskLevel`, `status`, sanitized input/output, and error details
- sensitive fields such as `email`, `phone`, `token`, `secret`, `password`, `apiKey`, and `authorization` are masked
- audit logs can be queried with `GET /api/audit-logs`

## Day 7 Scope

Day 7 adds observability metrics and Docker packaging:

- Actuator exposes `health`, `info`, and `metrics`
- `agent_run_total` counts agent runs by status
- `agent_run_latency_seconds` records agent run latency by status
- `agent_tool_call_total` counts tool calls by tool, risk level, and status
- `agent_tool_call_latency_seconds` records tool call latency
- `Dockerfile` builds a runnable application image
- `docker-compose.yml` starts the application on port `8080`
- container health check calls `/actuator/health`

## Day 8 Scope

Day 8 starts the RAG module and knowledge base design:

- `KnowledgeBase` domain model
- `KnowledgeDocument` domain model
- `DocumentChunk` domain model
- document source/status enums
- in-memory stores for first API validation
- `POST /api/knowledge-bases`
- `GET /api/knowledge-bases?tenantId=...`
- `POST /api/knowledge-bases/{kbId}/documents`
- `GET /api/knowledge-bases/{kbId}/documents`
- PostgreSQL + pgvector service in Docker Compose
- initial pgvector schema under `db/init/001_pgvector_schema.sql`

The current Java implementation still uses in-memory stores. The pgvector schema is prepared for Day 9 to Day 11, where document chunking, embedding generation, and vector search will be wired in.

## Day 9 Scope

Day 9 adds Markdown/text document import and chunking:

- `DocumentChunker` implements fixed-size chunking with overlap
- Markdown headings are preserved as `sectionTitle`
- `POST /api/knowledge-bases/{kbId}/documents/import`
- `GET /api/knowledge-bases/documents/{documentId}/chunks`
- imported documents move to `CHUNKED`
- chunks keep `documentId`, `knowledgeBaseId`, `tenantId`, `chunkIndex`, `sectionTitle`, `content`, `tokenCount`, and `embeddingStatus`
- chunks start with `embeddingStatus = PENDING`

## Day 10 Scope

Day 10 adds the embedding pipeline:

- `EmbeddingModelClient` abstraction
- `OllamaEmbeddingModelClient` using local `nomic-embed-text-v2-moe` by default
- `OpenAiCompatibleEmbeddingModelClient` as an optional OpenAI-compatible provider
- deterministic `StubEmbeddingModelClient` for local development without an API key
- `EmbeddingRequest` and `EmbeddingResponse`
- `POST /api/knowledge-bases/documents/{documentId}/embeddings`
- imported chunks move from `PENDING` to `EMBEDDED`
- chunks record `embeddingModel`, `embeddingLatencyMs`, and an in-memory embedding vector
- pgvector schema includes `embedding VECTOR(...)` and `embedding_latency_ms`

The default provider is local Ollama. It calls `http://localhost:11434/api/embed` with `nomic-embed-text-v2-moe` and stores a 768-dimensional vector in memory. For offline tests or demos, set `agent.model.embedding.provider=stub` to use the deterministic 16-dimensional stub vector. To use OpenAI later, set `agent.model.embedding.provider=openai-compatible`, `agent.model.embedding.base-url=https://api.openai.com/v1`, `agent.model.embedding.model=text-embedding-3-small`, `agent.model.embedding.dimensions=1536`, and provide `OPENAI_API_KEY`.

Embedding configuration:

```properties
agent.model.embedding.provider=ollama
agent.model.embedding.base-url=http://localhost:11434
agent.model.embedding.api-key=${OPENAI_API_KEY:}
agent.model.embedding.model=nomic-embed-text-v2-moe
agent.model.embedding.dimensions=768
agent.model.embedding.timeout-ms=60000
agent.model.embedding.proxy-url=${HTTPS_PROXY:${https_proxy:}}
```

## Day 11 Scope

Day 11 adds vector search over embedded chunks:

- `GET /api/knowledge-bases/{knowledgeBaseId}/search`
- embeds the query with the configured `EmbeddingModelClient`
- filters chunks by `tenantId`, `knowledgeBaseId`, and `EMBEDDED` status
- ranks chunks by cosine similarity
- supports `topK`, capped to 20 results
- returns each matching chunk with a similarity score

## Day 12 Scope

Day 12 adds grounded RAG answers with citations:

- `POST /api/conversations/{conversationId}/rag-messages`
- request includes `knowledgeBaseId`, `content`, and optional `topK`
- uses the conversation `tenantId` for knowledge-base access filtering
- retrieves relevant chunks through Day 11 vector search
- builds a context-only prompt for the chat model
- returns structured citations with `documentId`, `chunkIndex`, score, section title, and preview
- stores citations in assistant message metadata and agent run context
- returns `无法从知识库确认该问题。` when no embedded chunks are retrieved

## Day 13 Scope

Day 13 adds production-shaped retrieval quality tracing:

- `QueryRewriteClient` abstraction for model-based query rewriting
- `ModelQueryRewriteClient` asks the chat model for structured rewrite JSON
- `QueryRewriteService` validates model output and falls back to rule-based expansion
- rule-based rewrite is configured with rule id, intent, triggers, expansions, and optional tenant or knowledge-base scopes
- rewrite can produce multiple retrieval queries and merge recall candidates before rerank
- `RerankModelClient` abstraction is reserved for model-based reranking later
- `HybridRerankModelClient` provides the first local rerank implementation
- vector recall keeps `retrievalScore`
- rerank combines normalized vector score, keyword overlap, title boost, and metadata boost
- rerank adds component scores, `rerankScore`, and final fused `score`
- `KnowledgeBaseService` logs `originalQuery`, `rewrittenQuery`, `rewrittenQueries`, rewrite strategy, rewrite reason, intents, matched rules, expanded terms, and rerank scores
- RAG agent runs store original query, rewritten queries, rewrite strategy, rewrite reason, intents, matched rules, recall order, reranked order, and citations in context

## Day 14 Scope

Day 14 adds RAG retrieval evaluation:

- `eval/rag-eval.md` defines a 20-question manual evaluation set
- `POST /api/knowledge-bases/{knowledgeBaseId}/eval`
- each eval case contains `question`, `expectedDocumentId`, and optional `expectedChunkIndex`
- evaluation reports Top-1 hit rate and Top-K hit rate
- failed cases include full retrieval results and rewrite/rerank trace
- the evaluation loop uses failures to tune rewrite rules, chunking, metadata boost, or rerank weights

Day 14 focuses on evaluating retrieval before answer generation. The target is not whether the model writes a good final answer, but whether the retriever can bring the expected source document or chunk into the top results.

Evaluation flow:

1. Prepare a stable evaluation document set.
2. Import documents into a knowledge base.
3. Generate embeddings for every imported chunk.
4. Build eval cases with a question and expected source.
5. Run `POST /api/knowledge-bases/{knowledgeBaseId}/eval`.
6. Inspect failures with rewrite and rerank trace.
7. Tune rewrite rules, chunking, metadata, or rerank weights.
8. Re-run the same cases and compare hit rates.

USPS evaluation smoke run:

- source document: `https://faq.usps.com/articles/FAQ/Where-is-my-package`
- downloaded copy: `data/source-docs/usps-where-is-my-package.html`
- cleaned import copy: `data/source-docs/usps-where-is-my-package.md`
- eval summary: `data/eval-results/usps-eval-summary.json`
- eval report: `data/eval-results/usps-eval-report.json`
- embedding model: local Ollama `nomic-embed-text-v2-moe`
- imported chunks: 8
- embedded chunks: 8
- eval cases: 10
- Top-1 hit rate: 1.0
- Top-K hit rate: 1.0

This USPS run is a pipeline smoke test because it imports only one document. It verifies the full path from download, cleaning, import, embedding, retrieval, hybrid rerank, and eval reporting. A stronger quality benchmark should include multiple relevant and distracting documents and should pin expected `chunkIndex` where possible.

Knowledge Base ingestion and workbench additions:

- uploads support `.pdf`, `.docx`, `.md`, and `.txt` attachments
- original uploads are stored under `agent.rag.upload-dir`
- `DocumentIngestion` records upload, parse, chunk, embed, ready, and failed states
- `POST /api/knowledge-bases/{knowledgeBaseId}/documents/uploads` accepts multipart uploads
- `GET /api/knowledge-bases/{knowledgeBaseId}/ingestions` lists ingestion runs for a knowledge base
- failed embedding leaves the document at `CHUNKED`, keeps parsed chunks, and marks ingestion as `FAILED`
- unsupported file types fail at the upload stage with a stable ingestion record
- the `/knowledge-base` frontend route is organized as `Documents`, `Hybrid Search`, and `RAG Eval` tabs
- the Documents tab shows document summaries and expands chunks only for the selected document
- chunks can be added directly to RAG eval cases from the document browser
- Hybrid Search shows results plus rewrite/rerank trace
- RAG Eval shows top-1/top-K metrics, failures, and trace details

## Day 15 Scope

Day 15 adds the first customer-support Agent workflow skeleton:

- `WorkflowNode` defines a small node contract with `name()` and `execute(...)`
- `WorkflowContext` carries run id, tenant, user, permissions, input, and accumulated facts
- `WorkflowNodeResult` records node input, output, facts, status, and latency
- `SupportAgentWorkflowService` orchestrates a fixed customer-support workflow
- `POST /api/support-agent/runs`
- workflow runs are stored as `AgentRun`
- workflow node start/completion/failure events are recorded in the run event stream
- run context stores `workflow`, original input, accumulated facts, and node trace
- `search_order` is executed as a read-only workflow node through `ToolRegistry`
- support-ticket creation remains a recommendation that requires later human approval wiring

The Day 15 support workflow is intentionally deterministic:

```mermaid
flowchart LR
    Intake[Support Intake] --> Lookup[Order Lookup]
    Lookup --> Decision[Ticket Decision]
    Decision --> Final[Final Response]
```

Node responsibilities:

| Node | Responsibility | Main output |
|---|---|---|
| `support_intake` | normalize and validate user question plus order id | `intent`, `question`, `orderId` |
| `order_lookup` | call read-only `search_order` tool | `order` |
| `ticket_decision` | decide whether a support ticket should be proposed | `action`, `ticketDraft` |
| `final_response` | produce the user-facing workflow answer | `finalAnswer` |

This design keeps write operations behind the existing approval boundary. If `search_order` returns an exception order, Day 15 prepares a `ticketDraft` and action such as `REQUEST_HUMAN_APPROVAL`, but it does not directly execute `create_support_ticket`.

## Day 16 Scope

Day 16 connects the customer-support workflow to human approval and run continuation:

- exception orders with `ticket:create` permission now pause the workflow
- paused support runs move to `NEED_HUMAN_APPROVAL`
- the workflow creates a pending `ToolCall` for `create_support_ticket`
- run context keeps `approvalType`, `resumeFromNode`, `ticketDraft`, permissions, facts, and node trace
- `POST /api/agent-runs/{runId}/approve` reuses the existing approval service
- approval executes the pending write tool through `ToolRegistry.executeApproved(...)`
- completed runs store `approvalResult`, `approvalCompleted`, and `finalTicketId`
- final answer is rewritten for the support workflow after ticket creation

The Day 16 flow:

```mermaid
sequenceDiagram
    participant Client
    participant Support as SupportAgentWorkflowService
    participant Runs as AgentRunStore
    participant Approval as ToolApprovalService
    participant Tool as create_support_ticket

    Client->>Support: POST /api/support-agent/runs
    Support->>Support: intake -> order_lookup -> ticket_decision
    Support->>Runs: save AgentRun NEED_HUMAN_APPROVAL
    Support-->>Client: runId + pending tool call
    Client->>Approval: POST /api/agent-runs/{runId}/approve
    Approval->>Tool: executeApproved(...)
    Tool-->>Approval: ticket result
    Approval->>Runs: save AgentRun COMPLETED
    Approval-->>Client: final ticket answer
```

This is the first real workflow pause/resume point in the project. It still uses in-memory state, so a paused run is lost if the application restarts. In production this state belongs in durable storage with idempotency keys and an approval audit trail.

## Human Approval Node Review

This review matches the Day 19 learning topic from the study plan: human-in-the-loop approval for enterprise Agents.

Implemented flow:

- `support_intake -> order_lookup -> ticket_decision` generates a `ticketDraft` before any write operation.
- Exception order `10000` with `ticket:create` permission pauses the run as `NEED_HUMAN_APPROVAL`.
- The paused run stores a pending `create_support_ticket` `ToolCall` with status `WAITING_APPROVAL`.
- `POST /api/agent-runs/{runId}/approve` resumes by calling `ToolRegistry.executeApproved(...)`.
- The completed run stores `approvalResult`, `approvalCompleted`, and `finalTicketId`.
- Repeated approval is idempotent: completed runs are returned as-is and the tool is not executed twice.
- Approval timeout is configurable with `agent.approval.timeout` / `AGENT_APPROVAL_TIMEOUT`; timed-out approval marks the run `FAILED` and does not execute the write tool.

Configuration:

```properties
agent.approval.timeout=${AGENT_APPROVAL_TIMEOUT:PT24H}
```

The covered delivery scenario is:

```text
查询订单 -> 判断异常 -> 生成工单草稿 -> NEED_HUMAN_APPROVAL -> approve -> 创建工单
```

## Day 20 Failure Handling and Recovery

Day 20 focuses on stable behavior when an Agent cannot complete a workflow.

Implemented handling:

- Intent JSON parse failure retries the model call once before falling back to rules.
- Intent trace records `modelAttempts`, `modelResponses`, `retryUsed`, and `fallbackUsed`.
- Support Agent `/messages` returns stable `FAILED` runs instead of raw exceptions for recoverable production failures.
- Permission failures return a direct permission response and do not ask the model to bypass authorization.
- Tool timeout has a dedicated `ToolTimeoutException` path and a user-readable final answer.
- Failure context stores `failureType`, `failureMessage`, and `recoverable`.

Covered failure/fallback scenarios:

| Scenario | Stable behavior |
|---|---|
| Model structured output is invalid | Retry once, then parse valid JSON or fall back to rules |
| Missing permission | `FAILED`, no approval request, no model bypass |
| Tool timeout | `FAILED`, readable timeout message |
| Missing required order id | `FAILED`, asks user to provide missing information |
| Low-confidence request | `COMPLETED` clarification response |
| Policy KB missing | `COMPLETED` RAG fallback response with trace |

## Day 17 Scope

Day 17 prepares durable storage for workflow and RAG run state:

- `AgentRunStore` interface decouples services from the in-memory implementation
- `InMemoryAgentRunStore` remains the default local store
- `AgentRunPersistenceMapper` serializes/deserializes run context, tool calls, events, and usage
- Jackson Java Time support is enabled for `Instant` fields
- `ModelUsage` derived token getters are ignored in persisted JSON
- pgvector schema now includes `agent_run`, `agent_tool_call`, and `agent_run_event`
- paused workflow runs have a durable table shape for `NEED_HUMAN_APPROVAL`
- RAG trace and workflow facts are stored through `agent_run.context_json`

The new persistence boundary:

```mermaid
flowchart LR
    Services[Conversation, RAG, Approval, Workflow Services] --> Store[AgentRunStore]
    Store --> Memory[InMemoryAgentRunStore]
    Store -. Day 18 .-> Jdbc[JdbcAgentRunStore]
    Jdbc --> Tables[(agent_run, agent_tool_call, agent_run_event)]
```

Postgres run-state tables:

| Table | Purpose |
|---|---|
| `agent_run` | one execution record, including status, final answer, usage, and context JSON |
| `agent_tool_call` | one row per tool call, including approval and completion timestamps |
| `agent_run_event` | append-style run events for replay, SSE, debugging, and audit |

Day 17 does not switch runtime storage to JDBC yet. It creates the schema and code boundary first, so Day 18 can add a real `JdbcAgentRunStore` without changing conversation, RAG, approval, or workflow service contracts.

## Day 18 Scope

Day 18 adds the first JDBC-backed run store:

- `JdbcAgentRunStore` implements `AgentRunStore`
- runtime store is selected by `agent.store.agent-run`
- default local mode remains `memory`
- `jdbc` mode persists `AgentRun` into `agent_run`
- `jdbc` mode persists tool calls into `agent_tool_call`
- `jdbc` mode persists run events into `agent_run_event`
- save uses upsert for `agent_run` and rewrites child rows for tool calls/events
- `findById(...)` rebuilds `AgentRun` from the normalized tables
- Docker Compose now sets `AGENT_RUN_STORE=jdbc`

Run-store configuration:

```properties
agent.store.agent-run=${AGENT_RUN_STORE:memory}
agent.store.rag=${AGENT_RAG_STORE:memory}
spring.datasource.url=${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/agent_backend}
spring.datasource.username=${SPRING_DATASOURCE_USERNAME:agent}
spring.datasource.password=${SPRING_DATASOURCE_PASSWORD:agent}
spring.datasource.driver-class-name=org.postgresql.Driver
```

Local development can keep using the default memory store:

```powershell
.\mvnw.cmd spring-boot:run
```

To run with PostgreSQL-backed run state:

```powershell
docker compose up -d postgres

$env:AGENT_RUN_STORE="jdbc"
$env:AGENT_RAG_STORE="jdbc"
$env:SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/agent_backend"
$env:SPRING_DATASOURCE_USERNAME="agent"
$env:SPRING_DATASOURCE_PASSWORD="agent"
.\mvnw.cmd spring-boot:run
```

With `docker compose up --build`, the application container uses `jdbc` automatically.

## Day 19 Scope

Day 19 adds JDBC-backed RAG storage:

- `KnowledgeBaseStore`, `KnowledgeDocumentStore`, and `DocumentChunkStore` define RAG storage contracts
- existing in-memory RAG stores remain the default local mode
- `JdbcKnowledgeBaseStore` persists knowledge-base metadata into `knowledge_base`
- `JdbcKnowledgeDocumentStore` persists document status and source metadata into `knowledge_document`
- `JdbcDocumentChunkStore` persists chunks, metadata, embedding model, embedding status, latency, and pgvector embeddings into `document_chunk`
- runtime RAG storage is selected by `agent.store.rag`
- Docker Compose now sets `AGENT_RAG_STORE=jdbc`
- `document_chunk.embedding` uses variable-dimension `VECTOR`, so local stub embeddings and production 768-dimension embeddings can share the same storage path

Run the RAG module with PostgreSQL-backed storage:

```powershell
docker compose up -d postgres

$env:AGENT_RAG_STORE="jdbc"
$env:SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/agent_backend"
$env:SPRING_DATASOURCE_USERNAME="agent"
$env:SPRING_DATASOURCE_PASSWORD="agent"
.\mvnw.cmd spring-boot:run
```

## Day 20 Scope

Day 20 moves RAG recall closer to production shape and exposes RAG as a workflow node:

- `DocumentChunkStore.findNearestEmbedded(...)` adds a store-level recall contract
- in-memory RAG recall still computes cosine similarity locally for tests and simple demos
- JDBC RAG recall now uses pgvector SQL:
  - filters by tenant and knowledge base
  - filters to `EMBEDDED` chunks
  - guards vector dimensionality with `vector_dims(embedding)`
  - orders by `embedding <=> queryVector`
  - returns `1 - cosine_distance` as `retrievalScore`
- `KnowledgeBaseService.searchWithTrace(...)` now asks the store for recall candidates instead of loading all chunks into the JVM
- `RagRetrievalWorkflowNode` implements `WorkflowNode` and wraps `KnowledgeBaseService.searchWithTrace(...)`
- the RAG node writes `ragResults` and `ragTrace` into workflow facts, so later workflows can compose retrieval with model calls, tools, or approvals

RAG workflow node input follows the existing `WorkflowContext.input` shape:

```json
{
  "knowledgeBaseId": "00000000-0000-0000-0000-000000000000",
  "query": "refund original payment method",
  "topK": 3
}
```

### `create_support_ticket` Approval Flow

`create_support_ticket` is a write tool, so it must not be executed directly by the model or by a normal tool execution request.

```mermaid
sequenceDiagram
    participant Caller as User or Agent
    participant Tools as ToolController
    participant Registry as ToolRegistry
    participant Approval as ToolApprovalService
    participant Runs as AgentRunController
    participant Ticket as create_support_ticket

    Caller->>Tools: POST /api/tools/create_support_ticket/execute
    Tools->>Registry: execute(...)
    Registry-->>Tools: ToolApprovalRequiredException
    Tools-->>Caller: 409 approval required

    Caller->>Tools: POST /api/tools/create_support_ticket/approval-requests
    Tools->>Approval: requestApproval(...)
    Approval->>Registry: validateExecutableRequest(...)
    Approval-->>Caller: AgentRun NEED_HUMAN_APPROVAL

    Caller->>Runs: POST /api/agent-runs/{runId}/approve
    Runs->>Approval: approve(runId)
    Approval->>Registry: executeApproved(...)
    Registry->>Ticket: execute(...)
    Ticket-->>Registry: ticket result
    Approval-->>Caller: AgentRun COMPLETED
```

Detailed steps:

1. A user or Agent wants to execute `create_support_ticket`.
2. If it calls `POST /api/tools/create_support_ticket/execute` directly, `ToolRegistry.execute(...)` checks the tool `riskLevel`.
3. Because the risk level is `WRITE_REQUIRES_APPROVAL`, `ToolRegistry` throws `ToolApprovalRequiredException`.
4. `ToolApprovalRequiredException` does not create an approval request. It only blocks the unsafe direct execution path.
5. The correct path is `POST /api/tools/create_support_ticket/approval-requests`.
6. `ToolApprovalService.requestApproval(...)` validates the tool name, permissions, and input payload.
7. The service creates an `AgentRun` with status `NEED_HUMAN_APPROVAL`.
8. The service creates a `ToolCall` with status `WAITING_APPROVAL`.
9. The service records an `APPROVAL_REQUIRED` run event.
10. The user approves through `POST /api/agent-runs/{runId}/approve`.
11. `AgentRunController.approve(...)` delegates to `ToolApprovalService.approve(...)`.
12. `ToolApprovalService.approve(...)` loads the waiting `AgentRun` and pending `ToolCall`.
13. The service calls `ToolRegistry.executeApproved(...)`.
14. `ToolRegistry.executeApproved(...)` performs the real tool execution.
15. On success, the `ToolCall` becomes `SUCCEEDED` and the `AgentRun` becomes `COMPLETED`.
16. Repeating the same approve request returns the completed run and does not execute the write tool again.

## Architecture Draft

```mermaid
flowchart LR
    Client[Client or Frontend] --> Controller[Agent API Controller]
    Controller --> AgentService[Agent Service]
    AgentService --> StateStore[State Store]
    AgentService --> ModelClient[Model Client]
    AgentService --> ToolRegistry[Tool Registry]
    ToolRegistry --> BusinessTools[Business Tools]
    AgentService --> EventStream[Run Event Stream]
    AgentService --> Audit[Audit Log]
```

Initial target APIs:

```text
POST /api/conversations
POST /api/conversations/{conversationId}/messages
GET  /api/agent-runs/{runId}
GET  /api/agent-runs/{runId}/events
POST /api/agent-runs/{runId}/approve
POST /api/agent-runs/{runId}/cancel
```

## Domain Model

| Object | Responsibility |
| --- | --- |
| `Conversation` | Groups messages for one user and tenant. |
| `Message` | Stores user, assistant, system, and tool messages. |
| `AgentRun` | Represents one execution triggered by a user message. |
| `ToolCall` | Records one business tool invocation and approval state. |
| `RunEvent` | Captures observable execution steps for logs and SSE. |
| `AuditLog` | Records security-sensitive actions and tool usage. |
| `ModelUsage` | Tracks provider, model, token usage, and latency. |
| `KnowledgeBase` | Groups documents by tenant and business domain. |
| `KnowledgeDocument` | Represents an imported document before parsing/chunking. |
| `DocumentChunk` | Represents searchable chunks and future embedding vectors. |

## RAG Storage Draft

The first pgvector schema uses three tables:

```text
knowledge_base
knowledge_document
document_chunk
```

Stable query fields are normal columns:

```text
tenant_id
knowledge_base_id
document_id
status
created_at
```

Semi-structured fields are stored as JSONB:

```text
metadata_json
```

Vector search is prepared on `document_chunk.embedding`:

```sql
embedding VECTOR(768)
```

The dimension matches the default local Ollama `nomic-embed-text-v2-moe` model. Change both this schema and `agent.model.embedding.dimensions` when switching embedding models.

Day 17 adds durable run-state tables to the same schema:

```sql
agent_run(id, conversation_id, user_id, status, user_input, final_answer, usage_json, context_json, created_at, updated_at, completed_at)
agent_tool_call(id, run_id, tool_name, risk_level, status, input_json, output_json, error_message, requested_at, approved_at, completed_at)
agent_run_event(id, run_id, event_type, message, payload_json, created_at)
```

These tables are designed to preserve paused approval runs and RAG/workflow trace across application restarts.

## AgentRun State Diagram

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> RUNNING: run starts
    RUNNING --> NEED_HUMAN_APPROVAL: write tool requested
    NEED_HUMAN_APPROVAL --> RUNNING: approved
    NEED_HUMAN_APPROVAL --> CANCELED: rejected or canceled
    RUNNING --> COMPLETED: final answer generated
    RUNNING --> FAILED: model or tool error
    PENDING --> CANCELED: canceled before start
    RUNNING --> CANCELED: canceled by user
    COMPLETED --> [*]
    FAILED --> [*]
    CANCELED --> [*]
```

## Current Package Layout

```text
src/main/java/com/example/agentbackend
├── AgentBackendDemoApplication.java
└── domain
    ├── AgentRun.java
    ├── AgentRunStatus.java
    ├── AuditLog.java
    ├── Conversation.java
    ├── Message.java
    ├── MessageRole.java
    ├── ModelUsage.java
    ├── RunEvent.java
    ├── RunEventType.java
    ├── ToolCall.java
    ├── ToolCallStatus.java
    └── ToolRiskLevel.java
```

## Local Build

This project was generated with Spring Boot `4.1.0` and Java `17`.

```bash
./mvnw test
```

On Windows PowerShell:

```powershell
.\mvnw.cmd test
```

## Run Locally

```powershell
.\mvnw.cmd spring-boot:run
```

## Frontend Demo Console

The `frontend` directory contains a React + Vite + TypeScript demo console for portfolio demos and interviews. It is a thin UI over the real backend APIs, not a replacement for backend authorization or workflow logic.

Run the backend first:

```powershell
.\mvnw.cmd spring-boot:run
```

Start the frontend in another terminal:

```powershell
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. Vite proxies backend calls to Spring Boot:

```text
/api      -> http://localhost:8080
/actuator -> http://localhost:8080
```

The first screen is the Demo Dashboard. It shows backend health, an actuator metrics link, recent AgentRun summaries, recent AuditLog rows, and recently imported knowledge documents. The Run Console is available at `/run`; it can create a conversation, send a user message, show the assistant response, display AgentRun status/model/token/latency, summarize tool calls, and render the SSE timeline from `GET /api/agent-runs/{runId}/events`.

Frontend demo routes:

| Route | Purpose |
| --- | --- |
| `/` | Demo Dashboard: health, metrics, recent AgentRun, recent AuditLog, recent imported documents. |
| `/run` | Conversation, AgentRun report, and SSE timeline tabs. |
| `/tools` | Tool catalog, read-only tool execution, write-tool approval request creation. |
| `/approvals` | Human approval flow and ToolCall status transition. |
| `/knowledge-base` | Tenant KnowledgeBase creation plus `Documents`, `Hybrid Search`, and `RAG Eval` tabs for uploads, chunk inspection, trace search, and retrieval evaluation. |
| `/audit` | Audit log table with optional runId filter. |

Portfolio screenshot targets are stored under `docs/screenshots/`:

| File | Screenshot |
| --- | --- |
| `dashboard.png` | Demo Dashboard proving the app is an enterprise Agent console. |
| `agent-run-timeline.png` | Run Console with AgentRun and SSE timeline. |
| `approval.png` | Approval Console showing `NEED_HUMAN_APPROVAL` or completed approval. |
| `audit-log.png` | Audit Console showing backend-controlled statuses. |
| `knowledge-base-chunks.png` | Knowledge Base Console with imported document chunks. |

The 3-minute recording script lives in `demo-script.md`.

Create a conversation:

```powershell
$conversation = Invoke-RestMethod `
  -Method Post `
  -Uri http://localhost:8080/api/conversations `
  -ContentType 'application/json' `
  -Body '{"tenantId":"tenant-a","userId":"user-1","title":"Day 2 test"}'
```

Send a message:

```powershell
$message = Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/conversations/$($conversation.id)/messages" `
  -ContentType 'application/json' `
  -Body '{"content":"Hello, please help me understand this backend."}'
```

Inspect the agent run:

```powershell
Invoke-RestMethod `
  -Method Get `
  -Uri "http://localhost:8080/api/agent-runs/$($message.agentRun.id)"
```

Stream run events:

```powershell
Invoke-WebRequest `
  -Uri "http://localhost:8080/api/agent-runs/$($message.agentRun.id)/events" `
  -Headers @{ Accept = 'text/event-stream' }
```

With curl:

```bash
curl -N -H "Accept: text/event-stream" \
  http://localhost:8080/api/agent-runs/{runId}/events
```

Query audit logs:

```powershell
Invoke-RestMethod -Method Get -Uri http://localhost:8080/api/audit-logs
```

Query audit logs for one run:

```powershell
Invoke-RestMethod `
  -Method Get `
  -Uri "http://localhost:8080/api/audit-logs?runId=$($message.agentRun.id)"
```

Verify permission denial:

```powershell
Invoke-RestMethod `
  -Method Post `
  -Uri http://localhost:8080/api/tools/search_order/execute `
  -ContentType 'application/json' `
  -Body '{"tenantId":"tenant-a","userId":"user-1","permissions":[],"input":{"orderId":"10086"}}'
```

Check health:

```powershell
Invoke-RestMethod -Method Get -Uri http://localhost:8080/actuator/health
```

List metrics:

```powershell
Invoke-RestMethod -Method Get -Uri http://localhost:8080/actuator/metrics
```

Inspect one custom metric:

```powershell
Invoke-RestMethod -Method Get -Uri http://localhost:8080/actuator/metrics/agent_tool_call_total
```

Build and run with Docker Compose:

```powershell
docker compose up --build
```

Stop the Docker Compose environment:

```powershell
docker compose down
```

Create a knowledge base:

```powershell
$kb = Invoke-RestMethod `
  -Method Post `
  -Uri http://localhost:8080/api/knowledge-bases `
  -ContentType 'application/json' `
  -Body '{"tenantId":"tenant-a","name":"Support KB","description":"Customer support knowledge base","metadata":{"domain":"support"}}'
```

Register a document:

```powershell
Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/knowledge-bases/$($kb.id)/documents" `
  -ContentType 'application/json' `
  -Body '{"tenantId":"tenant-a","title":"Return Policy","sourceType":"MARKDOWN","sourceUri":"docs/return-policy.md","metadata":{"owner":"support"}}'
```

List documents:

```powershell
Invoke-RestMethod `
  -Method Get `
  -Uri "http://localhost:8080/api/knowledge-bases/$($kb.id)/documents"
```

Import Markdown content and create chunks:

```powershell
$import = Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/knowledge-bases/$($kb.id)/documents/import" `
  -ContentType 'application/json' `
  -Body '{
    "tenantId": "tenant-a",
    "title": "Shipping Policy",
    "sourceType": "MARKDOWN",
    "sourceUri": "docs/shipping.md",
    "chunkSize": 120,
    "overlap": 30,
    "content": "# Shipping Policy`nStandard shipping takes three to five business days. Customers receive tracking after the warehouse creates the shipment.`n`n## Delays`nWeather and address verification can delay shipment.",
    "metadata": {"owner": "support"}
  }'
```

List chunks for an imported document:

```powershell
Invoke-RestMethod `
  -Method Get `
  -Uri "http://localhost:8080/api/knowledge-bases/documents/$($import.document.id)/chunks"
```

Generate embeddings for imported chunks:

```powershell
Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/knowledge-bases/documents/$($import.document.id)/embeddings"
```

Search embedded chunks:

```powershell
Invoke-RestMethod `
  -Method Get `
  -Uri "http://localhost:8080/api/knowledge-bases/$($kb.id)/search?tenantId=tenant-a&query=shipping%20tracking&topK=3"
```

Each result includes `retrievalScore`, `rerankScore`, and final `score`.

Run a RAG retrieval evaluation:

```powershell
$report = Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/knowledge-bases/$($kb.id)/eval" `
  -ContentType 'application/json' `
  -Body (@{
    tenantId = 'tenant-a'
    topK = 3
    cases = @(
      @{
        question = 'When does shipping tracking become available?'
        expectedDocumentId = $import.document.id
        expectedChunkIndex = $null
      },
      @{
        question = 'How can customers track a package?'
        expectedDocumentId = $import.document.id
        expectedChunkIndex = $null
      }
    )
  } | ConvertTo-Json -Depth 8)

$report.top1HitRate
$report.topKHitRate
$report.failures
```

Use `expectedChunkIndex = $null` when the eval case only verifies document-level recall. Set a concrete chunk index when the benchmark needs to prove that retrieval found the exact supporting passage.

Ask a grounded RAG question with citations:

```powershell
$rag = Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/conversations/$($conversation.id)/rag-messages" `
  -ContentType 'application/json' `
  -Body (@{
    knowledgeBaseId = $kb.id
    content = 'When does shipping tracking become available?'
    topK = 3
  } | ConvertTo-Json)

$rag.citations
```

The related agent run context stores the original query, rewritten query, recall trace, and reranked trace.

List registered tools:

```powershell
Invoke-RestMethod -Method Get -Uri http://localhost:8080/api/tools
```

Execute `get_current_user`:

```powershell
Invoke-RestMethod `
  -Method Post `
  -Uri http://localhost:8080/api/tools/get_current_user/execute `
  -ContentType 'application/json' `
  -Body '{"tenantId":"tenant-a","userId":"user-1","permissions":["user:read:self"],"input":{}}'
```

Execute `search_order`:

```powershell
Invoke-RestMethod `
  -Method Post `
  -Uri http://localhost:8080/api/tools/search_order/execute `
  -ContentType 'application/json' `
  -Body '{"tenantId":"tenant-a","userId":"user-1","permissions":["order:read"],"input":{"orderId":"10086"}}'
```

Request approval for `create_support_ticket`:

```powershell
$approval = Invoke-RestMethod `
  -Method Post `
  -Uri http://localhost:8080/api/tools/create_support_ticket/approval-requests `
  -ContentType 'application/json' `
  -Body '{"tenantId":"tenant-a","userId":"user-1","permissions":["ticket:create"],"input":{"orderId":"10000","title":"Delivery exception","description":"Address verification failed"}}'
```

Approve and execute the write tool:

```powershell
Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/agent-runs/$($approval.runId)/approve"
```

Run the Day 15 customer-support workflow:

```powershell
$supportRun = Invoke-RestMethod `
  -Method Post `
  -Uri http://localhost:8080/api/support-agent/runs `
  -ContentType 'application/json' `
  -Body (@{
    tenantId = 'tenant-a'
    userId = 'user-1'
    permissions = @('order:read', 'ticket:create')
    question = 'My delivery failed. Please help.'
    orderId = '10000'
  } | ConvertTo-Json -Depth 8)

$supportRun.finalAnswer
$supportRun.nodes
```

For order `10000`, the workflow pauses with `NEED_HUMAN_APPROVAL` and a pending `create_support_ticket` tool call. Approve the paused workflow run:

```powershell
$completedRun = Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/agent-runs/$($supportRun.runId)/approve"

$completedRun.finalAnswer
$completedRun.toolCalls
```

When `AGENT_RUN_STORE=jdbc`, the paused run, pending tool call, workflow context, and run events are persisted in PostgreSQL. You can restart the application and still approve the same `runId`, as long as the database volume is preserved.

When `AGENT_RAG_STORE=jdbc`, knowledge bases, documents, chunks, and embeddings are persisted in PostgreSQL. You can restart the application and keep searching the same imported RAG content, as long as the database volume is preserved.

## Next Step

Day 21 can add migration management with Flyway, SQL indexes for fixed-dimension production embeddings, and a full RAG answer workflow that chains retrieval plus model generation.
