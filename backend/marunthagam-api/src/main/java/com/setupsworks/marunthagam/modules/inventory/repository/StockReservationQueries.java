package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.NativeSql;
import com.setupsworks.marunthagam.common.persistence.SqlRow;
import com.setupsworks.marunthagam.common.persistence.SqlValues;

import org.springframework.stereotype.Repository;

/** Stock reservations (INV-17). Every statement names the tenant; nothing here touches the stock ledger. */
@Repository
public class StockReservationQueries {

    public record Row(UUID id, UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, BigDecimal qty, String sourceType, UUID sourceId, String reference,
            String status, LocalDate expiresOn, Instant createdAt, Instant releasedAt, String releaseReason, long version, BigDecimal onHand, BigDecimal reserved) {
    }

    public record Availability(UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, BigDecimal onHand, BigDecimal reserved, long claims) {
    }

    public record Filter(Collection<UUID> branches, String status, String sourceType, String like) {
    }

    private final NativeSql db;

    StockReservationQueries(NativeSql db) {
        this.db = db;
    }

    private static final String ACTIVE = "(%s.status = 'ACTIVE' and (%s.expires_on is null or %s.expires_on >= :today))";

    private static String active(String a) {
        return ACTIVE.formatted(a, a, a);
    }

    private static final String ON_HAND = "(select coalesce(sum(s.qty), 0) from stock_balance s join batch b on b.id = s.batch_id and b.tenant_id = s.tenant_id "
            + "where s.tenant_id = r.tenant_id and s.branch_id = r.branch_id and b.item_id = r.item_id and b.status <> 'RECALLED')";

    private static final String AVAIL_ON_HAND = "(select coalesce(sum(s.qty), 0) from stock_balance s join batch b on b.id = s.batch_id and b.tenant_id = s.tenant_id "
            + "where s.tenant_id = :t and s.branch_id = r.branch_id and b.item_id = r.item_id and b.status <> 'RECALLED')";

    private final String reservedSql = "(select coalesce(sum(x.qty), 0) from stock_reservation x where x.tenant_id = r.tenant_id and x.branch_id = r.branch_id and x.item_id = r.item_id and " + active("x") + ")";

    private static final String SELECT = "select r.id, r.branch_id, br.name as branch_name, r.item_id, i.code, i.name, r.qty, r.source_type, r.source_id, r.reference, r.status, r.expires_on, r.created_at, "
            + "r.released_at, r.release_reason, r.version, ";

    private static final String FROM = " from stock_reservation r join branch br on br.id = r.branch_id and br.tenant_id = r.tenant_id join item i on i.id = r.item_id and i.tenant_id = r.tenant_id ";

    private static String where(Filter f) {
        StringBuilder w = new StringBuilder(" where r.tenant_id = :t and r.branch_id in (:branches)");
        if ("ACTIVE".equals(f.status())) {
            w.append(" and ").append(active("r"));
        } else if ("RELEASED".equals(f.status())) {
            w.append(" and not ").append(active("r"));
        }
        if (f.sourceType() != null) {
            w.append(" and r.source_type = :sourceType");
        }
        if (f.like() != null) {
            w.append(" and (lower(i.name) like :like escape '!' or lower(coalesce(i.code, '')) like :like escape '!' or lower(coalesce(r.reference, '')) like :like escape '!')");
        }
        return w.toString();
    }

    private static SqlValues params(UUID tenantId, LocalDate today, Filter f) {
        SqlValues p = SqlValues.of("t", tenantId).and("today", today).and("branches", f.branches().isEmpty() ? List.of(new UUID(0, 0)) : f.branches());
        if (f.sourceType() != null) {
            p.and("sourceType", f.sourceType());
        }
        if (f.like() != null) {
            p.and("like", f.like());
        }
        return p;
    }

    private static Row row(SqlRow row) {
        return new Row(row.uuid("id"), row.uuid("branch_id"), row.text("branch_name"), row.uuid("item_id"), row.text("code"), row.text("name"),
                row.decimal("qty"), row.text("source_type"), row.uuid("source_id"), row.text("reference"), row.text("status"), row.day("expires_on"),
                row.instant("created_at"), row.instant("released_at"), row.text("release_reason"), row.count("version"), row.decimal("on_hand"), row.decimal("reserved"));
    }

    public long count(UUID tenantId, LocalDate today, Filter f) {
        return db.count("select count(*)" + FROM + where(f), params(tenantId, today, f));
    }

    public List<Row> page(UUID tenantId, LocalDate today, Filter f, int offset, int limit) {
        SqlValues p = params(tenantId, today, f).and("offset", offset).and("limit", limit);
        return db.list(SELECT + ON_HAND + " as on_hand, " + reservedSql + " as reserved" + FROM + where(f) + " order by r.created_at desc, r.id offset :offset limit :limit", p, row -> row(row));
    }

    public Optional<Row> find(UUID tenantId, LocalDate today, UUID id) {
        SqlValues p = SqlValues.of("t", tenantId).and("today", today).and("id", id);
        return db.list(SELECT + ON_HAND + " as on_hand, " + reservedSql + " as reserved" + FROM + " where r.tenant_id = :t and r.id = :id", p, row -> row(row)).stream().findFirst();
    }

    /** Active claims of the source, count by status (for the summary). */
    public long countActive(UUID tenantId, LocalDate today, Collection<UUID> branches) {
        return db.count("select count(*) from stock_reservation r where r.tenant_id = :t and r.branch_id in (:branches) and " + active("r"),
                SqlValues.of("t", tenantId).and("today", today).and("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches));
    }

    public BigDecimal onHand(UUID tenantId, UUID branchId, UUID itemId) {
        return db.one("select coalesce(sum(s.qty), 0) from stock_balance s join batch b on b.id = s.batch_id and b.tenant_id = s.tenant_id where s.tenant_id = :t and s.branch_id = :b and b.item_id = :i and b.status <> 'RECALLED'",
                SqlValues.of("t", tenantId).and("b", branchId).and("i", itemId), row -> row.decimal(0));
    }

    public BigDecimal reserved(UUID tenantId, LocalDate today, UUID branchId, UUID itemId) {
        return db.one("select coalesce(sum(r.qty), 0) from stock_reservation r where r.tenant_id = :t and r.branch_id = :b and r.item_id = :i and " + active("r"),
                SqlValues.of("t", tenantId).and("today", today).and("b", branchId).and("i", itemId), row -> row.decimal(0));
    }

    /** What is on hand and reserved per branch and medicine that has an active claim (the availability view). */
    public long countAvailability(UUID tenantId, LocalDate today, Collection<UUID> branches, String like) {
        return db.count("select count(*) from (select r.branch_id, r.item_id from stock_reservation r join item i on i.id = r.item_id and i.tenant_id = r.tenant_id where r.tenant_id = :t and r.branch_id in (:branches) and "
                + active("r") + (like == null ? "" : " and (lower(i.name) like :like escape '!' or lower(coalesce(i.code, '')) like :like escape '!')") + " group by r.branch_id, r.item_id) x", availParams(tenantId, today, branches, like));
    }

    public List<Availability> availability(UUID tenantId, LocalDate today, Collection<UUID> branches, String like, int offset, int limit) {
        SqlValues p = availParams(tenantId, today, branches, like).and("offset", offset).and("limit", limit);
        return db.list("select r.branch_id, br.name, r.item_id, i.code, i.name as item_name, " + AVAIL_ON_HAND
                + " as on_hand, sum(r.qty) as reserved, count(*) as claims from stock_reservation r join branch br on br.id = r.branch_id and br.tenant_id = r.tenant_id join item i on i.id = r.item_id and i.tenant_id = r.tenant_id "
                + "where r.tenant_id = :t and r.branch_id in (:branches) and " + active("r") + (like == null ? "" : " and (lower(i.name) like :like escape '!' or lower(coalesce(i.code, '')) like :like escape '!')")
                + " group by r.branch_id, br.name, r.item_id, i.code, i.name order by (" + "sum(r.qty)" + ") desc, i.name offset :offset limit :limit", p,
                row -> new Availability(row.uuid(0), row.text(1), row.uuid(2), row.text(3), row.text(4), row.decimal(5), row.decimal(6), row.count(7)));
    }

    private static SqlValues availParams(UUID tenantId, LocalDate today, Collection<UUID> branches, String like) {
        SqlValues p = SqlValues.of("t", tenantId).and("today", today).and("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches);
        if (like != null) {
            p.and("like", like);
        }
        return p;
    }
}
