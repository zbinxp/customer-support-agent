CREATE TABLE IF NOT EXISTS model_provider (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    capability VARCHAR(50) NOT NULL DEFAULT 'chat',
    provider_type VARCHAR(50) NOT NULL,
    base_url VARCHAR(500) NOT NULL,
    api_key TEXT,
    model_name VARCHAR(255) NOT NULL,
    timeout_ms INT NOT NULL DEFAULT 60000,
    temperature DOUBLE PRECISION NOT NULL DEFAULT 0.2,
    max_tokens INT NOT NULL DEFAULT 1024,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    tenant_id VARCHAR(100) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);
