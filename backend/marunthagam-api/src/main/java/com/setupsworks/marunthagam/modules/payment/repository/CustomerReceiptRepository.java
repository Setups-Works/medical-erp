package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.CustomerReceipt;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerReceiptRepository extends SettlementRepository<CustomerReceipt> {

    /** Receipts by cheque; the sums are null when there is nothing to add up. */
    interface ChequeTotals {

        long getWaiting();

        BigDecimal getWaitingAmount();

        long getPostDated();

        BigDecimal getPostDatedAmount();

        long getCleared();
    }

    /** {@code waiting}: not cleared yet; {@code postDated}: those of them dated after {@code today}. */
    @Query("""
            select count(r) filter (where r.status = 'RECORDED') as waiting,
                   sum(r.amount) filter (where r.status = 'RECORDED') as waitingAmount,
                   count(r) filter (where r.status = 'RECORDED' and r.cheque.chequeDate > :today) as postDated,
                   sum(r.amount) filter (where r.status = 'RECORDED' and r.cheque.chequeDate > :today) as postDatedAmount,
                   count(r) filter (where r.status = 'CLEARED') as cleared
              from CustomerReceipt r where r.tenantId = :tenantId and r.cheque.chequeNo is not null""")
    ChequeTotals sumCheques(@Param("tenantId") UUID tenantId, @Param("today") LocalDate today);

    /** Received in the days, both included; null when nothing was. */
    @Query("""
            select sum(r.amount) from CustomerReceipt r
             where r.tenantId = :tenantId and r.status <> 'REVERSED' and r.docDate between :from and :to""")
    BigDecimal sumReceived(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("""
            select sum(r.amount) from CustomerReceipt r
             where r.tenantId = :tenantId and r.branchId = :branchId and r.status <> 'REVERSED'
               and r.docDate between :from and :to""")
    BigDecimal sumReceivedAt(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("from") LocalDate from, @Param("to") LocalDate to);
}
