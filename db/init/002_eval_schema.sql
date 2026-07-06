CREATE TABLE IF NOT EXISTS eval_dataset (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    tenant_id VARCHAR(100) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS eval_case (
    id UUID PRIMARY KEY,
    dataset_id UUID NOT NULL REFERENCES eval_dataset(id) ON DELETE CASCADE,
    question TEXT NOT NULL,
    expected_document_id UUID,
    expected_chunk_index INT,
    golden_answer TEXT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_eval_case_dataset_id ON eval_case(dataset_id);

CREATE TABLE IF NOT EXISTS eval_run (
    id UUID PRIMARY KEY,
    dataset_id UUID NOT NULL REFERENCES eval_dataset(id),
    tenant_id VARCHAR(100) NOT NULL,
    name VARCHAR(255),
    knowledge_base_ids UUID[],
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    config JSONB NOT NULL DEFAULT '{}',
    metrics JSONB NOT NULL DEFAULT '{}',
    total_cases INT NOT NULL DEFAULT 0,
    passed_cases INT NOT NULL DEFAULT 0,
    failed_cases INT NOT NULL DEFAULT 0,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    completed_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_eval_run_dataset_id ON eval_run(dataset_id);
CREATE INDEX IF NOT EXISTS idx_eval_run_status ON eval_run(status);

CREATE TABLE IF NOT EXISTS eval_case_result (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES eval_run(id) ON DELETE CASCADE,
    case_id UUID NOT NULL REFERENCES eval_case(id),
    question TEXT NOT NULL,
    golden_answer TEXT,
    retrieved_chunks JSONB,
    top1_hit BOOLEAN NOT NULL DEFAULT FALSE,
    topk_hit BOOLEAN NOT NULL DEFAULT FALSE,
    mrr DOUBLE PRECISION NOT NULL DEFAULT 0,
    ndcg DOUBLE PRECISION NOT NULL DEFAULT 0,
    recall_at_k DOUBLE PRECISION NOT NULL DEFAULT 0,
    generated_answer TEXT,
    faithfulness_score DOUBLE PRECISION,
    answer_relevance_score DOUBLE PRECISION,
    judge_reasoning TEXT,
    error_message TEXT,
    latency_ms BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_eval_case_result_run_id ON eval_case_result(run_id);
