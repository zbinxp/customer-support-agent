import { useState } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Trash2, AlertCircle } from 'lucide-react';
import { listEvalRuns, deleteEvalRun } from '../api';
import type { EvalRun } from '../types';
import EvalRunResults from './EvalRunResults';

export default function EvalAllRuns({ tenantId: initialTenantId }: { tenantId: string }) {
  const [tenantId, setTenantId] = useState(initialTenantId);
  const [page, setPage] = useState(0);
  const [statusFilter, setStatusFilter] = useState('');
  const [selectedRunId, setSelectedRunId] = useState<string | null>(null);

  const runsQuery = useQuery({
    queryKey: ['eval-all-runs', tenantId, page, statusFilter],
    queryFn: () => listEvalRuns(tenantId, { status: statusFilter || undefined, page, size: '20' }),
  });
  const { items: runs = [], total = 0 } = runsQuery.data ?? {};

  const deleteMutation = useMutation({
    mutationFn: (runId: string) => deleteEvalRun(runId),
    onSuccess: () => runsQuery.refetch(),
  });

  const totalPages = Math.max(1, Math.ceil(total / 20));

  return (
    <div className="tabPanel">
      <div className="buttonRow" style={{ justifyContent: 'flex-start', marginBottom: 12, flexWrap: 'wrap' }}>
        <label style={{ fontSize: 13, fontWeight: 600, display: 'flex', alignItems: 'center', gap: 6 }}>
          Tenant:
          <input value={tenantId} onChange={e => { setTenantId(e.target.value); setPage(0); }} style={{ width: 140, fontSize: 13, padding: '4px 8px' }} />
        </label>
        <label style={{ fontSize: 13, fontWeight: 600, display: 'flex', alignItems: 'center', gap: 6 }}>
          Status:
          <select value={statusFilter} onChange={e => { setStatusFilter(e.target.value); setPage(0); }} style={{ fontSize: 13, padding: '4px 8px' }}>
            <option value="">All</option>
            <option value="COMPLETED">Completed</option>
            <option value="FAILED">Failed</option>
            <option value="RUNNING">Running</option>
            <option value="CANCELLED">Cancelled</option>
          </select>
        </label>
      </div>

      {runsQuery.isLoading ? (
        <div className="emptyState">Loading runs...</div>
      ) : runsQuery.error ? (
        <div className="emptyState" style={{ color: '#dc2626', gap: 8, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <AlertCircle size={16} /> Failed to load runs
        </div>
      ) : runs.length === 0 ? (
        <div className="emptyState">No runs found for tenant "{tenantId}".</div>
      ) : (
        <>
          <div className="compactList">
            {runs.map((run) => (
              <div key={run.id} className="documentRow" role="button" tabIndex={0}
                onClick={() => setSelectedRunId(selectedRunId === run.id ? null : run.id)}>
                <div>
                  <strong>{run.name || 'Unnamed'}</strong>
                  <span>
                    {run.status} · topK={String((run.config as Record<string, unknown>)?.topK ?? '?')}
                    {' · '}{run.totalCases} cases
                    {' · '}HR: {(run.metrics as Record<string, number>)?.top1HitRate != null
                      ? ((run.metrics as Record<string, number>).top1HitRate * 100).toFixed(0) + '%' : '-'}
                  </span>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <span className={`statusBadge ${run.status === 'COMPLETED' ? 'badgeOk' : run.status === 'FAILED' ? 'badgeFail' : ''}`}
                    style={{ fontSize: 11 }}>{run.status}</span>
                  <span style={{ fontSize: 11, color: '#94a3b8' }}>{new Date(run.createdAt).toLocaleDateString()}</span>
                  <button className="compactButton deleteButton" title="Delete run"
                    onClick={(e) => { e.stopPropagation(); if (window.confirm('Delete this run?')) deleteMutation.mutate(run.id); }}>
                    <Trash2 size={14} />
                  </button>
                </div>
              </div>
            ))}
          </div>

          {totalPages > 1 && (
            <div className="pagination">
              <button disabled={page === 0} onClick={() => setPage(page - 1)}>← Prev</button>
              <span>{page + 1} / {totalPages}</span>
              <button disabled={page >= totalPages - 1} onClick={() => setPage(page + 1)}>Next →</button>
            </div>
          )}

          {selectedRunId && (
            <div style={{ marginTop: 16 }}>
              <EvalRunResults runId={selectedRunId} />
            </div>
          )}
        </>
      )}
    </div>
  );
}
