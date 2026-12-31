package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Posted vouchers: added, never changed. Every query names the tenant, on top of row-level security. */
public interface VoucherRepository extends JpaRepository<Voucher, UUID> {

    interface SourceDebit {

        UUID getSourceId();

        /** Null when no party was debited. */
        BigDecimal getAmount();
    }

    Optional<Voucher> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<Voucher> findByTenantIdAndSourceTypeAndSourceIdAndVoucherType(UUID tenantId, String sourceType,
            UUID sourceId, String voucherType);

    boolean existsByTenantIdAndSourceTypeAndSourceIdAndVoucherType(UUID tenantId, String sourceType, UUID sourceId,
            String voucherType);

    /** Per source document that has a voucher, the debit it put on a party's own ledger. */
    @Query("""
            select v.sourceId as sourceId,
                   sum(case when e.side = 'DR' and l.partyId is not null then e.amount end) as amount
              from Voucher v join v.entries e join LedgerAccount l on l.id = e.ledgerId and l.tenantId = e.tenantId
             where v.tenantId = :tenantId and v.sourceType = :sourceType and v.voucherType = :voucherType
               and v.sourceId in :sourceIds
             group by v.sourceId""")
    List<SourceDebit> sumPartyDebits(@Param("tenantId") UUID tenantId, @Param("sourceType") String sourceType,
            @Param("voucherType") String voucherType, @Param("sourceIds") Collection<UUID> sourceIds);

    /** The documents of a kind that have a voucher. */
    @Query("select v.sourceId from Voucher v where v.tenantId = :tenantId and v.sourceType = :sourceType")
    List<UUID> findSourceIds(@Param("tenantId") UUID tenantId, @Param("sourceType") String sourceType);

    @Query("select min(v.date) from Voucher v where v.tenantId = :tenantId")
    Optional<LocalDate> findFirstDate(@Param("tenantId") UUID tenantId);

    /** Vouchers of a period, oldest first; {@code type}: empty for every type. */
    @Query("""
            select v from Voucher v
             where v.tenantId = :tenantId and v.date between :from and :to and (:type = '' or v.voucherType = :type)
             order by v.date, v.createdAt, v.id""")
    Page<Voucher> findPeriod(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to,
            @Param("type") String type, Pageable page);

    /** What those vouchers add up to; null when there is none. */
    @Query("""
            select sum(v.total) from Voucher v
             where v.tenantId = :tenantId and v.date between :from and :to and (:type = '' or v.voucherType = :type)""")
    BigDecimal sumPeriod(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to,
            @Param("type") String type);

    long countByTenantId(UUID tenantId);

    long countByTenantIdAndDateBetween(UUID tenantId, LocalDate from, LocalDate to);

    @Query("select max(v.date) from Voucher v where v.tenantId = :tenantId")
    Optional<LocalDate> findLastDate(@Param("tenantId") UUID tenantId);

    /** The vouchers of a period with their lines, oldest first. */
    @Query("""
            select distinct v from Voucher v join fetch v.entries
             where v.tenantId = :tenantId and v.date between :from and :to order by v.date, v.id""")
    List<Voucher> findWithEntries(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /** The oldest vouchers of a period that Zoho Books doesn't have yet. */
    @Query("""
            select v from Voucher v
             where v.tenantId = :tenantId and v.date between :from and :to
               and not exists (select 1 from ZohoSyncedVoucher z
                                where z.key.tenantId = v.tenantId and z.key.voucherId = v.id)
             order by v.date, v.id""")
    List<Voucher> findUnsynced(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from,
            @Param("to") LocalDate to, Limit limit);

    /** A voucher whose debits and credits differ; {@code found}: how many there are in all. */
    interface Unbalanced {

        String getType();

        LocalDate getDate();

        BigDecimal getDebit();

        BigDecimal getCredit();

        long getFound();
    }

    @Query(nativeQuery = true, value = """
            select v.voucher_type as type, v.voucher_date as date,
                   sum(case when e.side = 'DR' then e.amount else 0 end) as debit,
                   sum(case when e.side = 'CR' then e.amount else 0 end) as credit, count(*) over () as found
              from voucher v join voucher_entry e on e.tenant_id = v.tenant_id and e.voucher_id = v.id
             where v.tenant_id = :tenantId
             group by v.id, v.voucher_type, v.voucher_date
            having sum(case when e.side = 'DR' then e.amount else -e.amount end) <> 0
             order by v.voucher_date desc, v.id limit :limit""")
    List<Unbalanced> findUnbalanced(@Param("tenantId") UUID tenantId, @Param("limit") int limit);

    @Query("select distinct v.voucherType from Voucher v where v.tenantId = :tenantId order by v.voucherType")
    List<String> findTypes(@Param("tenantId") UUID tenantId);
}
