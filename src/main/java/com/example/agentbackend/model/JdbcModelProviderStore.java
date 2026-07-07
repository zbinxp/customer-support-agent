package com.example.agentbackend.model;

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
public class JdbcModelProviderStore implements ModelProviderStore {

    private final JdbcTemplate jdbcTemplate;

    public JdbcModelProviderStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public ModelProvider save(ModelProvider p) {
        jdbcTemplate.update("""
            INSERT INTO model_provider (id, name, capability, provider_type, base_url, api_key, model_name,
                timeout_ms, temperature, max_tokens, is_default, tenant_id, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (id) DO UPDATE SET
                name = EXCLUDED.name,
                capability = EXCLUDED.capability,
                provider_type = EXCLUDED.provider_type,
                base_url = EXCLUDED.base_url,
                api_key = EXCLUDED.api_key,
                model_name = EXCLUDED.model_name,
                timeout_ms = EXCLUDED.timeout_ms,
                temperature = EXCLUDED.temperature,
                max_tokens = EXCLUDED.max_tokens,
                is_default = EXCLUDED.is_default,
                updated_at = EXCLUDED.updated_at
            """, p.id(), p.name(), p.providerType(), p.baseUrl(), p.apiKey(),
            p.capability(), p.modelName(), p.timeoutMs(), p.temperature(), p.maxTokens(),
            p.isDefault(), p.tenantId(),
            timestamp(p.createdAt()), timestamp(p.updatedAt()));
        return p;
    }

    @Override
    public Optional<ModelProvider> findById(UUID id) {
        return jdbcTemplate.query("SELECT * FROM model_provider WHERE id = ?",
            (rs, n) -> row(rs), id).stream().findFirst();
    }

    @Override
    public List<ModelProvider> findByTenantId(String tenantId) {
        return jdbcTemplate.query("SELECT * FROM model_provider WHERE tenant_id = ? ORDER BY name",
            (rs, n) -> row(rs), tenantId);
    }

    @Override
    public Optional<ModelProvider> findDefaultByTenantIdAndCapability(String tenantId, String capability) {
        return jdbcTemplate.query("SELECT * FROM model_provider WHERE tenant_id = ? AND capability = ? AND is_default = true LIMIT 1",
            (rs, n) -> row(rs), tenantId, capability).stream().findFirst();
    }

    @Override
    public Optional<ModelProvider> findDefaultByTenantId(String tenantId) {
        return jdbcTemplate.query("SELECT * FROM model_provider WHERE tenant_id = ? AND is_default = true LIMIT 1",
            (rs, n) -> row(rs), tenantId).stream().findFirst();
    }

    @Override
    public void clearDefault(String tenantId) {
        jdbcTemplate.update("UPDATE model_provider SET is_default = false WHERE tenant_id = ?", tenantId);
    }

    @Override
    public void deleteById(UUID id) {
        jdbcTemplate.update("DELETE FROM model_provider WHERE id = ?", id);
    }

    private ModelProvider row(ResultSet rs) throws java.sql.SQLException {
        return new ModelProvider(
            uuid(rs, "id"), rs.getString("name"), rs.getString("capability"), rs.getString("provider_type"),
            rs.getString("base_url"), rs.getString("api_key"), rs.getString("model_name"),
            rs.getInt("timeout_ms"), rs.getDouble("temperature"), rs.getInt("max_tokens"),
            rs.getBoolean("is_default"), rs.getString("tenant_id"),
            instant(rs, "created_at"), instant(rs, "updated_at")
        );
    }

    private Timestamp timestamp(Instant i) { return i == null ? null : Timestamp.from(i); }
    private Instant instant(ResultSet rs, String c) throws java.sql.SQLException {
        Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant();
    }
    private UUID uuid(ResultSet rs, String c) throws java.sql.SQLException {
        Object v = rs.getObject(c); return v == null ? null : (UUID) v;
    }
}
