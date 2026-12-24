package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Parcels (cases) of a delivery challan and the POD register (WHS-20). Plain JDBC under RLS; every statement names the tenant. */
@Repository
public class ChallanParcelStore {

    public record Parcel(int caseNo, BigDecimal weightKg, String note) {
    }

    public record PackedLine(int caseNo, int lineNo, String itemCode, String itemName, BigDecimal qty) {
    }

    public record NewParcel(int caseNo, BigDecimal weightKg, String note, List<Integer> lineNos, List<BigDecimal> qtys) {
    }

    public record PodRow(UUID id, String docNo, LocalDate docDate, String customerName, String status, String lrNo, String transporterName, Instant dispatchedAt, Instant deliveredAt, String receivedBy,
            int days) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ChallanParcelStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    public List<Parcel> parcels(UUID tenantId, UUID challanId) {
        return jdbc.query("select case_no, weight_kg, note from delivery_challan_parcel where tenant_id = :tenantId and challan_id = :c order by case_no", tenant(tenantId).addValue("c", challanId),
                (rs, n) -> new Parcel(rs.getInt(1), rs.getBigDecimal(2), rs.getString(3)));
    }

    public List<PackedLine> packed(UUID tenantId, UUID challanId) {
        return jdbc.query("""
                select p.case_no, pl.challan_line_no, i.code, i.name, pl.qty
                  from delivery_challan_parcel_line pl
                  join delivery_challan_parcel p on p.id = pl.parcel_id and p.tenant_id = pl.tenant_id
                  join delivery_challan_line l on l.challan_id = pl.challan_id and l.line_no = pl.challan_line_no and l.tenant_id = pl.tenant_id
                  join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                 where pl.tenant_id = :tenantId and pl.challan_id = :c order by p.case_no, pl.challan_line_no""", tenant(tenantId).addValue("c", challanId),
                (rs, n) -> new PackedLine(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5)));
    }

    /** Replaces every parcel of the challan with the given ones and sets the challan's parcel count and version. */
    public void replace(UUID tenantId, UUID challanId, List<NewParcel> parcels, UUID userId, Instant now) {
        MapSqlParameterSource p = tenant(tenantId).addValue("c", challanId);
        jdbc.update("delete from delivery_challan_parcel where tenant_id = :tenantId and challan_id = :c", p);
        for (NewParcel np : parcels) {
            UUID id = Uuids.v7();
            jdbc.update("""
                    insert into delivery_challan_parcel (id, tenant_id, challan_id, case_no, weight_kg, note, created_at, created_by, updated_at, updated_by)
                    values (:id, :tenantId, :c, :no, :w, :note, :now, :u, :now, :u)""",
                    tenant(tenantId).addValue("id", id).addValue("c", challanId).addValue("no", np.caseNo()).addValue("w", np.weightKg()).addValue("note", np.note()).addValue("now", Timestamp.from(now)).addValue("u", userId));
            for (int i = 0; i < np.lineNos().size(); i++) {
                jdbc.update("insert into delivery_challan_parcel_line (id, tenant_id, parcel_id, challan_line_no, challan_id, qty, created_at, created_by) values (:id, :tenantId, :pid, :ln, :c, :q, :now, :u)",
                        tenant(tenantId).addValue("id", Uuids.v7()).addValue("pid", id).addValue("ln", np.lineNos().get(i)).addValue("c", challanId).addValue("q", np.qtys().get(i)).addValue("now", Timestamp.from(now))
                                .addValue("u", userId));
            }
        }
        jdbc.update("update delivery_challan set parcels = :n, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :tenantId and id = :c",
                p.addValue("n", parcels.size()).addValue("now", Timestamp.from(now)).addValue("u", userId));
    }

    private static final String POD_FROM = """
             from delivery_challan c
             join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
             left join transporter t on t.id = c.transporter_id and t.tenant_id = c.tenant_id
            where c.tenant_id = :tenantId and c.status in ('DISPATCHED', 'DELIVERED')""";

    private static String podWhere(String state, UUID customerId, LocalDate from, LocalDate to, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder();
        if (state != null) {
            w.append(" and c.status = :state");
            p.addValue("state", state);
        }
        if (customerId != null) {
            w.append(" and c.party_id = :cust");
            p.addValue("cust", customerId);
        }
        if (from != null) {
            w.append(" and c.doc_date >= :from");
            p.addValue("from", java.sql.Date.valueOf(from));
        }
        if (to != null) {
            w.append(" and c.doc_date <= :to");
            p.addValue("to", java.sql.Date.valueOf(to));
        }
        return w.toString();
    }

    public long podCount(UUID tenantId, String state, UUID customerId, LocalDate from, LocalDate to) {
        MapSqlParameterSource p = tenant(tenantId);
        Long n = jdbc.queryForObject("select count(*)" + POD_FROM + podWhere(state, customerId, from, to, p), p, Long.class);
        return n == null ? 0 : n;
    }

    /** Oldest-waiting first for the awaiting view; newest first otherwise. days = whole days from dispatch to delivery (or to now while waiting). */
    public List<PodRow> pod(UUID tenantId, String state, UUID customerId, LocalDate from, LocalDate to, Instant now, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("now", Timestamp.from(now)).addValue("o", offset).addValue("n", limit);
        String w = podWhere(state, customerId, from, to, p);
        return jdbc.query("select c.id, c.doc_no, c.doc_date, p.name, c.status, c.lr_no, t.name, c.dispatched_at, c.delivered_at, c.received_by, "
                + "floor(extract(epoch from (coalesce(c.delivered_at, :now) - c.dispatched_at)) / 86400)::int" + POD_FROM + w
                + " order by " + ("DISPATCHED".equals(state) ? "c.dispatched_at, c.doc_no" : "c.dispatched_at desc, c.doc_no desc") + " offset :o limit :n", p, (rs, n) -> {
                    Timestamp d = rs.getTimestamp(8);
                    Timestamp v = rs.getTimestamp(9);
                    return new PodRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), d == null ? null : d.toInstant(),
                            v == null ? null : v.toInstant(), rs.getString(10), rs.getInt(11));
                });
    }

    public record TrackRow(UUID id, String docNo, LocalDate docDate, String customerName, String status, String orderNo, int parcels, String lrNo, String transporterName, String vehicleNo, Instant since, int days) {
    }

    private static final String TRACK_FROM = """
             from delivery_challan c
             join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
             left join sales_order o on o.id = c.order_id and o.tenant_id = c.tenant_id
             left join transporter t on t.id = c.transporter_id and t.tenant_id = c.tenant_id
            where c.tenant_id = :tenantId and c.status <> 'CANCELLED'""";
    private static final String SINCE = "case c.status when 'PACKED' then c.packed_at when 'DISPATCHED' then c.dispatched_at else c.delivered_at end";
    private static final String DAYS = "floor(extract(epoch from (:now - (" + SINCE + "))) / 86400)::int";

    private static String trackWhere(String stage, boolean lateOnly, String like, int lateAfter, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder();
        if (stage == null) {
            w.append(" and c.status in ('PACKED', 'DISPATCHED')");
        } else {
            w.append(" and c.status = :stage");
            p.addValue("stage", stage);
        }
        if (lateOnly) {
            w.append(" and c.status in ('PACKED', 'DISPATCHED') and ").append(DAYS).append(" >= :late");
        }
        p.addValue("late", lateAfter);
        if (like != null) {
            w.append(" and (lower(c.doc_no) like :like escape '\\' or lower(p.name) like :like escape '\\' or lower(coalesce(c.lr_no, '')) like :like escape '\\' or lower(coalesce(o.doc_no, '')) like :like escape '\\')");
            p.addValue("like", like);
        }
        return w.toString();
    }

    public long trackCount(UUID tenantId, String stage, boolean lateOnly, String like, int lateAfter, Instant now) {
        MapSqlParameterSource p = tenant(tenantId).addValue("now", Timestamp.from(now));
        Long n = jdbc.queryForObject("select count(*)" + TRACK_FROM + trackWhere(stage, lateOnly, like, lateAfter, p), p, Long.class);
        return n == null ? 0 : n;
    }

    /** The longest-waiting first for the open stages; the latest first for delivered. */
    public List<TrackRow> track(UUID tenantId, String stage, boolean lateOnly, String like, int lateAfter, Instant now, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("now", Timestamp.from(now)).addValue("o", offset).addValue("n", limit);
        String w = trackWhere(stage, lateOnly, like, lateAfter, p);
        return jdbc.query("select c.id, c.doc_no, c.doc_date, p.name, c.status, o.doc_no, c.parcels, c.lr_no, t.name, c.vehicle_no, " + SINCE + ", " + DAYS + TRACK_FROM + w
                + " order by " + SINCE + ("DELIVERED".equals(stage) ? " desc" : "") + ", c.doc_no offset :o limit :n", p,
                (rs, n) -> new TrackRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getString(6), rs.getInt(7), rs.getString(8), rs.getString(9), rs.getString(10),
                        rs.getTimestamp(11).toInstant(), rs.getInt(12)));
    }

    /** packed, in transit, late among those two, delivered in the last 7 days. */
    public long[] trackCounts(UUID tenantId, int lateAfter, Instant now) {
        MapSqlParameterSource p = tenant(tenantId).addValue("now", Timestamp.from(now)).addValue("late", lateAfter).addValue("week", Timestamp.from(now.minus(java.time.Duration.ofDays(7))));
        return jdbc.query("select count(*) filter (where status = 'PACKED'), count(*) filter (where status = 'DISPATCHED'), "
                + "count(*) filter (where status in ('PACKED', 'DISPATCHED') and floor(extract(epoch from (:now - (case status when 'PACKED' then packed_at else dispatched_at end))) / 86400) >= :late), "
                + "count(*) filter (where status = 'DELIVERED' and delivered_at >= :week) from delivery_challan c where tenant_id = :tenantId", p,
                rs -> rs.next() ? new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4) } : new long[4]);
    }

    public long[] podCounts(UUID tenantId) {
        MapSqlParameterSource p = tenant(tenantId);
        return jdbc.query("select count(*) filter (where status = 'DISPATCHED'), count(*) filter (where status = 'DELIVERED') from delivery_challan where tenant_id = :tenantId", p,
                rs -> rs.next() ? new long[] { rs.getLong(1), rs.getLong(2) } : new long[] { 0, 0 });
    }
}
