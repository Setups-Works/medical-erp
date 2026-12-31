package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SoldLine;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** What a branch sold over the counter lately, by batch: the only proof there is when the bill is lost (RET-09). */
public interface NoBillGoodsRepository extends Repository<SoldLine, UUID> {

    /** {@code paidEach} is what the customer paid for one at the last sale, tax included. */
    interface Sold {
        UUID getBatchId();

        UUID getItemId();

        String getItemName();

        String getBatchNo();

        LocalDate getExpiryDate();

        BigDecimal getSoldQty();

        BigDecimal getReturnedQty();

        LocalDate getLastSoldOn();

        BigDecimal getPaidEach();

        BigDecimal getMrp();

        String getScheduleSold();
    }

    String SOLD_LATELY = """
            with sold as (
                select l.batch_id, sum(l.qty) as qty, max(i.doc_date) as last_on
                  from sales_line l
                  join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.batch_id is not null and not l.replacement
                   and i.branch_id = :branchId and i.status = 'POSTED' and i.sale_type = 'RETAIL'
                   and i.doc_date >= :since
            """;
    String WITH_LAST_SALE = """
                 group by l.batch_id)
            select s.batch_id as "batchId", x.item_id as "itemId", x.item_name as "itemName", x.batch_no as "batchNo",
                   x.expiry_date as "expiryDate", s.qty as "soldQty", s.last_on as "lastSoldOn", x.paid as "paidEach",
                   x.mrp as mrp, x.schedule_code as "scheduleSold",
                   (select coalesce(sum(rl.qty), 0)
                      from sales_return_line rl
                      join sales_return r on r.id = rl.return_id and r.tenant_id = rl.tenant_id
                      left join sales_invoice ri on ri.id = r.sales_invoice_id and ri.tenant_id = r.tenant_id
                     where rl.tenant_id = :tenantId and rl.batch_id = s.batch_id and r.branch_id = :branchId
                       and r.status in ('DRAFT', 'POSTED')
                       and (r.no_bill and r.return_date >= :since
                            or ri.sale_type = 'RETAIL' and ri.doc_date >= :since)) as "returnedQty"
              from sold s
              join lateral (
                select l.item_id, l.item_name, l.batch_no, l.expiry_date, l.mrp, l.schedule_code, l.line_total / l.qty as paid
                  from sales_line l
                  join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.batch_id = s.batch_id and not l.replacement
                   and i.branch_id = :branchId and i.status = 'POSTED' and i.sale_type = 'RETAIL'
                   and i.doc_date >= :since
                 order by i.doc_date desc, i.id desc, l.line_no limit 1) x on true
             order by lower(x.item_name), x.expiry_date, s.batch_id limit :limit""";

    /**
     * {@code contains} (a pattern of {@code SearchText}) chooses the batches by name or batch number; every sale of a
     * chosen batch still counts, whatever name it was billed under.
     */
    @Query(nativeQuery = true, value = SOLD_LATELY + """
            and l.batch_id in (select m.batch_id from sales_line m where m.tenant_id = :tenantId
                 and (lower(m.item_name) like :contains escape '!' or lower(m.batch_no) like :contains escape '!'))
            """ + WITH_LAST_SALE)
    List<Sold> search(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, @Param("since") LocalDate since,
            @Param("contains") String contains, @Param("limit") int limit);

    @Query(nativeQuery = true, value = SOLD_LATELY + " and l.batch_id in (:batchIds) " + WITH_LAST_SALE)
    List<Sold> batches(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("since") LocalDate since, @Param("batchIds") Collection<UUID> batchIds, @Param("limit") int limit);

    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    /** One transaction at a time per batch, so two returns together never take back more than was sold. */
    default void lockBatches(Collection<UUID> batchIds) {
        batchIds.stream().map(UUID::toString).sorted().forEach(id -> lock("no-bill-return:" + id));
    }
}
