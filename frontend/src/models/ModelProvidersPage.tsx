import { useState } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Box, Plus, Trash2, Play, Check, X, RefreshCw } from 'lucide-react';
import { getModelProviders, createModelProvider, updateModelProvider, deleteModelProvider, testModelProvider } from '../api';
import type { ModelProvider } from '../types';

const TENANT = 'tenant-a';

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
  const [form, setForm] = useState({ name: '', providerType: 'openai-compatible', baseUrl: '', apiKey: '', modelName: '', timeoutMs: 60000, temperature: 0.2, maxTokens: 2048, isDefault: false });
  const [testResult, setTestResult] = useState<{ id: string; success?: boolean; response?: string; error?: string } | null>(null);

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

  const testMutation = useMutation({
    mutationFn: (id: string) => testModelProvider(id),
    onSuccess: (result) => setTestResult({ id: editingId ?? '', ...result }),
  });

  const resetForm = () => setForm({ name: '', providerType: 'openai-compatible', baseUrl: '', apiKey: '', modelName: '', timeoutMs: 60000, temperature: 0.2, maxTokens: 2048, isDefault: false });

  const startEdit = (p: ModelProvider) => {
    setEditingId(p.id);
    setForm({ name: p.name, providerType: p.providerType, baseUrl: p.baseUrl, apiKey: p.apiKey ?? '', modelName: p.modelName, timeoutMs: p.timeoutMs, temperature: p.temperature, maxTokens: p.maxTokens, isDefault: p.isDefault });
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
          <label>Type
            <select value={form.providerType} onChange={e => handleProviderTypeChange(e.target.value)}>
              {PROVIDER_OPTIONS.map(o => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          </label>
          <label>Base URL <input value={form.baseUrl} onChange={e => setForm(p => ({ ...p, baseUrl: e.target.value }))} placeholder="http://localhost:11434/v1" /></label>
          <label>Model Name <input value={form.modelName} onChange={e => setForm(p => ({ ...p, modelName: e.target.value }))} placeholder="qwen3.5" /></label>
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
          {providers.map(p => (
            <div key={p.id} className="documentRow" style={{ cursor: 'default', display: 'grid', gridTemplateColumns: '1fr auto auto auto', gap: 12, alignItems: 'center' }}>
              <div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <strong>{p.name}</strong>
                  {p.isDefault && <span className="statusBadge badgeOk" style={{ fontSize: 10, height: 22 }}>Default</span>}
                </div>
                <span style={{ fontSize: 12, color: '#64748b' }}>
                  {p.providerType} · {p.modelName} · <code style={{ fontSize: 11 }}>{p.baseUrl}</code>
                </span>
              </div>

              {testResult?.id === p.id && testResult.success && (
                <span className="statusBadge badgeOk" style={{ fontSize: 11, cursor: 'pointer' }} onClick={() => setTestResult(null)}>
                  <Check size={12} /> OK
                </span>
              )}
              {testResult?.id === p.id && !testResult.success && (
                <span className="statusBadge badgeFail" style={{ fontSize: 11, cursor: 'pointer', maxWidth: 200 }} title={testResult.error} onClick={() => setTestResult(null)}>
                  <X size={12} /> Fail
                </span>
              )}

              <div style={{ display: 'flex', gap: 4 }}>
                <button className="compactButton" title="Test connection" onClick={() => testMutation.mutate(p.id)} disabled={testMutation.isPending}>
                  <RefreshCw size={13} />
                </button>
                <button className="compactButton" title="Edit" onClick={() => startEdit(p)}>
                  Edit
                </button>
                <button className="compactButton deleteButton" title="Delete" onClick={() => { if (window.confirm('Delete this provider?')) deleteMutation.mutate(p.id); }}>
                  <Trash2 size={13} />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
