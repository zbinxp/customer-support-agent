# RAG Evaluation System

**Date:** 2026-07-06
**Status:** Approved Design

## Overview

Production-level RAG evaluation system with persistent datasets, retrieval and generation metrics, LLM-as-Judge scoring, and historical run comparison. The eval module is independent of Knowledge Bases — it references KBs by ID but is not a sub-feature of any single KB.

## Goals

- Persistent golden dataset management with versioning
- Cross-KB and KB-independent evaluation
- Retrieval metrics: Hit Rate, MRR, NDCG, Recall@K
- Generation metrics: Faithfulness, Answer Relevance (LLM-as-Judge)
- Historical run tracking and side-by-side comparison
- Real-time run progress in the UI

## Data Model

Four new database tables, all prefixed `eval_`:

### eval_dataset

| Column | Type | Notes |
|---|---|---|
| id | UUID | PK |
| name | VARCHAR(255) | Human-readable name, e.g. "Support FAQ V2" |
| description | TEXT | |
| tenant_id | VARCHAR(100) | |
| tags | TEXT[] | Filterable labels |
| created_at | TIMESTAMP | |
| updated_at | TIMESTAMP | |

### eval_case

| Column | Type | Notes |
|---|---|---|
| id | UUID | PK |
| dataset_id | UUID | FK → eval_dataset(id) ON DELETE CASCADE |
| question | TEXT | User query |
| expected_document_id | UUID | Optional — for retrieval eval |
| expected_chunk_index | INT | Optional |
| golden_answer | TEXT | Ground truth answer for generation eval |
| metadata | JSONB | |
| sort_order | INT | Display ordering |
| created_at | TIMESTAMP | |
| updated_at | TIMESTAMP | |

### eval_run

| Column | Type | Notes |
|---|---|---|
| id | UUID | PK |
| dataset_id | UUID | FK → eval_dataset(id) |
| tenant_id | VARCHAR(100) | |
| name | VARCHAR(255) | e.g. "After chunk_size=150 change" |
| knowledge_base_ids | UUID[] | Array — empty means generation-only eval |
| status | VARCHAR(20) | PENDING / RUNNING / COMPLETED / FAILED |
| config | JSONB | topK, chunkSize, overlap, evalMode, etc. |
| metrics | JSONB | Aggregated: top1HitRate, topKHitRate, mrr, ndcg, avgFaithfulness, avgRelevance |
| total_cases | INT | |
| passed_cases | INT | |
| failed_cases | INT | |
| duration_ms | BIGINT | |
| created_at | TIMESTAMP | |
| completed_at | TIMESTAMP | |

### eval_case_result

| Column | Type | Notes |
|---|---|---|
| id | UUID | PK |
| run_id | UUID | FK → eval_run(id) ON DELETE CASCADE |
| case_id | UUID | FK → eval_case(id) |
| question | TEXT | Denormalized for display |
| golden_answer | TEXT | Denormalized |
| retrieved_chunks | JSONB | Snapshot: [{chunkId, chunkIndex, score, retrievalScore, rerankScore}] |
| top1_hit | BOOLEAN | |
| topk_hit | BOOLEAN | |
| mrr | DOUBLE | Reciprocal rank of first relevant hit |
| ndcg | DOUBLE | NDCG@K with binary relevance |
| recall_at_k | DOUBLE | |
| generated_answer | TEXT | LLM answer from retrieved context (Generation mode) |
| faithfulness_score | DOUBLE | 1-5 from LLM Judge |
| answer_relevance_score | DOUBLE | 1-5 from LLM Judge |
| judge_reasoning | TEXT | LLM Judge's rationale |
| latency_ms | BIGINT | |
| created_at | TIMESTAMP | |

### Relationship Diagram

```
eval_dataset ──1:N──→ eval_case
     │
     └─── eval_run ──1:N──→ eval_case_result
```

Eval references KnowledgeBase through `knowledge_base_ids[]` (array, no FK) to maintain independence.

## Architecture

### Backend Components

**New Services:**

| Service | Responsibility |
|---|---|
| `EvalDatasetService` | CRUD for datasets and cases; import/export |
| `EvalRunService` | Orchestrate eval runs: iterate cases → search → compute metrics → optionally call LLM Judge |
| `EvalMetricsCalculator` | Compute MRR, NDCG, Recall@K from retrieved chunks |
| `EvalJudgeService` | LLM-as-Judge: build prompt, call DeepSeek via existing `OpenAiCompatibleChatModelClient`, parse structured JSON response |

**Reused Components:**
- `KnowledgeBaseService.searchWithTrace()` — retrieval pipeline (no change needed)
- `OpenAiCompatibleChatModelClient` — DeepSeek for LLM Judge (no change needed)

**New Controller:**

`EvalController` at `/api/eval`:

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/eval/datasets` | List datasets |
| POST | `/api/eval/datasets` | Create dataset |
| GET | `/api/eval/datasets/{id}` | Get dataset with cases |
| PUT | `/api/eval/datasets/{id}` | Update dataset metadata |
| DELETE | `/api/eval/datasets/{id}` | Delete dataset (cascade cases) |
| POST | `/api/eval/datasets/{id}/cases` | Bulk upsert cases |
| DELETE | `/api/eval/datasets/{id}/cases/{caseId}` | Delete single case |
| POST | `/api/eval/datasets/{id}/runs` | Start a new eval run |
| GET | `/api/eval/runs` | List all runs (with filters) |
| GET | `/api/eval/runs/{id}` | Get run summary + results |
| GET | `/api/eval/runs/{id}/results` | Get per-case results |
| POST | `/api/eval/runs/compare` | Compare two or more runs |

### Frontend Components

**New Route:** `/eval`

**New Page Components:**

| Component | Description |
|---|---|
| `EvalPage` | Root page, contains Datasets / All Runs tabs |
| `EvalDatasetsTab` | Dataset list with create/delete/select |
| `EvalDatasetDetail` | Per-dataset view with Cases / Run Eval / History tabs |
| `EvalCaseList` | Browse, add, edit, reorder, import/export cases |
| `EvalCaseEditor` | Inline or modal editor for a single case |
| `EvalRunConfig` | KB selector, parameter config, mode selection |
| `EvalRunProgress` | Progress bar + live metrics during a run |
| `EvalRunResults` | Summary metrics cards + per-case result list |
| `EvalRunCompare` | Side-by-side metric comparison of 2+ runs |
| `EvalAllRuns` | Global run history table with filters |

**API Functions (frontend `api.ts`):**

```
getEvalDatasets, createEvalDataset, getEvalDataset, updateEvalDataset, deleteEvalDataset
getEvalCases, createEvalCase, updateEvalCase, deleteEvalCase, bulkImportEvalCases
startEvalRun, getEvalRun, listEvalRuns, getEvalRunResults
compareEvalRuns
```

### Navigation Structure

```
Sidebar: ... | Eval | ...

  Eval Page
  ├── Datasets Tab (default)
  │   └── Dataset Card → Detail View
  │       ├── Cases subtab
  │       │   ├── Case list (sortable, editable)
  │       │   ├── Add case / bulk import
  │       │   └── Export JSON
  │       ├── Run Eval subtab
  │       │   ├── KB selector (multi-select)
  │       │   ├── Parameter config (topK, chunkSize, overlap)
  │       │   ├── Mode toggle (Retrieval / Retrieval+Generation)
  │       │   └── Run button → progress → results
  │       └── History subtab
  │           └── Run list for this dataset
  └── All Runs Tab
      └── Global run history table + compare
```

## Eval Run Flow

1. User selects a dataset, switches to "Run Eval" subtab
2. Configures: KBs, topK, chunk/overlap, Retrieval Only vs Retrieval+Generation
3. Clicks "Run Eval"
4. Backend creates an `eval_run` record (status=PENDING)
5. For each case in the dataset:
   a. Calls `KnowledgeBaseService.searchWithTrace()` for retrieval
   b. Computes retrieval metrics (top1Hit, topKHit, MRR, NDCG, Recall)
   c. If Generation mode: uses retrieved chunks + golden answer to build prompt, calls LLM Judge via DeepSeek
   d. Parses structured JSON response for faithfulness/relevance scores
   e. Saves `eval_case_result`
6. Updates run status to COMPLETED with aggregated metrics
7. Frontend polls or receives results, displays summary + per-case breakdown

## LLM Judge

**Model:** Existing DeepSeek integration (`OpenAiCompatibleChatModelClient`)
**Output format:** Structured JSON via prompt instruction (not tool-call, to keep it simple):

```json
{
  "faithfulness_score": 4,
  "faithfulness_reasoning": "All claims are directly supported by the retrieved context. No hallucination detected.",
  "answer_relevance_score": 5,
  "relevance_reasoning": "The answer directly addresses the user's question about package tracking.",
  "overall_score": 4.5
}
```

**Scoring:** 1-5 scale (1=completely wrong, 5=perfect)

## Comparison View

The `RunCompare` endpoint accepts 2+ run IDs and returns their metrics side-by-side:

```
           chunk=120, topK=5    chunk=200, topK=3    Δ
HR@5       84%                  71%                  +13%
MRR        0.72                 0.58                 +0.14
NDCG@5     0.81                 0.65                 +0.16
Faith.     4.3                  4.1                  +0.2
```

## Implementation Order

1. Database schema (Flyway migration for `eval_*` tables)
2. Store interfaces + JDBC implementations
3. Service: `EvalDatasetService` (CRUD)
4. Service: `EvalMetricsCalculator` (MRR, NDCG)
5. Service: `EvalJudgeService` (LLM prompt + parsing)
6. Service: `EvalRunService` (orchestration)
7. Controller: `EvalController`
8. Frontend: API functions
9. Frontend: Routes + navigation
10. Frontend: EvalPage + DatasetsTab + DatasetDetail
11. Frontend: CaseList + CaseEditor
12. Frontend: RunConfig + RunProgress + RunResults
13. Frontend: AllRuns + RunCompare
14. Tests

## Out of Scope (Future)

- CI/CD integration (running eval on deploy)
- Synthetic case generation from documents
- Custom judge prompts / rubric configuration
- A/B test mode (run two configs simultaneously)
- Alerts on metric regression
