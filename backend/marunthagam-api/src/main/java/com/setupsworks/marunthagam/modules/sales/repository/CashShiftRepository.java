package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.CashShift;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Counter shifts, and the posted bills, refunds and vouchers of a branch in a shift's window ({@code from} to {@code to}, both included). */
public interface CashShiftRepository extends JpaRepository<CashShift, UUID> {

    interface Sales {

        int getBills();

        BigDecimal getTotal();

        BigDecimal getCash();
    }

    interface NamedAmount {

        String getName();

        BigDecimal getAmount();
    }

    interface Transaction {

        UUID getInvoiceId();

        String getDocNo();

        Instant getPostedAt();

        String getCustomerName();

        BigDecimal getTotal();

        BigDecimal getCash();

        String getPaymentLabel();
    }

    /** The posted bills of the window. */
    String BILLS = """
            si.tenant_id = :tenantId and si.branch_id = :branchId and si.status = 'POSTED' and si.posted_at between :from and :to\s""";

    /** What of a bill was not paid by UPI, card, wallet or credit. */
    String CASH = """
            si.grand_total - coalesce((select sum(sp.amount) from sales_payment sp
                where sp.invoice_id = si.id and sp.tenant_id = si.tenant_id and sp.tender <> 'CASH'), 0)""";

    @EntityGraph(attributePaths = "branch")
    @Query("""
            select s from CashShift s where s.tenantId = :tenantId and s.branch.id in :branchIds and s.status in :states
             order by s.openedAt desc, s.id""")
    Page<CashShift> findLatest(@Param("tenantId") UUID tenantId, @Param("branchIds") Collection<UUID> branchIds,
            @Param("states") Collection<CashShift.Status> states, Pageable at);

    Optional<CashShift> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from CashShift s where s.tenantId = :tenantId and s.id = :id")
    Optional<CashShift> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("select s from CashShift s where s.tenantId = :tenantId and s.branch.id = :branchId and s.status = OPEN")
    Optional<CashShift> findOpen(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId);

    /** The shift an Idempotency-Key already opened. */
    Optional<CashShift> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID idempotencyKey);

    /** Lets one request at a time open a shift of a branch, until its transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    int lockKey(@Param("key") String key);

    @Query(nativeQuery = true, value = "select count(*) as bills, coalesce(sum(si.grand_total), 0) as total, coalesce(sum(" + CASH
            + "), 0) as cash from sales_invoice si where " + BILLS)
    Sales sumSales(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, @Param("from") Instant from,
            @Param("to") Instant to);

    /** What was paid by anything but cash. */
    @Query(nativeQuery = true, value = """
            select sp.tender as name, sum(sp.amount) as amount from sales_payment sp
              join sales_invoice si on si.id = sp.invoice_id and si.tenant_id = sp.tenant_id
             where sp.tender <> 'CASH' and\s""" + BILLS + "group by sp.tender order by sp.tender")
    List<NamedAmount> sumOtherTenders(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("from") Instant from, @Param("to") Instant to);

    /**
     * Posted credit notes of the branch settled as REFUND, less those whose money went back online in the same window: that
     * money never left the drawer (POS-08).
     */
    @Query(nativeQuery = true, value = """
            select coalesce((select sum(cn.grand_total) from sales_credit_note cn
                              where cn.tenant_id = :tenantId and cn.branch_id = :branchId and cn.status = 'POSTED' and cn.settle_mode = 'REFUND'
                                and cn.posted_at between :from and :to), 0)
                 - coalesce((select sum(f.amount) from payment_gateway_refund f
                               join sales_credit_note cn on cn.id = f.credit_note_id and cn.tenant_id = f.tenant_id
                              where f.tenant_id = :tenantId and f.status <> 'FAILED' and cn.branch_id = :branchId and cn.status = 'POSTED'
                                and cn.settle_mode = 'REFUND' and cn.posted_at between :from and :to
                                and f.created_at between :from and :to), 0)""")
    BigDecimal sumCashRefunds(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, @Param("from") Instant from,
            @Param("to") Instant to);

    /** Gift vouchers sold for cash, less those refunded in cash (CRM-09). */
    @Query("""
            select coalesce(sum(case when e.kind = SALE then e.amount else -e.amount end), 0) from GiftVoucherEntry e
             where e.tenantId = :tenantId and e.branchId = :branchId and e.tender = 'CASH' and e.createdAt between :from and :to""")
    BigDecimal sumVoucherCash(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId, @Param("from") Instant from,
            @Param("to") Instant to);

    /** What each card machine took; card payments with no machine chosen come under a null name. */
    @Query(nativeQuery = true, value = """
            select ct.name, sum(sp.amount) as amount from sales_payment sp
              join sales_invoice si on si.id = sp.invoice_id and si.tenant_id = sp.tenant_id
              left join card_terminal ct on ct.id = sp.terminal_id and ct.tenant_id = sp.tenant_id
             where sp.tender = 'CARD' and\s""" + BILLS + "group by ct.id, ct.name order by lower(ct.name) nulls last")
    List<NamedAmount> sumCardMachines(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("from") Instant from, @Param("to") Instant to);

    /** The bills of the window, newest first, with the cash each kept. */
    @Query(nativeQuery = true, countQuery = "select count(*) from sales_invoice si where " + BILLS, value = """
            select si.id as "invoiceId", si.doc_no as "docNo", si.posted_at as "postedAt", si.customer_name as "customerName",
                   si.grand_total as total, si.payment_mode_label as "paymentLabel",\s""" + CASH + " as cash from sales_invoice si where "
            + BILLS + "order by si.posted_at desc, si.id")
    Page<Transaction> findTransactions(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("from") Instant from, @Param("to") Instant to, Pageable at);
}
