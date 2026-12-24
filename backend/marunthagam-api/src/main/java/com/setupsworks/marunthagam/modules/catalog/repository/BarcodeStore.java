package com.setupsworks.marunthagam.modules.catalog.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Barcodes of the tenant's medicines (CAT-04). Plain JDBC under the caller's RLS tenant, filtering on {@code tenant_id}
 * as well; every row comes back with the medicine it belongs to.
 */
@Repository
public class BarcodeStore {

    /** A barcode with its medicine (name, code and whether it is active). */
    public record Row(UUID id, UUID itemId, String itemName, String itemCode, boolean itemActive, String code,
            String kind, Instant createdAt) {
    }

    public record Page(List<Row> rows, long total) {
    }

    private static final String FROM = """
              from barcode b join item i on i.id = b.item_id and i.tenant_id = b.tenant_id
             where b.tenant_id = :tenantId""";

    private static final String SELECT = """
            select b.id, b.item_id, i.name as item_name, i.code as item_code, i.is_active as item_active, b.code,
                   b.kind, b.created_at
            """ + FROM;

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            rs.getObject("item_id", UUID.class), rs.getString("item_name"), rs.getString("item_code"),
            rs.getBoolean("item_active"), rs.getString("code"), rs.getString("kind"),
            rs.getTimestamp("created_at").toInstant());

    private final NamedParameterJdbcTemplate jdbc;

    BarcodeStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** One medicine's barcodes, oldest first. */
    public List<Row> forItem(UUID tenantId, UUID itemId) {
        return jdbc.query(SELECT + " and b.item_id = :itemId order by b.created_at, b.id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemId", itemId), ROW);
    }

    public long countForItem(UUID tenantId, UUID itemId) {
        Long n = jdbc.queryForObject("select count(*) from barcode where tenant_id = :tenantId and item_id = :itemId",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemId", itemId), Long.class);
        return n == null ? 0 : n;
    }

    /**
     * All barcodes, by medicine name then code. {@code q} (lower-case, 2+ characters) matches the code or the medicine's
     * name or code anywhere, codes starting with it first; {@code kind} null = any.
     */
    public Page page(UUID tenantId, String q, String kind, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("kind", kind)
                .addValue("q", q == null ? null : "%" + escape(q) + "%").addValue("starts", q == null ? null : escape(q) + "%")
                .addValue("offset", offset).addValue("limit", limit);
        String where = (q == null ? "" : " and (lower(b.code) like :q escape '\\' or lower(i.name) like :q escape '\\'"
                + " or lower(coalesce(i.code, '')) like :q escape '\\')")
                + (kind == null ? "" : " and b.kind = :kind");
        Long total = jdbc.queryForObject("select count(*)" + FROM + where, p, Long.class);
        String order = q == null ? " order by lower(i.name), i.id, b.code"
                : " order by (lower(b.code) like :starts escape '\\') desc, lower(i.name), i.id, b.code";
        return new Page(jdbc.query(SELECT + where + order + " offset :offset limit :limit", p, ROW),
                total == null ? 0 : total);
    }

    public Optional<Row> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " and b.id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    /** The barcode with this code (ignoring case) and its medicine, when the tenant has it. */
    public Optional<Row> byCode(UUID tenantId, String code) {
        return jdbc.query(SELECT + " and lower(b.code) = lower(:code)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("code", code), ROW).stream().findFirst();
    }

    public void insert(UUID tenantId, UUID id, UUID itemId, String code, String kind, UUID userId, Instant now) {
        jdbc.update("""
                insert into barcode (id, tenant_id, item_id, code, kind, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :itemId, :code, :kind, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("itemId", itemId)
                        .addValue("code", code).addValue("kind", kind).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
    }

    public void delete(UUID tenantId, UUID id) {
        jdbc.update("delete from barcode where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id));
    }

    /** Re-points every barcode of a merged-away medicine at the survivor (Item merge); returns how many moved. */
    public int moveAll(UUID tenantId, UUID fromItemId, UUID toItemId, UUID userId, Instant now) {
        return jdbc.update("""
                update barcode set item_id = :to, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and item_id = :from""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("from", fromItemId).addValue("to", toItemId)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** The next number for the business's own barcodes; atomic, so two people never get the same one. */
    public long nextInternalNumber(UUID tenantId, Instant now) {
        Long n = jdbc.queryForObject("""
                insert into barcode_counter (tenant_id, last_value, updated_at) values (:tenantId, 1, :now)
                on conflict (tenant_id) do update set last_value = barcode_counter.last_value + 1, updated_at = :now
                returning last_value""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("now", Timestamp.from(now)), Long.class);
        return n == null ? 1 : n;
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
