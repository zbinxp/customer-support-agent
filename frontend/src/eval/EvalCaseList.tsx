import { useEffect, useState, useMemo } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Plus, Trash2, Download, Upload, Sparkles, Search, ChevronDown, X } from 'lucide-react';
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

const PAGE_SIZE = 20;

function shortId(id: string) { return id.substring(0, 8); }

export default function EvalCaseList({ datasetId, tenantId }: { datasetId: string; tenantId?: string }) {
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [expandedId, setExpandedId] = useState<string | null>(null);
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

  const filtered = useMemo(() => {
    if (!search.trim()) return cases;
    const q = search.toLowerCase();
    return cases.filter(c =>
      c.question.toLowerCase().includes(q) ||
      (c.goldenAnswer && c.goldenAnswer.toLowerCase().includes(q))
    );
  }, [cases, search]);

  const totalPages = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE));
  const currentPage = Math.min(page, totalPages - 1);
  const visibleCases = filtered.slice(currentPage * PAGE_SIZE, (currentPage + 1) * PAGE_SIZE);

  useEffect(() => { setPage(0); setExpandedId(null); }, [datasetId]);

  const createMutation = useMutation({
    mutationFn: () => createEvalCase(datasetId, {
      question: addForm.question,
      expectedDocumentId: addForm.expectedDocumentId || undefined,
      expectedChunkIndex: addForm.expectedChunkIndex ? parseInt(addForm.expectedChunkIndex) : undefined,
      goldenAnswer: addForm.goldenAnswer || undefined,
    }),
    onSuccess: () => {
      setShowAddForm(false);
      setAddForm({ question: '', expectedDocumentId: '', expectedChunkIndex: '', goldenAnswer: '' });
      casesQuery.refetch();
    },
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
    },
  });

  const kbQuery = useQuery({
    queryKey: ['knowledge-bases', tenantId],
    queryFn: () => listKnowledgeBases(tenantId ?? 'default-tenant'),
    enabled: !!tenantId,
  });
  const docsQuery = useQuery({
    queryKey: ['eval-gen-docs', genKbId],
    queryFn: () => listKnowledgeDocuments(genKbId),
    enabled: !!genKbId,
  });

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
    <div className="evCases">
      {/* Toolbar */}
      <div className="evCasesToolbar">
        <div className="evCasesSearch">
          <Search size={15} />
          <input
            value={search}
            onChange={e => { setSearch(e.target.value); setPage(0); }}
            placeholder="Search questions or golden answers…"
          />
          {search && <button className="evCasesSearchClear" onClick={() => setSearch('')}><X size={14} /></button>}
        </div>
        <div className="evCasesActions">
          <button className="evBtn evBtnPrimary" onClick={() => setShowAddForm(!showAddForm)}>
            <Plus size={15} /> Add Case
          </button>
          <div className="evBtnGroup">
            <button className="evBtn" onClick={handleImport} title="Import JSON"><Upload size={15} /></button>
            <button className="evBtn" onClick={handleExport} title="Export JSON"><Download size={15} /></button>
          </div>
          <button className="evBtn" onClick={() => setShowGenerate(!showGenerate)}>
            <Sparkles size={15} /> Generate
          </button>
        </div>
      </div>

      {/* Stats bar */}
      <div className="evCasesStats">
        <span>{filtered.length} case{filtered.length !== 1 ? 's' : ''}</span>
        {search && <span>· filtered from {cases.length}</span>}
        <span className="evCasesStatSep">·</span>
        <span>{cases.filter(c => c.goldenAnswer).length} with golden answers</span>
      </div>

      {/* Add form */}
      {showAddForm && (
        <div className="evCasesForm">
          <div className="evCasesFormFields">
            <input value={addForm.question} onChange={e => setAddForm(p => ({ ...p, question: e.target.value }))} placeholder="Question *" />
            <input value={addForm.expectedDocumentId} onChange={e => setAddForm(p => ({ ...p, expectedDocumentId: e.target.value }))} placeholder="Expected Doc ID (optional)" />
            <input value={addForm.expectedChunkIndex} onChange={e => setAddForm(p => ({ ...p, expectedChunkIndex: e.target.value }))} placeholder="Chunk Index (optional)" />
            <input value={addForm.goldenAnswer} onChange={e => setAddForm(p => ({ ...p, goldenAnswer: e.target.value }))} placeholder="Golden Answer (optional)" />
          </div>
          <div className="evCasesFormActions">
            <button className="evBtn evBtnPrimary" onClick={() => createMutation.mutate()} disabled={!addForm.question.trim()}>Save</button>
            <button className="evBtn" onClick={() => setShowAddForm(false)}>Cancel</button>
          </div>
        </div>
      )}

      {/* Generate form */}
      {showGenerate && (
        <div className="evCasesForm">
          <div className="evCasesFormFields" style={{ gridTemplateColumns: '1fr 1fr' }}>
            <select value={genKbId} onChange={e => { setGenKbId(e.target.value); setGenDocIds([]); }}>
              <option value="">Select Knowledge Base</option>
              {(kbQuery.data ?? []).map(kb => <option key={kb.id} value={kb.id}>{kb.name}</option>)}
            </select>
            <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
              <label style={{ fontSize: 13, whiteSpace: 'nowrap' }}>Per doc:</label>
              <input type="number" value={genCount} onChange={e => setGenCount(parseInt(e.target.value) || 1)} min={1} max={10} style={{ width: 80 }} />
              <label style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 13 }}>
                <input type="checkbox" checked={genAnswers} onChange={e => setGenAnswers(e.target.checked)} />
                Generate answers
              </label>
            </div>
          </div>
          {genKbId && (
            <div className="evCasesGenDocs">
              {(docsQuery.data ?? []).map(doc => (
                <label key={doc.id} className={`evCasesGenDoc ${genDocIds.includes(doc.id) ? 'selected' : ''}`}>
                  <input type="checkbox" checked={genDocIds.includes(doc.id)}
                    onChange={e => setGenDocIds(prev => e.target.checked ? [...prev, doc.id] : prev.filter(id => id !== doc.id))} />
                  {doc.title}
                </label>
              ))}
              {(docsQuery.data ?? []).length === 0 && <span className="evCasesEmptySmall">No documents in this KB.</span>}
            </div>
          )}
          <div className="evCasesFormActions">
            <button className="evBtn evBtnPrimary" onClick={() => generateMutation.mutate()} disabled={!genKbId || genDocIds.length === 0 || generateMutation.isPending}>
              Generate {genDocIds.length > 0 ? `${genDocIds.length * genCount} cases` : ''}
            </button>
            <button className="evBtn" onClick={() => setShowGenerate(false)}>Close</button>
          </div>
        </div>
      )}

      {/* Cases list */}
      <div className="evCasesList">
        {casesQuery.isLoading ? (
          <div className="evCasesEmpty">
            <div className="evCasesEmptySpinner" />
            <span>Loading cases…</span>
          </div>
        ) : filtered.length === 0 ? (
          <div className="evCasesEmpty">
            {search ? 'No cases match your search.' : 'No test cases yet. Add one or generate from a knowledge base.'}
          </div>
        ) : (
          <>
            {visibleCases.map((c) => {
              const isOpen = expandedId === c.id;
              return (
                <div key={c.id} className={`evCaseRow ${isOpen ? 'open' : ''}`}>
                  <div className="evCaseRowMain" onClick={() => setExpandedId(isOpen ? null : c.id)} role="button" tabIndex={0}>
                    <div className="evCaseRowIndex">{cases.indexOf(c) + 1}</div>
                    <div className="evCaseRowBody">
                      <div className="evCaseRowQuestion">{c.question}</div>
                      <div className="evCaseRowMeta">
                        {c.expectedDocumentId && (
                          <span className="evDocTag">{shortId(c.expectedDocumentId)}{c.expectedChunkIndex != null ? ` #${c.expectedChunkIndex}` : ''}</span>
                        )}
                        {c.goldenAnswer && <span className="evHasAnswer">Has golden answer</span>}
                      </div>
                    </div>
                    <button className="evCaseRowDelete" title="Delete"
                      onClick={(e) => { e.stopPropagation(); if (window.confirm('Delete this case?')) deleteMutation.mutate(c.id); }}>
                      <Trash2 size={13} />
                    </button>
                    <ChevronDown size={15} className={`evCaseRowChevron ${isOpen ? 'open' : ''}`} />
                  </div>

                  {isOpen && (
                    <div className="evCaseRowDetail">
                      <div className="evCaseRowDetailGrid">
                        <div className="evCaseRowDetailField">
                          <label>Expected Document</label>
                          <code>{c.expectedDocumentId || '—'}</code>
                        </div>
                        <div className="evCaseRowDetailField">
                          <label>Expected Chunk</label>
                          <code>{c.expectedChunkIndex != null ? `#${c.expectedChunkIndex}` : '—'}</code>
                        </div>
                        <div className="evCaseRowDetailField">
                          <label>Created</label>
                          <span>{new Date(c.createdAt).toLocaleString()}</span>
                        </div>
                        <div className="evCaseRowDetailField">
                          <label>Updated</label>
                          <span>{new Date(c.updatedAt).toLocaleString()}</span>
                        </div>
                      </div>
                      {c.goldenAnswer && (
                        <div className="evCaseRowDetailBlock">
                          <label>Golden Answer</label>
                          <p>{c.goldenAnswer}</p>
                        </div>
                      )}
                    </div>
                  )}
                </div>
              );
            })}

            {totalPages > 1 && (
              <div className="evCasesPagination">
                <button disabled={currentPage === 0} onClick={() => setPage(currentPage - 1)}>← Prev</button>
                <div className="evCasesPageInfo">
                  {Array.from({ length: Math.min(totalPages, 5) }, (_, i) => {
                    let pageNum: number;
                    if (totalPages <= 5) {
                      pageNum = i;
                    } else if (currentPage <= 2) {
                      pageNum = i;
                    } else if (currentPage >= totalPages - 3) {
                      pageNum = totalPages - 5 + i;
                    } else {
                      pageNum = currentPage - 2 + i;
                    }
                    return (
                      <button key={pageNum} className={pageNum === currentPage ? 'active' : ''} onClick={() => setPage(pageNum)}>
                        {pageNum + 1}
                      </button>
                    );
                  })}
                </div>
                <button disabled={currentPage >= totalPages - 1} onClick={() => setPage(currentPage + 1)}>Next →</button>
              </div>
            )}
          </>
        )}
      </div>
    </div>
  );
}
