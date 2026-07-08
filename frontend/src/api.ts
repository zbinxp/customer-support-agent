import axios from 'axios';
import type {
  AgentRun,
  AgentRunSummary,
  ApprovalRequestResponse,
  AuditLog,
  Conversation,
  ConversationSummary,
  CreateConversationResponse,
  DocumentChunk,
  DocumentIngestion,
  DocumentIngestionResult,
  DocumentImportResult,
  DocumentSourceType,
  EmbeddingJobResult,
  EvalCase,
  EvalCaseResult,
  EvalDataset,
  EvalMode,
  EvalRun,
  ExecuteToolRequest,
  HealthResponse,
  KnowledgeBase,
  KnowledgeDocument,
  KnowledgeSearchResponse,
  KnowledgeSearchResult,
  ModelProvider,
  RagEvalCase,
  RagEvalReport,
  RagMessageResponse,
  SendMessageResponse,
  ToolDefinition,
  ToolExecutionResult
} from './types';

// In development, axios needs to call the Spring Boot backend directly.
// Vite's proxy (port 5173/5174) has issues with multipart through WSL.
//
// To use Vite's proxy instead, set this to '' and ensure VITE_BACKEND_TARGET
// in vite.config.ts points at the backend.
const API_BASE = 'http://localhost:8081';

const http = axios.create({
  baseURL: API_BASE
});

export async function getHealth(): Promise<HealthResponse> {
  const response = await http.get<HealthResponse>('/actuator/health');
  return response.data;
}

export async function createConversation(input: {
  tenantId: string;
  userId: string;
  title: string;
  modelProviderId?: string;
}): Promise<CreateConversationResponse> {
  const response = await http.post<CreateConversationResponse>('/api/conversations', input);
  return response.data;
}

export async function sendMessage(
  conversationId: string,
  content: string,
  modelProviderId?: string
): Promise<SendMessageResponse> {
  const response = await http.post<SendMessageResponse>(`/api/conversations/${conversationId}/messages`, {
    content,
    modelProviderId
  });
  return response.data;
}

export async function sendRagMessage(
  conversationId: string,
  knowledgeBaseId: string,
  content: string,
  topK = 5,
  modelProviderId?: string
): Promise<RagMessageResponse> {
  const response = await http.post<RagMessageResponse>(`/api/conversations/${conversationId}/rag-messages`, {
    knowledgeBaseId,
    content,
    topK,
    modelProviderId
  });
  return response.data;
}

export async function listConversations(tenantId: string): Promise<ConversationSummary[]> {
  const response = await http.get<ConversationSummary[]>('/api/conversations', {
    params: { tenantId }
  });
  return response.data;
}

export async function getConversation(id: string): Promise<Conversation> {
  const response = await http.get<Conversation>(`/api/conversations/${id}`);
  return response.data;
}

export async function deleteConversation(id: string): Promise<void> {
  await http.delete(`/api/conversations/${id}`);
}

export async function getAgentRun(runId: string): Promise<AgentRun> {
  const response = await http.get<AgentRun>(`/api/agent-runs/${runId}`);
  return response.data;
}

export async function listRecentAgentRuns(limit = 5): Promise<AgentRunSummary[]> {
  const response = await http.get<AgentRunSummary[]>('/api/agent-runs', {
    params: { limit }
  });
  return response.data;
}

export async function approveAgentRun(runId: string): Promise<AgentRun> {
  const response = await http.post<AgentRun>(`/api/agent-runs/${runId}/approve`);
  return response.data;
}

export async function listTools(): Promise<ToolDefinition[]> {
  const response = await http.get<ToolDefinition[]>('/api/tools');
  return response.data;
}

export async function executeTool(toolName: string, request: ExecuteToolRequest): Promise<ToolExecutionResult> {
  const response = await http.post<ToolExecutionResult>(`/api/tools/${toolName}/execute`, request);
  return response.data;
}

export async function requestToolApproval(
  toolName: string,
  request: ExecuteToolRequest
): Promise<ApprovalRequestResponse> {
  const response = await http.post<ApprovalRequestResponse>(`/api/tools/${toolName}/approval-requests`, request);
  return response.data;
}

export async function listAuditLogs(runId?: string): Promise<AuditLog[]> {
  const response = await http.get<AuditLog[]>('/api/audit-logs', {
    params: runId ? { runId } : undefined
  });
  return response.data;
}

export async function createKnowledgeBase(input: {
  tenantId: string;
  name: string;
  description?: string;
  metadata?: Record<string, unknown>;
}): Promise<KnowledgeBase> {
  const response = await http.post<KnowledgeBase>('/api/knowledge-bases', input);
  return response.data;
}

export async function listKnowledgeBases(tenantId: string): Promise<KnowledgeBase[]> {
  const response = await http.get<KnowledgeBase[]>('/api/knowledge-bases', {
    params: { tenantId }
  });
  return response.data;
}

export async function importKnowledgeDocument(
  knowledgeBaseId: string,
  input: {
    tenantId: string;
    title: string;
    sourceType: DocumentSourceType;
    sourceUri?: string;
    content: string;
    chunkSize?: number;
    overlap?: number;
    chunkingStrategy?: string;
    metadata?: Record<string, unknown>;
  }
): Promise<DocumentImportResult> {
  const response = await http.post<DocumentImportResult>(`/api/knowledge-bases/${knowledgeBaseId}/documents/import`, {
    ...input,
    chunkingStrategy: input.chunkingStrategy === 'fixed' ? undefined : input.chunkingStrategy
  });
  return response.data;
}

export async function uploadKnowledgeDocument(
  knowledgeBaseId: string,
  input: {
    tenantId: string;
    title: string;
    file: File;
    chunkSize?: number;
    overlap?: number;
    chunkingStrategy?: string;
    metadataJson?: string;
    autoEmbed?: boolean;
  }
): Promise<DocumentIngestionResult> {
  const formData = new FormData();
  formData.append('tenantId', input.tenantId);
  formData.append('title', input.title);
  formData.append('file', input.file);
  if (input.chunkSize !== undefined) {
    formData.append('chunkSize', String(input.chunkSize));
  }
  if (input.overlap !== undefined) {
    formData.append('overlap', String(input.overlap));
  }
  if (input.chunkingStrategy) {
    formData.append('chunkingStrategy', input.chunkingStrategy);
  }
  if (input.metadataJson?.trim()) {
    formData.append('metadataJson', input.metadataJson);
  }
  formData.append('autoEmbed', String(input.autoEmbed ?? true));

  const response = await http.post<DocumentIngestionResult>(
    `/api/knowledge-bases/${knowledgeBaseId}/documents/uploads`,
    formData
  );
  return response.data;
}

export async function reuploadKnowledgeDocument(
  knowledgeBaseId: string,
  documentId: string,
  input: {
    tenantId: string;
    file: File;
    chunkSize?: number;
    overlap?: number;
    chunkingStrategy?: string;
    metadataJson?: string;
    autoEmbed?: boolean;
  }
): Promise<DocumentIngestionResult> {
  const formData = new FormData();
  formData.append('tenantId', input.tenantId);
  formData.append('file', input.file);
  if (input.chunkSize !== undefined) formData.append('chunkSize', String(input.chunkSize));
  if (input.overlap !== undefined) formData.append('overlap', String(input.overlap));
  if (input.chunkingStrategy) formData.append('chunkingStrategy', input.chunkingStrategy);
  if (input.metadataJson?.trim()) formData.append('metadataJson', input.metadataJson);
  formData.append('autoEmbed', String(input.autoEmbed ?? true));

  const response = await http.post<DocumentIngestionResult>(
    `/api/knowledge-bases/${knowledgeBaseId}/documents/${documentId}/reupload`,
    formData
  );
  return response.data;
}

export async function listKnowledgeDocuments(knowledgeBaseId: string): Promise<KnowledgeDocument[]> {
  const response = await http.get<KnowledgeDocument[]>(`/api/knowledge-bases/${knowledgeBaseId}/documents`);
  return response.data;
}

export async function listDocumentIngestions(knowledgeBaseId: string): Promise<DocumentIngestion[]> {
  const response = await http.get<DocumentIngestion[]>(`/api/knowledge-bases/${knowledgeBaseId}/ingestions`);
  return response.data;
}

export async function getDocumentIngestion(ingestionId: string): Promise<DocumentIngestion> {
  const response = await http.get<DocumentIngestion>(`/api/knowledge-bases/ingestions/${ingestionId}`);
  return response.data;
}

export async function listDocumentChunks(documentId: string): Promise<DocumentChunk[]> {
  const response = await http.get<DocumentChunk[]>(`/api/knowledge-bases/documents/${documentId}/chunks`);
  return response.data;
}

export async function embedDocument(documentId: string): Promise<EmbeddingJobResult> {
  const response = await http.post<EmbeddingJobResult>(`/api/knowledge-bases/documents/${documentId}/embeddings`);
  return response.data;
}

export async function deleteKnowledgeBase(knowledgeBaseId: string): Promise<void> {
  await http.delete(`/api/knowledge-bases/${knowledgeBaseId}`);
}

export async function deleteKnowledgeDocument(
  knowledgeBaseId: string,
  documentId: string
): Promise<void> {
  await http.delete(`/api/knowledge-bases/${knowledgeBaseId}/documents/${documentId}`);
}

export async function deleteDocumentIngestion(ingestionId: string): Promise<void> {
  await http.delete(`/api/knowledge-bases/ingestions/${ingestionId}`);
}

export async function getDocumentChunk(chunkId: string): Promise<DocumentChunk> {
  const response = await http.get<DocumentChunk>(`/api/knowledge-bases/chunks/${chunkId}`);
  return response.data;
}

export async function deleteDocumentChunk(chunkId: string): Promise<void> {
  await http.delete(`/api/knowledge-bases/chunks/${chunkId}`);
}

export async function searchKnowledgeBase(
  knowledgeBaseId: string,
  tenantId: string,
  query: string,
  topK: number
): Promise<KnowledgeSearchResult[]> {
  const response = await http.get<KnowledgeSearchResult[]>(`/api/knowledge-bases/${knowledgeBaseId}/search`, {
    params: { tenantId, query, topK }
  });
  return response.data;
}

export async function searchKnowledgeBaseWithTrace(
  knowledgeBaseId: string,
  tenantId: string,
  query: string,
  topK: number
): Promise<KnowledgeSearchResponse> {
  const response = await http.get<KnowledgeSearchResponse>(`/api/knowledge-bases/${knowledgeBaseId}/search-with-trace`, {
    params: { tenantId, query, topK }
  });
  return response.data;
}

export async function evaluateKnowledgeBase(
  knowledgeBaseId: string,
  tenantId: string,
  topK: number,
  cases: RagEvalCase[]
): Promise<RagEvalReport> {
  const response = await http.post<RagEvalReport>(`/api/knowledge-bases/${knowledgeBaseId}/eval`, {
    tenantId,
    topK,
    cases
  });
  return response.data;
}

// ─── Eval API ────────────────────────────────────────────────────────────

export async function getEvalDatasets(tenantId: string): Promise<EvalDataset[]> {
  const response = await http.get<EvalDataset[]>('/api/eval/datasets', { params: { tenantId } });
  return response.data;
}

export async function createEvalDataset(input: { name: string; description?: string; tenantId: string }): Promise<EvalDataset> {
  const response = await http.post<EvalDataset>('/api/eval/datasets', input);
  return response.data;
}

export async function getEvalDataset(id: string): Promise<EvalDataset> {
  const response = await http.get<EvalDataset>(`/api/eval/datasets/${id}`);
  return response.data;
}

export async function updateEvalDataset(id: string, input: { name?: string; description?: string }): Promise<EvalDataset> {
  const response = await http.put<EvalDataset>(`/api/eval/datasets/${id}`, input);
  return response.data;
}

export async function deleteEvalDataset(id: string): Promise<void> {
  await http.delete(`/api/eval/datasets/${id}`);
}

export async function getEvalCases(datasetId: string): Promise<EvalCase[]> {
  const response = await http.get<EvalCase[]>(`/api/eval/datasets/${datasetId}/cases`);
  return response.data;
}

export async function createEvalCase(datasetId: string, input: { question: string; expectedDocumentId?: string; expectedChunkIndex?: number; goldenAnswer?: string }): Promise<EvalCase> {
  const response = await http.post<EvalCase>(`/api/eval/datasets/${datasetId}/cases`, input);
  return response.data;
}

export async function updateEvalCase(datasetId: string, caseId: string, input: { question?: string; expectedDocumentId?: string; expectedChunkIndex?: number; goldenAnswer?: string }): Promise<EvalCase> {
  const response = await http.put<EvalCase>(`/api/eval/datasets/${datasetId}/cases/${caseId}`, input);
  return response.data;
}

export async function deleteEvalCase(datasetId: string, caseId: string): Promise<void> {
  await http.delete(`/api/eval/datasets/${datasetId}/cases/${caseId}`);
}

export async function bulkImportEvalCases(datasetId: string, items: Array<{ question: string; expectedDocumentId?: string; expectedChunkIndex?: number; goldenAnswer?: string }>): Promise<EvalCase[]> {
  const response = await http.post<EvalCase[]>(`/api/eval/datasets/${datasetId}/cases/bulk`, items);
  return response.data;
}

export async function generateEvalCases(datasetId: string, input: { knowledgeBaseId: string; documentIds: string[]; countPerDocument: number; generateAnswers: boolean }): Promise<{ generatedCount: number }> {
  const response = await http.post(`/api/eval/datasets/${datasetId}/generate`, input);
  return response.data;
}

export async function startEvalRun(datasetId: string, input: { name?: string; tenantId: string; knowledgeBaseIds: string[]; topK: number; evalMode: EvalMode }): Promise<EvalRun> {
  const response = await http.post<EvalRun>(`/api/eval/datasets/${datasetId}/runs`, input);
  return response.data;
}

export async function listEvalRuns(tenantId: string, params?: { datasetId?: string; status?: string; page?: number; size?: string; from?: string; to?: string }): Promise<{ items: EvalRun[]; total: number }> {
  const response = await http.get('/api/eval/runs', { params: { tenantId, ...params } });
  return response.data;
}

export async function getEvalRun(runId: string): Promise<EvalRun> {
  const response = await http.get<EvalRun>(`/api/eval/runs/${runId}`);
  return response.data;
}

export async function getEvalRunResults(runId: string): Promise<EvalCaseResult[]> {
  const response = await http.get<EvalCaseResult[]>(`/api/eval/runs/${runId}/results`);
  return response.data;
}

export async function cancelEvalRun(runId: string): Promise<void> {
  await http.post(`/api/eval/runs/${runId}/cancel`);
}

export async function deleteEvalRun(runId: string): Promise<void> {
  await http.delete(`/api/eval/runs/${runId}`);
}

export async function compareEvalRuns(runIds: string[]): Promise<Array<Record<string, unknown>>> {
  const response = await http.post<Array<Record<string, unknown>>>('/api/eval/runs/compare', runIds);
  return response.data;
}

// ─── Model Provider API ────────────────────────────────────────────────

export async function getModelProviders(tenantId: string): Promise<ModelProvider[]> {
  const response = await http.get<ModelProvider[]>('/api/model-providers', { params: { tenantId } });
  return response.data;
}

export async function createModelProvider(input: {
  tenantId: string; name: string; capability: string; providerType: string; baseUrl: string;
  apiKey?: string; modelName: string; timeoutMs: number; temperature: number;
  maxTokens: number; isDefault: boolean;
}): Promise<ModelProvider> {
  const response = await http.post<ModelProvider>('/api/model-providers', input);
  return response.data;
}

export async function updateModelProvider(id: string, input: {
  name?: string; capability?: string; baseUrl?: string; apiKey?: string; modelName?: string;
  timeoutMs?: number; temperature?: number; maxTokens?: number; isDefault?: boolean;
}): Promise<ModelProvider> {
  const response = await http.put<ModelProvider>(`/api/model-providers/${id}`, input);
  return response.data;
}

export async function deleteModelProvider(id: string): Promise<void> {
  await http.delete(`/api/model-providers/${id}`);
}

export async function testModelProvider(id: string): Promise<{ success: boolean; response?: string; error?: string }> {
  const response = await http.post(`/api/model-providers/${id}/test`);
  return response.data;
}

export async function listOllamaModels(baseUrl: string): Promise<Array<{ name: string; size: number }>> {
  const response = await http.get('/api/model-providers/ollama-models', { params: { baseUrl } });
  return response.data;
}
