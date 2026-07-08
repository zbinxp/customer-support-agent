export type HealthResponse = {
  status: string;
  components?: Record<string, unknown>;
};

export type MessageRole = 'USER' | 'ASSISTANT' | 'SYSTEM' | 'TOOL';

export type Message = {
  id: string;
  conversationId: string;
  role: MessageRole;
  content: string;
  metadata: Record<string, unknown>;
  createdAt: string;
};

export type ModelUsage = {
  provider: string;
  model: string;
  inputTokens: number;
  outputTokens: number;
  latencyMs: number;
  totalTokens?: number;
};

export type RunEvent = {
  id: string;
  runId: string;
  type: string;
  message: string;
  payload: Record<string, unknown>;
  createdAt: string;
};

export type ToolCall = {
  id: string;
  runId: string;
  toolName: string;
  riskLevel: string;
  status: string;
  input: Record<string, unknown>;
  output: Record<string, unknown>;
  errorMessage?: string;
  requestedAt: string;
  approvedAt?: string;
  completedAt?: string;
};

export type ToolDefinition = {
  name: string;
  description: string;
  inputType: string;
  riskLevel: string;
  requiredPermissions: string[];
};

export type ToolExecutionResult = {
  toolName: string;
  riskLevel: string;
  output: unknown;
  durationMs: number;
};

export type ApprovalRequestResponse = {
  runId: string;
  status: string;
};

export type ExecuteToolRequest = {
  runId?: string;
  tenantId: string;
  userId: string;
  permissions: string[];
  input: Record<string, unknown>;
};

export type AuditLog = {
  id: string;
  runId: string;
  userId: string;
  action: string;
  resourceType: string;
  resourceId: string;
  status: string;
  details: Record<string, unknown>;
  createdAt: string;
};

export type KnowledgeBase = {
  id: string;
  tenantId: string;
  name: string;
  description?: string;
  metadata: Record<string, unknown>;
  createdAt: string;
  updatedAt?: string;
};

export type DocumentSourceType = 'TEXT' | 'MARKDOWN' | 'PDF' | 'WORD' | 'HTML' | 'DATABASE_RECORD';

export type KnowledgeDocument = {
  id: string;
  knowledgeBaseId: string;
  tenantId: string;
  title: string;
  sourceType: DocumentSourceType;
  sourceUri?: string;
  status: string;
  metadata: Record<string, unknown>;
  createdAt: string;
  updatedAt?: string;
};

export type DocumentChunk = {
  id: string;
  knowledgeBaseId: string;
  documentId: string;
  chunkIndex: number;
  sectionTitle?: string;
  content: string;
  tokenCount: number;
  embeddingStatus: string;
  embeddingModel?: string;
  embeddingLatencyMs?: number;
  metadata: Record<string, unknown>;
  createdAt: string;
};

export type DocumentImportResult = {
  document: KnowledgeDocument;
  chunks: DocumentChunk[];
};

export type DocumentIngestion = {
  id: string;
  tenantId: string;
  knowledgeBaseId: string;
  documentId?: string;
  originalFileName: string;
  contentType?: string;
  fileSize: number;
  sha256: string;
  storagePath: string;
  sourceType: DocumentSourceType;
  status: string;
  currentStage: string;
  errorMessage?: string;
  errorStage?: string;
  chunkCount: number;
  embeddedChunkCount: number;
  metadata: Record<string, unknown>;
  createdAt: string;
  updatedAt: string;
  completedAt?: string;
};

export type DocumentIngestionResult = {
  ingestion: DocumentIngestion;
  document?: KnowledgeDocument;
  chunks: DocumentChunk[];
};

export type EmbeddingJobResult = {
  documentId: string;
  embeddedChunks: number;
  embeddingModel?: string;
  totalLatencyMs: number;
};

export type KnowledgeSearchResult = {
  chunk: DocumentChunk;
  score: number;
  retrievalScore?: number;
  rerankScore?: number;
  reason?: string;
};

export type KnowledgeSearchTraceItem = {
  documentId: string;
  chunkIndex: number;
  retrievalScore: number;
  vectorScore?: number;
  keywordOverlap?: number;
  titleBoost?: number;
  metadataBoost?: number;
  rerankScore?: number;
  finalScore?: number;
};

export type KnowledgeSearchTrace = {
  originalQuery: string;
  rewrittenQuery: string;
  rewrittenQueries: string[];
  rewriteStrategy: string;
  rewriteReason: string;
  expandedTerms: Record<string, string[]>;
  intents: string[];
  matchedRules: string[];
  modelAttempted: boolean;
  recallBeforeRerank: KnowledgeSearchTraceItem[];
  reranked: KnowledgeSearchTraceItem[];
};

export type KnowledgeSearchResponse = {
  results: KnowledgeSearchResult[];
  trace: KnowledgeSearchTrace;
};

export type RagEvalCase = {
  question: string;
  expectedDocumentId: string;
  expectedChunkIndex?: number;
};

export type RagEvalCaseResult = {
  question: string;
  expectedDocumentId: string;
  expectedChunkIndex?: number;
  top1Hit: boolean;
  topKHit: boolean;
  retrieved: KnowledgeSearchResult[];
  trace: KnowledgeSearchTrace;
};

export type RagEvalReport = {
  knowledgeBaseId: string;
  tenantId: string;
  topK: number;
  totalCases: number;
  top1Hits: number;
  topKHits: number;
  top1HitRate: number;
  topKHitRate: number;
  results: RagEvalCaseResult[];
  failures: RagEvalCaseResult[];
};

export type RunReport = {
  runId: string;
  status: string;
  workflow: string;
  durationMs: number;
  tokenUsage: {
    provider: string;
    model: string;
    inputTokens: number;
    outputTokens: number;
    totalTokens: number;
    latencyMs: number;
  };
  steps: Array<{
    name: string;
    status: string;
    latencyMs: number;
    input: Record<string, unknown>;
    output: Record<string, unknown>;
  }>;
  tools: Array<{
    toolName: string;
    status: string;
    riskLevel: string;
    durationMs: number;
    errorMessage: string;
  }>;
  failure?: {
    type: string;
    message: string;
    recoverable: boolean;
  };
};

export type AgentRunSummary = {
  id: string;
  conversationId?: string;
  userId?: string;
  userInput?: string;
  status: string;
  finalAnswer: string;
  usage: ModelUsage;
  createdAt: string;
  completedAt?: string;
};

export type AgentRun = AgentRunSummary & {
  conversationId: string;
  userId: string;
  userInput: string;
  toolCalls: ToolCall[];
  events: RunEvent[];
  report: RunReport;
};

export type CreateConversationResponse = {
  id: string;
  tenantId: string;
  userId: string;
  title: string;
  createdAt: string;
};

export type ConversationSummary = {
  id: string;
  tenantId: string;
  userId: string;
  title: string;
  messageCount: number;
  lastPreview: string;
  createdAt: string;
  updatedAt: string;
};

export type Conversation = {
  id: string;
  tenantId: string;
  userId: string;
  title: string;
  messages: Message[];
  modelProviderId: string | null;
  createdAt: string;
  updatedAt: string;
};

export type SendMessageResponse = {
  conversationId: string;
  userMessage: Message;
  assistantMessage: Message;
  agentRun: AgentRunSummary;
};

export type RagCitation = {
  documentId: string;
  chunkIndex: number;
  sectionTitle: string | null;
  score: number;
  contentPreview: string;
};

export type RagMessageResponse = {
  conversationId: string;
  userMessage: Message;
  assistantMessage: Message;
  agentRun: AgentRunSummary;
  citations: RagCitation[];
};

// ─── Model Provider types ────────────────────────────────────────────────

export type ModelProvider = {
  id: string;
  name: string;
  capability: string;
  providerType: string;
  baseUrl: string;
  apiKey?: string;
  modelName: string;
  timeoutMs: number;
  temperature: number;
  maxTokens: number;
  isDefault: boolean;
  tenantId: string;
  createdAt: string;
  updatedAt: string;
};

// ─── Evaluation types ────────────────────────────────────────────────────

export type EvalDataset = {
  id: string;
  name: string;
  description?: string;
  tenantId: string;
  createdAt: string;
  updatedAt: string;
};

export type EvalCase = {
  id: string;
  datasetId: string;
  question: string;
  expectedDocumentId?: string;
  expectedChunkIndex?: number;
  goldenAnswer?: string;
  createdAt: string;
  updatedAt: string;
};

export type EvalRunStatus = 'PENDING' | 'RUNNING' | 'COMPLETED' | 'FAILED' | 'CANCELLED';
export type EvalMode = 'RETRIEVAL_ONLY' | 'GENERATION_ONLY' | 'RETRIEVAL_PLUS_GENERATION';

export type EvalRun = {
  id: string;
  datasetId: string;
  tenantId: string;
  name?: string;
  knowledgeBaseIds: string[];
  status: EvalRunStatus;
  config: Record<string, unknown>;
  metrics: Record<string, unknown>;
  totalCases: number;
  passedCases: number;
  failedCases: number;
  durationMs: number;
  createdAt: string;
  completedAt?: string;
};

export type EvalCaseResult = {
  id: string;
  runId: string;
  caseId: string;
  question: string;
  goldenAnswer?: string;
  retrievedChunks: Array<Record<string, unknown>>;
  top1Hit: boolean;
  topKHit: boolean;
  mrr: number;
  ndcg: number;
  recallAtK: number;
  generatedAnswer?: string;
  faithfulnessScore?: number;
  answerRelevanceScore?: number;
  judgeReasoning?: string;
  errorMessage?: string;
  latencyMs: number;
  createdAt: string;
};
