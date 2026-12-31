package com.setupsworks.marunthagam.modules.party.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Suppliers, customers, retailers and doctors. Every query names the tenant; row-level security is the safety net. */
public interface PartyRepository extends JpaRepository<Party, UUID> {

    /** Null when no party has an opening balance on that side. */
    interface OpeningSums {
        BigDecimal getDebit();

        BigDecimal getCredit();
    }

    Optional<Party> findByTenantIdAndId(UUID tenantId, UUID id);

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
