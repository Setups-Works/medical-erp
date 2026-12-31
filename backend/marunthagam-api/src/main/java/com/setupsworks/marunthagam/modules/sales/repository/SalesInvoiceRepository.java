package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalesInvoiceRepository extends JpaRepository<SalesInvoice, UUID> {

    /** What a customer last paid for a medicine. */
    interface LastRate {

        UUID getItemId();

        BigDecimal getRate();

        BigDecimal getDiscountPct();

        String getDocNo();

        LocalDate getDocDate();
    }

    /** A walk-in mobile seen on more than one bill (POS-30). */
    interface RepeatWalkIn {

        String getMobile();

        String getName();

        long getVisits();

        LocalDate getLastVisit();

        BigDecimal getTotal();
    }

    /** Locked until the transaction ends, so two posts or two prints of one invoice go one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from SalesInvoice i where i.tenantId = :tenantId and i.id = :id")
    Optional<SalesInvoice> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    Optional<SalesInvoice> findByTenantIdAndIdAndStatusNot(UUID tenantId, UUID id, SalesInvoiceStatus status);

    /** Keeps the portal's answer once, never over an IRN the invoice already has: 0 when it has one. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update sales_invoice set einvoice_irn = :irn, einvoice_ack_no = :ackNo, einvoice_ack_at = :ackAt, einvoice_signed_qr = :signedQr,
                   einvoice_provider = :provider, updated_at = :now, updated_by = :by
             where tenant_id = :tenantId and id = :id and einvoice_irn is null""")
    int saveEInvoice(@Param("tenantId") UUID tenantId, @Param("id") UUID id, @Param("irn") String irn, @Param("ackNo") String ackNo,
            @Param("ackAt") Instant ackAt, @Param("signedQr") String signedQr, @Param("provider") String provider, @Param("by") UUID by,
            @Param("now") Instant now);

    /** Marks the IRN cancelled once; 0 when it changed or was cancelled meanwhile. The IRN itself stays. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update sales_invoice set einvoice_cancelled_at = :at, einvoice_cancel_code = :code, einvoice_cancel_remark = :remark,
                   einvoice_cancelled_by = :by, updated_at = :now, updated_by = :by
             where tenant_id = :tenantId and id = :id and einvoice_irn = :irn and einvoice_cancelled_at is null""")
    int cancelEInvoice(@Param("tenantId") UUID tenantId, @Param("id") UUID id, @Param("irn") String irn, @Param("at") Instant at,
            @Param("code") String code, @Param("remark") String remark, @Param("by") UUID by, @Param("now") Instant now);

    Optional<SalesInvoice> findByTenantIdAndIdAndStatus(UUID tenantId, UUID id, SalesInvoiceStatus status);

    /** A draft holds no stock, money or number, so it is really removed. Children first; then {@link #deleteDraft}. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            with d as (select id from sales_invoice where tenant_id = :tenantId and id = :id and status = 'DRAFT'),
                 c as (delete from sales_invoice_charge x using d where x.tenant_id = :tenantId and x.invoice_id = d.id),
                 t as (delete from sales_invoice_dispatch x using d where x.tenant_id = :tenantId and x.invoice_id = d.id)
            delete from sales_line x using d where x.tenant_id = :tenantId and x.invoice_id = d.id""")
    void deleteDraftParts(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = "delete from sales_invoice where tenant_id = :tenantId and id = :id and status = 'DRAFT'")
    int deleteDraft(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    Optional<SalesInvoice> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID idempotencyKey);

    boolean existsByTenantIdAndBranchIdAndFyIdAndDocNo(UUID tenantId, UUID branchId, UUID fyId, String docNo);

    Optional<SalesInvoice> findFirstByTenantIdAndPartyIdAndStatusOrderByPostedAtDescIdDesc(UUID tenantId, UUID partyId, SalesInvoiceStatus status);

    /** What the customer bought on posted bills from {@code from} on (PRC-15: offers for accumulated purchases). */
    @Query("""
            select coalesce(sum(i.totals.grandTotal), 0) from SalesInvoice i
             where i.tenantId = :tenantId and i.partyId = :partyId and i.status = POSTED and i.docDate >= :from""")
    BigDecimal sumSpentSince(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId, @Param("from") LocalDate from);

    /** MKT-05: for each of the medicines, the price and discount this customer last paid. */
    @Query(nativeQuery = true, value = """
            select distinct on (l.item_id) l.item_id as "itemId", l.rate as rate, l.discount_pct as "discountPct", s.doc_no as "docNo",
                   s.doc_date as "docDate"
              from sales_invoice s join sales_line l on l.tenant_id = s.tenant_id and l.invoice_id = s.id
             where s.tenant_id = :tenantId and s.party_id = :partyId and s.status = 'POSTED' and l.item_id in (:items)
             order by l.item_id, s.posted_at desc, s.id desc""")
    List<LastRate> findLastRates(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId, @Param("items") Collection<UUID> itemIds);

    /** Mobiles with two or more posted bills at these branches that belong to no saved customer, most visits first. */
    @Query(nativeQuery = true, value = """
            select i.walkin_mobile as mobile, count(*) as visits, max(i.doc_date) as "lastVisit", sum(i.grand_total) as total,
                   (array_agg(i.customer_name order by i.posted_at desc) filter (where i.customer_name is not null))[1] as name
              from sales_invoice i
             where i.tenant_id = :tenantId and i.branch_id in (:branches) and i.status = 'POSTED'
               and i.party_id is null and i.walkin_mobile is not null
               and not exists (select 1 from party p where p.tenant_id = i.tenant_id and p.phone = i.walkin_mobile)
             group by i.walkin_mobile having count(*) >= 2
             order by visits desc, "lastVisit" desc, i.walkin_mobile limit :limit""")
    List<RepeatWalkIn> findRepeatWalkIns(@Param("tenantId") UUID tenantId, @Param("branches") Collection<UUID> branchIds, @Param("limit") int limit);

    /** Lets one request with this key at a time go on, until its transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    int lockKey(@Param("key") String key);
}
