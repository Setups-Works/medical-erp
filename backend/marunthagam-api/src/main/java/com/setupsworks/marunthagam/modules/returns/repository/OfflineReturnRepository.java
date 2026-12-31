package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SoldBill;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads for sales returns taken offline (POS-15). */
public interface OfflineReturnRepository extends Repository<SoldBill, UUID> {

    interface Row {
        UUID getInvoiceId();

        UUID getKey();

        String getDocNo();

        LocalDate getDocDate();

        String getCustomerName();

        int getLineNo();

        String getItemName();

        String getBatchNo();

        BigDecimal getQty();

        BigDecimal getReturnedQty();

        BigDecimal getTotal();
    }

    /** The lines of the branch's newest bills that were paid in full with money. */
    @Query(nativeQuery = true, value = """
            with bill as (
                select i.id, i.idempotency_key, i.doc_no, i.doc_date, coalesce(i.customer_name, p.name) as customer_name
                  from sales_invoice i
                  left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
                 where i.tenant_id = :tenantId and i.branch_id = :branchId and i.status = 'POSTED' and i.doc_date >= :since
                   and exists (select 1 from sales_payment x where x.tenant_id = i.tenant_id and x.invoice_id = i.id)
                   and not exists (select 1 from sales_payment x where x.tenant_id = i.tenant_id and x.invoice_id = i.id
                                      and x.tender in ('CREDIT', 'VOUCHER'))
                 order by i.doc_date desc, i.id desc limit :bills)
            select b.id as "invoiceId", b.idempotency_key as "key", b.doc_no as "docNo", b.doc_date as "docDate",
                   b.customer_name as "customerName", l.line_no as "lineNo", l.item_name as "itemName", l.batch_no as "batchNo",
                   l.qty as qty, l.line_total as total,
                   (select coalesce(sum(rl.qty), 0)
                      from sales_return_line rl
                      join sales_return r on r.id = rl.return_id and r.tenant_id = rl.tenant_id
                     where rl.tenant_id = l.tenant_id and rl.sales_line_id = l.id
                       and r.status in ('DRAFT', 'POSTED')) as "returnedQty"
              from bill b
              join sales_line l on l.invoice_id = b.id and l.tenant_id = :tenantId
             order by b.doc_date desc, b.id desc, l.line_no""")
    List<Row> recent(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, @Param("since") LocalDate since,
            @Param("bills") int bills);

    /** The bill a computer made under {@code key}, once it has arrived. */
    @Query(nativeQuery = true, value = "select id from sales_invoice where tenant_id = :tenantId and idempotency_key = :key")
    Optional<UUID> invoiceByKey(@Param("tenantId") UUID tenantId, @Param("key") UUID key);

    /** True when the bill was paid with credit or a gift voucher, so cash is not what goes back. */
    @Query(nativeQuery = true, value = """
            select exists (select 1 from sales_payment
                            where tenant_id = :tenantId and invoice_id = :id and tender in ('CREDIT', 'VOUCHER'))""")
    boolean notPaidInMoney(@Param("tenantId") UUID tenantId, @Param("id") UUID invoiceId);
}
