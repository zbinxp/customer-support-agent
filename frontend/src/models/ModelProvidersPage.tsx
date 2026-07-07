import { useState, useEffect } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Box, Plus, Trash2, Play, Check, X, RefreshCw, Terminal } from 'lucide-react';
import { getModelProviders, createModelProvider, updateModelProvider, deleteModelProvider, testModelProvider, listOllamaModels } from '../api';
import type { ModelProvider } from '../types';

const TENANT = 'tenant-a';

const CAPABILITY_OPTIONS = [
  { value: 'chat', label: 'Chat' },
  { value: 'embedding', label: 'Embedding' },
  { value: 'rerank', label: 'Rerank' },
];

const PROVIDER_OPTIONS = [
  { value: 'openai-compatible', label: 'OpenAI Compatible' },
  { value: 'deepseek', label: 'DeepSeek' },
  { value: 'ollama', label: 'Ollama' },
];

const DEFAULTS: Record<string, { baseUrl: string; model: string }> = {
  'openai-compatible': { baseUrl: 'http://localhost:11434/v1', model: 'qwen3.5' },
  deepseek: { baseUrl: 'https://api.deepseek.com', model: 'deepseek-v4-flash' },
  ollama: { baseUrl: 'http://localhost:11434/v1', model: 'qwen3.5' },
};

export default function ModelProvidersPage() {
  const [editingId, setEditingId] = useState<string | null>(null);
  const [form, setForm] = useState({ name: '', capability: 'chat', providerType: 'openai-compatible', baseUrl: '', apiKey: '', modelName: '', timeoutMs: 60000, temperature: 0.2, maxTokens: 2048, isDefault: false });
  const [testResult, setTestResult] = useState<Record<string, unknown> | null>(null);
  const [testProviderId, setTestProviderId] = useState<string | null>(null);

  const query = useQuery({
    queryKey: ['model-providers', TENANT],
    queryFn: () => getModelProviders(TENANT),
  });
  const providers = query.data ?? [];

  const createMutation = useMutation({
    mutationFn: () => createModelProvider({ ...form, tenantId: TENANT }),
    onSuccess: () => { resetForm(); query.refetch(); },
  });

  const updateMutation = useMutation({
    mutationFn: () => updateModelProvider(editingId!, form),
    onSuccess: () => { setEditingId(null); resetForm(); query.refetch(); },
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => deleteModelProvider(id),
    onSuccess: () => query.refetch(),
  });

  const isOllama = form.providerType === 'ollama';
  const ollamaBaseUrl = isOllama ? form.baseUrl.replace('/v1', '').replace(/\/+$/, '') : '';

  const ollamaModelsQuery = useQuery({
    queryKey: ['ollama-models', ollamaBaseUrl],
    queryFn: () => listOllamaModels(ollamaBaseUrl),
    enabled: isOllama && ollamaBaseUrl.length > 5,
  });
  const ollamaModels = ollamaModelsQuery.data ?? [];

  // Auto-fill model name if only one model available
  useEffect(() => {
    if (ollamaModels.length === 1 && !form.modelName) {
      setForm(p => ({ ...p, modelName: ollamaModels[0].name }));
    }
  }, [ollamaModels]);

  const testMutation = useMutation({
    mutationFn: (id: string) => testModelProvider(id),
    onSuccess: (result) => {
      setTestProviderId((result as Record<string, unknown>).id as string ?? testProviderId);
      setTestResult(result as Record<string, unknown>);
    },
  });

  const resetForm = () => setForm({ name: '', capability: 'chat', providerType: 'openai-compatible', baseUrl: '', apiKey: '', modelName: '', timeoutMs: 60000, temperature: 0.2, maxTokens: 2048, isDefault: false });

  const startEdit = (p: ModelProvider) => {
    setEditingId(p.id);
    setForm({ name: p.name, capability: p.capability, providerType: p.providerType, baseUrl: p.baseUrl, apiKey: p.apiKey ?? '', modelName: p.modelName, timeoutMs: p.timeoutMs, temperature: p.temperature, maxTokens: p.maxTokens, isDefault: p.isDefault });
  };

  const handleProviderTypeChange = (type: string) => {
    const d = DEFAULTS[type] ?? { baseUrl: '', model: '' };
    setForm(p => ({ ...p, providerType: type, baseUrl: d.baseUrl, modelName: d.model }));
  };

  return (
    <div className="pageWorkspace">
      <section className="pageIntro">
        <div>
          <h2>Model Providers</h2>
          <p>Configure and manage LLM providers. Switch between cloud and local models per conversation.</p>
        </div>
        <Box size={22} />
      </section>

      {/* Form */}
      <div className="uploadPanel" style={{ marginBottom: 16 }}>
        <div className="panelHeader compact">
          <h3>{editingId ? 'Edit Provider' : 'Add Provider'}</h3>
        </div>
        <div className="formGrid">
          <label>Name <input value={form.name} onChange={e => setForm(p => ({ ...p, name: e.target.value }))} placeholder="e.g. DeepSeek V4" /></label>
          <label>Capability
            <select value={form.capability} onChange={e => setForm(p => ({ ...p, capability: e.target.value }))}>
              {CAPABILITY_OPTIONS.map(o => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          </label>
          <label>Type
            <select value={form.providerType} onChange={e => handleProviderTypeChange(e.target.value)}>
              {PROVIDER_OPTIONS.map(o => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          </label>
          <label>Base URL <input value={form.baseUrl} onChange={e => setForm(p => ({ ...p, baseUrl: e.target.value }))} placeholder="http://localhost:11434/v1" /></label>
          <label>Model Name
            {isOllama && ollamaModels.length > 0 ? (
              <select value={form.modelName} onChange={e => setForm(p => ({ ...p, modelName: e.target.value }))}>
                <option value="">Select model</option>
                {ollamaModels.map(m => <option key={m.name} value={m.name}>{m.name}</option>)}
              </select>
            ) : (
              <div style={{ display: 'flex', gap: 6 }}>
                <input value={form.modelName} onChange={e => setForm(p => ({ ...p, modelName: e.target.value }))} placeholder="qwen3.5" style={{ flex: 1 }} />
                {isOllama && <button className="compactButton" onClick={() => ollamaModelsQuery.refetch()} title="Refresh models"><RefreshCw size={13} /></button>}
              </div>
            )}
            {isOllama && ollamaModelsQuery.isLoading && <span style={{ fontSize: 11, color: '#94a3b8' }}>Loading models...</span>}
          </label>
          <label>API Key <input type="password" value={form.apiKey} onChange={e => setForm(p => ({ ...p, apiKey: e.target.value }))} placeholder="sk-... (optional for Ollama)" /></label>
          <div className="formGrid" style={{ gridTemplateColumns: '1fr 1fr 1fr' }}>
            <label>Timeout (ms) <input type="number" value={form.timeoutMs} onChange={e => setForm(p => ({ ...p, timeoutMs: +e.target.value }))} /></label>
            <label>Temperature <input type="number" step="0.1" min="0" max="2" value={form.temperature} onChange={e => setForm(p => ({ ...p, temperature: +e.target.value }))} /></label>
            <label>Max Tokens <input type="number" value={form.maxTokens} onChange={e => setForm(p => ({ ...p, maxTokens: +e.target.value }))} /></label>
          </div>
          <label className="checkboxLine" style={{ marginTop: 4 }}>
            <input type="checkbox" checked={form.isDefault} onChange={e => setForm(p => ({ ...p, isDefault: e.target.checked }))} />
            Set as default provider
          </label>
        </div>
        <div className="buttonRow">
          {editingId ? (
            <>
              <button className="primaryButton inline" onClick={() => updateMutation.mutate()} disabled={!form.name.trim()}>Update</button>
              <button className="secondaryButton" onClick={() => { setEditingId(null); resetForm(); }}>Cancel</button>
            </>
          ) : (
            <button className="primaryButton inline" onClick={() => createMutation.mutate()} disabled={!form.name.trim() || !form.baseUrl.trim()}>
              <Plus size={17} /> Add
            </button>
          )}
        </div>
      </div>

      {/* Provider list */}
      {query.isLoading ? (
        <div className="emptyState">Loading providers...</div>
      ) : providers.length === 0 ? (
        <div className="emptyState">No providers configured. Add one above.</div>
      ) : (
        <div className="compactList">
          {providers.map(p => (<div key={p.id}>
            <div className="documentRow" style={{ cursor: 'default', display: 'grid', gridTemplateColumns: '1fr auto auto auto', gap: 12, alignItems: 'center' }}>
              <div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <strong>{p.name}</strong>
                  {p.isDefault && <span className="statusBadge badgeOk" style={{ fontSize: 10, height: 22 }}>Default {p.capability}</span>}
                </div>
                <span style={{ fontSize: 12, color: '#64748b' }}>
                  {p.capability} · {p.providerType} · {p.modelName} · <code style={{ fontSize: 11 }}>{p.baseUrl}</code>
                </span>
              </div>

              <div style={{ display: 'flex', gap: 4, alignItems: 'center' }}>
                <button className="compactButton" title="Test connection" onClick={() => {
                  setTestProviderId(p.id);
                  testMutation.mutate(p.id);
                }} disabled={testMutation.isPending}>
                  {testMutation.isPending && testProviderId === p.id ? <span className="evCasesEmptySpinner" style={{ width: 13, height: 13 }} /> : <Terminal size={13} />}
                </button>
                <button className="compactButton" title="Edit" onClick={() => startEdit(p)}>
                  Edit
                </button>
                <button className="compactButton deleteButton" title="Delete" onClick={() => { if (window.confirm('Delete this provider?')) deleteMutation.mutate(p.id); }}>
                  <Trash2 size={13} />
                </button>
              </div>
            </div>

            {/* Test result panel */}
            {testResult && testProviderId === p.id && (
              <div className="chunkDetail" style={{ marginTop: -4, marginBottom: 8, marginLeft: 0 }}>
                {testResult.success ? (
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 8 }}>
                    <span className="statusBadge badgeOk"><Check size={12} /> Connected</span>
                    <span style={{ fontSize: 12, color: '#64748b' }}>{String(testResult.latencyMs ?? '?')}ms · {String(testResult.inputTokens ?? '?')} in / {String(testResult.outputTokens ?? '?')} out</span>
                  </div>
                ) : (
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 8 }}>
                    <span className="statusBadge badgeFail"><X size={12} /> Failed</span>
                    <span style={{ fontSize: 12, color: '#64748b' }}>{String(testResult.totalMs ?? '?')}ms</span>
                  </div>
                )}

                <div className="chunkDetailRow">
                  <strong>Endpoint</strong>
                  <code style={{ fontSize: 11 }}>{String(testResult.endpoint ?? '')}</code>
                </div>

                {testResult.success ? (
                  <div className="chunkDetailRow">
                    <strong>Response</strong>
                    <pre>{String(testResult.response ?? '')}</pre>
                  </div>
                ) : (
                  <>
                    <div className="chunkDetailRow">
                      <strong>Error</strong>
                      <pre style={{ color: '#dc2626' }}>{String(testResult.error ?? '')}</pre>
                    </div>
                    {testResult.config && (
                      <div className="chunkDetailRow">
                        <strong>Current Config</strong>
                        <pre>{JSON.stringify(testResult.config, null, 2)}</pre>
                      </div>
                    )}
                  </>
                )}

                <details style={{ marginTop: 4 }}>
                  <summary style={{ fontSize: 12, color: '#2563eb', cursor: 'pointer', fontWeight: 600 }}>View request</summary>
                  <div className="chunkDetailRow" style={{ marginTop: 6 }}>
                    <pre style={{ fontSize: 11 }}>{JSON.stringify(JSON.parse(String(testResult.request ?? '{}')), null, 2)}</pre>
                  </div>
                </details>

                <div style={{ fontSize: 11, color: '#94a3b8', marginTop: 4 }}>
                  Total: {String(testResult.totalMs ?? '?')}ms · API: {String(testResult.latencyMs ?? '?')}ms · {String(testResult.provider ?? '')} / {String(testResult.model ?? '')}
                </div>
              </div>
            )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
