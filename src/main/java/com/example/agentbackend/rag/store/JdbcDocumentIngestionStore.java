package com.example.agentbackend.rag.store;

import com.example.agentbackend.rag.domain.DocumentIngestion;
import com.example.agentbackend.rag.domain.DocumentIngestionStage;
import com.example.agentbackend.rag.domain.DocumentIngestionStatus;
import com.example.agentbackend.rag.domain.DocumentSourceType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@ConditionalOnProperty(name = "agent.store.rag", havingValue = "jdbc")
public class JdbcDocumentIngestionStore implements DocumentIngestionStore {

    private final JdbcTemplate jdbcTemplate;
    private final RagStoreMapper mapper;

    public JdbcDocumentIngestionStore(JdbcTemplate jdbcTemplate, RagStoreMapper mapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.mapper = mapper;
    }

    @Override
    public DocumentIngestion save(DocumentIngestion ingestion) {
        jdbcTemplate.update("""
                        INSERT INTO document_ingestion (
                            id, tenant_id, knowledge_base_id, document_id, original_file_name,
                            content_type, file_size, sha256, storage_path, source_type, status,
                            current_stage, error_message, error_stage, chunk_count,
                            embedded_chunk_count, metadata_json, created_at, updated_at, completed_at
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?)
                        ON CONFLICT (id) DO UPDATE SET
                            document_id = EXCLUDED.document_id,
                            content_type = EXCLUDED.content_type,
                            file_size = EXCLUDED.file_size,
                            sha256 = EXCLUDED.sha256,
                            storage_path = EXCLUDED.storage_path,
                            source_type = EXCLUDED.source_type,
                            status = EXCLUDED.status,
                            current_stage = EXCLUDED.current_stage,
                            error_message = EXCLUDED.error_message,
                            error_stage = EXCLUDED.error_stage,
                            chunk_count = EXCLUDED.chunk_count,
                            embedded_chunk_count = EXCLUDED.embedded_chunk_count,
                            metadata_json = EXCLUDED.metadata_json,
                            updated_at = EXCLUDED.updated_at,
                            completed_at = EXCLUDED.completed_at
                        """,
                ingestion.id(),
                ingestion.tenantId(),
                ingestion.knowledgeBaseId(),
                ingestion.documentId(),
                ingestion.originalFileName(),
                ingestion.contentType(),
                ingestion.fileSize(),
                ingestion.sha256(),
                ingestion.storagePath(),
                ingestion.sourceType().name(),
                ingestion.status().name(),
                ingestion.currentStage().name(),
                ingestion.errorMessage(),
                ingestion.errorStage() == null ? null : ingestion.errorStage().name(),
                ingestion.chunkCount(),
                ingestion.embeddedChunkCount(),
                mapper.toJson(ingestion.metadata()),
                timestamp(ingestion.createdAt()),
                timestamp(ingestion.updatedAt()),
                timestamp(ingestion.completedAt())
        );
        return ingestion;
    }

    @Override
    public Optional<DocumentIngestion> findById(UUID id) {
        return jdbcTemplate.query("""
                        SELECT id, tenant_id, knowledge_base_id, document_id, original_file_name,
                               content_type, file_size, sha256, storage_path, source_type, status,
                               current_stage, error_message, error_stage, chunk_count,
                               embedded_chunk_count, metadata_json::text AS metadata_json,
                               created_at, updated_at, completed_at
                        FROM document_ingestion
                        WHERE id = ?
                        """,
                (rs, rowNum) -> row(rs),
                id
        ).stream().findFirst();
    }

    @Override
    public List<DocumentIngestion> findByKnowledgeBaseId(UUID knowledgeBaseId) {
        return jdbcTemplate.query("""
                        SELECT id, tenant_id, knowledge_base_id, document_id, original_file_name,
                               content_type, file_size, sha256, storage_path, source_type, status,
                               current_stage, error_message, error_stage, chunk_count,
                               embedded_chunk_count, metadata_json::text AS metadata_json,
                               created_at, updated_at, completed_at
                        FROM document_ingestion
                        WHERE knowledge_base_id = ?
                        ORDER BY created_at DESC, id
                        """,
                (rs, rowNum) -> row(rs),
                knowledgeBaseId
        );
    }

    @Override
    public List<DocumentIngestion> findReadyByDocumentId(UUID documentId) {
        return jdbcTemplate.query("""
                        SELECT id, tenant_id, knowledge_base_id, document_id, original_file_name,
                               content_type, file_size, sha256, storage_path, source_type, status,
                               current_stage, error_message, error_stage, chunk_count,
                               embedded_chunk_count, metadata_json::text AS metadata_json,
                               created_at, updated_at, completed_at
                        FROM document_ingestion
                        WHERE document_id = ?
                          AND status = 'READY'
                        ORDER BY created_at DESC
                        """,
                (rs, rowNum) -> row(rs),
                documentId
        );
    }

    @Override
    public void deleteById(UUID id) {
        jdbcTemplate.update("DELETE FROM document_ingestion WHERE id = ?", id);
    }

    private DocumentIngestion row(ResultSet rs) throws java.sql.SQLException {
        String errorStage = rs.getString("error_stage");
        return new DocumentIngestion(
                uuid(rs, "id"),
                rs.getString("tenant_id"),
                uuid(rs, "knowledge_base_id"),
                uuid(rs, "document_id"),
                rs.getString("original_file_name"),
                rs.getString("content_type"),
                rs.getLong("file_size"),
                rs.getString("sha256"),
                rs.getString("storage_path"),
                DocumentSourceType.valueOf(rs.getString("source_type")),
                DocumentIngestionStatus.valueOf(rs.getString("status")),
                DocumentIngestionStage.valueOf(rs.getString("current_stage")),
                rs.getString("error_message"),
                errorStage == null ? null : DocumentIngestionStage.valueOf(errorStage),
                rs.getInt("chunk_count"),
                rs.getInt("embedded_chunk_count"),
                mapper.mapFromJson(rs.getString("metadata_json")),
                instant(rs, "created_at"),
                instant(rs, "updated_at"),
                instant(rs, "completed_at")
        );
    }

    private Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private Instant instant(ResultSet rs, String column) throws java.sql.SQLException {
        Timestamp timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }

    private UUID uuid(ResultSet rs, String column) throws java.sql.SQLException {
        Object value = rs.getObject(column);
        return value == null ? null : (UUID) value;
    }
}
