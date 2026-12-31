package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.BankEntryClearance;
import com.setupsworks.marunthagam.modules.accounting.domain.VoucherEntry;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Entries on the bank ledgers and their cleared marks (ACX-08). Only entries dated up to {@code today} count; the caller
 * names the bank ledgers.
 */
public interface BankEntryRepository extends JpaRepository<BankEntryClearance, UUID> {

    interface Row {

        UUID getId();

        UUID getVoucherId();

        LocalDate getDate();

        String getVoucherType();

        String getNarration();

        UUID getLedgerId();

        String getLedgerName();

        String getSide();

        BigDecimal getAmount();

        /** Null while the bank has not passed it. */
        LocalDate getClearedOn();
    }

    /** Sums of one bank ledger; each is null when nothing adds to it, and signed means Dr positive. */
    interface Account {

        UUID getLedgerId();

        BigDecimal getSigned();

        BigDecimal getClearedSigned();

        long getWaiting();

        BigDecimal getWaitingIn();

        BigDecimal getWaitingOut();

        LocalDate getOldestWaiting();
    }

    String SOURCE = """
              from VoucherEntry e join e.voucher v join LedgerAccount l on l.id = e.ledgerId
              left join BankEntryClearance c on c.entryId = e.id and c.tenantId = e.tenantId
             where e.tenantId = :tenantId and e.ledgerId in :ledgerIds and v.date <= :today
            """;

    String ROWS = """
            select e.id as id, v.id as voucherId, v.date as date, v.voucherType as voucherType,
                   v.narration as narration, l.id as ledgerId, l.name as ledgerName, e.side as side,
                   e.amount as amount, c.clearedOn as clearedOn
            """ + SOURCE;

    @Query("""
            select e.ledgerId as ledgerId,
                   sum(case when e.side = 'DR' then e.amount else -e.amount end) as signed,
                   sum(case when c.id is not null and e.side = 'DR' then e.amount
                            when c.id is not null then -e.amount end) as clearedSigned,
                   count(case when c.id is null then e.id end) as waiting,
                   sum(case when c.id is null and e.side = 'DR' then e.amount end) as waitingIn,
                   sum(case when c.id is null and e.side = 'CR' then e.amount end) as waitingOut,
                   min(case when c.id is null then v.date end) as oldestWaiting
            """ + SOURCE + " group by e.ledgerId")
    List<Account> sumByLedger(@Param("tenantId") UUID tenantId, @Param("ledgerIds") Collection<UUID> ledgerIds,
            @Param("today") LocalDate today);

    /** Oldest first: those need attention. */
    @Query(value = ROWS + " and c.id is null order by v.date, v.createdAt, e.id",
            countQuery = "select count(e) " + SOURCE + " and c.id is null")
    Page<Row> findWaiting(@Param("tenantId") UUID tenantId, @Param("ledgerIds") Collection<UUID> ledgerIds,
            @Param("today") LocalDate today, Pageable page);

    /** The latest first. */
    @Query(value = ROWS + " and c.id is not null order by c.clearedOn desc, v.date desc, e.id",
            countQuery = "select count(e) " + SOURCE + " and c.id is not null")
    Page<Row> findCleared(@Param("tenantId") UUID tenantId, @Param("ledgerIds") Collection<UUID> ledgerIds,
            @Param("today") LocalDate today, Pageable page);

    @Query(ROWS + " and e.id in :ids order by e.id")
    List<Row> findRows(@Param("tenantId") UUID tenantId, @Param("ledgerIds") Collection<UUID> ledgerIds,
            @Param("today") LocalDate today, @Param("ids") Collection<UUID> ids);

    /** Holds the entries, so that two people can't mark the same one. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from VoucherEntry e where e.tenantId = :tenantId and e.id in :ids order by e.id")
    List<VoucherEntry> lockEntries(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    @Modifying(flushAutomatically = true)
    @Query("delete from BankEntryClearance c where c.tenantId = :tenantId and c.entryId in :entryIds")
    void unmark(@Param("tenantId") UUID tenantId, @Param("entryIds") Collection<UUID> entryIds);
}
