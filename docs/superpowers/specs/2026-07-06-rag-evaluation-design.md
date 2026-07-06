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
| created_at | TIMESTAMP | |
| updated_at | TIMESTAMP | |

### eval_case

| Column | Type | Notes |
|---|---|---|
| id | UUID | PK |
| dataset_id | UUID | FK → eval_dataset(id) ON DELETE CASCADE |
| question | TEXT | User query |
| expected_document_id | UUID | Optional — references knowledge_document.id (no FK) |
| expected_chunk_index | INT | Optional |
| golden_answer | TEXT | Ground truth answer for generation eval; used for offline comparison, NOT as LLM Judge input |
| created_at | TIMESTAMP | |
| updated_at | TIMESTAMP | |

### eval_run

| Column | Type | Notes |
|---|---|---|
| id | UUID | PK |
| dataset_id | UUID | FK → eval_dataset(id) |
| tenant_id | VARCHAR(100) | |
| name | VARCHAR(255) | e.g. "After chunk_size=150 change" |
| knowledge_base_ids | UUID[] | Array of KB UUIDs. Empty array = retrieval is impossible — only "Generation Only" mode is available (requires golden_answer to be set on each case) |
| status | VARCHAR(20) | PENDING / RUNNING / COMPLETED / FAILED / CANCELLED |
| config | JSONB | topK, evalMode (RETRIEVAL_ONLY / GENERATION_ONLY / RETRIEVAL_PLUS_GENERATION) |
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
| faithfulness_score | DOUBLE | 1-5 from LLM Judge (NULL in RETRIEVAL_ONLY mode) |
| answer_relevance_score | DOUBLE | 1-5 from LLM Judge (NULL in RETRIEVAL_ONLY mode) |
| judge_reasoning | TEXT | LLM Judge's rationale |
| error_message | TEXT | If this case failed, reason for failure |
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
| GET | `/api/eval/datasets/{id}/cases` | List cases in dataset |
| POST | `/api/eval/datasets/{id}/cases` | Create a new case |
| PUT | `/api/eval/datasets/{id}/cases/{caseId}` | Update a case |
| DELETE | `/api/eval/datasets/{id}/cases/{caseId}` | Delete single case |
| POST | `/api/eval/datasets/{id}/cases/bulk` | Bulk import — replaces ALL cases in dataset with provided list |
| POST | `/api/eval/datasets/{id}/generate` | Auto-generate cases from KB documents |
| POST | `/api/eval/datasets/{id}/runs` | Start a new eval run |
| GET | `/api/eval/runs` | List all runs (with filters) |
| GET | `/api/eval/runs/{id}` | Get run summary + results |
| GET | `/api/eval/runs/{id}/results` | Get per-case results |
| POST | `/api/eval/runs/{id}/cancel` | Cancel a running run |
| DELETE | `/api/eval/runs/{id}` | Delete a run |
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
compareEvalRuns, deleteEvalRun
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
  │       │   ├── Parameter config (topK, run name)
  │       │   ├── Mode selector (Retrieval Only / Retrieval+Generation / Generation Only)
  │       │   └── Run button → progress → results
  │       └── History subtab
  │           └── Run list for this dataset
  └── All Runs Tab
      └── Global run history table + compare
```

## Building Golden Datasets

Three methods to create and populate test datasets:

### 1. Manual Creation (UI)
Users add cases one-by-one in the Cases subtab:
- Fill in question, expected doc ID, expected chunk index (optional), golden answer
- Useful for hand-crafted edge cases and expert-labeled ground truth

### 2. Bulk Import (JSON)
Users upload a JSON file of cases (see Import/export format below). Useful for migrating existing datasets or programmatically generated cases.

### 3. Auto-Generate from Knowledge Base (LLM)
Users select a KB + documents, and the system generates synthetic cases:

**Endpoint:** `POST /api/eval/datasets/{id}/generate`

**Request:**
```json
{
  "knowledgeBaseId": "uuid",
  "documentIds": ["uuid1", "uuid2"],
  "countPerDocument": 3,
  "generateAnswers": true
}
```

**Flow:**
1. Backend reads the selected documents and their chunks
2. For each chunk, calls DeepSeek with a prompt:
   ```
   Given the following document chunk, generate a realistic user question
   that would be answered by this content. Also generate the expected answer.

   Chunk: {chunk_content}
   Section: {section_title}

   Respond JSON:
   {"question": "...", "goldenAnswer": "..."}
   ```
3. Creates `eval_case` records with:
   - `question` = generated question
   - `expected_document_id` = the chunk's document ID
   - `expected_chunk_index` = the chunk's index
   - `golden_answer` = generated answer (if `generateAnswers: true`)
4. Returns the count of generated cases

**UI:** In the Cases subtab, a "Generate from KB" button opens a dialog:
- Select KB → select documents → set count per doc → toggle "Generate golden answers"
- After generation, cases appear in the list and can be reviewed/edited/deleted before running eval

## Eval Run Flow

1. User selects a dataset, switches to "Run Eval" subtab
2. Configures: KBs (multi-select), topK, name (optional label for this run), mode
   - **Modes:** RETRIEVAL_ONLY / RETRIEVAL_PLUS_GENERATION / GENERATION_ONLY
   - If no KBs selected: RETRIEVAL modes auto-disabled; only GENERATION_ONLY is available
   - chunk size/overlap are NOT configurable at run time — chunks are already stored at ingestion time
3. Clicks "Run Eval"
4. Backend creates an `eval_run` record (status=PENDING)
5. For each case in the dataset (sequentially, to control cost):
   a. If KBs are selected: calls `KnowledgeBaseService.searchWithTrace()` for retrieval
   b. Computes retrieval metrics: top1Hit, topKHit, MRR, NDCG, Recall@K
      - **Hit criterion:** A chunk is a "hit" if its document_id matches expected_document_id.
        If expected_chunk_index is also set, the chunk_index must match too.
      - top1Hit = true if the top-1 result meets the criterion
      - topKHit = true if any result in the top-K meets the criterion
      - MRR = 1/rank of the first result meeting the criterion (0 if none)
      - NDCG = computed with binary relevance (1 = chunk meets criterion, 0 = doesn't)
      - Recall@K = same as topKHit for single-relevant-chunk cases; reserved for future multi-relevance
   c. If generation mode:
      - RETRIEVAL_PLUS_GENERATION: retrieved chunks provide context. Calls LLM Judge for
        faithfulness (query + chunks + generated answer) and relevance (query + generated answer).
      - GENERATION_ONLY: no retrieval context exists. Only answer relevance is scored,
        based on the LLM's inherent knowledge. Faithfulness is stored as NULL.
   d. Saves `eval_case_result`
6. Updates run status to COMPLETED with aggregated metrics
7. Frontend polls or receives results, displays summary + per-case breakdown

**Concurrency:** A new run is rejected (400) if a RUNNING run already exists for the same dataset. Completed, Failed, or Cancelled runs do not block new runs.

**Cancellation:** A POST `/api/eval/runs/{id}/cancel` endpoint sets status to CANCELLED. The backend checks this flag between cases and stops processing if set.

**Failure handling:**
- If a single case fails (search timeout, judge API error, unparseable JSON), the case is **skipped** with an `error_message` saved. The run continues.
- The judge API call has **up to 2 automatic retries** with 1s backoff before marking the case as failed.
- If ALL cases fail, the run status is set to FAILED.
- A failed case does not contribute to aggregated metrics (denominator = total_cases - failed_cases).

**Pagination:** List endpoints (`GET /api/eval/datasets`, `GET /api/eval/runs`, `GET /api/eval/datasets/{id}/cases`) accept standard query params: `page` (0-based, default 0), `size` (default 20), `sort` (field name with optional `,asc`/`,desc`). The runs endpoint additionally filters by `dataset_id`, `status`, `from`/`to` date range.

**Import/export format:** Case export is a JSON array of case objects. Import accepts the same format and replaces ALL cases in the dataset:

```json
[
  {
    "question": "Where is my package?",
    "expectedDocumentId": "uuid-here",
    "expectedChunkIndex": 2,
    "goldenAnswer": "Your package is currently in transit..."
  }
]
```

## LLM Judge

**Model:** Existing DeepSeek integration (`OpenAiCompatibleChatModelClient`)
**Method:** Two separate judge calls per case (one for faithfulness, one for relevance), to avoid prompt mixing.

### Faithfulness Evaluation

The judge receives: **query** + **retrieved chunks** + **generated answer**.

```
You are an expert RAG evaluator. Score how well the generated answer
is grounded in the retrieved context.

## Query
{question}

## Retrieved Context (chunks)
{retrieved_chunks}

## Generated Answer
{generated_answer}

Rate 1-5:
1 = Major hallucination — claims not supported by any retrieved chunk
2 = Partial hallucination — some claims unsupported
3 = Mostly grounded — minor unsupported details
4 = Well grounded — all claims supported
5 = Fully grounded — answer uses only and exactly the retrieved context

Respond JSON:
{
  "score": 4,
  "reasoning": "All claims are directly supported..."
}
```

### Answer Relevance Evaluation

The judge receives: **query** + **generated answer** (no retrieved chunks, no golden answer).

```
You are an expert RAG evaluator. Score how well the generated answer
addresses the user's question.

## Query
{question}

## Generated Answer
{generated_answer}

Rate 1-5:
1 = Completely irrelevant
2 = Tangentially related
3 = Partially answers the query
4 = Mostly addresses the query
5 = Fully and precisely answers the query

Respond JSON:
{
  "score": 4,
  "reasoning": "The answer directly addresses..."
}
```

**Structured output:** Each judge call uses a prompt instructing JSON output (not tool-call). On unparseable response, retry up to 2 times. After 3 total failures for a single case, skip the case.

**The golden_answer is NOT part of any judge prompt.** It is stored for offline human review and for computing exact-match / semantic-similarity metrics in future iterations.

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
