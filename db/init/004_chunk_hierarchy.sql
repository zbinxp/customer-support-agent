-- Add hierarchy support to document_chunk
-- embedding_status is VARCHAR(64), not a PG enum, so no ALTER TYPE needed.
-- SKIPPED is used only in Java (ChunkEmbeddingStatus.SKIPPED) and stored as text.

ALTER TABLE document_chunk ADD COLUMN IF NOT EXISTS hierarchy_level VARCHAR(16) NOT NULL DEFAULT 'section';
ALTER TABLE document_chunk ADD COLUMN IF NOT EXISTS parent_chunk_id UUID REFERENCES document_chunk(id) ON DELETE CASCADE;
ALTER TABLE document_chunk ADD COLUMN IF NOT EXISTS section_context TEXT;

-- Index for parent lookups during retrieval
CREATE INDEX IF NOT EXISTS idx_chunk_parent ON document_chunk (parent_chunk_id);

-- Drop old unique constraint, add new one including hierarchy_level
ALTER TABLE document_chunk DROP CONSTRAINT IF EXISTS document_chunk_document_id_chunk_index_key;
ALTER TABLE document_chunk DROP CONSTRAINT IF EXISTS document_chunk_chunk_index_key;
ALTER TABLE document_chunk ADD CONSTRAINT document_chunk_uniq_doc_chunk_hierarchy UNIQUE (document_id, chunk_index, hierarchy_level);
