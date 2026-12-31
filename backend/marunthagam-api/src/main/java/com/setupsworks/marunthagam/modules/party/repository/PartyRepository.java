package com.setupsworks.marunthagam.modules.party.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Suppliers, customers, retailers and doctors. Every query names the tenant; row-level security is the safety net. */
public interface PartyRepository extends JpaRepository<Party, UUID>, JpaSpecificationExecutor<Party> {

    /** A party as other modules list it. */
    interface PartyLine {

        UUID getId();

        PartyType getType();

        String getCode();

        String getName();

        String getGstin();

        String getStateCode();
    }

    interface DuplicateParties {

        String getKind();

        String getNames();

        long getCopies();

        /** How many there are without the limit. */
        long getTotal();
    }

    /** Null when no party has an opening balance on that side. */
    interface OpeningSums {
        BigDecimal getDebit();

        BigDecimal getCredit();
    }

    Optional<Party> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Empty for a customer, a doctor, an unknown id and another tenant's id. */
    default Optional<Party> findSupplier(UUID tenantId, UUID id) {
        return findByTenantIdAndId(tenantId, id).filter(Party::isSupplier);
    }

    /** A customer or a retailer; empty for a supplier, a doctor, an unknown id and another tenant's id. */
    default Optional<Party> findCustomer(UUID tenantId, UUID id) {
        return findByTenantIdAndId(tenantId, id).filter(Party::isCustomer);
    }

    /** Suppliers, customers and retailers not merged into another. */
    @Query("""
            select p.id as id, p.type as type, p.code as code, p.name as name, p.gstin as gstin,
                   p.stateCode as stateCode
              from Party p
             where p.tenantId = :tenantId and p.mergedIntoId is null and p.type <> :doctor
             order by p.id""")
    List<PartyLine> findLines(@Param("tenantId") UUID tenantId, @Param("doctor") PartyType doctor);

    /** Active suppliers, customers and retailers with a GSTIN. */
    @Query("""
            select p.id as id, p.type as type, p.code as code, p.name as name, p.gstin as gstin,
                   p.stateCode as stateCode
              from Party p
             where p.tenantId = :tenantId and p.active = true and p.gstin is not null and p.type <> :doctor
             order by lower(p.name), p.id""")
    List<PartyLine> findWithGstin(@Param("tenantId") UUID tenantId, @Param("doctor") PartyType doctor, Limit limit);

    /**
     * Active customers and retailers not merged into another, with their group, by name. {@code pattern}: a
     * {@code SearchText} pattern over names, codes and phones; {@code %} for all.
     */
    @Query("""
            select p from Party p left join fetch p.group
             where p.tenantId = :tenantId and p.type in :types and p.active = true and p.mergedIntoId is null
               and (lower(p.name) like :pattern escape '!' or lower(p.code) like :pattern escape '!'
                    or p.phone like :pattern escape '!')
             order by lower(p.name), p.id""")
    List<Party> findCreditCustomers(@Param("tenantId") UUID tenantId, @Param("types") Collection<PartyType> types,
            @Param("pattern") String pattern);

    /** Active parties of one type that share a GSTIN, a phone or a name. */
    @Query(value = """
            select d.kind, d.names, d.copies, count(*) over () as total
              from (select 'GSTIN' as kind, string_agg(name, ', ' order by name) as names, count(*) as copies
                      from party where tenant_id = :tenantId and is_active and gstin is not null
                     group by party_type, gstin having count(*) > 1
                    union all
                    select 'mobile number', string_agg(name, ', ' order by name), count(*)
                      from party where tenant_id = :tenantId and is_active and phone is not null
                     group by party_type, phone having count(*) > 1
                    union all
                    select 'name', string_agg(name, ', ' order by name), count(*)
                      from party where tenant_id = :tenantId and is_active
                     group by party_type, lower(btrim(name)) having count(*) > 1) d
             order by d.names, d.kind
             limit :max""", nativeQuery = true)
    List<DuplicateParties> findDuplicates(@Param("tenantId") UUID tenantId, @Param("max") int max);

    boolean existsByTenantIdAndTypeAndGstin(UUID tenantId, PartyType type, String gstin);

    /** One code per business across suppliers, customers and doctors, ignoring case. */
    @Query("select count(p) > 0 from Party p where p.tenantId = :tenantId and lower(p.code) = lower(:code)")
    boolean codeTaken(@Param("tenantId") UUID tenantId, @Param("code") String code);

    /** One name per business and party type, ignoring case and extra spaces. {@code except}: a party, or null. */
    default boolean nameTaken(UUID tenantId, PartyType type, String name, UUID except) {
        return findIdsByName(tenantId, type.name(), SearchText.tidy(name).toLowerCase(Locale.ROOT)).stream()
                .anyMatch(id -> !id.equals(except));
    }

    /**
     * Takes the next automatic code of a party type: {@code PREFIX-000001}. PostgreSQL's own SQL because it is one atomic
     * step, also for the very first code, so two requests never get the same one; a failed save gives it back.
     * {@code prefix} is used the first time only.
     */
    @Query(nativeQuery = true, value = """
            insert into party_code_series (tenant_id, party_type, prefix, next_value, created_at, created_by,
                                           updated_at, updated_by)
            values (:tenantId, :type, :prefix, 2, :now, :by, :now, :by)
            on conflict (tenant_id, party_type) do update
               set next_value = party_code_series.next_value + 1, updated_at = excluded.updated_at,
                   updated_by = excluded.updated_by, version = party_code_series.version + 1
            returning prefix || '-' || lpad(cast(next_value - 1 as text), padding, '0')""")
    String nextCode(@Param("tenantId") UUID tenantId, @Param("type") String type, @Param("prefix") String prefix,
            @Param("by") UUID by, @Param("now") Instant now);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Party p where p.tenantId = :tenantId and p.id = :id")
    Optional<Party> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("""
            select sum(case when p.openingSide = 'DR' then p.openingBalance end) as debit,
                   sum(case when p.openingSide = 'CR' then p.openingBalance end) as credit
              from Party p where p.tenantId = :tenantId""")
    OpeningSums openingSums(@Param("tenantId") UUID tenantId);

    /** The default price list of the customer's group. */
    @Query("""
            select g.priceListId from Party p join p.group g
             where p.tenantId = :tenantId and p.id = :id and g.priceListId is not null""")
    Optional<UUID> findPriceListId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Suppliers that are micro or small enterprises (those the 45-day rule protects). */
    @Query("""
            select p from Party p
             where p.tenantId = :tenantId and p.type = com.setupsworks.marunthagam.modules.party.domain.PartyType.SUPPLIER and p.mergedIntoId is null
               and p.msmeCategory in ('MICRO', 'SMALL')
             order by lower(p.name), p.id""")
    List<Party> findMsmeProtected(@Param("tenantId") UUID tenantId);

    @Query("select p.id from Party p where p.tenantId = :tenantId and p.type = :type and lower(p.code) = :code")
    Optional<UUID> findIdByCode(@Param("tenantId") UUID tenantId, @Param("type") PartyType type,
            @Param("code") String code);

    /** SQL, because it must be the expression of the unique index on names. {@code name}: tidy and in lower case. */
    @Query(value = """
            select id from party where tenant_id = :tenantId and party_type = :type
               and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = :name""", nativeQuery = true)
    List<UUID> findIdsByName(@Param("tenantId") UUID tenantId, @Param("type") String type, @Param("name") String name);

    /** The party with this code or, when the code is null, this name (case and spaces ignored). */
    default Optional<UUID> findIdByCodeOrName(UUID tenantId, PartyType type, String code, String name) {
        return code != null ? findIdByCode(tenantId, type, code.toLowerCase(Locale.ROOT))
                : findIdsByName(tenantId, type.name(), SearchText.tidy(name).toLowerCase(Locale.ROOT)).stream()
                        .findFirst();
    }
}
