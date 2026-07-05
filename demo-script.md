# Agent Demo Console 3-Minute Script

## 0:00-0:30 Project Value

This project is not a chat demo. It is an enterprise Agent workflow console built on Spring Boot and React. The demo shows how one customer-support request moves through backend APIs, workflow state, tool execution, human approval, audit logs, and knowledge-base ingestion.

Open `http://localhost:5173/`.

Show:

- Backend health is `UP`.
- Metrics are exposed through Actuator.
- Recent AgentRun, AuditLog, and imported documents are visible on the Dashboard.

## 0:30-1:30 AgentRun + SSE

Open `/run`.

Steps:

1. Create a conversation for `tenant-a` and `user-1`.
2. Send a support-related message.
3. Show the `AgentRun` tab: status, model, tokens, latency, final answer, and tool summary.
4. Switch to `SSE Timeline`.
5. Explain that events are replayed from `GET /api/agent-runs/{runId}/events`, so the UI is observing real backend execution rather than local mock state.

## 1:30-2:30 Tool + Approval + Audit

Open `/tools`.

Steps:

1. Select `search_order`.
2. Execute with `order:read` and show input, output, and duration.
3. Run without permission and show backend permission denial.
4. Select `create_support_ticket`.
5. Direct execution should show the approval-required error.
6. Create an approval request and copy or follow the generated run id.

Open `/approvals`.

Steps:

1. Load the approval run.
2. Show `NEED_HUMAN_APPROVAL` and `WAITING_APPROVAL`.
3. Click Approve.
4. Show ToolCall becomes `SUCCEEDED`.
5. Point out repeated approval is disabled after completion.

Open `/audit`.

Steps:

1. Filter by the approval run id.
2. Clear the filter.
3. Show `SUCCEEDED`, `PERMISSION_DENIED`, and `APPROVAL_REQUIRED`.
4. Explain that the audit log proves permissions and write-tool boundaries are enforced by the backend.

## 2:30-3:15 KnowledgeBase + Chunk

Open `/knowledge-base`.

Steps:

1. Create a `Support Policy KB` for `tenant-a`.
2. Import the Markdown demo document.
3. Show document status and the chunk table.
4. Highlight `chunkIndex`, `sectionTitle`, `tokenCount`, `embeddingStatus`, and content preview.
5. Run `Embed Chunks` if the local embedding provider is available.
6. Use the RAG retrieval preview search box to show query, `topK`, result list, and citation preview shape.

## 3:15-3:30 Engineering Summary

Close with:

- Backend-first design: Spring Boot APIs, workflow state, tool permission boundaries, approval, audit, RAG storage.
- Frontend proves the API chain: Dashboard, AgentRun, SSE, Tool, Approval, Audit, KnowledgeBase.
- The system is designed for extension: more tools, more workflow nodes, more knowledge bases, and production-grade observability.

## Screenshot Checklist

- `docs/screenshots/dashboard.png`
- `docs/screenshots/agent-run-timeline.png`
- `docs/screenshots/approval.png`
- `docs/screenshots/audit-log.png`
- `docs/screenshots/knowledge-base-chunks.png`
