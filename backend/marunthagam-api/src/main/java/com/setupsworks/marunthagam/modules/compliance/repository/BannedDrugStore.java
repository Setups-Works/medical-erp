package com.setupsworks.marunthagam.modules.compliance.repository;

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

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The tenant's banned / recalled drug entries: plain JDBC under the caller's RLS tenant, filtering on tenant_id too. */
@Repository
public class BannedDrugStore {

    /** What an entry holds when it is recorded; text is already tidied and blank is null. */
    public record NewEntry(String kind, String title, UUID itemId, String batchNo, String referenceNo,
            LocalDate notifiedOn, String sourceNote, String reason, UUID idempotencyKey) {
    }

    public record Row(UUID id, String kind, String title, UUID itemId, String itemName, String batchNo,
            String referenceNo, LocalDate notifiedOn, String sourceNote, String reason, String status,
            LocalDate liftedOn, String liftedNote, Instant createdAt, Instant updatedAt, long version) {
    }

    /** {@code status} / {@code kind} null = all. */
    public record Filters(String q, String kind, String status, UUID itemId, LocalDate from, LocalDate to) {
    }

    public record Page(List<Row> rows, long total) {
    }

    public record Counts(long activeBanned, long activeRecalled, long lifted) {
    }

    private static final String SELECT = """
            select b.id, b.kind, b.title, b.item_id, i.name as item_name, b.batch_no, b.reference_no, b.notified_on,
                   b.source_note, b.reason, b.status, b.lifted_on, b.lifted_note, b.created_at, b.updated_at,
                   b.version
              from compliance_banned_drug b
              left join item i on i.id = b.item_id and i.tenant_id = b.tenant_id
             where b.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    BannedDrugStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Newest notice first. q matches title, reference, batch and medicine name. */
    public Page page(UUID tenantId, Filters f, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("kind", f.kind())
                .addValue("status", f.status()).addValue("itemId", f.itemId()).addValue("from", f.from())
                .addValue("to", f.to()).addValue("q", f.q() == null ? null : like(f.q()))
                .addValue("offset", offset).addValue("limit", limit);
        String where = (f.q() == null ? "" : " and (lower(b.title) like :q escape '\\'"
                + " or lower(b.reference_no) like :q escape '\\' or lower(b.batch_no) like :q escape '\\'"
                + " or lower(i.name) like :q escape '\\')")
                + (f.kind() == null ? "" : " and b.kind = :kind")
                + (f.status() == null ? "" : " and b.status = :status")
                + (f.itemId() == null ? "" : " and b.item_id = :itemId")
                + (f.from() == null ? "" : " and b.notified_on >= :from")
                + (f.to() == null ? "" : " and b.notified_on <= :to");
        Long total = jdbc.queryForObject("""
                select count(*) from compliance_banned_drug b
                  left join item i on i.id = b.item_id and i.tenant_id = b.tenant_id
                 where b.tenant_id = :tenantId""" + where, p, Long.class);
        List<Row> rows = jdbc.query(SELECT + where
                + " order by b.notified_on desc, b.created_at desc, b.id desc offset :offset limit :limit", p,
                (rs, n) -> row(rs));
        return new Page(rows, total == null ? 0 : total);
    }

    /** Over the whole list, whatever filter the screen has. */
    public Counts counts(UUID tenantId) {
        return jdbc.queryForObject("""
                select count(*) filter (where status = 'ACTIVE' and kind = 'BANNED'),
                       count(*) filter (where status = 'ACTIVE' and kind = 'RECALLED'),
                       count(*) filter (where status = 'LIFTED')
                  from compliance_banned_drug where tenant_id = :tenantId""",
                new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new Counts(rs.getLong(1), rs.getLong(2), rs.getLong(3)));
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        // "for update" cannot lock the nullable side of a join, so lock the entry row alone.
        String sql = SELECT + " and b.id = :id" + (forUpdate ? " for update of b" : "");
        return jdbc.query(sql, new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> row(rs))
                .stream().findFirst();
    }

    public Optional<Row> findByIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + " and b.idempotency_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("key", key), (rs, n) -> row(rs)).stream()
                .findFirst();
    }

    /** An active entry with the same notice: the same rule as {@code ux_banned_drug_active_notice}. */
    public boolean activeDuplicate(UUID tenantId, String kind, String title, UUID itemId, String batchNo,
            String referenceNo) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from compliance_banned_drug
                                where tenant_id = :tenantId and status = 'ACTIVE' and kind = :kind
                                  and lower(title) = lower(:title) and coalesce(batch_no, '') = coalesce(:batchNo, '')
                                  and lower(reference_no) = lower(:referenceNo)
                                  and item_id is not distinct from cast(:itemId as uuid))""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("kind", kind).addValue("title", title)
                        .addValue("batchNo", batchNo).addValue("referenceNo", referenceNo).addValue("itemId", itemId),
                Boolean.class));
    }

    /**
     * The ACTIVE entries that cover this medicine: linked to it, and either naming no batch or naming this one (case
     * ignored). Without a batch number only the whole-medicine entries match.
     */
    public List<Row> activeFor(UUID tenantId, UUID itemId, String batchNo) {
        return jdbc.query(SELECT + " and b.status = 'ACTIVE' and b.item_id = :itemId"
                + " and (b.batch_no is null or lower(b.batch_no) = lower(:batchNo))"
                + " order by b.notified_on desc, b.id desc",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemId", itemId)
                        .addValue("batchNo", batchNo),
                (rs, n) -> row(rs));
    }

    /**
     * The ACTIVE entries linked to any of these medicines (any batch), newest notice first. For the restricted-medicine
     * alerts, which show one line per medicine; an empty id list reads nothing.
     */
    public List<Row> activeForItems(UUID tenantId, java.util.Collection<UUID> itemIds) {
        if (itemIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(SELECT + " and b.status = 'ACTIVE' and b.item_id in (:itemIds)"
                + " order by b.notified_on desc, b.id desc",
                new MapSqlParameterSource("tenantId", tenantId).addValue("itemIds", itemIds), (rs, n) -> row(rs));
    }

    /** Ids of the medicines that have at least one ACTIVE entry (entries without a linked medicine never match). */
    public List<UUID> activeItemIds(UUID tenantId) {
        return jdbc.queryForList("""
                select distinct item_id from compliance_banned_drug
                 where tenant_id = :tenantId and status = 'ACTIVE' and item_id is not null""",
                new MapSqlParameterSource("tenantId", tenantId), UUID.class);
    }

    public UUID insert(UUID tenantId, NewEntry e, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into compliance_banned_drug (id, tenant_id, kind, title, item_id, batch_no, reference_no,
                    notified_on, source_note, reason, status, idempotency_key, created_at, created_by, updated_at,
                    updated_by)
                values (:id, :tenantId, :kind, :title, :itemId, :batchNo, :referenceNo, :notifiedOn, :sourceNote,
                    :reason, 'ACTIVE', :key, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("kind", e.kind())
                        .addValue("title", e.title()).addValue("itemId", e.itemId()).addValue("batchNo", e.batchNo())
                        .addValue("referenceNo", e.referenceNo()).addValue("notifiedOn", e.notifiedOn())
                        .addValue("sourceNote", e.sourceNote()).addValue("reason", e.reason())
                        .addValue("key", e.idempotencyKey()).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
        return id;
    }

    public void lift(UUID tenantId, UUID id, LocalDate liftedOn, String note, UUID userId, Instant now) {
        jdbc.update("""
                update compliance_banned_drug set status = 'LIFTED', lifted_on = :liftedOn, lifted_note = :note,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("liftedOn", liftedOn)
                        .addValue("note", note).addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("title"),
                rs.getObject("item_id", UUID.class), rs.getString("item_name"), rs.getString("batch_no"),
                rs.getString("reference_no"), rs.getObject("notified_on", LocalDate.class),
                rs.getString("source_note"), rs.getString("reason"), rs.getString("status"),
                rs.getObject("lifted_on", LocalDate.class), rs.getString("lifted_note"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(),
                rs.getLong("version"));
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q) {
        return "%" + q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
