package com.setupsworks.marunthagam.modules.files.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code stored_file} over plain JDBC; runs under the caller's RLS tenant and filters on {@code tenant_id} as well. */
@Repository
public class StoredFileStore {

    public record Row(UUID id, String purpose, String originalName, String contentType, long sizeBytes, String sha256,
            byte[] content, String storageKey) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    StoredFileStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID tenantId, Row f, UUID userId, Instant now) {
        jdbc.update("""
                insert into stored_file (id, tenant_id, purpose, original_name, content_type, size_bytes, sha256,
                                         content, storage_key, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :purpose, :name, :type, :size, :sha, :content, :key, :now, :userId, :now,
                        :userId)""",
                new MapSqlParameterSource("id", f.id()).addValue("tenantId", tenantId).addValue("purpose", f.purpose())
                        .addValue("name", f.originalName()).addValue("type", f.contentType())
                        .addValue("size", f.sizeBytes()).addValue("sha", f.sha256()).addValue("content", f.content()).addValue("key", f.storageKey())
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public Optional<Row> find(UUID tenantId, UUID id) {
        List<Row> rows = jdbc.query("""
                select id, purpose, original_name, content_type, size_bytes, sha256, content, storage_key
                  from stored_file where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("purpose"),
                        rs.getString("original_name"), rs.getString("content_type"), rs.getLong("size_bytes"),
                        rs.getString("sha256"), rs.getBytes("content"), rs.getString("storage_key")));
        return rows.stream().findFirst();
    }
}
