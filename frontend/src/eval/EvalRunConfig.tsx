import { useState } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Play } from 'lucide-react';
import {
  startEvalRun,
  getEvalRun,
  getEvalRunResults,
  listKnowledgeBases,
} from '../api';
import type { EvalMode, EvalCaseResult, EvalRun } from '../types';
import EvalRunResults from './EvalRunResults';

function formatDuration(ms: number) {
  const s = Math.floor(ms / 1000);
  if (s < 60) return `${s}s`;
  const m = Math.floor(s / 60);
  return `${m}m ${s % 60}s`;
}

export default function EvalRunConfig({ datasetId, tenantId, casesCount }: { datasetId: string; tenantId: string; casesCount: number }) {
  const [kbIds, setKbIds] = useState<string[]>([]);
  const [topK, setTopK] = useState(5);
  const [mode, setMode] = useState<EvalMode>('RETRIEVAL_ONLY');
  const [runName, setRunName] = useState('');
  const [currentRunId, setCurrentRunId] = useState<string | null>(null);
  const [currentRun, setCurrentRun] = useState<EvalRun | null>(null);
  const [results, setResults] = useState<EvalCaseResult[]>([]);

  const kbQuery = useQuery({
    queryKey: ['knowledge-bases', tenantId],
    queryFn: () => listKnowledgeBases(tenantId),
  });

  const startMutation = useMutation({
    mutationFn: () => startEvalRun(datasetId, {
      name: runName || undefined,
      tenantId,
      knowledgeBaseIds: kbIds,
      topK,
      evalMode: mode,
    }),
    onSuccess: async (run) => {
      setCurrentRunId(run.id);
      pollRun(run.id);
    },
  });

  const pollRun = async (runId: string) => {
    const poll = setInterval(async () => {
      try {
        const run = await getEvalRun(runId);
        setCurrentRun(run);
        if (run.status === 'COMPLETED' || run.status === 'FAILED' || run.status === 'CANCELLED') {
          clearInterval(poll);
          const r = await getEvalRunResults(runId);
          setResults(r);
        }
      } catch { clearInterval(poll); }
    }, 1500);
  };

  const isRetrievalMode = mode === 'RETRIEVAL_ONLY' || mode === 'RETRIEVAL_PLUS_GENERATION';
  const canStart = casesCount > 0 && (!isRetrievalMode || kbIds.length > 0);

  return (
    <div className="tabPanel">
      <div className="uploadPanel">
        <div className="formGrid">
          <label>
            Run Name (optional)
            <input value={runName} onChange={e => setRunName(e.target.value)} placeholder="e.g. After chunk_size=150 change" />
          </label>
          <label>
            Top-K
            <input type="number" min={1} max={20} value={topK} onChange={e => setTopK(parseInt(e.target.value) || 5)} />
          </label>
        </div>

        <label style={{ fontWeight: 600, fontSize: 13, marginTop: 8 }}>Knowledge Bases</label>
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, marginTop: 4 }}>
          {(kbQuery.data ?? []).map(kb => (
            <label key={kb.id} style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 13, cursor: 'pointer',
              padding: '4px 10px', border: '1px solid #e2e8f0', borderRadius: 6, background: kbIds.includes(kb.id) ? '#eff6ff' : '#fff' }}>
              <input type="checkbox" checked={kbIds.includes(kb.id)}
                onChange={e => setKbIds(prev => e.target.checked ? [...prev, kb.id] : prev.filter(id => id !== kb.id))} />
              {kb.name}
            </label>
          ))}
          {isRetrievalMode && kbIds.length === 0 && (
            <span style={{ fontSize: 12, color: '#dc2626' }}>Select at least one KB for retrieval mode</span>
          )}
        </div>

        <label style={{ fontWeight: 600, fontSize: 13, marginTop: 12 }}>Mode</label>
        <div style={{ display: 'flex', gap: 10, marginTop: 4 }}>
          {(['RETRIEVAL_ONLY', 'RETRIEVAL_PLUS_GENERATION', 'GENERATION_ONLY'] as EvalMode[]).map(m => (
            <label key={m} style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 13, cursor: 'pointer' }}>
              <input type="radio" checked={mode === m} onChange={() => setMode(m)} />
              {m === 'RETRIEVAL_ONLY' ? 'Retrieval Only' : m === 'RETRIEVAL_PLUS_GENERATION' ? 'Retrieval + Generation' : 'Generation Only'}
            </label>
          ))}
        </div>

        <div style={{ fontSize: 12, color: '#64748b', marginTop: 4 }}>
          {casesCount} case{casesCount !== 1 ? 's' : ''} in this dataset
          {mode === 'GENERATION_ONLY' && ' · No retrieval — only generation quality will be evaluated'}
        </div>

        <div className="buttonRow">
          <button className="primaryButton inline" onClick={() => startMutation.mutate()} disabled={!canStart || startMutation.isPending}>
            <Play size={17} /> Start Run
          </button>
        </div>
      </div>

      {startMutation.isPending && (
        <div className="evalStatCard" style={{ marginTop: 12, textAlign: 'center', padding: 20 }}>
          <div style={{ fontSize: 14, color: '#2563eb', fontWeight: 600 }}>Starting run...</div>
        </div>
      )}

      {currentRunId && !startMutation.isPending && results.length === 0 && currentRun && (
        <div className="evProgress">
          <div className="evProgressBar">
            <div className="evProgressFill" style={{ width: `${(currentRun.totalCases / casesCount) * 100}%` }} />
          </div>
          <div className="evProgressInfo">
            <span className="evProgressStats">
              <strong>{currentRun.totalCases}</strong> / {casesCount} cases
              {currentRun.passedCases > 0 && <span> · <strong style={{color:'#16a34a'}}>{currentRun.passedCases}</strong> passed</span>}
              {currentRun.failedCases > 0 && <span> · <strong style={{color:'#dc2626'}}>{currentRun.failedCases}</strong> failed</span>}
            </span>
            <span className="evProgressPct">{casesCount > 0 ? Math.round((currentRun.totalCases / casesCount) * 100) : 0}%</span>
          </div>
          <div className="evProgressElapsed">Elapsed: {formatDuration(currentRun.durationMs)}</div>
        </div>
      )}

      {results.length > 0 && (
        <div style={{ marginTop: 16 }}>
          <EvalRunResults runId={currentRunId!} initialResults={results} />
        </div>
      )}
    </div>
  );
}
