import { useEffect, useState } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Trash2, Download, Upload } from 'lucide-react';
import {
  getEvalCases,
  createEvalCase,
  updateEvalCase,
  deleteEvalCase,
  bulkImportEvalCases,
  generateEvalCases,
  listKnowledgeBases,
  listKnowledgeDocuments,
} from '../api';
import type { EvalCase } from '../types';

const PAGE_SIZE = 25;

export default function EvalCaseList({ datasetId, tenantId }: { datasetId: string; tenantId?: string }) {
  const [page, setPage] = useState(0);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [editForm, setEditForm] = useState({ question: '', expectedDocumentId: '', expectedChunkIndex: '', goldenAnswer: '' });
  const [showAddForm, setShowAddForm] = useState(false);
  const [addForm, setAddForm] = useState({ question: '', expectedDocumentId: '', expectedChunkIndex: '', goldenAnswer: '' });
  const [showGenerate, setShowGenerate] = useState(false);
  const [genKbId, setGenKbId] = useState('');
  const [genDocIds, setGenDocIds] = useState<string[]>([]);
  const [genCount, setGenCount] = useState(3);
  const [genAnswers, setGenAnswers] = useState(true);

  const casesQuery = useQuery({
    queryKey: ['eval-cases', datasetId],
    queryFn: () => getEvalCases(datasetId),
  });
  const cases = casesQuery.data ?? [];
  const totalPages = Math.max(1, Math.ceil(cases.length / PAGE_SIZE));
  const currentPage = Math.min(page, totalPages - 1);
  const visibleCases = cases.slice(currentPage * PAGE_SIZE, (currentPage + 1) * PAGE_SIZE);

  useEffect(() => { setPage(0); }, [datasetId]);

  const createMutation = useMutation({
    mutationFn: () => createEvalCase(datasetId, {
      question: addForm.question,
      expectedDocumentId: addForm.expectedDocumentId || undefined,
      expectedChunkIndex: addForm.expectedChunkIndex ? parseInt(addForm.expectedChunkIndex) : undefined,
      goldenAnswer: addForm.goldenAnswer || undefined,
    }),
    onSuccess: () => { setShowAddForm(false); setAddForm({ question: '', expectedDocumentId: '', expectedChunkIndex: '', goldenAnswer: '' }); casesQuery.refetch(); },
  });

  const updateMutation = useMutation({
    mutationFn: () => updateEvalCase(datasetId, editingId!, {
      question: editForm.question,
      expectedDocumentId: editForm.expectedDocumentId || undefined,
      expectedChunkIndex: editForm.expectedChunkIndex ? parseInt(editForm.expectedChunkIndex) : undefined,
      goldenAnswer: editForm.goldenAnswer || undefined,
    }),
    onSuccess: () => { setEditingId(null); casesQuery.refetch(); },
  });

  const deleteMutation = useMutation({
    mutationFn: (caseId: string) => deleteEvalCase(datasetId, caseId),
    onSuccess: () => casesQuery.refetch(),
  });

  const importMutation = useMutation({
    mutationFn: (items: Array<{ question: string; expectedDocumentId?: string; expectedChunkIndex?: number; goldenAnswer?: string }>) =>
      bulkImportEvalCases(datasetId, items),
    onSuccess: () => casesQuery.refetch(),
  });

  const generateMutation = useMutation({
    mutationFn: () => {
      if (!genKbId) throw new Error('Select a knowledge base');
      return generateEvalCases(datasetId, {
        knowledgeBaseId: genKbId,
        documentIds: genDocIds,
        countPerDocument: genCount,
        generateAnswers: genAnswers,
      });
    },
    onSuccess: (result) => {
      setShowGenerate(false);
      casesQuery.refetch();
      alert(`Generated ${result.generatedCount} cases`);
    },
  });

  const kbQuery = useQuery({
    queryKey: ['knowledge-bases', tenantId],
    queryFn: () => listKnowledgeBases(tenantId ?? 'default-tenant'),
    enabled: !!tenantId,
  });
  const docsQuery = useQuery({
    queryKey: ['knowledge-documents-for-gen', genKbId],
    queryFn: () => listKnowledgeDocuments(genKbId),
    enabled: !!genKbId,
  });

  const startEdit = (c: EvalCase) => {
    setEditingId(c.id);
    setEditForm({
      question: c.question,
      expectedDocumentId: c.expectedDocumentId || '',
      expectedChunkIndex: c.expectedChunkIndex != null ? String(c.expectedChunkIndex) : '',
      goldenAnswer: c.goldenAnswer || '',
    });
  };

  const handleExport = () => {
    const data = cases.map(c => ({
      question: c.question,
      expectedDocumentId: c.expectedDocumentId,
      expectedChunkIndex: c.expectedChunkIndex,
      goldenAnswer: c.goldenAnswer,
    }));
    const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `eval-cases-${datasetId}.json`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const handleImport = () => {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = '.json';
    input.onchange = async (e) => {
      const file = (e.target as HTMLInputElement).files?.[0];
      if (!file) return;
      const text = await file.text();
      try {
        const items = JSON.parse(text);
        importMutation.mutate(items);
      } catch { alert('Invalid JSON file'); }
    };
    input.click();
  };

  return (
    <div className="tabPanel">
      <div className="buttonRow" style={{ justifyContent: 'flex-start' }}>
        <button className="primaryButton inline" onClick={() => setShowAddForm(!showAddForm)}>+ Add Case</button>
        <button className="compactButton" onClick={handleImport}><Upload size={14} /> Import</button>
        <button className="compactButton" onClick={handleExport}><Download size={14} /> Export</button>
        <button className="compactButton" onClick={() => setShowGenerate(!showGenerate)}>Generate from KB</button>
      </div>

      {showAddForm && (
        <div className="uploadPanel" style={{ marginBottom: 12 }}>
          <div className="formGrid">
            <label>Question <input value={addForm.question} onChange={e => setAddForm(p => ({ ...p, question: e.target.value }))} /></label>
            <label>Expected Doc ID <input value={addForm.expectedDocumentId} onChange={e => setAddForm(p => ({ ...p, expectedDocumentId: e.target.value }))} /></label>
            <label>Chunk Index <input value={addForm.expectedChunkIndex} onChange={e => setAddForm(p => ({ ...p, expectedChunkIndex: e.target.value }))} /></label>
            <label>Golden Answer <input value={addForm.goldenAnswer} onChange={e => setAddForm(p => ({ ...p, goldenAnswer: e.target.value }))} /></label>
          </div>
          <div className="buttonRow">
            <button className="primaryButton inline" onClick={() => createMutation.mutate()} disabled={!addForm.question.trim()}>Save</button>
            <button className="secondaryButton" onClick={() => setShowAddForm(false)}>Cancel</button>
          </div>
        </div>
      )}

      {showGenerate && (
        <div className="uploadPanel" style={{ marginBottom: 12 }}>
          <div className="formGrid">
            <label>Knowledge Base
              <select value={genKbId} onChange={e => { setGenKbId(e.target.value); setGenDocIds([]); }}>
                <option value="">Select KB</option>
                {(kbQuery.data ?? []).map(kb => <option key={kb.id} value={kb.id}>{kb.name}</option>)}
              </select>
            </label>
            <label>Count per document <input type="number" value={genCount} onChange={e => setGenCount(parseInt(e.target.value) || 1)} min={1} max={10} /></label>
            <label style={{ display: 'flex', alignItems: 'center', gap: 6, marginTop: 22 }}>
              <input type="checkbox" checked={genAnswers} onChange={e => setGenAnswers(e.target.checked)} />
              Generate golden answers
            </label>
          </div>
          {genKbId && (
            <div style={{ marginTop: 8 }}>
              <label style={{ fontSize: 12, fontWeight: 600 }}>Documents:</label>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, marginTop: 4 }}>
                {(docsQuery.data ?? []).map(doc => (
                  <label key={doc.id} style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 13, cursor: 'pointer' }}>
                    <input type="checkbox" checked={genDocIds.includes(doc.id)}
                      onChange={e => setGenDocIds(prev => e.target.checked ? [...prev, doc.id] : prev.filter(id => id !== doc.id))} />
                    {doc.title}
                  </label>
                ))}
              </div>
            </div>
          )}
          <div className="buttonRow">
            <button className="primaryButton inline" onClick={() => generateMutation.mutate()} disabled={!genKbId || genDocIds.length === 0 || generateMutation.isPending}>
              Generate
            </button>
            <button className="secondaryButton" onClick={() => setShowGenerate(false)}>Close</button>
          </div>
        </div>
      )}

      <div className="chunkListCard">
        {casesQuery.isLoading ? (
          <div className="emptyState">Loading cases...</div>
        ) : cases.length === 0 ? (
          <div className="emptyState">No cases. Add one manually or generate from a KB.</div>
        ) : (
          <>
            <div className="chunkTable">
              <div className="chunkHeader">
                <span style={{ flex: 3 }}>Question</span>
                <span style={{ flex: 1 }}>Expected Doc</span>
                <span style={{ flex: 1 }}>Golden Answer</span>
                <span style={{ flex: 0, minWidth: 50 }}></span>
              </div>
              {visibleCases.map((c) => (
                <div key={c.id}>
                  {editingId === c.id ? (
                    <div className="uploadPanel" style={{ marginBottom: 8, padding: 8 }}>
                      <div className="formGrid">
                        <label>Question <input value={editForm.question} onChange={e => setEditForm(p => ({ ...p, question: e.target.value }))} /></label>
                        <label>Doc ID <input value={editForm.expectedDocumentId} onChange={e => setEditForm(p => ({ ...p, expectedDocumentId: e.target.value }))} /></label>
                        <label>Chunk <input value={editForm.expectedChunkIndex} onChange={e => setEditForm(p => ({ ...p, expectedChunkIndex: e.target.value }))} /></label>
                        <label>Golden Answer <input value={editForm.goldenAnswer} onChange={e => setEditForm(p => ({ ...p, goldenAnswer: e.target.value }))} /></label>
                      </div>
                      <div className="buttonRow">
                        <button className="primaryButton inline" onClick={() => updateMutation.mutate()}>Save</button>
                        <button className="secondaryButton" onClick={() => setEditingId(null)}>Cancel</button>
                      </div>
                    </div>
                  ) : (
                    <div className="chunkRow" style={{ cursor: 'pointer' }} onClick={() => startEdit(c)}>
                      <span style={{ flex: 3, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{c.question}</span>
                      <span style={{ flex: 1, fontSize: 12, color: '#64748b' }}>{c.expectedDocumentId ? c.expectedDocumentId.substring(0, 8) + '…' : '-'}</span>
                      <span style={{ flex: 1, fontSize: 12, color: '#64748b', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{c.goldenAnswer || '-'}</span>
                      <button className="compactButton deleteButton" title="Delete case"
                        onClick={(e) => { e.stopPropagation(); if (window.confirm('Delete this case?')) deleteMutation.mutate(c.id); }}>
                        <Trash2 size={14} />
                      </button>
                    </div>
                  )}
                </div>
              ))}
            </div>
            {totalPages > 1 && (
              <div className="pagination">
                <button disabled={currentPage === 0} onClick={() => setPage(currentPage - 1)}>← Prev</button>
                <span>{currentPage + 1} / {totalPages}</span>
                <button disabled={currentPage >= totalPages - 1} onClick={() => setPage(currentPage + 1)}>Next →</button>
              </div>
            )}
          </>
        )}
      </div>
    </div>
  );
}
