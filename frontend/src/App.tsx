import { useEffect, useMemo, useState } from 'react';
import { NavLink, Route, Routes } from 'react-router-dom';
import { useMutation, useQuery } from '@tanstack/react-query';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import {
  Activity,
  AlertTriangle,
  BarChart3,
  BookOpen,
  Bot,
  Box,
  CheckCircle2,
  CircleDot,
  Clock3,
  Database,
  FileText,
  Gauge,
  LayoutDashboard,
  MessageSquare,
  Play,
  RefreshCcw,
  Search,
  Send,
  ShieldCheck,
  TerminalSquare,
  Trash2,
  Upload,
  Wrench
} from 'lucide-react';
import {
  approveAgentRun,
  createKnowledgeBase,
  createConversation,
  deleteConversation,
  deleteDocumentChunk,
  deleteDocumentIngestion,
  deleteKnowledgeBase,
  deleteKnowledgeDocument,
  executeTool,
  getAgentRun,
  getConversation,
  getHealth,
  getModelProviders,
  listDocumentChunks,
  listDocumentIngestions,
  listAuditLogs,
  listConversations,
  listKnowledgeBases,
  listKnowledgeDocuments,
  listRecentAgentRuns,
  searchKnowledgeBaseWithTrace,
  listTools,
  requestToolApproval,
  sendMessage,
  sendRagMessage,
  uploadKnowledgeDocument,
  reuploadKnowledgeDocument
} from './api';
import EvalPage from './eval/EvalPage';
import ModelProvidersPage from './models/ModelProvidersPage';
import { useRunEvents } from './useRunEvents';
import ConversationHistory from './ConversationHistory';
import type {
  AgentRun,
  AgentRunSummary,
  AuditLog,
  Conversation as ConversationType,
  ConversationSummary,
  DocumentChunk,
  DocumentIngestion,
  KnowledgeBase,
  KnowledgeDocument,
  KnowledgeSearchResponse,
  Message,
  RagCitation,
  RagMessageResponse,
  RunEvent,
  SendMessageResponse,
  ToolDefinition,
  ToolExecutionResult
} from './types';
import styles from './styles.module.css';

const defaultTenantId = 'tenant-a';
const defaultUserId = 'user-1';

function App() {
  const [latestApprovalRunId, setLatestApprovalRunId] = useState<string>();

  return (
    <div className={styles.appShell}>
      <Sidebar />
      <main className="mainArea">
        <TopBar />
        <Routes>
          <Route path="/" element={<DashboardPage />} />
          <Route path="/run" element={<ConsolePage />} />
          <Route path="/tools" element={<ToolsPage onApprovalCreated={setLatestApprovalRunId} />} />
          <Route path="/approvals" element={<ApprovalsPage initialRunId={latestApprovalRunId} />} />
          <Route path="/knowledge-base" element={<KnowledgeBasePage />} />
          <Route path="/eval" element={<EvalPage />} />
          <Route path="/models" element={<ModelProvidersPage />} />
          <Route path="/audit" element={<AuditPage initialRunId={latestApprovalRunId} />} />
          <Route path="*" element={<DashboardPage />} />
        </Routes>
      </main>
    </div>
  );
}

function Sidebar() {
  return (
    <aside className="sidebar">
      <div className="brandBlock">
        <div className="brandIcon">
          <Bot size={22} />
        </div>
        <div>
          <div className="brandTitle">Agent Demo</div>
          <div className="brandSub">Console</div>
        </div>
      </div>
      <nav className="navList">
        <NavLink to="/" className="navItem">
          <LayoutDashboard size={18} />
          Dashboard
        </NavLink>
        <NavLink to="/run" className="navItem">
          <TerminalSquare size={18} />
          Run Console
        </NavLink>
        <NavLink to="/tools" className="navItem">
          <Wrench size={18} />
          Tools
        </NavLink>
        <NavLink to="/approvals" className="navItem">
          <ShieldCheck size={18} />
          Approvals
        </NavLink>
        <NavLink to="/knowledge-base" className="navItem">
          <Database size={18} />
          Knowledge Base
        </NavLink>
        <NavLink to="/eval" className="navItem">
          <BarChart3 size={18} />
          Eval
        </NavLink>
        <NavLink to="/models" className="navItem">
          <Box size={18} />
          Models
        </NavLink>
        <NavLink to="/audit" className="navItem">
          <FileText size={18} />
          Audit Logs
        </NavLink>
      </nav>
    </aside>
  );
}

function TopBar() {
  const healthQuery = useQuery({
    queryKey: ['health'],
    queryFn: getHealth,
    refetchInterval: 15_000
  });

  const healthStatus = healthQuery.data?.status ?? (healthQuery.isLoading ? 'CHECKING' : 'DOWN');
  const isUp = healthStatus === 'UP';

  return (
    <header className="topBar">
      <div>
        <h1>Agent Demo Console</h1>
        <p>Demonstrate workflow runs, tools, approval, audit, and knowledge-base ingestion.</p>
      </div>
      <div className="topActions">
        <div className={`healthPill ${isUp ? 'ok' : 'bad'}`}>
          <span className="pulse" />
          Spring Boot {healthStatus}
        </div>
        <button className="iconButton" onClick={() => healthQuery.refetch()} title="Refresh environment status">
          <RefreshCcw size={17} />
        </button>
      </div>
    </header>
  );
}

function DashboardPage() {
  const [tenantId, setTenantId] = useState(defaultTenantId);
  const healthQuery = useQuery({ queryKey: ['dashboard-health'], queryFn: getHealth, refetchInterval: 15_000 });
  const runsQuery = useQuery({ queryKey: ['recent-agent-runs'], queryFn: () => listRecentAgentRuns(5) });
  const auditQuery = useQuery({ queryKey: ['dashboard-audit-logs'], queryFn: () => listAuditLogs() });
  const documentsQuery = useQuery({
    queryKey: ['dashboard-documents', tenantId],
    queryFn: async () => {
      const knowledgeBases = await listKnowledgeBases(tenantId);
      const documentsByBase = await Promise.all(
        knowledgeBases.map(async (knowledgeBase) => {
          const documents = await listKnowledgeDocuments(knowledgeBase.id);
          return documents.map((document) => ({ ...document, knowledgeBaseName: knowledgeBase.name }));
        })
      );
      return documentsByBase
        .flat()
        .sort((left, right) => new Date(right.createdAt).getTime() - new Date(left.createdAt).getTime())
        .slice(0, 5);
    }
  });

  const recentAudits = (auditQuery.data ?? []).slice(0, 5);
  const recentRuns = runsQuery.data ?? [];
  const recentDocuments = documentsQuery.data ?? [];

  return (
    <div className="pageWorkspace">
      <section className="pageIntro">
        <div>
          <h2>Demo Dashboard</h2>
          <p>One screen that ties backend health, workflow runs, audit evidence, and imported knowledge together.</p>
        </div>
        <LayoutDashboard size={22} />
      </section>

      <section className="dashboardGrid">
        <div className="dashboardCard">
          <div className="panelHeader compact">
            <div>
              <h2>Backend Health</h2>
              <p>Actuator health and metrics entry points.</p>
            </div>
            <StatusBadge status={healthQuery.data?.status ?? 'CHECKING'} />
          </div>
          <div className="metricsGrid">
            <div className="metricTile">
              <div className="metricIcon">
                <Activity size={18} />
              </div>
              <span>Health</span>
              <strong>{healthQuery.data?.status ?? 'CHECKING'}</strong>
            </div>
            <a className="metricLink" href="/actuator/metrics" target="_blank" rel="noreferrer">
              <Gauge size={18} />
              Custom metrics
            </a>
          </div>
        </div>

        <div className="dashboardCard">
          <div className="panelHeader compact">
            <div>
              <h2>Demo Tenant</h2>
              <p>Used by recent document and knowledge-base views.</p>
            </div>
          </div>
          <label>
            Tenant
            <input value={tenantId} onChange={(event) => setTenantId(event.target.value)} />
          </label>
        </div>
      </section>

      <section className="dashboardLists">
        <RecentRunsList runs={recentRuns} loading={runsQuery.isLoading} />
        <RecentAuditList logs={recentAudits} loading={auditQuery.isLoading} />
        <RecentDocumentsList documents={recentDocuments} loading={documentsQuery.isLoading} />
      </section>
    </div>
  );
}

function RecentRunsList({ runs, loading }: { runs: AgentRunSummary[]; loading: boolean }) {
  return (
    <div className="dashboardCard">
      <div className="panelHeader compact">
        <div>
          <h2>Recent AgentRun</h2>
          <p>Loaded from GET /api/agent-runs.</p>
        </div>
        <Activity size={20} />
      </div>
      {loading ? (
        <div className="emptyState">Loading runs...</div>
      ) : runs.length === 0 ? (
        <div className="emptyState">No AgentRun yet.</div>
      ) : (
        <div className="compactList">
          {runs.map((run) => (
            <div className="compactRow" key={run.id}>
              <StatusBadge status={run.status} />
              <div>
                <strong>{run.userInput || run.finalAnswer || shortId(run.id)}</strong>
                <span>
                  {run.userId || 'unknown user'} | {formatTime(run.createdAt)}
                </span>
              </div>
              <code>{shortId(run.id)}</code>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

function RecentAuditList({ logs, loading }: { logs: AuditLog[]; loading: boolean }) {
  return (
    <div className="dashboardCard">
      <div className="panelHeader compact">
        <div>
          <h2>Recent AuditLog</h2>
          <p>Backend-controlled tool and permission evidence.</p>
        </div>
        <FileText size={20} />
      </div>
      {loading ? (
        <div className="emptyState">Loading audit logs...</div>
      ) : logs.length === 0 ? (
        <div className="emptyState">No audit logs yet.</div>
      ) : (
        <div className="compactList">
          {logs.map((log) => (
            <div className="compactRow" key={log.id}>
              <StatusBadge status={log.status} />
              <div>
                <strong>{stringValue(objectMap(log.details).toolName) || log.resourceType}</strong>
                <span>
                  {log.userId} | {formatTime(log.createdAt)}
                </span>
              </div>
              <code>{shortId(log.runId)}</code>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

function RecentDocumentsList({
  documents,
  loading
}: {
  documents: Array<KnowledgeDocument & { knowledgeBaseName?: string }>;
  loading: boolean;
}) {
  return (
    <div className="dashboardCard">
      <div className="panelHeader compact">
        <div>
          <h2>Recent Documents</h2>
          <p>Latest imports across tenant knowledge bases.</p>
        </div>
        <BookOpen size={20} />
      </div>
      {loading ? (
        <div className="emptyState">Loading documents...</div>
      ) : documents.length === 0 ? (
        <div className="emptyState">No imported documents yet.</div>
      ) : (
        <div className="compactList">
          {documents.map((document) => (
            <div className="compactRow" key={document.id}>
              <StatusBadge status={document.status} />
              <div>
                <strong>{document.title}</strong>
                <span>
                  {document.knowledgeBaseName || 'KnowledgeBase'} | {document.sourceType}
                </span>
              </div>
              <code>{shortId(document.id)}</code>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

function ConsolePage() {
  const [activeDetailTab, setActiveDetailTab] = useState<'run' | 'timeline'>('run');
  const [tenantId, setTenantId] = useState(defaultTenantId);
  const [userId, setUserId] = useState(defaultUserId);
  const [message, setMessage] = useState('');
  const [messages, setMessages] = useState<Message[]>([]);
  const [activeRunId, setActiveRunId] = useState<string>();
  const [modelProviderId, setModelProviderId] = useState('');
  const [selectedKnowledgeBaseId, setSelectedKnowledgeBaseId] = useState('');
  const [activeConversationId, setActiveConversationId] = useState<string | null>(null);
  const [currentConversation, setCurrentConversation] = useState<ConversationType | null>(null);

  const providersQuery = useQuery({
    queryKey: ['model-providers', tenantId],
    queryFn: () => getModelProviders(tenantId ?? 'default-tenant'),
  });

  const knowledgeBasesQuery = useQuery({
    queryKey: ['console-knowledge-bases', tenantId],
    queryFn: () => listKnowledgeBases(tenantId),
  });

  const conversationsQuery = useQuery({
    queryKey: ['conversations', tenantId],
    queryFn: () => listConversations(tenantId),
  });

  const conversationQuery = useQuery({
    queryKey: ['conversation', activeConversationId],
    queryFn: () => getConversation(activeConversationId!),
    enabled: Boolean(activeConversationId),
  });

  // Sync conversation data when full conversation loads
  useEffect(() => {
    if (conversationQuery.data) {
      setCurrentConversation(conversationQuery.data);
      setMessages(conversationQuery.data.messages);
    }
  }, [conversationQuery.data]);

  // Auto-select first conversation on load
  useEffect(() => {
    if (conversationsQuery.data && conversationsQuery.data.length > 0 && !activeConversationId) {
      setActiveConversationId(conversationsQuery.data[0].id);
    }
  }, [conversationsQuery.data, activeConversationId]);

  const createConversationMutation = useMutation({
    mutationFn: () => createConversation({ tenantId, userId, title: '新对话', modelProviderId: modelProviderId || undefined }),
    onSuccess: (conversation) => {
      setActiveConversationId(conversation.id);
      setCurrentConversation(null);
      setMessages([]);
      setActiveRunId(undefined);
      conversationsQuery.refetch();
    }
  });

  const sendMessageMutation = useMutation({
    mutationFn: () => {
      if (!activeConversationId) {
        throw new Error('Create a conversation first.');
      }
      return selectedKnowledgeBaseId
        ? sendRagMessage(activeConversationId, selectedKnowledgeBaseId, message, 5, modelProviderId || undefined)
        : sendMessage(activeConversationId, message, modelProviderId || undefined);
    },
    onSuccess: (response: SendMessageResponse | RagMessageResponse) => {
      setMessages((current) => [...current, response.userMessage, response.assistantMessage]);
      setActiveRunId(response.agentRun.id);
      setActiveDetailTab('run');
      setMessage('');
      conversationsQuery.refetch();
      // Refetch full conversation to get updated title
      if (activeConversationId) conversationQuery.refetch();
    }
  });

  const deleteConversationMutation = useMutation({
    mutationFn: (id: string) => deleteConversation(id),
    onSuccess: () => {
      conversationsQuery.refetch();
      const remaining = (conversationsQuery.data ?? []).filter(c => c.id !== activeConversationId);
      if (remaining.length > 0) {
        setActiveConversationId(remaining[0].id);
      } else {
        setActiveConversationId(null);
        setCurrentConversation(null);
        setMessages([]);
      }
    }
  });

  const runQuery = useQuery({
    queryKey: ['agent-run', activeRunId],
    queryFn: () => getAgentRun(activeRunId!),
    enabled: Boolean(activeRunId),
    refetchInterval: (query) => {
      if (!activeRunId) return false;
      const data = query.state.data;
      if (data && (data.status === 'COMPLETED' || data.status === 'FAILED' || data.status === 'CANCELED')) {
        return false;
      }
      return 5_000;
    }
  });

  const activeRun = runQuery.data;
  const { events, connectionState } = useRunEvents(activeRunId);
  const displayedEvents = events.length > 0 ? events : activeRun?.events ?? [];
  const canSend = Boolean(activeConversationId) && message.trim().length > 0 && !sendMessageMutation.isPending;

  const activeConvSummary = (conversationsQuery.data ?? []).find(c => c.id === activeConversationId);
  const selectedProvider = (providersQuery.data ?? []).find(p => p.id === (currentConversation?.modelProviderId ?? ''));
  const selectedKb = (knowledgeBasesQuery.data ?? []).find(kb => kb.id === selectedKnowledgeBaseId);

  return (
    <div className={styles.consoleLayout}>
      {/* Top bar */}
      <div className={styles.consoleTopbar}>
        <span className={styles.consoleTopbarTitle}>Agent Demo Console</span>
        <div className={styles.consoleTopbarControls}>
          <label className={styles.compactLabel}>
            Tenant
            <input
              className={styles.compactInput}
              value={tenantId}
              onChange={(e) => { setTenantId(e.target.value); setActiveConversationId(null); }}
            />
          </label>
          <label className={styles.compactLabel}>
            User
            <input className={styles.compactInput} value={userId} onChange={(e) => setUserId(e.target.value)} />
          </label>
          <button
            className="primaryButton"
            onClick={() => createConversationMutation.mutate()}
            disabled={createConversationMutation.isPending}
          >
            ＋ 新建对话
          </button>
        </div>
      </div>

      {/* Main area */}
      <div className={styles.consoleBody}>
        {/* Left sidebar */}
        <ConversationHistory
          conversations={conversationsQuery.data ?? []}
          activeId={activeConversationId}
          loading={conversationsQuery.isLoading}
          onSelect={(id) => setActiveConversationId(id)}
          onDelete={(id) => deleteConversationMutation.mutate(id)}
        />

        {/* Right chat area */}
        <div className={styles.consoleChat}>
          {!activeConversationId ? (
            <div className="emptyState" style={{ flex: 1, display: 'grid', placeItems: 'center' }}>
              请创建新会话或从左侧选择历史会话
            </div>
          ) : (
            <>
              <div className={styles.chatHeader}>
                <span className={styles.chatHeaderTitle}>
                  {activeConvSummary?.title || '新对话'} · {messages.length} 条消息
                </span>
                <div className={styles.headerBadges}>
                  {selectedKb && <span className={`${styles.badge} ${styles.badgeKb}`}>📚 {selectedKb.name}</span>}
                  {selectedProvider && <span className={`${styles.badge} ${styles.badgeModel}`}>🤖 {selectedProvider.name}</span>}
                </div>
              </div>

              <div className={styles.chatMessages}>
                {messages.length === 0 ? (
                  <div className="emptyState">发送第一条消息开始对话</div>
                ) : (
                  messages.map((item) => (
                    <ChatBubble key={item.id} message={item} />
                  ))
                )}
              </div>

              <ErrorBlock error={sendMessageMutation.error} />

              <div className={styles.chatInput}>
                <textarea
                  className={styles.chatTextarea}
                  value={message}
                  onChange={(e) => setMessage(e.target.value)}
                  placeholder="输入消息...（Enter 发送，Shift+Enter 换行）"
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' && !e.shiftKey) {
                      e.preventDefault();
                      if (canSend) sendMessageMutation.mutate();
                    }
                  }}
                />
                <div className={styles.inputControls}>
                  <select
                    className={styles.inputSelect}
                    value={selectedKnowledgeBaseId}
                    onChange={(e) => setSelectedKnowledgeBaseId(e.target.value)}
                  >
                    <option value="">📖 无 KB（普通对话）</option>
                    {(knowledgeBasesQuery.data ?? []).map(kb => (
                      <option key={kb.id} value={kb.id}>📚 {kb.name}</option>
                    ))}
                  </select>
                  <select
                    className={styles.inputSelect}
                    value={modelProviderId}
                    onChange={(e) => setModelProviderId(e.target.value)}
                  >
                    <option value="">🤖 Default（系统配置）</option>
                    {(providersQuery.data ?? []).map(p => (
                      <option key={p.id} value={p.id}>{p.name} ({p.modelName})</option>
                    ))}
                  </select>
                  <div className={styles.inputSpacer} />
                  <button
                    className={styles.sendButton}
                    onClick={() => sendMessageMutation.mutate()}
                    disabled={!canSend}
                  >
                    <Send size={16} />
                    发送
                  </button>
                </div>
              </div>
            </>
          )}
        </div>

        {/* Detail panel (run / timeline) */}
        <section className={styles.consoleDetail}>
          <div className="detailTabs" role="tablist" aria-label="Run details">
            <button
              className={`tabButton ${activeDetailTab === 'run' ? 'active' : ''}`}
              onClick={() => setActiveDetailTab('run')}
              role="tab"
              aria-selected={activeDetailTab === 'run'}
            >
              <Activity size={16} />
              AgentRun
            </button>
            <button
              className={`tabButton ${activeDetailTab === 'timeline' ? 'active' : ''}`}
              onClick={() => setActiveDetailTab('timeline')}
              role="tab"
              aria-selected={activeDetailTab === 'timeline'}
            >
              <Clock3 size={16} />
              SSE Timeline
            </button>
          </div>

          {activeDetailTab === 'run' ? (
            <div className="runPanel">
              <RunSummary run={activeRun} loading={runQuery.isLoading || sendMessageMutation.isPending} />
              <ToolSummary run={activeRun} />
            </div>
          ) : (
            <section className="timelinePanel">
              <div className="panelHeader">
                <div>
                  <h2>SSE Timeline</h2>
                  <p>Replay from /api/agent-runs/{'{runId}'}/events.</p>
                </div>
                <div className={`connectionState ${connectionState}`}>{connectionState}</div>
              </div>
              <EventTimeline events={displayedEvents} />
            </section>
          )}
        </section>
      </div>
    </div>
  );
}

function ToolsPage({ onApprovalCreated }: { onApprovalCreated: (runId: string) => void }) {
  const toolsQuery = useQuery({ queryKey: ['tools'], queryFn: listTools });
  const tools = toolsQuery.data ?? [];
  const [selectedToolName, setSelectedToolName] = useState('search_order');
  const selectedTool = tools.find((tool) => tool.name === selectedToolName) ?? tools[0];
  const [tenantId, setTenantId] = useState(defaultTenantId);
  const [userId, setUserId] = useState(defaultUserId);
  const [permissionsText, setPermissionsText] = useState('order:read');
  const [inputText, setInputText] = useState(prettyJson({ orderId: '10000' }));
  const [executionResult, setExecutionResult] = useState<ToolExecutionResult>();
  const [directWriteError, setDirectWriteError] = useState<string>();
  const [approvalRunId, setApprovalRunId] = useState<string>();

  const approvalRunQuery = useQuery({
    queryKey: ['approval-run', approvalRunId],
    queryFn: () => getAgentRun(approvalRunId!),
    enabled: Boolean(approvalRunId)
  });

  const executeMutation = useMutation({
    mutationFn: () =>
      executeTool(selectedTool.name, {
        tenantId,
        userId,
        permissions: splitPermissions(permissionsText),
        input: parseJsonObject(inputText)
      }),
    onSuccess: (result) => {
      setExecutionResult(result);
      setDirectWriteError(undefined);
    },
    onError: (error) => {
      setExecutionResult(undefined);
      setDirectWriteError(errorMessage(error));
    }
  });

  const approvalMutation = useMutation({
    mutationFn: () =>
      requestToolApproval(selectedTool.name, {
        tenantId,
        userId,
        permissions: splitPermissions(permissionsText),
        input: parseJsonObject(inputText)
      }),
    onSuccess: (approval) => {
      setApprovalRunId(approval.runId);
      onApprovalCreated(approval.runId);
      setDirectWriteError(undefined);
    }
  });

  const permissionDeniedMutation = useMutation({
    mutationFn: () =>
      executeTool(selectedTool.name, {
        tenantId,
        userId,
        permissions: [],
        input: parseJsonObject(inputText)
      }),
    onSuccess: (result) => {
      setExecutionResult(result);
      setDirectWriteError(undefined);
    },
    onError: (error) => {
      setExecutionResult(undefined);
      setDirectWriteError(errorMessage(error));
    }
  });

  const selectTool = (tool: ToolDefinition) => {
    setSelectedToolName(tool.name);
    setPermissionsText(tool.requiredPermissions.join(', '));
    setInputText(prettyJson(defaultInputForTool(tool.name)));
    setExecutionResult(undefined);
    setDirectWriteError(undefined);
    setApprovalRunId(undefined);
  };

  return (
    <div className="pageWorkspace">
      <section className="pageIntro">
        <div>
          <h2>Tools Console</h2>
          <p>Inspect backend tool contracts, execute read-only tools, and create approval requests for write tools.</p>
        </div>
        <Wrench size={22} />
      </section>

      <div className="toolsLayout">
        <section className="toolCatalog">
          <div className="panelHeader compact">
            <div>
              <h2>Registered Tools</h2>
              <p>Loaded from GET /api/tools.</p>
            </div>
          </div>
          {toolsQuery.isLoading ? (
            <div className="emptyState">Loading tools...</div>
          ) : (
            <div className="toolCardList">
              {tools.map((tool) => (
                <button
                  className={`toolCard ${selectedTool?.name === tool.name ? 'selected' : ''}`}
                  key={tool.name}
                  onClick={() => selectTool(tool)}
                >
                  <div>
                    <strong>{tool.name}</strong>
                    <span>{tool.description}</span>
                  </div>
                  <StatusBadge status={tool.riskLevel} />
                  <code>{tool.requiredPermissions.join(', ') || 'no permission required'}</code>
                </button>
              ))}
            </div>
          )}
        </section>

        <section className="toolWorkbench">
          {selectedTool ? (
            <>
              <div className="panelHeader">
                <div>
                  <h2>{selectedTool.name}</h2>
                  <p>{selectedTool.description}</p>
                </div>
                <StatusBadge status={selectedTool.riskLevel} />
              </div>

              <div className="formGrid">
                <label>
                  Tenant
                  <input value={tenantId} onChange={(event) => setTenantId(event.target.value)} />
                </label>
                <label>
                  User
                  <input value={userId} onChange={(event) => setUserId(event.target.value)} />
                </label>
              </div>
              <label className="stackedLabel">
                Permissions
                <input value={permissionsText} onChange={(event) => setPermissionsText(event.target.value)} />
              </label>
              <label className="stackedLabel">
                JSON input
                <textarea value={inputText} onChange={(event) => setInputText(event.target.value)} rows={7} />
              </label>

              <div className="buttonRow">
                <button
                  className="primaryButton inline"
                  onClick={() => executeMutation.mutate()}
                  disabled={executeMutation.isPending}
                >
                  <Play size={17} />
                  Execute Directly
                </button>
                <button
                  className="secondaryButton"
                  onClick={() => approvalMutation.mutate()}
                  disabled={approvalMutation.isPending || selectedTool.riskLevel === 'READ_ONLY'}
                  title="Create an approval request for write tools"
                >
                  <ShieldCheck size={17} />
                  Request Approval
                </button>
                <button
                  className="secondaryButton"
                  onClick={() => permissionDeniedMutation.mutate()}
                  disabled={permissionDeniedMutation.isPending}
                  title="Execute with no permissions to produce a backend permission denial"
                >
                  <AlertTriangle size={17} />
                  Run Without Permission
                </button>
              </div>

              {selectedTool.riskLevel !== 'READ_ONLY' && (
                <div className="approvalNotice">
                  <AlertTriangle size={17} />
                  Direct execution is blocked by the backend. Use approval request before creating tickets.
                </div>
              )}

              {directWriteError && <div className="errorBlock">{directWriteError}</div>}
              {approvalMutation.error && <div className="errorBlock">{errorMessage(approvalMutation.error)}</div>}
              {permissionDeniedMutation.error && (
                <div className="approvalNotice">
                  <ShieldCheck size={17} />
                  Permission denial is produced by the backend before tool logic runs.
                </div>
              )}

              <div className="resultGrid">
                <JsonResult title="Tool output" value={executionResult ?? { status: 'not executed' }} />
                <ApprovalPreview run={approvalRunQuery.data} runId={approvalRunId} />
              </div>
            </>
          ) : (
            <div className="emptyState">No tools registered.</div>
          )}
        </section>
      </div>
    </div>
  );
}

function ApprovalPreview({ run, runId }: { run?: AgentRun; runId?: string }) {
  if (!runId) {
    return <JsonResult title="Approval request" value={{ status: 'not requested' }} />;
  }
  return (
    <div className="resultCard">
      <div className="resultTitle">Approval request</div>
      <div className="approvalRunLine">
        <span>runId</span>
        <code>{runId}</code>
      </div>
      <StatusBadge status={run?.status ?? 'NEED_HUMAN_APPROVAL'} />
      <JsonBlock value={run?.toolCalls ?? []} />
    </div>
  );
}

function KnowledgeBasePage() {
  const [tenantId, setTenantId] = useState(defaultTenantId);
  const [knowledgeBaseName, setKnowledgeBaseName] = useState('Support Policy KB');
  const [knowledgeBaseDescription, setKnowledgeBaseDescription] = useState('Customer support policies and logistics FAQs.');
  const [knowledgeBaseMetadata, setKnowledgeBaseMetadata] = useState(prettyJson({ domain: 'support', owner: 'agent-demo' }));
  const [selectedKnowledgeBaseId, setSelectedKnowledgeBaseId] = useState('');
  const [activeTab, setActiveTab] = useState<'documents' | 'search'>('documents');
  const [selectedDocumentId, setSelectedDocumentId] = useState('');
  const [documentTitle, setDocumentTitle] = useState('USPS package status FAQ');
  const [uploadFile, setUploadFile] = useState<File | null>(null);
  const [chunkingStrategy, setChunkingStrategy] = useState('fixed');
  const [chunkSize, setChunkSize] = useState(120);
  const [overlap, setOverlap] = useState(20);
  const [autoEmbed, setAutoEmbed] = useState(true);
  const [documentMetadata, setDocumentMetadata] = useState(prettyJson({ source: 'demo', topic: 'delivery' }));
  const [searchQuery, setSearchQuery] = useState('Where is my package?');
  const [topK, setTopK] = useState(3);
  const [reuploadDocumentId, setReuploadDocumentId] = useState('');

  const knowledgeBasesQuery = useQuery({
    queryKey: ['knowledge-bases', tenantId],
    queryFn: () => listKnowledgeBases(tenantId)
  });
  const knowledgeBases = knowledgeBasesQuery.data ?? [];
  const activeKnowledgeBase =
    knowledgeBases.find((knowledgeBase) => knowledgeBase.id === selectedKnowledgeBaseId) ?? knowledgeBases[0];
  const activeKnowledgeBaseId = selectedKnowledgeBaseId || activeKnowledgeBase?.id || '';

  const documentsQuery = useQuery({
    queryKey: ['knowledge-documents', activeKnowledgeBaseId],
    queryFn: () => listKnowledgeDocuments(activeKnowledgeBaseId),
    enabled: Boolean(activeKnowledgeBaseId)
  });
  const documents = documentsQuery.data ?? [];
  const activeDocument = documents.find((document) => document.id === selectedDocumentId);
  const activeDocumentId = activeDocument?.id || '';

  const ingestionsQuery = useQuery({
    queryKey: ['document-ingestions', activeKnowledgeBaseId],
    queryFn: () => listDocumentIngestions(activeKnowledgeBaseId),
    enabled: Boolean(activeKnowledgeBaseId),
    refetchInterval: (query) => {
      const data = query.state.data;
      if (!data || data.length === 0) return false;
      // Only poll while any ingestion is still running
      const hasActive = data.some(i =>
        i.status === 'UPLOADING' || i.status === 'UPLOADED' ||
        i.status === 'PARSING' || i.status === 'CHUNKING' ||
        i.status === 'EMBEDDING'
      );
      return hasActive ? 3_000 : false;
    }
  });

  const chunksQuery = useQuery({
    queryKey: ['document-chunks', activeDocumentId],
    queryFn: () => listDocumentChunks(activeDocumentId),
    enabled: Boolean(activeDocumentId)
  });

  const createKnowledgeBaseMutation = useMutation({
    mutationFn: () =>
      createKnowledgeBase({
        tenantId,
        name: knowledgeBaseName,
        description: knowledgeBaseDescription,
        metadata: parseJsonObject(knowledgeBaseMetadata)
      }),
    onSuccess: (knowledgeBase) => {
      setSelectedKnowledgeBaseId(knowledgeBase.id);
      knowledgeBasesQuery.refetch();
    }
  });

  const uploadDocumentMutation = useMutation({
    mutationFn: () =>
      uploadKnowledgeDocument(activeKnowledgeBaseId, {
        tenantId,
        title: documentTitle,
        chunkingStrategy: chunkingStrategy === 'fixed' ? undefined : chunkingStrategy,
        chunkSize,
        overlap,
        autoEmbed,
        file: uploadFile!,
        metadataJson: documentMetadata
      }),
    onSuccess: (result) => {
      if (result.document?.id) {
        setSelectedDocumentId(result.document.id);
      }
      documentsQuery.refetch();
      ingestionsQuery.refetch();
    }
  });

  // When entering reupload mode, pre-populate form fields from existing document
  useEffect(() => {
    if (reuploadDocumentId) {
      const doc = documents.find(d => d.id === reuploadDocumentId);
      if (doc) {
        setDocumentTitle(doc.title);
        setDocumentMetadata(prettyJson(doc.metadata ?? {}));
      }
    }
  }, [reuploadDocumentId]);

  const reuploadMutation = useMutation({
    mutationFn: () =>
      reuploadKnowledgeDocument(activeKnowledgeBaseId, reuploadDocumentId, {
        tenantId,
        file: uploadFile!,
        chunkingStrategy: chunkingStrategy === 'fixed' ? undefined : chunkingStrategy,
        chunkSize,
        overlap,
        autoEmbed,
        metadataJson: documentMetadata
      }),
    onSuccess: () => {
      setReuploadDocumentId('');
      setUploadFile(null);
      documentsQuery.refetch();
      ingestionsQuery.refetch();
      if (selectedDocumentId) chunksQuery.refetch();
    }
  });

  const deleteKnowledgeBaseMutation = useMutation({
    mutationFn: (kbId: string) => deleteKnowledgeBase(kbId),
    onSuccess: () => {
      setSelectedKnowledgeBaseId('');
      setSelectedDocumentId('');
      knowledgeBasesQuery.refetch();
    }
  });

  const deleteDocumentMutation = useMutation({
    mutationFn: ({ kbId, docId }: { kbId: string; docId: string }) =>
      deleteKnowledgeDocument(kbId, docId),
    onSuccess: () => {
      setSelectedDocumentId('');
      documentsQuery.refetch();
      ingestionsQuery.refetch();
    }
  });

  const deleteIngestionMutation = useMutation({
    mutationFn: (ingestionId: string) => deleteDocumentIngestion(ingestionId),
    onSuccess: () => {
      ingestionsQuery.refetch();
    }
  });

  const deleteChunkMutation = useMutation({
    mutationFn: (chunkId: string) => deleteDocumentChunk(chunkId),
    onSuccess: () => {
      chunksQuery.refetch();
    }
  });

  const searchMutation = useMutation({
    mutationFn: () => searchKnowledgeBaseWithTrace(activeKnowledgeBaseId, tenantId, searchQuery, topK)
  });

  const chunks = chunksQuery.data ?? [];
  const ingestions = ingestionsQuery.data ?? [];
  const searchResponse = searchMutation.data;

  return (
    <div className="pageWorkspace">
      <section className="pageIntro">
        <div>
          <h2>Knowledge Base Console</h2>
          <p>Upload documents, inspect chunks, run hybrid search, and evaluate RAG retrieval.</p>
        </div>
        <Database size={22} />
      </section>

      <div className="knowledgeLayout">
        <section className="knowledgeSetup">
          <div className="panelHeader compact">
            <div>
              <h2>Tenant KnowledgeBase</h2>
              <p>Loaded from GET /api/knowledge-bases.</p>
            </div>
            <StatusBadge status={`${knowledgeBases.length} KB`} />
          </div>
          <div className="formGrid">
            <label>
              Tenant
              <input value={tenantId} onChange={(event) => setTenantId(event.target.value)} />
            </label>
            <label>
              Name
              <input value={knowledgeBaseName} onChange={(event) => setKnowledgeBaseName(event.target.value)} />
            </label>
          </div>
          <label className="stackedLabel">
            Description
            <input
              value={knowledgeBaseDescription}
              onChange={(event) => setKnowledgeBaseDescription(event.target.value)}
            />
          </label>
          <label className="stackedLabel">
            Metadata JSON
            <textarea
              value={knowledgeBaseMetadata}
              onChange={(event) => setKnowledgeBaseMetadata(event.target.value)}
              rows={4}
            />
          </label>
          <button
            className="primaryButton"
            onClick={() => createKnowledgeBaseMutation.mutate()}
            disabled={createKnowledgeBaseMutation.isPending}
          >
            <Database size={17} />
            Create KnowledgeBase
          </button>
          <ErrorBlock error={createKnowledgeBaseMutation.error} />

          <div className="knowledgeList">
            {knowledgeBasesQuery.isLoading ? (
              <div className="emptyState">Loading knowledge bases...</div>
            ) : knowledgeBases.length === 0 ? (
              <div className="emptyState">No knowledge base for this tenant.</div>
            ) : (
              knowledgeBases.map((knowledgeBase) => (
                <div
                  className={`knowledgeCard ${activeKnowledgeBaseId === knowledgeBase.id ? 'selected' : ''}`}
                  key={knowledgeBase.id}
                  onClick={() => {
                    setSelectedKnowledgeBaseId(knowledgeBase.id);
                    setSelectedDocumentId('');
                  }}
                  role="button"
                  tabIndex={0}
                >
                  <strong>{knowledgeBase.name}</strong>
                  <span>{knowledgeBase.description || 'No description'}</span>
                  <code>{knowledgeBase.id}</code>
                  <button
                    className="compactButton deleteButton"
                    onClick={(e) => {
                      e.stopPropagation();
                      if (window.confirm(`Delete knowledge base "${knowledgeBase.name}"? This will permanently delete all documents and chunks.`)) {
                        deleteKnowledgeBaseMutation.mutate(knowledgeBase.id);
                      }
                    }}
                    title="Delete knowledge base"
                  >
                    <Trash2 size={14} />
                  </button>
                </div>
              ))
            )}
          </div>
        </section>

        <section className="knowledgeWorkbench">
          <div className="knowledgeTabs" role="tablist" aria-label="Knowledge base tools">
            <button className={`knowledgeTab ${activeTab === 'documents' ? 'selected' : ''}`} onClick={() => setActiveTab('documents')}>
              <FileText size={16} />
              Documents
            </button>
            <button className={`knowledgeTab ${activeTab === 'search' ? 'selected' : ''}`} onClick={() => setActiveTab('search')}>
              <Search size={16} />
              Hybrid Search
            </button>
          </div>

          {activeTab === 'documents' && (
            <DocumentsTab
              activeKnowledgeBaseId={activeKnowledgeBaseId}
              documentTitle={documentTitle}
              setDocumentTitle={setDocumentTitle}
              uploadFile={uploadFile}
              setUploadFile={setUploadFile}
              chunkingStrategy={chunkingStrategy}
              setChunkingStrategy={setChunkingStrategy}
              chunkSize={chunkSize}
              setChunkSize={setChunkSize}
              overlap={overlap}
              setOverlap={setOverlap}
              autoEmbed={autoEmbed}
              setAutoEmbed={setAutoEmbed}
              documentMetadata={documentMetadata}
              setDocumentMetadata={setDocumentMetadata}
              uploadPending={uploadDocumentMutation.isPending}
              uploadError={uploadDocumentMutation.error}
              reuploadDocumentId={reuploadDocumentId}
              setReuploadDocumentId={setReuploadDocumentId}
              reuploadPending={reuploadMutation.isPending}
              onReupload={() => reuploadMutation.mutate()}
              onUpload={() => {
                parseJsonObject(documentMetadata);
                uploadDocumentMutation.mutate();
              }}
              ingestions={ingestions}
              ingestionsLoading={ingestionsQuery.isLoading}
              documents={documents}
              documentsLoading={documentsQuery.isLoading}
              selectedDocumentId={activeDocumentId}
              onSelectDocument={setSelectedDocumentId}
              chunks={chunks}
              chunksLoading={chunksQuery.isLoading}
              onDeleteDocument={(docId) => deleteDocumentMutation.mutate({ kbId: activeKnowledgeBaseId, docId })}
              onDeleteIngestion={(id) => deleteIngestionMutation.mutate(id)}
              onDeleteChunk={(id) => deleteChunkMutation.mutate(id)}
            />
          )}

          {activeTab === 'search' && (
            <HybridSearchTab
              activeKnowledgeBaseId={activeKnowledgeBaseId}
              query={searchQuery}
              setQuery={setSearchQuery}
              topK={topK}
              setTopK={setTopK}
              pending={searchMutation.isPending}
              error={searchMutation.error}
              response={searchResponse}
              onSearch={() => searchMutation.mutate()}
            />
          )}

        </section>
      </div>
    </div>
  );
}

function DocumentsTab({
  activeKnowledgeBaseId,
  documentTitle,
  setDocumentTitle,
  uploadFile,
  setUploadFile,
  chunkingStrategy,
  setChunkingStrategy,
  chunkSize,
  setChunkSize,
  overlap,
  setOverlap,
  autoEmbed,
  setAutoEmbed,
  documentMetadata,
  setDocumentMetadata,
  uploadPending,
  uploadError,
  onUpload,
  reuploadDocumentId,
  setReuploadDocumentId,
  reuploadPending,
  onReupload,
  ingestions,
  ingestionsLoading,
  documents,
  documentsLoading,
  selectedDocumentId,
  onSelectDocument,
  chunks,
  chunksLoading,
  onDeleteDocument,
  onDeleteIngestion,
  onDeleteChunk
}: {
  activeKnowledgeBaseId: string;
  documentTitle: string;
  setDocumentTitle: (value: string) => void;
  uploadFile: File | null;
  setUploadFile: (file: File | null) => void;
  chunkingStrategy: string;
  setChunkingStrategy: (value: string) => void;
  chunkSize: number;
  setChunkSize: (value: number) => void;
  overlap: number;
  setOverlap: (value: number) => void;
  autoEmbed: boolean;
  setAutoEmbed: (value: boolean) => void;
  documentMetadata: string;
  setDocumentMetadata: (value: string) => void;
  uploadPending: boolean;
  uploadError: unknown;
  onUpload: () => void;
  reuploadDocumentId: string;
  setReuploadDocumentId: (value: string) => void;
  reuploadPending: boolean;
  onReupload: () => void;
  ingestions: DocumentIngestion[];
  ingestionsLoading: boolean;
  documents: KnowledgeDocument[];
  documentsLoading: boolean;
  selectedDocumentId: string;
  onSelectDocument: (documentId: string) => void;
  chunks: DocumentChunk[];
  chunksLoading: boolean;
  onDeleteDocument: (documentId: string) => void;
  onDeleteIngestion: (ingestionId: string) => void;
  onDeleteChunk: (chunkId: string) => void;
}) {
  return (
    <div className="tabPanel">
      <section className="uploadPanel">
        <div className="panelHeader compact">
          <div>
            <h2>{reuploadDocumentId ? `Overwrite: ${documents.find(d => d.id === reuploadDocumentId)?.title || ''}` : 'Document Upload'}</h2>
            <p>{reuploadDocumentId ? 'Select a file to overwrite the existing document content.' : 'Supports PDF, Word, Markdown, and text attachments.'}</p>
          </div>
          <Upload size={20} />
        </div>
        <div className="formGrid">
          <label>
            Title
            <input value={documentTitle} onChange={(event) => setDocumentTitle(event.target.value)} />
          </label>
          <label>
            File
            <input
              type="file"
              accept=".pdf,.docx,.md,.txt,application/pdf,text/plain,text/markdown,application/vnd.openxmlformats-officedocument.wordprocessingml.document"
              onChange={(event) => setUploadFile(event.target.files?.[0] ?? null)}
            />
          </label>
        </div>
        <div className="formGrid">
          <label>
            Chunking strategy
            <select value={chunkingStrategy} onChange={(event) => setChunkingStrategy(event.target.value)}>
              <option value="fixed">Fixed (chunk size + overlap)</option>
              <option value="semantic">Semantic (content-aware)</option>
            </select>
          </label>
          {chunkingStrategy === 'fixed' && (
            <>
              <label>
                Chunk size
                <input type="number" value={chunkSize} onChange={(event) => setChunkSize(Number(event.target.value))} />
              </label>
              <label>
                Overlap
                <input type="number" value={overlap} onChange={(event) => setOverlap(Number(event.target.value))} />
              </label>
            </>
          )}
        </div>
        <label className="checkboxLine">
          <input type="checkbox" checked={autoEmbed} onChange={(event) => setAutoEmbed(event.target.checked)} />
          Auto embed chunks
        </label>
        <label className="stackedLabel">
          Metadata JSON
          <textarea value={documentMetadata} onChange={(event) => setDocumentMetadata(event.target.value)} rows={4} />
        </label>
        <div className="buttonRow">
          <button
            className="primaryButton inline"
            onClick={reuploadDocumentId ? onReupload : onUpload}
            disabled={!activeKnowledgeBaseId || !uploadFile || (reuploadDocumentId ? reuploadPending : uploadPending)}
          >
            <Upload size={17} />
            {reuploadDocumentId ? 'Reupload Document' : 'Upload Document'}
          </button>
          {reuploadDocumentId && (
            <button className="secondaryButton" onClick={() => setReuploadDocumentId('')}>
              Cancel
            </button>
          )}
        </div>
        <ErrorBlock error={uploadError} />
      </section>

      <IngestionList ingestions={ingestions} loading={ingestionsLoading} onDeleteIngestion={onDeleteIngestion} />

      <div className="documentBrowserGrid">
        <DocumentList
          documents={documents}
          loading={documentsLoading}
          selectedDocumentId={selectedDocumentId}
          onSelect={onSelectDocument}
          onStartUpdate={setReuploadDocumentId}
          onDeleteDocument={onDeleteDocument}
        />
        <ChunkList chunks={chunks} loading={chunksLoading} selectedDocumentId={selectedDocumentId} onDeleteChunk={onDeleteChunk} />
      </div>
    </div>
  );
}

function IngestionList({ ingestions, loading, onDeleteIngestion }: { ingestions: DocumentIngestion[]; loading: boolean; onDeleteIngestion?: (ingestionId: string) => void }) {
  return (
    <section className="ingestionPanel">
      <div className="resultTitle">Ingestion Runs</div>
      {loading ? (
        <div className="emptyState">Loading ingestion status...</div>
      ) : ingestions.length === 0 ? (
        <div className="emptyState">Uploaded document runs will appear here.</div>
      ) : (
        <div className="ingestionList">
          {ingestions.map((ingestion) => (
            <div className="ingestionRow" key={ingestion.id}>
              <div>
                <strong>{ingestion.originalFileName}</strong>
                <span>
                  {ingestion.currentStage} · {formatBytes(ingestion.fileSize)} · {ingestion.chunkCount} chunks
                </span>
                {ingestion.errorMessage && <p>{ingestion.errorMessage}</p>}
              </div>
              <StatusBadge status={ingestion.status} />
              {onDeleteIngestion && (
                <button
                  className="compactButton deleteButton"
                  onClick={() => {
                    if (window.confirm(`Delete ingestion run for "${ingestion.originalFileName}"?`)) {
                      onDeleteIngestion(ingestion.id);
                    }
                  }}
                  title="Delete ingestion"
                >
                  <Trash2 size={14} />
                </button>
              )}
            </div>
          ))}
        </div>
      )}
    </section>
  );
}

function DocumentList({
  documents,
  loading,
  selectedDocumentId,
  onSelect,
  onStartUpdate,
  onDeleteDocument
}: {
  documents: KnowledgeDocument[];
  loading: boolean;
  selectedDocumentId: string;
  onSelect: (documentId: string) => void;
  onStartUpdate?: (documentId: string) => void;
  onDeleteDocument?: (documentId: string) => void;
}) {
  return (
    <div className="documentListCard">
      <div className="resultTitle">Documents</div>
      {loading ? (
        <div className="emptyState">Loading documents...</div>
      ) : documents.length === 0 ? (
        <div className="emptyState">No documents uploaded.</div>
      ) : (
        <div className="compactList">
          {documents.map((document) => (
            <div
              className={`documentRow ${selectedDocumentId === document.id ? 'selected' : ''}`}
              key={document.id}
              onClick={() => onSelect(document.id)}
              role="button"
              tabIndex={0}
            >
              <div>
                <strong>{document.title}</strong>
                <span>{document.sourceType} · {documentSummary(document)}</span>
              </div>
              <StatusBadge status={document.status} />
              {onDeleteDocument && (
                <button
                  className="compactButton deleteButton"
                  onClick={(e) => {
                    e.stopPropagation();
                    if (window.confirm(`Delete document "${document.title}"? This will delete all its chunks.`)) {
                      onDeleteDocument(document.id);
                    }
                  }}
                  title="Delete document"
                >
                  <Trash2 size={14} />
                </button>
              )}
              {onStartUpdate && (
                <button
                  className="compactButton"
                  onClick={(e) => {
                    e.stopPropagation();
                    onStartUpdate(document.id);
                  }}
                >
                  Update
                </button>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

function ChunkList({
  chunks,
  loading,
  selectedDocumentId,
  onDeleteChunk
}: {
  chunks: DocumentChunk[];
  loading: boolean;
  selectedDocumentId: string;
  onDeleteChunk?: (chunkId: string) => void;
}) {
  const [page, setPage] = useState(0);
  const [detailChunkId, setDetailChunkId] = useState('');
  const pageSize = 25;
  const totalPages = Math.max(1, Math.ceil(chunks.length / pageSize));
  const currentPage = Math.min(page, totalPages - 1);
  const visibleChunks = chunks.slice(currentPage * pageSize, (currentPage + 1) * pageSize);

  useEffect(() => {
    setPage(0);
    setDetailChunkId('');
  }, [selectedDocumentId]);

  const detailChunk = detailChunkId ? chunks.find(c => c.id === detailChunkId) : null;

  return (
    <div className="chunkListCard">
      <div className="chunkListHeader">
        <div className="resultTitle" style={{ marginBottom: 0 }}>DocumentChunks</div>
        {chunks.length > 0 && <span className="chunkCount">{chunks.length} chunks</span>}
      </div>
      {!selectedDocumentId ? (
        <div className="emptyState">Select a document to expand its chunks.</div>
      ) : loading ? (
        <div className="emptyState">Loading chunks...</div>
      ) : chunks.length === 0 ? (
        <div className="emptyState">This document does not have chunks yet.</div>
      ) : (
        <>
          <div className="chunkTable">
            <div className="chunkHeader">
              <span>Index</span>
              <span>Section</span>
              <span>Tokens</span>
              <span>Embedding</span>
              <span>Preview</span>
              <span>Detail</span>
            </div>
            {visibleChunks.map((chunk) => (
              <div key={chunk.id}>
                <div className="chunkRow">
                  <code>#{chunk.chunkIndex}</code>
                  <strong>{chunk.sectionTitle || 'Untitled'}</strong>
                  <span>{chunk.tokenCount}</span>
                  <StatusBadge status={chunk.embeddingStatus} />
                  <p>{previewText(chunk.content)}</p>
                  <button
                    className="compactButton"
                    onClick={() => setDetailChunkId(detailChunkId === chunk.id ? '' : chunk.id)}
                  >
                    {detailChunkId === chunk.id ? 'Close' : 'Detail'}
                  </button>
                </div>
                {detailChunk && detailChunk.id === chunk.id && (
                  <div className="chunkDetail">
                    <div className="chunkDetailRow">
                      <strong>Content:</strong>
                      <pre>{chunk.content}</pre>
                    </div>
                    <div className="chunkDetailMeta">
                      <span><strong>ID:</strong> {chunk.id}</span>
                      <span><strong>Doc ID:</strong> {chunk.documentId}</span>
                      <span><strong>Token count:</strong> {chunk.tokenCount}</span>
                      <span><strong>Embedding model:</strong> {chunk.embeddingModel || 'N/A'}</span>
                      <span><strong>Embedding latency:</strong> {chunk.embeddingLatencyMs != null ? `${chunk.embeddingLatencyMs}ms` : 'N/A'}</span>
                      <span><strong>Created at:</strong> {chunk.createdAt}</span>
                    </div>
                    <div className="chunkDetailRow">
                      <strong>Metadata:</strong>
                      <pre>{prettyJson(chunk.metadata)}</pre>
                    </div>
                    <div className="chunkDetailActions">
                      {onDeleteChunk && (
                        <button
                          className="compactButton deleteButton"
                          onClick={() => {
                            if (window.confirm(`Delete chunk #${chunk.chunkIndex}?`)) {
                              onDeleteChunk(chunk.id);
                              setDetailChunkId('');
                            }
                          }}
                          title="Delete chunk"
                        >
                          <Trash2 size={14} />
                        </button>
                      )}
                    </div>
                  </div>
                )}
              </div>
            ))}
          </div>
          {totalPages > 1 && (
            <div className="pagination">
              <button disabled={currentPage === 0} onClick={() => setPage(currentPage - 1)}>
                ← Prev
              </button>
              <span>{currentPage + 1} / {totalPages}</span>
              <button disabled={currentPage >= totalPages - 1} onClick={() => setPage(currentPage + 1)}>
                Next →
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
}

function HybridSearchTab({
  activeKnowledgeBaseId,
  query,
  setQuery,
  topK,
  setTopK,
  pending,
  error,
  response,
  onSearch
}: {
  activeKnowledgeBaseId: string;
  query: string;
  setQuery: (value: string) => void;
  topK: number;
  setTopK: (value: number) => void;
  pending: boolean;
  error: unknown;
  response?: KnowledgeSearchResponse;
  onSearch: () => void;
}) {
  return (
    <section className="tabPanel searchPanel">
      <div className="panelHeader compact">
        <div>
          <h2>Hybrid Search</h2>
          <p>Vector recall plus keyword/title/metadata rerank trace.</p>
        </div>
        <Search size={20} />
      </div>
      <div className="formGrid">
        <label>
          Search query
          <input value={query} onChange={(event) => setQuery(event.target.value)} />
        </label>
        <label>
          topK
          <input type="number" min={1} max={20} value={topK} onChange={(event) => setTopK(Number(event.target.value))} />
        </label>
      </div>
      <button
        className="primaryButton inline"
        onClick={onSearch}
        disabled={!activeKnowledgeBaseId || !query.trim() || pending}
      >
        <Search size={17} />
        Search
      </button>
      <ErrorBlock error={error} />
      <SearchResults response={response} />
    </section>
  );
}

function SearchResults({ response }: { response?: KnowledgeSearchResponse }) {
  const results = response?.results ?? [];
  if (results.length === 0) {
    return <div className="emptyState searchEmpty">Search results and citation previews will appear here.</div>;
  }
  return (
    <div className="searchWithTrace">
      <div className="searchResults">
        {results.map((result, index) => (
          <div className="searchResultCard" key={`${result.chunk.id}-${index}`}>
            <div className="searchResultMeta">
              <StatusBadge status={`score ${result.score.toFixed(3)}`} />
              <code>
                doc {shortId(result.chunk.documentId)} / chunk #{result.chunk.chunkIndex}
              </code>
            </div>
            <strong>{result.chunk.sectionTitle || 'Untitled section'}</strong>
            <p>{previewText(result.chunk.content, 260)}</p>
            <div className="scoreLine">
              <span>retrieval {formatScore(result.retrievalScore)}</span>
              <span>rerank {formatScore(result.rerankScore)}</span>
            </div>
          </div>
        ))}
      </div>
      <section className="tracePanel">
        <div className="resultTitle">Rewrite / Rerank Trace</div>
        <JsonBlock value={response?.trace ?? {}} />
      </section>
    </div>
  );
}

function ApprovalsPage({ initialRunId }: { initialRunId?: string }) {
  const [runId, setRunId] = useState(initialRunId ?? '');
  const [loadedRunId, setLoadedRunId] = useState(initialRunId);

  const runQuery = useQuery({
    queryKey: ['approval-detail', loadedRunId],
    queryFn: () => getAgentRun(loadedRunId!),
    enabled: Boolean(loadedRunId)
  });

  const approveMutation = useMutation({
    mutationFn: () => approveAgentRun(loadedRunId!),
    onSuccess: () => runQuery.refetch()
  });

  const run = approveMutation.data ?? runQuery.data;
  const canApprove = Boolean(loadedRunId) && run?.status === 'NEED_HUMAN_APPROVAL' && !approveMutation.isPending;

  return (
    <div className="pageWorkspace">
      <section className="pageIntro">
        <div>
          <h2>Approval Console</h2>
          <p>Review pending write-tool runs and approve through POST /api/agent-runs/{'{runId}'}/approve.</p>
        </div>
        <ShieldCheck size={22} />
      </section>

      <section className="approvalLayout">
        <div className="approvalLookup">
          <label>
            AgentRun ID
            <input
              value={runId}
              onChange={(event) => setRunId(event.target.value)}
              placeholder="Paste a NEED_HUMAN_APPROVAL runId"
            />
          </label>
          <div className="buttonRow">
            <button
              className="primaryButton inline"
              onClick={() => setLoadedRunId(runId.trim())}
              disabled={!runId.trim()}
            >
              <RefreshCcw size={17} />
              Load Run
            </button>
            <button className="secondaryButton" onClick={() => approveMutation.mutate()} disabled={!canApprove}>
              <ShieldCheck size={17} />
              Approve
            </button>
          </div>
          {approveMutation.error && <div className="errorBlock">{errorMessage(approveMutation.error)}</div>}
        </div>

        <div className="approvalStatus">
          <div className="panelHeader">
            <div>
              <h2>Approval State</h2>
              <p>Repeated approvals return the completed run instead of executing the write tool again.</p>
            </div>
            <StatusBadge status={run?.status ?? 'IDLE'} />
          </div>
          <div className="runIdLine">
            <span>runId</span>
            <code>{loadedRunId ?? 'no run loaded'}</code>
          </div>
          <div className="toolList approvalToolList">
            {(run?.toolCalls ?? []).length === 0 ? (
              <div className="emptyState">No pending tool calls loaded.</div>
            ) : (
              run?.toolCalls.map((tool) => (
                <div className="toolRow" key={tool.id}>
                  <Wrench size={16} />
                  <div>
                    <strong>{tool.toolName}</strong>
                    <span>{tool.riskLevel}</span>
                  </div>
                  <StatusBadge status={tool.status} />
                  <code>{tool.completedAt ? formatTime(tool.completedAt) : 'waiting'}</code>
                </div>
              ))
            )}
          </div>
          <JsonResult
            title="Run report"
            value={
              run
                ? {
                    status: run.status,
                    finalAnswer: run.finalAnswer,
                    toolCalls: run.toolCalls,
                    report: run.report
                  }
                : { status: 'not loaded' }
            }
          />
        </div>
      </section>
    </div>
  );
}

function AuditPage({ initialRunId }: { initialRunId?: string }) {
  const [runIdFilter, setRunIdFilter] = useState(initialRunId ?? '');
  const [appliedRunId, setAppliedRunId] = useState(initialRunId ?? '');

  const auditQuery = useQuery({
    queryKey: ['audit-logs', appliedRunId],
    queryFn: () => listAuditLogs(appliedRunId || undefined)
  });

  const logs = auditQuery.data ?? [];

  return (
    <div className="pageWorkspace">
      <section className="pageIntro">
        <div>
          <h2>Audit Console</h2>
          <p>Verify tool execution, approval boundaries, permission failures, and sanitized details.</p>
        </div>
        <FileText size={22} />
      </section>

      <section className="auditToolbar">
        <label>
          Filter by runId
          <input
            value={runIdFilter}
            onChange={(event) => setRunIdFilter(event.target.value)}
            placeholder="Optional AgentRun ID"
          />
        </label>
        <div className="buttonRow noTopMargin">
          <button className="primaryButton inline" onClick={() => setAppliedRunId(runIdFilter.trim())}>
            <RefreshCcw size={17} />
            Apply Filter
          </button>
          <button
            className="secondaryButton"
            onClick={() => {
              setRunIdFilter('');
              setAppliedRunId('');
            }}
          >
            Clear
          </button>
        </div>
      </section>

      <section className="auditTableCard">
        <div className="panelHeader">
          <div>
            <h2>Audit Logs</h2>
            <p>Loaded from GET /api/audit-logs{appliedRunId ? '?runId=...' : ''}.</p>
          </div>
          <StatusBadge status={`${logs.length} rows`} />
        </div>
        {auditQuery.isLoading ? (
          <div className="emptyState">Loading audit logs...</div>
        ) : logs.length === 0 ? (
          <div className="emptyState">No audit logs found.</div>
        ) : (
          <div className="auditTable">
            <div className="auditHeader">
              <span>Status</span>
              <span>User</span>
              <span>Run</span>
              <span>Tool</span>
              <span>Risk</span>
              <span>Created</span>
            </div>
            {logs.map((log) => (
              <AuditRow key={log.id} log={log} />
            ))}
          </div>
        )}
      </section>
    </div>
  );
}

function AuditRow({ log }: { log: AuditLog }) {
  const details = objectMap(log.details);
  const toolName = stringValue(details.toolName ?? details.tool ?? log.resourceId);
  const riskLevel = stringValue(details.riskLevel ?? details.risk ?? '');
  return (
    <div className="auditRow">
      <div className="auditCells">
        <StatusBadge status={log.status} />
        <span>{log.userId}</span>
        <code>{log.runId}</code>
        <strong>{toolName || log.resourceId}</strong>
        <span>{riskLevel || log.resourceType}</span>
        <time>{formatTime(log.createdAt)}</time>
      </div>
      <JsonBlock value={log.details} />
    </div>
  );
}

function RunSummary({ run, loading }: { run?: AgentRun; loading: boolean }) {
  const usage = run?.report?.tokenUsage;
  const status = run?.status ?? 'IDLE';
  const metricItems = [
    { label: 'Status', value: status, icon: <CircleDot size={18} /> },
    { label: 'Model', value: usage?.model || run?.usage?.model || 'none', icon: <Bot size={18} /> },
    { label: 'Tokens', value: String(usage?.totalTokens ?? run?.usage?.totalTokens ?? 0), icon: <Gauge size={18} /> },
    { label: 'Latency', value: formatMs(usage?.latencyMs ?? run?.usage?.latencyMs ?? 0), icon: <Clock3 size={18} /> }
  ];

  return (
    <div className="summaryBand">
      <div className="panelHeader">
        <div>
          <h2>AgentRun</h2>
          <p>Run status, model usage, token cost, and report latency.</p>
        </div>
        <Activity size={20} />
      </div>
      <div className="runIdLine">
        <span>runId</span>
        <code>{run?.id ?? (loading ? 'waiting for run...' : 'no run selected')}</code>
      </div>
      <div className="metricsGrid">
        {metricItems.map((item) => (
          <div className="metricTile" key={item.label}>
            <div className="metricIcon">{item.icon}</div>
            <span>{item.label}</span>
            <strong title={item.value}>{item.value}</strong>
          </div>
        ))}
      </div>
      <div className="answerBox">
        <span>Final answer</span>
        <p>{run?.finalAnswer || 'The assistant response will appear after sending a message.'}</p>
      </div>
    </div>
  );
}

function ToolSummary({ run }: { run?: AgentRun }) {
  const tools = useMemo(() => {
    if (run?.report?.tools?.length) {
      return run.report.tools;
    }
    return (run?.toolCalls ?? []).map((tool) => ({
      toolName: tool.toolName,
      status: tool.status,
      riskLevel: tool.riskLevel,
      durationMs: elapsedBetween(tool.requestedAt, tool.completedAt),
      errorMessage: tool.errorMessage ?? ''
    }));
  }, [run]);
  return (
    <div className="toolBand">
      <div className="panelHeader compact">
        <div>
          <h2>Tool Calls</h2>
          <p>Read/write tool execution summary.</p>
        </div>
        <Wrench size={20} />
      </div>
      {tools.length === 0 ? (
        <div className="emptyState">No tool calls for this run.</div>
      ) : (
        <div className="toolList">
          {tools.map((tool, index) => (
            <div className="toolRow" key={`${tool.toolName}-${index}`}>
              <Wrench size={16} />
              <div>
                <strong>{tool.toolName}</strong>
                <span>{tool.riskLevel || 'READ_ONLY'}</span>
              </div>
              <StatusBadge status={tool.status} />
              <code>{formatMs(tool.durationMs ?? 0)}</code>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

function EventTimeline({ events }: { events: RunEvent[] }) {
  if (events.length === 0) {
    return <div className="emptyState timelineEmpty">Run events will stream here after a message is sent.</div>;
  }

  return (
    <ol className="timeline">
      {events.map((event, index) => (
        <li className="timelineItem" key={event.id}>
          <div className="timelineMarker">
            <CheckCircle2 size={15} />
          </div>
          <div className="timelineContent">
            <div className="timelineTitle">
              <strong>{event.type}</strong>
              <span>#{index + 1}</span>
            </div>
            <p>{event.message}</p>
            <div className="timelineMeta">
              <time>{formatTime(event.createdAt)}</time>
              {Object.keys(event.payload ?? {}).length > 0 && <code>{compactJson(event.payload)}</code>}
            </div>
          </div>
        </li>
      ))}
    </ol>
  );
}

function ChatBubble({ message, citations: propCitations }: { message: Message; citations?: RagCitation[] }) {
  const [showCitations, setShowCitations] = useState(false);
  const isUser = message.role === 'USER';

  // Extract citations from message metadata (survives page refresh via API)
  const citations = useMemo<RagCitation[]>(() => {
    if (propCitations) return propCitations;
    const raw = message.metadata?.citations;
    if (Array.isArray(raw) && raw.length > 0) {
      return raw.map((c: Record<string, unknown>) => ({
        documentId: String(c.documentId ?? ''),
        chunkIndex: Number(c.chunkIndex ?? 0),
        sectionTitle: c.sectionTitle ? String(c.sectionTitle) : null,
        score: Number(c.score ?? 0),
        contentPreview: String(c.contentPreview ?? ''),
      }));
    }
    return [];
  }, [propCitations, message.metadata]);

  return (
    <div className={`chatBubble ${isUser ? 'user' : 'assistant'}`}>
      <span>{isUser ? 'User' : 'Assistant'}</span>
      {isUser ? (
        <p>{message.content}</p>
      ) : (
        <div className="markdownContent">
          <ReactMarkdown remarkPlugins={[remarkGfm]}>{message.content}</ReactMarkdown>
        </div>
      )}
      {!isUser && citations.length > 0 && (
        <div className="citationToggle">
          <button className="compactButton" onClick={() => setShowCitations(!showCitations)}>
            {showCitations ? 'Hide' : 'Show'} citations ({citations.length})
          </button>
          {showCitations && (
            <div className="citationPanel">
              {citations.map((citation, index) => (
                <div className="citationItem" key={`${citation.documentId}-${citation.chunkIndex}-${index}`}>
                  <span className="citationDocId">{shortId(citation.documentId)}</span>
                  <span className="citationSection">{citation.sectionTitle || 'Untitled'}</span>
                  <span className="citationScore">{citation.score.toFixed(3)}</span>
                  <p className="citationPreview">{citation.contentPreview}</p>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
}

function StatusBadge({ status }: { status: string }) {
  return <span className={`statusBadge ${status.toLowerCase()}`}>{status}</span>;
}

function ErrorBlock({ error }: { error: unknown }) {
  if (!error) {
    return null;
  }
  const message = error instanceof Error ? error.message : 'Request failed.';
  return <div className="errorBlock">{message}</div>;
}

function JsonResult({ title, value }: { title: string; value: unknown }) {
  return (
    <div className="resultCard">
      <div className="resultTitle">{title}</div>
      <JsonBlock value={value} />
    </div>
  );
}

function JsonBlock({ value }: { value: unknown }) {
  return <pre className="jsonBlock">{prettyJson(value)}</pre>;
}

function formatMs(value: number) {
  if (!value) {
    return '0 ms';
  }
  if (value < 1_000) {
    return `${value} ms`;
  }
  return `${(value / 1_000).toFixed(2)} s`;
}

function elapsedBetween(startedAt?: string, endedAt?: string) {
  if (!startedAt || !endedAt) {
    return 0;
  }
  return Math.max(1, new Date(endedAt).getTime() - new Date(startedAt).getTime());
}

function formatTime(value: string) {
  if (!value) {
    return '';
  }
  return new Intl.DateTimeFormat(undefined, {
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit'
  }).format(new Date(value));
}

function compactJson(value: Record<string, unknown>) {
  return JSON.stringify(value).replace(/\s+/g, ' ');
}

function splitPermissions(value: string) {
  return value
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean);
}

function parseJsonObject(value: string): Record<string, unknown> {
  const parsed = JSON.parse(value || '{}') as unknown;
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    throw new Error('Tool input must be a JSON object.');
  }
  return parsed as Record<string, unknown>;
}

function prettyJson(value: unknown) {
  return JSON.stringify(value, null, 2);
}

function defaultInputForTool(toolName: string): Record<string, unknown> {
  if (toolName === 'get_current_user') {
    return {};
  }
  if (toolName === 'create_support_ticket') {
    return {
      orderId: '10000',
      title: 'Delivery exception',
      description: 'Address verification failed'
    };
  }
  return { orderId: '10000' };
}

function defaultKnowledgeDocument() {
  return `# Package Status

Customers can check package status with the tracking number from the order detail page.

## Delivery Exceptions

If tracking shows an address verification failure, the support agent should confirm the shipping address before creating a ticket.

## Missing Updates

If there are no carrier updates for more than 48 hours, collect the order id and create a support ticket after human approval.

## Citation Guidance

Answers should cite the section that contains the policy and avoid guessing when the document has no matching chunk.`;
}

function documentSummary(document: KnowledgeDocument) {
  const summary = document.metadata?.summary;
  if (typeof summary === 'string' && summary.trim()) {
    return previewText(summary, 120);
  }
  const fileName = document.metadata?.originalFileName;
  if (typeof fileName === 'string' && fileName.trim()) {
    return fileName;
  }
  return document.sourceUri || 'No summary';
}

function formatBytes(value: number) {
  if (!Number.isFinite(value) || value <= 0) {
    return '0 B';
  }
  if (value < 1024) {
    return `${value} B`;
  }
  if (value < 1024 * 1024) {
    return `${(value / 1024).toFixed(1)} KB`;
  }
  return `${(value / 1024 / 1024).toFixed(1)} MB`;
}

function formatScore(value?: number) {
  return typeof value === 'number' ? value.toFixed(3) : '-';
}

function previewText(value: string, maxLength = 180) {
  const normalized = value.replace(/\s+/g, ' ').trim();
  if (normalized.length <= maxLength) {
    return normalized;
  }
  return `${normalized.slice(0, maxLength - 3)}...`;
}

function shortId(value?: string) {
  if (!value) {
    return 'none';
  }
  return value.length <= 8 ? value : value.slice(0, 8);
}

function errorMessage(error: unknown) {
  if (typeof error === 'object' && error !== null && 'response' in error) {
    const response = (error as { response?: { data?: { message?: string } } }).response;
    if (response?.data?.message) {
      return response.data.message;
    }
  }
  return error instanceof Error ? error.message : 'Request failed.';
}

function objectMap(value: unknown): Record<string, unknown> {
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    return {};
  }
  return value as Record<string, unknown>;
}

function stringValue(value: unknown) {
  return value == null ? '' : String(value);
}

export default App;
