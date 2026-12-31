package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucher;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GiftVoucherRepository extends JpaRepository<GiftVoucher, UUID> {

    interface EntryRow {

        UUID getId();

        String getKind();

        BigDecimal getAmount();

        BigDecimal getBalanceAfter();

        LocalDate getOn();

        String getTender();

        String getReference();

        UUID getInvoiceId();

        String getDocNo();

        String getNote();
    }

    /** What customers can still spend, and what is left on expired vouchers. */
    interface Totals {

        BigDecimal getUsable();

        BigDecimal getExpired();

        long getExpiredCount();
    }

    /** {@code pattern}: "%" finds all; {@code last4} and {@code code}: "" for none; {@code states}: {@code GiftVoucherRules.State} names. */
    @EntityGraph(attributePaths = { "branch", "party" })
    @Query("""
            select v from GiftVoucher v left join v.party p
             where v.tenantId = :tenantId and v.branch.id in :branchIds
               and (lower(coalesce(v.recipient, '')) like :pattern escape '!' or lower(p.name) like :pattern escape '!'
                    or right(v.code, 4) = :last4 or v.code = :code)
               and (case when v.status = CANCELLED then 'CANCELLED' when v.status = CLOSED then 'CLOSED' when v.balance = 0 then 'USED'
                         when v.expiresOn < :today then 'EXPIRED' else 'ACTIVE' end) in :states
             order by v.soldOn desc, v.id desc""")
    Page<GiftVoucher> search(@Param("tenantId") UUID tenantId, @Param("branchIds") Collection<UUID> branchIds,
            @Param("pattern") String pattern, @Param("last4") String last4, @Param("code") String code,
            @Param("states") Collection<String> states, @Param("today") LocalDate today, Pageable at);

    @Query("""
            select coalesce(sum(v.balance) filter (where v.expiresOn >= :today), 0) as usable,
                   coalesce(sum(v.balance) filter (where v.expiresOn < :today), 0) as expired,
                   count(v) filter (where v.expiresOn < :today and v.balance > 0) as expiredCount
              from GiftVoucher v where v.tenantId = :tenantId and v.branch.id in :branchIds and v.status = ACTIVE""")
    Totals totals(@Param("tenantId") UUID tenantId, @Param("branchIds") Collection<UUID> branchIds, @Param("today") LocalDate today);

    /** A customer's vouchers that can still pay a bill of this company, the one ending first on top. */
    @Query("""
            select v from GiftVoucher v where v.tenantId = :tenantId and v.party.id = :partyId and v.companyId = :companyId
               and v.status = ACTIVE and v.balance > 0 and v.expiresOn >= :today order by v.expiresOn, v.id""")
    List<GiftVoucher> findUsable(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId,
            @Param("companyId") UUID companyId, @Param("today") LocalDate today, Pageable at);

    Optional<GiftVoucher> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<GiftVoucher> findByTenantIdAndCode(UUID tenantId, String code);

    Optional<GiftVoucher> findByTenantIdAndCreditNoteId(UUID tenantId, UUID creditNoteId);

    boolean existsByTenantIdAndCode(UUID tenantId, String code);

    /** Lets one request at a time sell the voucher with this id, until its transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    int lockKey(@Param("key") String key);

    /** Holds the voucher until the transaction ends: its balance is spent by one request at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from GiftVoucher v where v.tenantId = :tenantId and v.id = :id")
    Optional<GiftVoucher> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from GiftVoucher v where v.tenantId = :tenantId and v.code = :code")
    Optional<GiftVoucher> findByCodeForUpdate(@Param("tenantId") UUID tenantId, @Param("code") String code);

    /** Everything that happened on a voucher, with the number of the bill it paid. */
    @Query(nativeQuery = true, value = """
            select e.id, e.kind, e.amount, e.balance_after as "balanceAfter", e.entry_date as "on", e.tender, e.reference,
                   e.invoice_id as "invoiceId", i.doc_no as "docNo", e.note
              from gift_voucher_entry e left join sales_invoice i on i.id = e.invoice_id and i.tenant_id = e.tenant_id
             where e.tenant_id = :tenantId and e.voucher_id = :voucherId order by e.created_at, e.id""")
    List<EntryRow> findEntries(@Param("tenantId") UUID tenantId, @Param("voucherId") UUID voucherId);
}
