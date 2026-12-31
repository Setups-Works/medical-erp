package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.VoucherEntry;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The debits and credits of posted vouchers, as the books read them; {@link VoucherRepository} adds them. A figure called
 * signed is Dr positive. Every query names the tenant, on top of row-level security.
 */
public interface VoucherEntryRepository extends Repository<VoucherEntry, UUID> {

    /** One entry with the voucher it is on. */
    interface Posted {

        LocalDate getDate();

        UUID getVoucherId();

        String getVoucherType();

        String getNarration();

        String getSourceType();

        UUID getSourceId();

        String getSide();

        BigDecimal getAmount();
    }

    /** An entry on a cash or bank ledger, with the other side of its voucher. */
    interface PostedMoney extends Posted {

        String getLedgerName();

        /** Meant only when {@link #getCounterCount} is 1. */
        String getCounterName();

        /** How many ledgers other than the ones asked for are on the voucher. */
        long getCounterCount();
    }

    interface Line {

        int getLineNo();

        UUID getLedgerId();

        String getLedgerCode();

        String getLedgerName();

        String getSide();

        BigDecimal getAmount();
    }

    /** What happened on one ledger; {@code total}: every entry up to the last day, {@code movement}: those of the period. */
    interface Movement {

        UUID getLedgerId();

        BigDecimal getTotal();

        /** Null when the period has none. */
        BigDecimal getMovement();
    }

    interface GroupMovement {

        UUID getGroupId();

        String getKind();

        BigDecimal getSigned();
    }

    /** One ledger's entries of a period, oldest first. */
    @Query("""
            select v.date as date, v.id as voucherId, v.voucherType as voucherType, v.narration as narration,
                   v.sourceType as sourceType, v.sourceId as sourceId, e.side as side, e.amount as amount
              from VoucherEntry e join e.voucher v
             where e.tenantId = :tenantId and e.ledgerId = :ledgerId and v.date between :from and :to
             order by v.date, v.id, e.lineNo""")
    List<Posted> findOfLedger(@Param("tenantId") UUID tenantId, @Param("ledgerId") UUID ledgerId,
            @Param("from") LocalDate from, @Param("to") LocalDate to, Limit limit);

    /** The entries of a period on any of the ledgers, oldest first. */
    @Query("""
            select v.date as date, v.id as voucherId, v.voucherType as voucherType, v.narration as narration,
                   v.sourceType as sourceType, v.sourceId as sourceId, e.side as side, e.amount as amount,
                   l.name as ledgerName,
                   (select max(a.name) from VoucherEntry o join LedgerAccount a on a.id = o.ledgerId
                     where o.voucher = v and o.ledgerId not in :ledgerIds) as counterName,
                   (select count(distinct o.ledgerId) from VoucherEntry o
                     where o.voucher = v and o.ledgerId not in :ledgerIds) as counterCount
              from VoucherEntry e join e.voucher v join LedgerAccount l on l.id = e.ledgerId
             where e.tenantId = :tenantId and e.ledgerId in :ledgerIds and v.date between :from and :to
             order by v.date, v.createdAt, v.id, e.lineNo""")
    List<PostedMoney> findOfLedgers(@Param("tenantId") UUID tenantId, @Param("ledgerIds") Collection<UUID> ledgerIds,
            @Param("from") LocalDate from, @Param("to") LocalDate to, Limit limit);

    @Query("""
            select e.lineNo as lineNo, e.ledgerId as ledgerId, l.code as ledgerCode, l.name as ledgerName,
                   e.side as side, e.amount as amount
              from VoucherEntry e join LedgerAccount l on l.id = e.ledgerId and l.tenantId = e.tenantId
             where e.tenantId = :tenantId and e.voucher.id = :voucherId order by e.lineNo""")
    List<Line> findLines(@Param("tenantId") UUID tenantId, @Param("voucherId") UUID voucherId);

    /** The signed sum of every entry on the ledgers dated before the day; null when there is none. */
    @Query("""
            select sum(case when e.side = 'DR' then e.amount else -e.amount end) from VoucherEntry e join e.voucher v
             where e.tenantId = :tenantId and e.ledgerId in :ledgerIds and v.date < :day""")
    BigDecimal sumBefore(@Param("tenantId") UUID tenantId, @Param("ledgerIds") Collection<UUID> ledgerIds,
            @Param("day") LocalDate day);

    /** The signed sums of every ledger that has an entry up to {@code to}. */
    @Query("""
            select e.ledgerId as ledgerId, sum(case when e.side = 'DR' then e.amount else -e.amount end) as total,
                   sum(case when v.date >= :from and e.side = 'DR' then e.amount
                            when v.date >= :from then -e.amount end) as movement
              from VoucherEntry e join e.voucher v
             where e.tenantId = :tenantId and v.date <= :to group by e.ledgerId""")
    List<Movement> sumByLedger(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /** The signed sums of a period per ledger group and kind; a ledger outside the groups has a null group. */
    @Query("""
            select l.groupId as groupId, l.kind as kind,
                   sum(case when e.side = 'DR' then e.amount else -e.amount end) as signed
              from VoucherEntry e join e.voucher v join LedgerAccount l on l.id = e.ledgerId
             where e.tenantId = :tenantId and v.date between :from and :to group by l.groupId, l.kind""")
    List<GroupMovement> sumByGroup(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
