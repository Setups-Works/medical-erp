package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.WriteOffs;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link WriteOffs}: approved stock adjustments with the lines that took stock out, read for the destruction register. Plain JDBC under RLS; every statement names the tenant. */
@Service
class WriteOffService implements WriteOffs {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final String BASE = """
            select a.id, a.doc_no, a.branch_id, b.name, a.reason_code, r.label, a.decided_at, l.id, l.line_no, l.batch_id, l.item_id, l.item_name, l.batch_no, bt.expiry_date, -l.qty_change
              from stock_adjustment a
              join branch b on b.id = a.branch_id and b.tenant_id = a.tenant_id
              join stock_adjustment_reason r on r.code = a.reason_code
              join stock_adjustment_line l on l.adjustment_id = a.id and l.tenant_id = a.tenant_id and l.qty_change < 0
              left join batch bt on bt.id = l.batch_id and bt.tenant_id = l.tenant_id
             where a.tenant_id = :tenantId and a.status = 'APPROVED' """;

    private final NamedParameterJdbcTemplate jdbc;

    WriteOffService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<WriteOff> approved(UUID tenantId, Collection<String> reasons, Collection<UUID> branches, String like, int limit) {
        if (reasons.isEmpty() || branches.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("reasons", reasons).addValue("branches", branches).addValue("n", limit);
        String w = " and a.reason_code in (:reasons) and a.branch_id in (:branches)";
        if (like != null) {
            w += " and (lower(a.doc_no) like :like escape '\\' or lower(a.note) like :like escape '\\')";
            p.addValue("like", like);
        }
        // The newest adjustments first, limited by adjustment (a sub-select of ids), not by line.
        String sql = BASE + w + " and a.id in (select x.id from stock_adjustment x where x.tenant_id = :tenantId and x.status = 'APPROVED' and x.reason_code in (:reasons) and x.branch_id in (:branches) order by x.decided_at desc limit :n) order by a.decided_at desc, l.line_no";
        return group(jdbc.query(sql, p, (rs, n) -> row(rs)));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WriteOff> find(UUID tenantId, UUID adjustmentId) {
        return group(jdbc.query(BASE + " and a.id = :id order by l.line_no", new MapSqlParameterSource("tenantId", tenantId).addValue("id", adjustmentId), (rs, n) -> row(rs))).stream().findFirst();
    }

    private record Row(UUID id, String docNo, UUID branchId, String branch, String reason, String reasonLabel, java.time.LocalDate on, Line line) {
    }

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.sql.Timestamp at = rs.getTimestamp(7);
        Date exp = rs.getDate(14);
        BigDecimal qty = rs.getBigDecimal(15);
        return new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6), at == null ? null : at.toInstant().atZone(ZONE).toLocalDate(),
                new Line(rs.getObject(8, UUID.class), rs.getInt(9), rs.getObject(10, UUID.class), rs.getObject(11, UUID.class), rs.getString(12), rs.getString(13), exp == null ? null : exp.toLocalDate(), qty));
    }

    private static List<WriteOff> group(List<Row> rows) {
        Map<UUID, List<Row>> by = new LinkedHashMap<>();
        rows.forEach(r -> by.computeIfAbsent(r.id(), k -> new ArrayList<>()).add(r));
        return by.values().stream().map(l -> new WriteOff(l.get(0).id(), l.get(0).docNo(), l.get(0).branchId(), l.get(0).branch(), l.get(0).reason(), l.get(0).reasonLabel(), l.get(0).on(), l.stream().map(Row::line).toList())).toList();
    }
}
