package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The ledgers of the books. Every query names the tenant, on top of row-level security. */
public interface LedgerAccountRepository extends JpaRepository<LedgerAccount, UUID> {

    /** A ledger with what was debited and credited to it up to a day. */
    interface Balanced {

        UUID getId();

        String getCode();

        String getName();

        String getKind();

        String getSystemCode();

        UUID getPartyId();

        BigDecimal getOpeningBalance();

        String getOpeningSide();

        /** Null when nothing was debited. */
        BigDecimal getDebit();

        /** Null when nothing was credited. */
        BigDecimal getCredit();
    }

    /** A cash or bank ledger; {@code opening} is Dr positive. */
    interface MoneyLedger {

        UUID getId();

        String getName();

        String getKind();

        BigDecimal getOpening();
    }

    /** A ledger as an outside accounts package needs it; the group's columns are null outside the groups. */
    interface Exported {

        UUID getId();

        String getName();

        String getKind();

        String getGroupCode();

        String getNature();

        Boolean getGrossProfit();

        /** Null when it is not a party's own ledger. */
        String getPartyType();
    }

    interface PartyLedger {

        UUID getPartyId();

        String getName();

        UUID getGroupId();
    }

    interface GroupCount {

        UUID getGroupId();

        long getLedgers();
    }

    interface SideTotal {

        String getSide();

        BigDecimal getTotal();
    }

    /** One transaction at a time per business adds ledgers or groups, until it ends: two must not make the same one. */
    default void lockChart(UUID tenantId) {
        lock("chart:" + tenantId);
    }

    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    Optional<LedgerAccount> findByTenantIdAndId(UUID tenantId, UUID id);

    List<LedgerAccount> findByTenantId(UUID tenantId);

    List<LedgerAccount> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    Optional<LedgerAccount> findByTenantIdAndPartyId(UUID tenantId, UUID partyId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from LedgerAccount l where l.tenantId = :tenantId and l.id = :id")
    Optional<LedgerAccount> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("select l.id from LedgerAccount l where l.tenantId = :tenantId and l.systemCode = :code")
    Optional<UUID> findIdBySystemCode(@Param("tenantId") UUID tenantId, @Param("code") String code);

    @Query("select l.id from LedgerAccount l where l.tenantId = :tenantId and l.partyId = :partyId")
    Optional<UUID> findIdByParty(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    List<LedgerAccount> findByTenantIdAndSystemCodeIsNotNull(UUID tenantId);

    @Query(nativeQuery = true, value = """
            select a.id, a.name, a.kind, g.system_code as "groupCode", g.nature,
                   g.affects_gross_profit as "grossProfit", p.party_type as "partyType"
              from ledger_account a
              left join ledger_group g on g.id = a.group_id and g.tenant_id = a.tenant_id
              left join party p on p.id = a.party_id and p.tenant_id = a.tenant_id
             where a.tenant_id = :tenantId order by lower(a.name)""")
    List<Exported> findForExport(@Param("tenantId") UUID tenantId);

    /** The ledgers that are not a party's own (there can be thousands of those). */
    List<LedgerAccount> findByTenantIdAndPartyIdIsNullOrderByNameAscCodeAsc(UUID tenantId, Limit limit);

    @Query("""
            select l from LedgerAccount l
             where l.tenantId = :tenantId and l.partyId is null and l.kind = :kind order by lower(l.name), l.id""")
    List<LedgerAccount> findOfKind(@Param("tenantId") UUID tenantId, @Param("kind") String kind);

    /** A ledger of the business's own that is the system one in all but its code. */
    @Query("""
            select l from LedgerAccount l
             where l.tenantId = :tenantId and l.systemCode is null and l.partyId is null and l.kind = :kind
               and (lower(l.name) = lower(:name) or lower(l.code) = lower(:code))
             order by l.code""")
    List<LedgerAccount> findTwins(@Param("tenantId") UUID tenantId, @Param("kind") String kind,
            @Param("name") String name, @Param("code") String code, Limit limit);

    /** System ledgers with this code or name, of this kind, whose opening balance is still to be recorded. */
    @Query("""
            select l.id from LedgerAccount l
             where l.tenantId = :tenantId and l.systemCode is not null and l.kind = :kind and l.openingBalance = 0
               and (lower(l.code) = lower(:code) or lower(l.name) = lower(:name))""")
    List<UUID> findSeededWithoutOpening(@Param("tenantId") UUID tenantId, @Param("code") String code,
            @Param("name") String name, @Param("kind") String kind);

    @Query("select count(l) > 0 from LedgerAccount l where l.tenantId = :tenantId and lower(l.code) = lower(:code)")
    boolean codeTaken(@Param("tenantId") UUID tenantId, @Param("code") String code);

    @Query("select lower(l.code) from LedgerAccount l where l.tenantId = :tenantId")
    List<String> findCodes(@Param("tenantId") UUID tenantId);

    /** Case and extra spaces are ignored. {@code except}: a ledger, or null. */
    default boolean nameTaken(UUID tenantId, String name, UUID except) {
        return findIdsByName(tenantId, SearchText.tidy(name)).stream().anyMatch(id -> !id.equals(except));
    }

    @Query(nativeQuery = true, value = """
            select id from ledger_account
             where tenant_id = :tenantId and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = lower(:name)""")
    List<UUID> findIdsByName(@Param("tenantId") UUID tenantId, @Param("name") String name);

    long countByTenantId(UUID tenantId);

    boolean existsByTenantIdAndGroupId(UUID tenantId, UUID groupId);

    @Query("""
            select l.partyId as partyId, l.name as name, l.groupId as groupId from LedgerAccount l
             where l.tenantId = :tenantId and l.partyId is not null""")
    List<PartyLedger> findPartyLedgers(@Param("tenantId") UUID tenantId);

    @Query("""
            select l.groupId as groupId, count(l) as ledgers from LedgerAccount l
             where l.tenantId = :tenantId and l.partyId is not null and l.groupId is not null group by l.groupId""")
    List<GroupCount> countPartyLedgers(@Param("tenantId") UUID tenantId);

    @Query("""
            select l.openingSide as side, sum(l.openingBalance) as total from LedgerAccount l
             where l.tenantId = :tenantId and l.openingSide is not null group by l.openingSide""")
    List<SideTotal> sumOpenings(@Param("tenantId") UUID tenantId);

    /**
     * Ledgers with their balance on a day, by kind and name.
     *
     * @param kind empty for every kind
     * @param pattern a {@link SearchText} pattern over names and codes; {@code %} for all
     */
    @Query("""
            select l.id as id, l.code as code, l.name as name, l.kind as kind, l.systemCode as systemCode,
                   l.partyId as partyId, l.openingBalance as openingBalance, l.openingSide as openingSide,
                   (select sum(e.amount) from VoucherEntry e join e.voucher v
                     where e.tenantId = l.tenantId and e.ledgerId = l.id and e.side = 'DR' and v.date <= :asOn) as debit,
                   (select sum(e.amount) from VoucherEntry e join e.voucher v
                     where e.tenantId = l.tenantId and e.ledgerId = l.id and e.side = 'CR' and v.date <= :asOn) as credit
              from LedgerAccount l
             where l.tenantId = :tenantId and (:kind = '' or l.kind = :kind)
               and (lower(l.name) like :pattern escape '!' or lower(l.code) like :pattern escape '!')
             order by l.kind, lower(l.name), l.id""")
    List<Balanced> findBalances(@Param("tenantId") UUID tenantId, @Param("asOn") LocalDate asOn,
            @Param("kind") String kind, @Param("pattern") String pattern, Limit limit);

    /** Every ledger under these system groups, at any depth; a ledger not yet put in a group counts by its system code. */
    @Query(nativeQuery = true, value = """
            with recursive under as (
                select id from ledger_group where tenant_id = :tenantId and system_code in (:groups)
                union all
                select g.id from ledger_group g join under u on g.parent_id = u.id where g.tenant_id = :tenantId)
            select a.id, a.name, a.kind,
                   case a.opening_side when 'DR' then a.opening_balance when 'CR' then -a.opening_balance else 0 end as opening
              from ledger_account a left join system_ledger s on s.system_code = a.system_code
             where a.tenant_id = :tenantId and a.party_id is null
               and (a.group_id in (select id from under) or (a.group_id is null and s.group_code in (:groups)))
             order by lower(a.name), a.id""")
    List<MoneyLedger> findUnder(@Param("tenantId") UUID tenantId, @Param("groups") Collection<String> groups);
}
