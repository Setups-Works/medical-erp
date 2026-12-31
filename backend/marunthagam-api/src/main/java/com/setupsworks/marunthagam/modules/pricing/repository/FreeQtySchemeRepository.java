package com.setupsworks.marunthagam.modules.pricing.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyScheme;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Free-quantity schemes (PRC-04). Every query names the tenant. {@code pattern}: a {@code SearchText} pattern over medicine
 * names and codes, {@code %} for all; {@code state}: a {@code SchemeState} on {@code today}, or ALL.
 */
public interface FreeQtySchemeRepository extends JpaRepository<FreeQtyScheme, UUID> {

    Optional<FreeQtyScheme> findByTenantIdAndId(UUID tenantId, UUID id);

    @Query(nativeQuery = true, value = """
            select count(*) from free_qty_scheme s
              join item m on m.tenant_id = s.tenant_id and m.id = s.item_id
             where s.tenant_id = :tenantId and s.applies_to in (:uses)
               and (lower(m.name) like :pattern escape '!' or lower(m.code) like :pattern escape '!')
               and :state in ('ALL', case when not s.active then 'OFF' when s.valid_from > :today then 'UPCOMING'
                                          when s.valid_to < :today then 'ENDED' else 'CURRENT' end)""")
    long countMatching(@Param("tenantId") UUID tenantId, @Param("pattern") String pattern,
            @Param("uses") Collection<String> uses, @Param("state") String state, @Param("today") LocalDate today);

    /** By medicine name, then the newest start first; ties by id, so pages never overlap. */
    @Query(nativeQuery = true, value = """
            select s.* from free_qty_scheme s
              join item m on m.tenant_id = s.tenant_id and m.id = s.item_id
             where s.tenant_id = :tenantId and s.applies_to in (:uses)
               and (lower(m.name) like :pattern escape '!' or lower(m.code) like :pattern escape '!')
               and :state in ('ALL', case when not s.active then 'OFF' when s.valid_from > :today then 'UPCOMING'
                                          when s.valid_to < :today then 'ENDED' else 'CURRENT' end)
             order by lower(m.name), m.id, s.valid_from desc, s.id
            offset :offset limit :size""")
    List<FreeQtyScheme> findMatching(@Param("tenantId") UUID tenantId, @Param("pattern") String pattern,
            @Param("uses") Collection<String> uses, @Param("state") String state, @Param("today") LocalDate today,
            @Param("offset") long offset, @Param("size") int size);

    /** The earliest start first. */
    @Query("""
            select s from FreeQtyScheme s
             where s.tenantId = :tenantId and s.itemId in :itemIds and s.active = true order by s.validFrom""")
    List<FreeQtyScheme> findActive(@Param("tenantId") UUID tenantId, @Param("itemIds") Collection<UUID> itemIds);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from FreeQtyScheme x where x.tenantId = :tenantId and x.id = :id")
    Optional<FreeQtyScheme> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
