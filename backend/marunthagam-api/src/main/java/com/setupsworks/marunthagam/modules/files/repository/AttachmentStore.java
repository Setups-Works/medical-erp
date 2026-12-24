package com.setupsworks.marunthagam.modules.files.repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code document_attachment} under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class AttachmentStore {

    public record Row(UUID id, String ownerType, UUID ownerId, UUID fileId, String label, java.time.LocalDate retainUntil) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    AttachmentStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID tenantId, Row r, UUID userId, Instant now) {
        jdbc.update("""
                insert into document_attachment (id, tenant_id, owner_type, owner_id, file_id, label, retain_until, created_at,
                    created_by, updated_at, updated_by)
                values (:id, :tenantId, :type, :owner, :file, :label, :retain, :now, :by, :now, :by)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", r.id()).addValue("type", r.ownerType())
                        .addValue("owner", r.ownerId()).addValue("file", r.fileId())
                        .addValue("label", r.label(), Types.VARCHAR)
                        .addValue("retain", r.retainUntil() == null ? null : java.sql.Date.valueOf(r.retainUntil()), Types.DATE).addValue("now", Timestamp.from(now))
                        .addValue("by", userId, Types.OTHER));
    }

    public List<Row> forOwner(UUID tenantId, String ownerType, UUID ownerId) {
        return jdbc.query("""
                select id, owner_type, owner_id, file_id, label, retain_until from document_attachment
                 where tenant_id = :tenantId and owner_type = :type and owner_id = :owner
                 order by created_at, id""", owner(tenantId, ownerType, ownerId), (rs, n) -> row(rs));
    }

    public Optional<Row> find(UUID tenantId, String ownerType, UUID ownerId, UUID id) {
        return jdbc.query("""
                select id, owner_type, owner_id, file_id, label, retain_until from document_attachment
                 where tenant_id = :tenantId and owner_type = :type and owner_id = :owner and id = :id""",
                owner(tenantId, ownerType, ownerId).addValue("id", id), (rs, n) -> row(rs)).stream().findFirst();
    }

    public boolean delete(UUID tenantId, UUID id) {
        return jdbc.update("delete from document_attachment where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)) > 0;
    }

    private static MapSqlParameterSource owner(UUID tenantId, String type, UUID owner) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("type", type).addValue("owner", owner);
    }

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("owner_type"), rs.getObject("owner_id", UUID.class),
                rs.getObject("file_id", UUID.class), rs.getString("label"),
                rs.getObject("retain_until", java.time.LocalDate.class));
    }
}
