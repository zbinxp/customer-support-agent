import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getEvalRun, getEvalRunResults as fetchResults } from '../api';
import type { EvalCaseResult, EvalRun } from '../types';

function shortId(id: string) { return id.substring(0, 8); }
function fmt(v: number | null | undefined, decimals = 3) { return v != null ? v.toFixed(decimals) : '-'; }
function pct(v: number | null | undefined) { return v != null ? (v * 100).toFixed(0) + '%' : '-'; }

export default function EvalRunResults({ runId, initialResults }: { runId: string; initialResults?: EvalCaseResult[] }) {
  const [expanded, setExpanded] = useState<string | null>(null);

  const runQuery = useQuery({
    queryKey: ['eval-run', runId],
    queryFn: () => getEvalRun(runId),
  });
  const run = runQuery.data;

  const resultsQuery = useQuery({
    queryKey: ['eval-run-results', runId],
    queryFn: () => fetchResults(runId),
    enabled: !initialResults,
  });
  const results = initialResults ?? resultsQuery.data ?? [];

  const metrics = (run?.metrics ?? {}) as Record<string, number>;
  const top1Color = (metrics.top1HitRate ?? 0) >= 0.8 ? '#16a34a' : (metrics.top1HitRate ?? 0) >= 0.5 ? '#ca8a04' : '#dc2626';
  const topKColor = (metrics.topKHitRate ?? 0) >= 0.8 ? '#16a34a' : (metrics.topKHitRate ?? 0) >= 0.5 ? '#ca8a04' : '#dc2626';

  if (results.length === 0 && !runQuery.isLoading) {
    return <div className="emptyState" style={{ marginTop: 12 }}>No results yet.</div>;
  }

  return (
    <div className="evalReport">
      {/* Metrics Summary */}
      <div className="evalSummaryStats">
        <div className="evalStatCard">
          <span className="evalStatValue" style={{ color: top1Color }}>{pct(metrics.top1HitRate)}</span>
          <span className="evalStatLabel">Top-1 Hit Rate</span>
          <span className="evalStatDetail">First result matches expected</span>
        </div>
        <div className="evalStatCard">
          <span className="evalStatValue" style={{ color: topKColor }}>{pct(metrics.topKHitRate)}</span>
          <span className="evalStatLabel">Top-{String(run?.config?.topK ?? '?')} Hit Rate</span>
          <span className="evalStatDetail">{metrics.topKHits ?? '?'}/{run?.totalCases ?? '?'} cases</span>
        </div>
        <div className="evalStatCard">
          <span className="evalStatValue" style={{ color: '#2563eb' }}>{fmt(metrics.mrr, 2)}</span>
          <span className="evalStatLabel">MRR</span>
          <span className="evalStatDetail">Mean Reciprocal Rank</span>
        </div>
        <div className="evalStatCard">
          <span className="evalStatValue" style={{ color: '#2563eb' }}>{fmt(metrics.ndcg, 2)}</span>
          <span className="evalStatLabel">NDCG</span>
          <span className="evalStatDetail">Normalized Discounted Gain</span>
        </div>
        <div className="evalStatCard">
          <span className="evalStatValue" style={{ color: (metrics.avgFaithfulness ?? 0) >= 4 ? '#16a34a' : '#ca8a04' }}>{fmt(metrics.avgFaithfulness, 1)}</span>
          <span className="evalStatLabel">Faithfulness</span>
          <span className="evalStatDetail">LLM Judge (1-5)</span>
        </div>
        <div className="evalStatCard">
          <span className="evalStatValue" style={{ color: (metrics.avgRelevance ?? 0) >= 4 ? '#16a34a' : '#ca8a04' }}>{fmt(metrics.avgRelevance, 1)}</span>
          <span className="evalStatLabel">Relevance</span>
          <span className="evalStatDetail">LLM Judge (1-5)</span>
        </div>
      </div>

      {/* Per-Case Results */}
      <div className="evalCaseResults">
        {results.map((r, i) => (
          <div key={r.id} className={`evalCaseResultCard ${r.topKHit ? 'evalResultPass' : 'evalResultFail'} ${expanded === r.id ? 'expanded' : ''}`}>
            <div className="evalResultHeader" onClick={() => setExpanded(expanded === r.id ? null : r.id)} role="button" tabIndex={0}>
              <div className="evalResultQ">
                <span className="evalResultIndex">#{i + 1}</span>
                <strong>{r.question}</strong>
              </div>
              <div className="evalResultBadges">
                <span className={`statusBadge ${r.top1Hit ? 'badgeOk' : 'badgeFail'}`}>{r.top1Hit ? 'Top-1' : 'MISS'}</span>
                <span className={`statusBadge ${r.topKHit ? 'badgeOk' : 'badgeFail'}`}>{r.topKHit ? 'Top-K' : 'MISS'}</span>
                {r.faithfulnessScore != null && <span className="statusBadge badgeOk">F:{fmt(r.faithfulnessScore, 1)}</span>}
                {r.errorMessage && <span className="statusBadge badgeFail">ERR</span>}
                <span className={`evalExpandIcon ${expanded === r.id ? 'open' : ''}`}>&#9660;</span>
              </div>
            </div>

            {expanded === r.id && (
              <div className="evalResultDetail">
                <div className="evalResultMeta">
                  <span><strong>MRR:</strong> {fmt(r.mrr)}</span>
                  <span><strong>NDCG:</strong> {fmt(r.ndcg)}</span>
                  <span><strong>Latency:</strong> {r.latencyMs}ms</span>
                  {r.goldenAnswer && <span><strong>Golden:</strong> {r.goldenAnswer.substring(0, 100)}</span>}
                </div>

                {r.retrievedChunks && r.retrievedChunks.length > 0 && (
                  <div className="evalRetrievedList">
                    <div className="evalRetrievedHeader">
                      <span>#</span>
                      <span>Section</span>
                      <span>Score</span>
                    </div>
                    {(r.retrievedChunks as Array<Record<string, unknown>>).slice(0, 5).map((chunk, ci) => (
                      <div key={ci} className="evalRetrievedRow">
                        <span>#{String(chunk.chunkIndex ?? '?')}</span>
                        <strong>{String(chunk.content ?? '').substring(0, 80)}</strong>
                        <span>{fmt(Number(chunk.score ?? 0))}</span>
                      </div>
                    ))}
                  </div>
                )}

                {r.generatedAnswer && (
                  <div className="chunkDetailRow">
                    <strong>Generated Answer:</strong>
                    <pre>{r.generatedAnswer}</pre>
                  </div>
                )}

                {r.judgeReasoning && (
                  <div className="chunkDetailRow">
                    <strong>Judge Reasoning:</strong>
                    <pre>{r.judgeReasoning}</pre>
                  </div>
                )}

                {r.errorMessage && (
                  <div className="chunkDetailRow">
                    <strong>Error:</strong>
                    <pre style={{ color: '#dc2626' }}>{r.errorMessage}</pre>
                  </div>
                )}
              </div>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}
