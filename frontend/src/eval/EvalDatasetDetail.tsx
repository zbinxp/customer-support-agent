import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, FileText, Play, Clock3 } from 'lucide-react';
import EvalCaseList from './EvalCaseList';
import EvalRunConfig from './EvalRunConfig';
import EvalRunResults from './EvalRunResults';
import {
  getEvalDataset,
  getEvalCases,
  listEvalRuns,
} from '../api';

export default function EvalDatasetDetail({ datasetId, tenantId, onBack }: { datasetId: string; tenantId: string; onBack: () => void }) {
  const [subtab, setSubtab] = useState<'cases' | 'run' | 'history'>('cases');
  const [selectedRunId, setSelectedRunId] = useState<string | null>(null);

  const datasetQuery = useQuery({
    queryKey: ['eval-dataset', datasetId],
    queryFn: () => getEvalDataset(datasetId),
  });
  const dataset = datasetQuery.data;

  const casesQuery = useQuery({
    queryKey: ['eval-cases', datasetId],
    queryFn: () => getEvalCases(datasetId),
  });

  const historyQuery = useQuery({
    queryKey: ['eval-run-history', datasetId],
    queryFn: () => listEvalRuns(tenantId, { datasetId, size: '50' }),
  });

  return (
    <div className="pageWorkspace">
      <section className="pageIntro">
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <button className="compactButton" onClick={onBack}><ArrowLeft size={17} /></button>
          <div>
            <h2>{dataset?.name || 'Loading...'}</h2>
            <p>{dataset?.description || ''}</p>
          </div>
        </div>
      </section>

      <div className="evalTabs" role="tablist" style={{ marginTop: 4 }}>
        <button className={`evalTab ${subtab === 'cases' ? 'selected' : ''}`} onClick={() => setSubtab('cases')}>
          <FileText size={15} /> Cases
        </button>
        <button className={`evalTab ${subtab === 'run' ? 'selected' : ''}`} onClick={() => setSubtab('run')}>
          <Play size={15} /> Run Eval
        </button>
        <button className={`evalTab ${subtab === 'history' ? 'selected' : ''}`} onClick={() => setSubtab('history')}>
          <Clock3 size={15} /> History
        </button>
      </div>

      {subtab === 'cases' && <EvalCaseList datasetId={datasetId} tenantId={tenantId} />}

      {subtab === 'run' && (
        <EvalRunConfig datasetId={datasetId} tenantId={tenantId} casesCount={(casesQuery.data ?? []).length} />
      )}

      {subtab === 'history' && (
        <div className="tabPanel">
          {historyQuery.isLoading ? (
            <div className="emptyState">Loading history...</div>
          ) : (historyQuery.data?.items ?? []).length === 0 ? (
            <div className="emptyState">No runs yet. Go to Run Eval to start one.</div>
          ) : (
            <div className="compactList">
              {(historyQuery.data?.items ?? []).map((run) => (
                <div key={run.id} className="documentRow" role="button" tabIndex={0}
                  onClick={() => setSelectedRunId(selectedRunId === run.id ? null : run.id)}>
                  <div>
                    <strong>{run.name || 'Unnamed'}</strong>
                    <span>{run.status} · topK={String(run.config?.topK ?? '?')} · {run.totalCases} cases</span>
                  </div>
                  <span style={{ fontSize: 12, color: '#64748b' }}>{new Date(run.createdAt).toLocaleDateString()}</span>
                </div>
              ))}
            </div>
          )}

          {selectedRunId && (
            <div style={{ marginTop: 16 }}>
              <EvalRunResults runId={selectedRunId} />
            </div>
          )}
        </div>
      )}
    </div>
  );
}
