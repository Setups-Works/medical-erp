package com.setupsworks.marunthagam.modules.catalog.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Photos of a medicine (CAT-13): which stored files belong to it and in what order. Plain JDBC under the caller's RLS. */
@Repository
public class ItemImageStore {

    public record Row(UUID id, UUID itemId, UUID fileId, int position, String originalName, String contentType,
            long sizeBytes) {
    }

    private static final String SELECT = """
            select id, item_id, file_id, position, original_name, content_type, size_bytes
              from item_image where tenant_id = :tenantId""";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            rs.getObject("item_id", UUID.class), rs.getObject("file_id", UUID.class), rs.getInt("position"),
            rs.getString("original_name"), rs.getString("content_type"), rs.getLong("size_bytes"));

    private final NamedParameterJdbcTemplate jdbc;

    ItemImageStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> list(UUID tenantId, UUID itemId) {
        return jdbc.query(SELECT + " and item_id = :itemId order by position",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemId", itemId), ROW);
    }

    public Optional<Row> find(UUID tenantId, UUID itemId, UUID id) {
        return jdbc.query(SELECT + " and item_id = :itemId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemId", itemId).addValue("id", id), ROW)
                .stream().findFirst();
    }

    /** Appends after the last photo; the caller has locked the medicine row so two uploads can't take the same slot. */
    public UUID insert(UUID tenantId, UUID itemId, UUID fileId, String originalName, String contentType, long sizeBytes,
            UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into item_image (id, tenant_id, item_id, file_id, position, original_name, content_type,
                                        size_bytes, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :itemId, :fileId,
                        (select coalesce(max(position), 0) + 1 from item_image where tenant_id = :tenantId and item_id = :itemId),
                        :name, :type, :size, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("itemId", itemId)
                        .addValue("fileId", fileId).addValue("name", originalName).addValue("type", contentType)
                        .addValue("size", sizeBytes).addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    public void delete(UUID tenantId, UUID itemId, UUID id) {
        jdbc.update("delete from item_image where tenant_id = :tenantId and item_id = :itemId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemId", itemId).addValue("id", id));
    }

    /** Locks the medicine so concurrent uploads count and number its photos one at a time. */
    public boolean lockItem(UUID tenantId, UUID itemId) {
        return !jdbc.queryForList("select id from item where tenant_id = :tenantId and id = :id for update",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", itemId), UUID.class).isEmpty();
    }
}
