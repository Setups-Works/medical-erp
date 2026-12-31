package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Reads for sales returns taken offline (POS-15). */
@Repository
public class OfflineReturnStore {

    public record Row(UUID invoiceId, UUID key, String docNo, LocalDate docDate, String customerName, int lineNo, String itemName,
            String batchNo, BigDecimal qty, BigDecimal returnedQty, BigDecimal total) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    OfflineReturnStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The lines of the branch's newest bills that were paid in full with money. */
    public List<Row> recent(UUID tenantId, UUID branchId, LocalDate since, int bills) {
        return jdbc.query("""
                with bill as (
                    select i.id, i.idempotency_key, i.doc_no, i.doc_date, coalesce(i.customer_name, p.name) as customer_name
                      from sales_invoice i
                      left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
                     where i.tenant_id = :tenantId and i.branch_id = :branchId and i.status = 'POSTED' and i.doc_date >= :since
                       and exists (select 1 from sales_payment x where x.tenant_id = i.tenant_id and x.invoice_id = i.id)
                       and not exists (select 1 from sales_payment x where x.tenant_id = i.tenant_id and x.invoice_id = i.id
                                          and x.tender in ('CREDIT', 'VOUCHER'))
                     order by i.doc_date desc, i.id desc limit :bills)
                select b.id, b.idempotency_key, b.doc_no, b.doc_date, b.customer_name, l.line_no, l.item_name, l.batch_no, l.qty, l.line_total,
                       (select coalesce(sum(rl.qty), 0)
                          from sales_return_line rl
                          join sales_return r on r.id = rl.return_id and r.tenant_id = rl.tenant_id
                         where rl.tenant_id = l.tenant_id and rl.sales_line_id = l.id
                           and r.status in ('DRAFT', 'POSTED')) as returned_qty
                  from bill b
                  join sales_line l on l.invoice_id = b.id and l.tenant_id = :tenantId
                 order by b.doc_date desc, b.id desc, l.line_no""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId).addValue("since", since)
                        .addValue("bills", bills),
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("idempotency_key", UUID.class), rs.getString("doc_no"),
                        rs.getObject("doc_date", LocalDate.class), rs.getString("customer_name"), rs.getInt("line_no"),
                        rs.getString("item_name"), rs.getString("batch_no"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("returned_qty"), rs.getBigDecimal("line_total")));
    }

    /** The bill a computer made under {@code key}, once it has arrived. */
    public Optional<UUID> invoiceByKey(UUID tenantId, UUID key) {
        return jdbc.queryForList("select id from sales_invoice where tenant_id = :tenantId and idempotency_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("key", key), UUID.class).stream().findFirst();
    }

    public Optional<String> creditNoteNo(UUID tenantId, UUID returnId) {
        return jdbc.queryForList("select credit_note_no from sales_credit_note where tenant_id = :tenantId and sales_return_id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", returnId), String.class).stream().findFirst();
    }

    /** True when the bill was paid with credit or a gift voucher, so cash is not what goes back. */
    public boolean notPaidInMoney(UUID tenantId, UUID invoiceId) {
        return !jdbc.queryForList("""
                select 1 from sales_payment
                 where tenant_id = :tenantId and invoice_id = :id and tender in ('CREDIT', 'VOUCHER') limit 1""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId), Integer.class).isEmpty();
    }
}
