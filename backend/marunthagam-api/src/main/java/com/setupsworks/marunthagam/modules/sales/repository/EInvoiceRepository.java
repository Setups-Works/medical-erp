package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Posted wholesale invoices by the state of their e-invoice (WHS-06). */
public interface EInvoiceRepository extends Repository<SalesInvoice, UUID> {

    interface EInvoiceRow {

        UUID getId();

        String getDocNo();

        LocalDate getDocDate();

        String getCustomerName();

        String getBuyerGstin();

        BigDecimal getGrandTotal();

        String getStatus();

        String getIrn();

        Instant getAckAt();

        String getProvider();
    }

    interface Counts {

        long getPending();

        long getMade();

        long getNotRegistered();

        long getCancelled();
    }

    String POSTED = """
            \sfrom sales_invoice i left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.status = 'POSTED' and i.sale_type = 'WHOLESALE'\s""";
    String MADE = "i.einvoice_irn is not null and i.einvoice_cancelled_at is null";
    /** A bill of supply never gets one, so it doesn't wait for one either. */
    String PENDING = "i.einvoice_irn is null and not i.bill_of_supply and coalesce(i.customer_gstin, p.gstin) is not null";
    String NOT_REGISTERED = "i.einvoice_irn is null and coalesce(i.customer_gstin, p.gstin) is null";
    String CANCELLED = "i.einvoice_cancelled_at is not null";
    /** {@code state}: PENDING, MADE, NOT_REGISTERED, CANCELLED or ALL. {@code pattern}: "%" finds all. */
    String CHOSEN = POSTED + "and case :state when 'MADE' then " + MADE + " when 'PENDING' then " + PENDING + " when 'NOT_REGISTERED' then "
            + NOT_REGISTERED + " when 'CANCELLED' then " + CANCELLED + " else true end" + """
            \sand (lower(i.doc_no) like :pattern escape '!' or lower(coalesce(i.customer_name, p.name, '')) like :pattern escape '!')
               and i.doc_date between :from and :to\s""";

    /** The earliest first when only the pending ones are asked for, so they get theirs first; else the latest first. */
    @Query(nativeQuery = true, countQuery = "select count(*)" + CHOSEN, value = """
            select i.id, i.doc_no as "docNo", i.doc_date as "docDate", coalesce(i.customer_name, p.name) as "customerName",
                   coalesce(i.customer_gstin, p.gstin) as "buyerGstin", i.grand_total as "grandTotal", i.einvoice_irn as irn,
                   i.einvoice_ack_at as "ackAt", i.einvoice_provider as provider,
                   case when i.einvoice_cancelled_at is not null then 'CANCELLED' when i.einvoice_irn is not null then 'MADE'
                        when btrim(coalesce(i.customer_gstin, p.gstin, '')) = '' then 'NOT_REGISTERED' else 'PENDING' end as status""" + CHOSEN + """
            order by case when :state = 'PENDING' then i.doc_date end, case when :state = 'PENDING' then i.doc_no end,
                     i.doc_date desc, i.doc_no desc""")
    Page<EInvoiceRow> search(@Param("tenantId") UUID tenantId, @Param("state") String state, @Param("pattern") String pattern,
            @Param("from") LocalDate from, @Param("to") LocalDate to, Pageable at);

    @Query(nativeQuery = true, value = "select count(*) filter (where " + PENDING + ") as pending, count(*) filter (where " + MADE
            + ") as made, count(*) filter (where " + NOT_REGISTERED + ") as \"notRegistered\", count(*) filter (where " + CANCELLED
            + ") as cancelled" + POSTED)
    Counts countStates(@Param("tenantId") UUID tenantId);
}
