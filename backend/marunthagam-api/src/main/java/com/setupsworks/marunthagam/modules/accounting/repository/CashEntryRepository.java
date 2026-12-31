package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Expense and income entries (ACC-05, ACX-02). Each is one voucher with two lines, so they are read from the vouchers.
 * {@code type} is EXPENSE or INCOME; the account's side is DR for an expense and CR for income.
 */
public interface CashEntryRepository extends Repository<Voucher, UUID> {

    interface Row {

        /** The id the client gave the entry. */
        UUID getId();

        LocalDate getDate();

        /** The expense or income ledger. */
        UUID getAccountId();

        String getAccount();

        /** The cash or bank ledger. */
        UUID getMoneyId();

        String getMoney();

        BigDecimal getAmount();

        String getNarration();

        boolean isReversed();
    }

    String ROWS = """
            select v.sourceId as id, v.date as date, a.id as accountId, a.name as account, m.id as moneyId,
                   m.name as money, v.total as amount, v.narration as narration,
                   case when exists (select 1 from Voucher r where r.tenantId = v.tenantId
                        and r.sourceType = v.sourceType and r.sourceId = v.sourceId
                        and r.voucherType = concat(v.voucherType, '_REVERSAL')) then true else false end as reversed
              from Voucher v
              join VoucherEntry ea on ea.voucher = v and ea.side = :side
              join LedgerAccount a on a.id = ea.ledgerId
              join VoucherEntry em on em.voucher = v and em.side <> :side
              join LedgerAccount m on m.id = em.ledgerId
             where v.tenantId = :tenantId and v.sourceType = :type and v.voucherType = :type
            """;

    @Query(ROWS + " and v.sourceId = :id")
    Optional<Row> find(@Param("tenantId") UUID tenantId, @Param("type") String type, @Param("side") String side,
            @Param("id") UUID id);

    /** Newest first. */
    @Query(ROWS + " and v.date between :from and :to order by v.date desc, v.id desc")
    List<Row> findPeriod(@Param("tenantId") UUID tenantId, @Param("type") String type, @Param("side") String side,
            @Param("from") LocalDate from, @Param("to") LocalDate to, Limit limit);

    /** What the entries not reversed add up to; null when there is none. */
    @Query("""
            select sum(v.total) from Voucher v
             where v.tenantId = :tenantId and v.sourceType = :type and v.voucherType = :type
               and v.date between :from and :to
               and not exists (select 1 from Voucher r where r.tenantId = v.tenantId and r.sourceType = v.sourceType
                    and r.sourceId = v.sourceId and r.voucherType = concat(v.voucherType, '_REVERSAL'))""")
    BigDecimal sumPeriod(@Param("tenantId") UUID tenantId, @Param("type") String type, @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
