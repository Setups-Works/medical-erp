package com.setupsworks.marunthagam.modules.pricing.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.TradeScheme;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Trade schemes (PRC-05, PRC-10, WHS-08). Every query names the tenant. {@code pattern}: a {@code SearchText} pattern over
 * scheme, medicine and retailer names, {@code %} for all; {@code state}: a {@code SchemeState} on {@code today}, or ALL;
 * {@code partyId} counts only without {@code anyParty} and is never null.
 */
public interface TradeSchemeRepository extends JpaRepository<TradeScheme, UUID> {

    Optional<TradeScheme> findByTenantIdAndId(UUID tenantId, UUID id);

    @Query(nativeQuery = true, value = """
            select count(*) from trade_scheme s
              left join item i on i.tenant_id = s.tenant_id and i.id = s.item_id
              left join party p on p.tenant_id = s.tenant_id and p.id = s.party_id
             where s.tenant_id = :tenantId and s.kind in (:kinds) and (:anyParty or s.party_id = :partyId)
               and (lower(s.name) like :pattern escape '!' or lower(i.name) like :pattern escape '!'
                    or lower(p.name) like :pattern escape '!')
               and :state in ('ALL', case when not s.active then 'OFF' when s.valid_from > :today then 'UPCOMING'
                                          when s.valid_to < :today then 'ENDED' else 'CURRENT' end)""")
    long countMatching(@Param("tenantId") UUID tenantId, @Param("pattern") String pattern,
            @Param("kinds") Collection<String> kinds, @Param("state") String state, @Param("anyParty") boolean anyParty,
            @Param("partyId") UUID partyId, @Param("today") LocalDate today);

    /** By name, then the newest start first; ties by id, so pages never overlap. */
    @Query(nativeQuery = true, value = """
            select s.* from trade_scheme s
              left join item i on i.tenant_id = s.tenant_id and i.id = s.item_id
              left join party p on p.tenant_id = s.tenant_id and p.id = s.party_id
             where s.tenant_id = :tenantId and s.kind in (:kinds) and (:anyParty or s.party_id = :partyId)
               and (lower(s.name) like :pattern escape '!' or lower(i.name) like :pattern escape '!'
                    or lower(p.name) like :pattern escape '!')
               and :state in ('ALL', case when not s.active then 'OFF' when s.valid_from > :today then 'UPCOMING'
                                          when s.valid_to < :today then 'ENDED' else 'CURRENT' end)
             order by lower(s.name), s.valid_from desc, s.id
            offset :offset limit :size""")
    List<TradeScheme> findMatching(@Param("tenantId") UUID tenantId, @Param("pattern") String pattern,
            @Param("kinds") Collection<String> kinds, @Param("state") String state, @Param("anyParty") boolean anyParty,
            @Param("partyId") UUID partyId, @Param("today") LocalDate today,
            @Param("offset") long offset, @Param("size") int size);

    @Query("select s from TradeScheme s where s.tenantId = :tenantId and s.active = true")
    List<TradeScheme> findActive(@Param("tenantId") UUID tenantId);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from TradeScheme x where x.tenantId = :tenantId and x.id = :id")
    Optional<TradeScheme> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
