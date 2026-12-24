package com.setupsworks.marunthagam.modules.compliance.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The tenant's ceiling prices (compliance_ceiling_price) and the batches the MRP check reads: plain JDBC under the
 * caller's RLS tenant, filtering on tenant_id as well. The medicine name, the batch, its stock balance, the branch name
 * and the GST rate (item.hsn_code to the hsn_tax mapping in force that day) are read-only joins on other modules'
 * tables, because their facades have no such list yet; this module never writes them.
 */
@Repository
public class CeilingPriceStore {

    public record Row(UUID id, UUID itemId, String itemName, BigDecimal ceilingPrice, LocalDate validFrom,
            LocalDate validTo, String notificationNo, LocalDate notificationDate, String note, UUID idempotencyKey,
            Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    /** How many entries are in force, not started, or ended on a day. */
    public record Counts(long active, long upcoming, long ended) {
    }

    public record NewEntry(UUID itemId, BigDecimal ceilingPrice, LocalDate validFrom, String notificationNo,
            LocalDate notificationDate, String note, UUID idempotencyKey) {
    }

    /** A batch in stock whose medicine has an entry in force; {@code gstRate} null = no HSN rate on the day. */
    public record BatchFact(UUID ceilingId, UUID itemId, String itemName, UUID batchId, UUID branchId,
            String branchName, String batchNo, LocalDate expiryDate, BigDecimal mrp, BigDecimal qty,
            BigDecimal gstRate, BigDecimal ceilingPrice) {
    }

    private static final String SELECT = """
            select c.id, c.item_id, i.name as item_name, c.ceiling_price, c.valid_from, c.valid_to, c.notification_no,
                   c.notification_date, c.note, c.idempotency_key, c.updated_at, c.version
              from compliance_ceiling_price c
              join item i on i.id = c.item_id and i.tenant_id = c.tenant_id
             where c.tenant_id = :tenantId""";

    private static final RowMapper<Row> ROW = (rs, n) -> row(rs);

    private final NamedParameterJdbcTemplate jdbc;

    CeilingPriceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Medicine name or notification number containing {@code q}; {@code active} true = in force on {@code today},
     * false = not (ended or not started yet). Newest start first.
     */
    public Page page(UUID tenantId, String q, Boolean active, UUID itemId, LocalDate today, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("today", today)
                .addValue("q", q == null ? null : like(q)).addValue("itemId", itemId).addValue("offset", offset)
                .addValue("limit", limit);
        String running = "(c.valid_from <= :today and (c.valid_to is null or c.valid_to >= :today))";
        String where = (q == null ? "" : " and (lower(i.name) like :q escape '\\' or lower(c.notification_no)"
                + " like :q escape '\\')")
                + (itemId == null ? "" : " and c.item_id = :itemId")
                + (active == null ? "" : active ? " and " + running : " and not " + running);
        Long total = jdbc.queryForObject("""
                select count(*) from compliance_ceiling_price c
                  join item i on i.id = c.item_id and i.tenant_id = c.tenant_id
                 where c.tenant_id = :tenantId""" + where, p, Long.class);
        List<Row> rows = jdbc.query(SELECT + where
                + " order by c.valid_from desc, lower(i.name), c.id offset :offset limit :limit", p, ROW);
        return new Page(rows, total == null ? 0 : total);
    }

    public Counts counts(UUID tenantId, LocalDate today) {
        return jdbc.queryForObject("""
                select count(*) filter (where valid_from <= :today and (valid_to is null or valid_to >= :today)) as active,
                       count(*) filter (where valid_from > :today) as upcoming,
                       count(*) filter (where valid_to < :today) as ended
                  from compliance_ceiling_price where tenant_id = :tenantId""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("today", today),
                (rs, n) -> new Counts(rs.getLong("active"), rs.getLong("upcoming"), rs.getLong("ended")));
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and c.id = :id" + (forUpdate ? " for update of c" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    public Optional<Row> findByIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + " and c.idempotency_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("key", key), ROW).stream().findFirst();
    }

    /** The entry whose period holds {@code date} (at most one, the table allows no overlap). */
    public Optional<Row> effective(UUID tenantId, UUID itemId, LocalDate date) {
        return jdbc.query(SELECT + " and c.item_id = :itemId and c.valid_from <= :date"
                + " and (c.valid_to is null or c.valid_to >= :date)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemId", itemId).addValue("date", date),
                ROW).stream().findFirst();
    }

    /** The entry in force on {@code date} for each of the medicines (those with none are absent); one query. */
    public java.util.Map<UUID, Row> effectiveForItems(UUID tenantId, java.util.Collection<UUID> itemIds, LocalDate date) {
        if (itemIds.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Map<UUID, Row> byItem = new java.util.HashMap<>();
        for (Row r : jdbc.query(SELECT + " and c.item_id in (:itemIds) and c.valid_from <= :date"
                + " and (c.valid_to is null or c.valid_to >= :date)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemIds", itemIds).addValue("date", date),
                ROW)) {
            byItem.put(r.itemId(), r);
        }
        return byItem;
    }

    /** True when another entry of the medicine overlaps the period ({@code to} null = open-ended). */
    public boolean overlaps(UUID tenantId, UUID itemId, LocalDate from, LocalDate to, UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from compliance_ceiling_price
                                where tenant_id = :tenantId and item_id = :itemId and id <> :id
                                  and valid_from <= coalesce(cast(:to as date), 'infinity'::date)
                                  and coalesce(valid_to, 'infinity'::date) >= :from)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemId", itemId).addValue("from", from)
                        .addValue("to", to).addValue("id", exceptId == null ? new UUID(0, 0) : exceptId),
                Boolean.class));
    }

    public UUID insert(UUID tenantId, NewEntry e, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into compliance_ceiling_price (id, tenant_id, item_id, ceiling_price, valid_from,
                    notification_no, notification_date, note, idempotency_key, created_at, created_by, updated_at,
                    updated_by)
                values (:id, :tenantId, :itemId, :price, :from, :notificationNo, :notificationDate, :note, :key, :now,
                    :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("itemId", e.itemId())
                        .addValue("price", e.ceilingPrice()).addValue("from", e.validFrom())
                        .addValue("notificationNo", e.notificationNo())
                        .addValue("notificationDate", e.notificationDate()).addValue("note", e.note())
                        .addValue("key", e.idempotencyKey()).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
        return id;
    }

    public void end(UUID tenantId, UUID id, LocalDate validTo, UUID userId, Instant now) {
        jdbc.update("""
                update compliance_ceiling_price set valid_to = :to, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("to", validTo)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /**
     * Every batch in stock (balance above zero) of a medicine with an entry in force on {@code today}, with the GST
     * rate the medicine's HSN has that day (null when none). Ordered by medicine, then expiry.
     */
    public List<BatchFact> batchFacts(UUID tenantId, LocalDate today, UUID branchId) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("today", today)
                .addValue("branchId", branchId);
        return jdbc.query("""
                select c.id as ceiling_id, i.id as item_id, i.name as item_name, b.id as batch_id, b.branch_id,
                       br.name as branch_name, b.batch_no, b.expiry_date, b.mrp, sb.qty, t.rate, c.ceiling_price
                  from compliance_ceiling_price c
                  join item i on i.id = c.item_id and i.tenant_id = c.tenant_id
                  join batch b on b.item_id = c.item_id and b.tenant_id = c.tenant_id
                  join stock_balance sb on sb.batch_id = b.id and sb.tenant_id = b.tenant_id and sb.qty > 0
                  join branch br on br.id = b.branch_id and br.tenant_id = b.tenant_id
                  left join hsn_tax h on h.tenant_id = c.tenant_id and h.hsn = i.hsn_code
                       and h.valid_from <= :today and (h.valid_to is null or h.valid_to >= :today)
                  left join tax_rate t on t.id = h.tax_rate_id and t.tenant_id = h.tenant_id
                 where c.tenant_id = :tenantId and c.valid_from <= :today and (c.valid_to is null or c.valid_to >= :today)
                   and (cast(:branchId as uuid) is null or b.branch_id = :branchId)
                 order by lower(i.name), i.id, b.expiry_date, b.batch_no, b.id""", p,
                (rs, n) -> new BatchFact(rs.getObject("ceiling_id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getString("item_name"), rs.getObject("batch_id", UUID.class),
                        rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("batch_no"),
                        rs.getDate("expiry_date").toLocalDate(), rs.getBigDecimal("mrp"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("rate"), rs.getBigDecimal("ceiling_price")));
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class), rs.getString("item_name"),
                rs.getBigDecimal("ceiling_price"), rs.getDate("valid_from").toLocalDate(),
                rs.getDate("valid_to") == null ? null : rs.getDate("valid_to").toLocalDate(),
                rs.getString("notification_no"), rs.getDate("notification_date").toLocalDate(), rs.getString("note"),
                rs.getObject("idempotency_key", UUID.class), rs.getTimestamp("updated_at").toInstant(),
                rs.getLong("version"));
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q) {
        return "%" + q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
