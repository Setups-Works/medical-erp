package com.setupsworks.marunthagam.modules.sales.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code print_design} and its reference tables over plain JDBC (DOC-05), under the caller's RLS tenant and filtered on {@code tenant_id} too. */
@Repository
public class PrintDesignStore {

    public record DocType(String code, String label) {
    }

    public record Field(String docType, String code, String label, boolean defaultOn) {
    }

    /** {@code fields} and {@code copyLabels} are JSON arrays as stored. */
    public record Design(UUID id, String docType, String fields, String terms, int copies, String copyLabels, UUID logoFileId, Instant updatedAt, long version) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PrintDesignStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<DocType> docTypes() {
        return jdbc.query("select code, label from print_document_type order by sort_order", (rs, n) -> new DocType(rs.getString("code"), rs.getString("label")));
    }

    public List<Field> fields(String docType) {
        return jdbc.query("select doc_type, code, label, default_on from print_field where (cast(:d as text) is null or doc_type = :d) order by doc_type, sort_order", new MapSqlParameterSource("d", docType),
                (rs, n) -> new Field(rs.getString("doc_type"), rs.getString("code"), rs.getString("label"), rs.getBoolean("default_on")));
    }

    public Optional<Design> find(UUID tenantId, String docType) {
        return jdbc.query("select id, doc_type, fields::text as fields, terms, copies, copy_labels::text as copy_labels, logo_file_id, updated_at, version from print_design where tenant_id = :t and doc_type = :d",
                new MapSqlParameterSource("t", tenantId).addValue("d", docType),
                (rs, n) -> new Design(rs.getObject("id", UUID.class), rs.getString("doc_type"), rs.getString("fields"), rs.getString("terms"), rs.getInt("copies"), rs.getString("copy_labels"),
                        rs.getObject("logo_file_id", UUID.class), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"))).stream().findFirst();
    }

    public void insert(UUID tenantId, UUID id, String docType, String fieldsJson, String terms, int copies, String labelsJson, UUID by, Instant now) {
        jdbc.update("""
                insert into print_design (id, tenant_id, doc_type, fields, terms, copies, copy_labels, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :d, cast(:f as jsonb), :terms, :copies, cast(:l as jsonb), :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("d", docType).addValue("f", fieldsJson).addValue("terms", terms).addValue("copies", copies).addValue("l", labelsJson)
                        .addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    /** False when the version moved on. */
    public boolean update(UUID tenantId, String docType, long version, String fieldsJson, String terms, int copies, String labelsJson, Instant now, UUID by) {
        return jdbc.update("""
                update print_design set fields = cast(:f as jsonb), terms = :terms, copies = :copies, copy_labels = cast(:l as jsonb), updated_at = :now, updated_by = :by, version = version + 1
                where tenant_id = :t and doc_type = :d and version = :v""",
                new MapSqlParameterSource("f", fieldsJson).addValue("terms", terms).addValue("copies", copies).addValue("l", labelsJson).addValue("now", Timestamp.from(now)).addValue("by", by)
                        .addValue("t", tenantId).addValue("d", docType).addValue("v", version)) == 1;
    }

    public boolean setLogo(UUID tenantId, String docType, UUID fileId, Instant now, UUID by) {
        return jdbc.update("update print_design set logo_file_id = :f, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and doc_type = :d",
                new MapSqlParameterSource("f", fileId).addValue("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("d", docType)) == 1;
    }

    public boolean delete(UUID tenantId, String docType) {
        return jdbc.update("delete from print_design where tenant_id = :t and doc_type = :d", new MapSqlParameterSource("t", tenantId).addValue("d", docType)) == 1;
    }
}
