import axios from 'axios';
import type {
  AgentRun,
  AgentRunSummary,
  ApprovalRequestResponse,
  AuditLog,
  CreateConversationResponse,
  DocumentChunk,
  DocumentIngestion,
  DocumentIngestionResult,
  DocumentImportResult,
  DocumentSourceType,
  EmbeddingJobResult,
  ExecuteToolRequest,
  HealthResponse,
  KnowledgeBase,
  KnowledgeDocument,
  KnowledgeSearchResponse,
  KnowledgeSearchResult,
  RagEvalCase,
  RagEvalReport,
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
}): Promise<CreateConversationResponse> {
  const response = await http.post<CreateConversationResponse>('/api/conversations', input);
  return response.data;
}

export async function sendMessage(conversationId: string, content: string): Promise<SendMessageResponse> {
  const response = await http.post<SendMessageResponse>(`/api/conversations/${conversationId}/messages`, {
    content
  });
  return response.data;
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
    metadata?: Record<string, unknown>;
  }
): Promise<DocumentImportResult> {
  const response = await http.post<DocumentImportResult>(`/api/knowledge-bases/${knowledgeBaseId}/documents/import`, input);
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
    metadataJson?: string;
    autoEmbed?: boolean;
  }
): Promise<DocumentIngestionResult> {
  const formData = new FormData();
  formData.append('tenantId', input.tenantId);
  formData.append('file', input.file);
  if (input.chunkSize !== undefined) formData.append('chunkSize', String(input.chunkSize));
  if (input.overlap !== undefined) formData.append('overlap', String(input.overlap));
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
