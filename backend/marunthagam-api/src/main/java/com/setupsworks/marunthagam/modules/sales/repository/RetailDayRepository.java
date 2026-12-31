package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** One day's posted retail bills for the Retail dashboard, at the given branches (never none). */
public interface RetailDayRepository extends Repository<SalesInvoice, UUID> {

    String BILLS = """
            \si.tenant_id = :tenantId and i.status = 'POSTED' and i.sale_type = 'RETAIL' and i.doc_date = :day and i.branch_id in (:branches)\s""";

    interface Bills {

        long getCount();

        BigDecimal getTotal();
    }

    interface Amount {

        String getLabel();

        BigDecimal getAmount();
    }

    @Query(nativeQuery = true, value = """
            select count(*) as "count", coalesce(sum(i.grand_total), 0) as total from sales_invoice i where""" + BILLS)
    Bills countBills(@Param("tenantId") UUID tenantId, @Param("branches") Collection<UUID> branchIds, @Param("day") LocalDate day);

    /** Money taken at the bill per tender, biggest first. CREDIT is not money taken, so it is left out. */
    @Query(nativeQuery = true, value = """
            select coalesce(o.label, p.tender) as label, sum(p.amount) as amount
              from sales_payment p join sales_invoice i on i.id = p.invoice_id and i.tenant_id = p.tenant_id
              left join lookup_option o on o.list_code = 'pos_tender' and o.code = p.tender
             where p.tenant_id = :tenantId and p.tender <> 'CREDIT' and""" + BILLS + """
             group by coalesce(o.label, p.tender) order by sum(p.amount) desc, 1""")
    List<Amount> findCollections(@Param("tenantId") UUID tenantId, @Param("branches") Collection<UUID> branchIds, @Param("day") LocalDate day);

    /** Medicines by line value, biggest first. */
    @Query(nativeQuery = true, value = """
            select max(l.item_name) as label, sum(l.line_total) as amount
              from sales_line l join sales_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and""" + BILLS + """
             group by l.item_id order by sum(l.line_total) desc, 1 limit :limit""")
    List<Amount> findTopItems(@Param("tenantId") UUID tenantId, @Param("branches") Collection<UUID> branchIds, @Param("day") LocalDate day,
            @Param("limit") int limit);
}
