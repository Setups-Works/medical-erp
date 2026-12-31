package com.setupsworks.marunthagam.modules.sales.repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.BillRow;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.Filter;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.GroupRow;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.Grouping;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.ShiftRow;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Read models for the sales registers: plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class SalesRegisterQueries {

    private static final String FROM = """
              from sales_invoice i
              left join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
              left join party c on c.id = i.party_id and c.tenant_id = i.tenant_id
              left join prescription p on p.id = i.prescription_id and p.tenant_id = i.tenant_id
              left join app_user u on u.id = i.created_by and u.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.status = 'POSTED'
               and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
               and (cast(:from as date) is null or i.doc_date >= :from)
               and (cast(:to as date) is null or i.doc_date <= :to)
               and (cast(:pattern as text) is null or lower(i.doc_no) like :pattern escape '\\'
                    or lower(coalesce(c.name, i.customer_name)) like :pattern escape '\\')""";

    private static final String TAX = "(i.cgst_total + i.sgst_total + i.igst_total + i.cess_total)";

    private static final String SHIFT_FROM = """
              from cash_shift s
              join branch b on b.id = s.branch_id and b.tenant_id = s.tenant_id
              left join app_user u on u.id = s.opened_by and u.tenant_id = s.tenant_id
             where s.tenant_id = :tenantId
               and (cast(:branchId as uuid) is null or s.branch_id = :branchId)
               and (cast(:from as date) is null or (s.opened_at at time zone 'Asia/Kolkata')::date >= :from)
               and (cast(:to as date) is null or (s.opened_at at time zone 'Asia/Kolkata')::date <= :to)""";

    private final NamedParameterJdbcTemplate jdbc;

    SalesRegisterQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** SQL text for a grouping's key and label: fixed strings chosen by the enum, never by the caller's text. */
    private record Group(String key, String label, boolean byTime) {
    }

    private static Group group(Grouping by) {
        return switch (by) {
            case DAY -> new Group("to_char(i.doc_date, 'YYYY-MM-DD')", "to_char(i.doc_date, 'YYYY-MM-DD')", true);
            case MONTH -> new Group("to_char(i.doc_date, 'YYYY-MM')", "to_char(i.doc_date, 'YYYY-MM')", true);
            case CUSTOMER -> new Group("coalesce(i.party_id::text, lower(i.customer_name), '')",
                    "coalesce(c.name, i.customer_name, '')", false);
            case DOCTOR -> new Group("coalesce(p.doctor_id::text, lower(p.doctor_name_snapshot), '')",
                    "coalesce(p.doctor_name_snapshot, '')", false);
            case USER -> new Group("coalesce(i.created_by::text, '')", "coalesce(u.full_name, '')", false);
            case BRANCH -> new Group("i.branch_id::text", "coalesce(b.name, '')", false);
        };
    }

    public long groupCount(UUID tenantId, Grouping by, Filter f) {
        return count("select count(distinct " + group(by).key() + ") " + FROM, params(tenantId, f));
    }

    public List<GroupRow> groups(UUID tenantId, Grouping by, Filter f, int offset, int limit) {
        Group g = group(by);
        String order = g.byTime() ? "1 desc" : "sum(i.grand_total) desc, 2, 1";
        return jdbc.query("select " + g.key() + " as k, min(" + g.label() + ") as label, count(*) as n, "
                + "sum(i.taxable_total) as taxable, sum(" + TAX + ") as tax, sum(i.grand_total) as total\n" + FROM
                + "\n group by 1 order by " + order + " offset :offset limit :limit",
                params(tenantId, f).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new GroupRow(rs.getString("k"), rs.getString("label"), rs.getLong("n"),
                        rs.getBigDecimal("taxable"), rs.getBigDecimal("tax"), rs.getBigDecimal("total")));
    }

    public long billCount(UUID tenantId, Filter f) {
        return count("select count(*) " + FROM, params(tenantId, f));
    }

    public List<BillRow> bills(UUID tenantId, Filter f, int offset, int limit) {
        return jdbc.query("select i.id, i.doc_no, i.doc_date, b.name as branch_name, "
                + "coalesce(c.name, i.customer_name) as customer, p.doctor_name_snapshot, u.full_name, "
                + "i.payment_mode_label, i.taxable_total, " + TAX + " as tax, i.grand_total\n" + FROM
                + "\n order by i.doc_date desc, i.doc_no desc, i.id offset :offset limit :limit",
                params(tenantId, f).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new BillRow(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                        rs.getDate("doc_date").toLocalDate(), rs.getString("branch_name"), rs.getString("customer"),
                        rs.getString("doctor_name_snapshot"), rs.getString("full_name"),
                        rs.getString("payment_mode_label"), rs.getBigDecimal("taxable_total"),
                        rs.getBigDecimal("tax"), rs.getBigDecimal("grand_total")));
    }

    public long shiftCount(UUID tenantId, Filter f) {
        return count("select count(*) " + SHIFT_FROM, params(tenantId, f));
    }

    public List<ShiftRow> shifts(UUID tenantId, Filter f, int offset, int limit) {
        // A closed shift keeps the figures snapshotted at closing; an open one is summed from its bills.
        return jdbc.query("""
                select s.id, b.name as branch_name, u.full_name, s.opened_at, s.closed_at,
                       coalesce(s.bills_count, (select count(*) from sales_invoice i where i.tenant_id = s.tenant_id
                           and i.branch_id = s.branch_id and i.status = 'POSTED' and i.posted_at >= s.opened_at)) as bills,
                       coalesce(s.sales_total, (select coalesce(sum(i.grand_total), 0) from sales_invoice i
                           where i.tenant_id = s.tenant_id and i.branch_id = s.branch_id and i.status = 'POSTED'
                           and i.posted_at >= s.opened_at)) as total
                """ + SHIFT_FROM + "\n order by s.opened_at desc, s.id offset :offset limit :limit",
                params(tenantId, f).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> {
                    Timestamp closed = rs.getTimestamp("closed_at");
                    return new ShiftRow(rs.getObject("id", UUID.class), rs.getString("branch_name"),
                            rs.getString("full_name"), rs.getTimestamp("opened_at").toInstant(),
                            closed == null ? null : closed.toInstant(), rs.getLong("bills"), rs.getBigDecimal("total"));
                });
    }

    private long count(String sql, MapSqlParameterSource p) {
        Long n = jdbc.queryForObject(sql, p, Long.class);
        return n == null ? 0 : n;
    }

    private static MapSqlParameterSource params(UUID tenantId, Filter f) {
        return new MapSqlParameterSource("tenantId", tenantId)
                .addValue("branchId", f.branchId(), Types.OTHER)
                .addValue("from", f.from() == null ? null : Date.valueOf(f.from()), Types.DATE)
                .addValue("to", f.to() == null ? null : Date.valueOf(f.to()), Types.DATE)
                .addValue("pattern", f.q() == null ? null : "%" + f.q().toLowerCase(Locale.ROOT).replace("\\", "\\\\")
                        .replace("%", "\\%").replace("_", "\\_") + "%", Types.VARCHAR);
    }
}
