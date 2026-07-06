import { useState } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { BarChart3, Plus, Trash2 } from 'lucide-react';
import {
  getEvalDatasets,
  createEvalDataset,
  deleteEvalDataset,
} from '../api';
import type { EvalDataset } from '../types';
import EvalDatasetDetail from './EvalDatasetDetail';
import EvalAllRuns from './EvalAllRuns';

const EVAL_TENANT_ID = 'default-tenant';

export default function EvalPage() {
  const [activeTab, setActiveTab] = useState<'datasets' | 'runs'>('datasets');
  const [selectedDatasetId, setSelectedDatasetId] = useState<string | null>(null);
  const [showCreateForm, setShowCreateForm] = useState(false);
  const [newName, setNewName] = useState('');
  const [newDescription, setNewDescription] = useState('');

  const datasetsQuery = useQuery({
    queryKey: ['eval-datasets', EVAL_TENANT_ID],
    queryFn: () => getEvalDatasets(EVAL_TENANT_ID),
  });
  const datasets = datasetsQuery.data ?? [];

  const createMutation = useMutation({
    mutationFn: () => createEvalDataset({ name: newName, description: newDescription, tenantId: EVAL_TENANT_ID }),
    onSuccess: () => {
      setShowCreateForm(false);
      setNewName('');
      setNewDescription('');
      datasetsQuery.refetch();
    },
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => deleteEvalDataset(id),
    onSuccess: () => {
      if (selectedDatasetId) setSelectedDatasetId(null);
      datasetsQuery.refetch();
    },
  });

  if (selectedDatasetId) {
    return (
      <EvalDatasetDetail
        datasetId={selectedDatasetId}
        tenantId={EVAL_TENANT_ID}
        onBack={() => setSelectedDatasetId(null)}
      />
    );
  }

  return (
    <div className="pageWorkspace">
      <section className="pageIntro">
        <div>
          <h2>RAG Evaluation</h2>
          <p>Golden datasets, retrieval metrics, and LLM-as-Judge scoring.</p>
        </div>
        <BarChart3 size={22} />
      </section>

      <div className="evalTabs" role="tablist">
        <button className={`evalTab ${activeTab === 'datasets' ? 'selected' : ''}`} onClick={() => setActiveTab('datasets')}>
          Datasets
        </button>
        <button className={`evalTab ${activeTab === 'runs' ? 'selected' : ''}`} onClick={() => setActiveTab('runs')}>
          All Runs
        </button>
      </div>

      {activeTab === 'datasets' && (
        <div className="tabPanel">
          <div style={{ display: 'flex', gap: 8, alignItems: 'center', marginBottom: 12 }}>
            <button className="primaryButton inline" onClick={() => setShowCreateForm(true)}>
              <Plus size={17} /> New Dataset
            </button>
          </div>

          {showCreateForm && (
            <div className="uploadPanel" style={{ marginBottom: 12 }}>
              <div className="formGrid">
                <label>Name <input value={newName} onChange={e => setNewName(e.target.value)} /></label>
                <label>Description <input value={newDescription} onChange={e => setNewDescription(e.target.value)} /></label>
              </div>
              <div className="buttonRow">
                <button className="primaryButton inline" onClick={() => createMutation.mutate()} disabled={!newName.trim() || createMutation.isPending}>
                  Create
                </button>
                <button className="secondaryButton" onClick={() => setShowCreateForm(false)}>Cancel</button>
              </div>
            </div>
          )}

          {datasetsQuery.isLoading ? (
            <div className="emptyState">Loading datasets...</div>
          ) : datasets.length === 0 ? (
            <div className="emptyState">No datasets yet. Create one to get started.</div>
          ) : (
            <div className="knowledgeList">
              {datasets.map((ds) => (
                <div key={ds.id} className="knowledgeCard" role="button" tabIndex={0} onClick={() => setSelectedDatasetId(ds.id)}>
                  <strong>{ds.name}</strong>
                  <span>{ds.description || 'No description'}</span>
                  <code>{ds.id}</code>
                  <button className="compactButton deleteButton" title="Delete dataset"
                    onClick={(e) => {
                      e.stopPropagation();
                      if (window.confirm(`Delete dataset "${ds.name}" and all its cases?`)) {
                        deleteMutation.mutate(ds.id);
                      }
                    }}>
                    <Trash2 size={14} />
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {activeTab === 'runs' && <EvalAllRuns tenantId={EVAL_TENANT_ID} />}
    </div>
  );
}
