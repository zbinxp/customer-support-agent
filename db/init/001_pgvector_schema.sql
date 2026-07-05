CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS knowledge_base (
    id UUID PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_knowledge_base_tenant_id
    ON knowledge_base (tenant_id);

CREATE TABLE IF NOT EXISTS knowledge_document (
    id UUID PRIMARY KEY,
    knowledge_base_id UUID NOT NULL REFERENCES knowledge_base(id) ON DELETE CASCADE,
    tenant_id VARCHAR(128) NOT NULL,
    title VARCHAR(512) NOT NULL,
    source_type VARCHAR(64) NOT NULL,
    source_uri TEXT,
    status VARCHAR(64) NOT NULL,
    metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_knowledge_document_kb
    ON knowledge_document (knowledge_base_id);

CREATE INDEX IF NOT EXISTS idx_knowledge_document_tenant_kb
    ON knowledge_document (tenant_id, knowledge_base_id);

CREATE TABLE IF NOT EXISTS document_ingestion (
    id UUID PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL,
    knowledge_base_id UUID NOT NULL REFERENCES knowledge_base(id) ON DELETE CASCADE,
    document_id UUID REFERENCES knowledge_document(id) ON DELETE SET NULL,
    original_file_name VARCHAR(512) NOT NULL,
    content_type VARCHAR(255),
    file_size BIGINT NOT NULL DEFAULT 0,
    sha256 VARCHAR(128) NOT NULL,
    storage_path TEXT NOT NULL,
    source_type VARCHAR(64) NOT NULL,
    status VARCHAR(64) NOT NULL,
    current_stage VARCHAR(64) NOT NULL,
    error_message TEXT,
    error_stage VARCHAR(64),
    chunk_count INTEGER NOT NULL DEFAULT 0,
    embedded_chunk_count INTEGER NOT NULL DEFAULT 0,
    metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_document_ingestion_kb
    ON document_ingestion (knowledge_base_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_document_ingestion_document
    ON document_ingestion (document_id);

CREATE TABLE IF NOT EXISTS document_chunk (
    id UUID PRIMARY KEY,
    knowledge_base_id UUID NOT NULL REFERENCES knowledge_base(id) ON DELETE CASCADE,
    document_id UUID NOT NULL REFERENCES knowledge_document(id) ON DELETE CASCADE,
    tenant_id VARCHAR(128) NOT NULL,
    chunk_index INTEGER NOT NULL,
    section_title VARCHAR(512),
    content TEXT NOT NULL,
    token_count INTEGER NOT NULL DEFAULT 0,
    embedding_model VARCHAR(255),
    embedding_status VARCHAR(64) NOT NULL,
    embedding_latency_ms BIGINT NOT NULL DEFAULT 0,
    metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    embedding VECTOR,
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (document_id, chunk_index)
);

CREATE INDEX IF NOT EXISTS idx_document_chunk_document
    ON document_chunk (document_id, chunk_index);

CREATE INDEX IF NOT EXISTS idx_document_chunk_tenant_kb
    ON document_chunk (tenant_id, knowledge_base_id);

CREATE TABLE IF NOT EXISTS tenant_knowledge_base_config (
    id UUID PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL,
    purpose VARCHAR(64) NOT NULL,
    knowledge_base_id UUID REFERENCES knowledge_base(id) ON DELETE SET NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE (tenant_id, purpose)
);

CREATE INDEX IF NOT EXISTS idx_tenant_knowledge_base_config_enabled
    ON tenant_knowledge_base_config (tenant_id, purpose, enabled);

CREATE TABLE IF NOT EXISTS agent_run (
    id UUID PRIMARY KEY,
    conversation_id UUID,
    user_id VARCHAR(128) NOT NULL,
    status VARCHAR(64) NOT NULL,
    user_input TEXT,
    final_answer TEXT,
    usage_json JSONB,
    context_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_agent_run_user_status
    ON agent_run (user_id, status);

CREATE INDEX IF NOT EXISTS idx_agent_run_status_updated
    ON agent_run (status, updated_at);

CREATE TABLE IF NOT EXISTS agent_tool_call (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES agent_run(id) ON DELETE CASCADE,
    tool_name VARCHAR(255) NOT NULL,
    risk_level VARCHAR(64) NOT NULL,
    status VARCHAR(64) NOT NULL,
    input_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    output_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    error_message TEXT,
    requested_at TIMESTAMPTZ NOT NULL,
    approved_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_agent_tool_call_run
    ON agent_tool_call (run_id);

CREATE INDEX IF NOT EXISTS idx_agent_tool_call_waiting
    ON agent_tool_call (status, requested_at);

CREATE TABLE IF NOT EXISTS agent_run_event (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES agent_run(id) ON DELETE CASCADE,
    event_type VARCHAR(128) NOT NULL,
    message TEXT NOT NULL,
    payload_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_agent_run_event_run_created
    ON agent_run_event (run_id, created_at);

CREATE TABLE IF NOT EXISTS agent_child_workflow_execution (
    id UUID PRIMARY KEY,
    parent_run_id UUID NOT NULL REFERENCES agent_run(id) ON DELETE CASCADE,
    sequence_index INTEGER NOT NULL,
    workflow_name VARCHAR(128) NOT NULL,
    intent_type VARCHAR(64) NOT NULL,
    status VARCHAR(64) NOT NULL,
    input_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    output_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    facts_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    error_message TEXT,
    started_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE (parent_run_id, sequence_index)
);

CREATE INDEX IF NOT EXISTS idx_agent_child_workflow_execution_parent
    ON agent_child_workflow_execution (parent_run_id, sequence_index);
