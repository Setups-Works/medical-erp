package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** What a branch sold over the counter lately, by batch: the only proof there is when the bill is lost (RET-09). */
@Repository
public class NoBillReturnStore {

    /** {@code paidEach} is what the customer paid for one at the last sale, tax included. */
    public record Sold(UUID batchId, UUID itemId, String itemName, String batchNo, LocalDate expiryDate, BigDecimal soldQty,
            BigDecimal returnedQty, LocalDate lastSoldOn, BigDecimal paidEach, BigDecimal mrp, String scheduleSold) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    NoBillReturnStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** One transaction at a time per batch, so two returns together never take back more than was sold. */
    public void lockBatches(Collection<UUID> batchIds) {
        batchIds.stream().map(UUID::toString).sorted().forEach(id -> jdbc.query(
                "select pg_advisory_xact_lock(hashtextextended('no-bill-return:' || :id, 0))", new MapSqlParameterSource("id", id), rs -> {
                }));
    }

    public List<Sold> search(UUID tenantId, UUID branchId, LocalDate since, String pattern, int limit) {
        // The words choose the batches; every sale of a chosen batch still counts, whatever name it was billed under.
        return find(tenantId, branchId, since, " and " + """
                l.batch_id in (select m.batch_id from sales_line m where m.tenant_id = :tenantId
                     and (lower(m.item_name) like :pattern escape '\\' or lower(m.batch_no) like :pattern escape '\\'))""",
                new MapSqlParameterSource("pattern", pattern).addValue("limit", limit));
    }

    public List<Sold> batches(UUID tenantId, UUID branchId, LocalDate since, Collection<UUID> batchIds) {
        return find(tenantId, branchId, since, " and l.batch_id in (:batchIds)",
                new MapSqlParameterSource("batchIds", batchIds).addValue("limit", batchIds.size()));
    }

    private List<Sold> find(UUID tenantId, UUID branchId, LocalDate since, String match, MapSqlParameterSource p) {
        return jdbc.query("""
                with sold as (
                    select l.batch_id, sum(l.qty) as qty, max(i.doc_date) as last_on
                      from sales_line l
                      join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                     where l.tenant_id = :tenantId and l.batch_id is not null and not l.replacement
                       and i.branch_id = :branchId and i.status = 'POSTED' and i.sale_type = 'RETAIL'
                       and i.doc_date >= :since""" + match + """

                     group by l.batch_id)
                select s.batch_id, x.item_id, x.item_name, x.batch_no, x.expiry_date, s.qty, s.last_on, x.paid, x.mrp,
                       x.schedule_code,
                       (select coalesce(sum(rl.qty), 0)
                          from sales_return_line rl
                          join sales_return r on r.id = rl.return_id and r.tenant_id = rl.tenant_id
                          left join sales_invoice ri on ri.id = r.sales_invoice_id and ri.tenant_id = r.tenant_id
                         where rl.tenant_id = :tenantId and rl.batch_id = s.batch_id and r.branch_id = :branchId
                           and r.status in ('DRAFT', 'POSTED')
                           and (r.no_bill and r.return_date >= :since
                                or ri.sale_type = 'RETAIL' and ri.doc_date >= :since)) as returned
                  from sold s
                  join lateral (
                    select l.item_id, l.item_name, l.batch_no, l.expiry_date, l.mrp, l.schedule_code, l.line_total / l.qty as paid
                      from sales_line l
                      join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                     where l.tenant_id = :tenantId and l.batch_id = s.batch_id and not l.replacement
                       and i.branch_id = :branchId and i.status = 'POSTED' and i.sale_type = 'RETAIL'
                       and i.doc_date >= :since
                     order by i.doc_date desc, i.id desc, l.line_no limit 1) x on true
                 order by lower(x.item_name), x.expiry_date, s.batch_id limit :limit""",
                p.addValue("tenantId", tenantId).addValue("branchId", branchId).addValue("since", since),
                (rs, n) -> new Sold(rs.getObject("batch_id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getString("item_name"), rs.getString("batch_no"), rs.getObject("expiry_date", LocalDate.class),
                        rs.getBigDecimal("qty"), rs.getBigDecimal("returned"), rs.getObject("last_on", LocalDate.class),
                        rs.getBigDecimal("paid"), rs.getBigDecimal("mrp"), rs.getString("schedule_code")));
    }
}
