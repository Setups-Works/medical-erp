package com.setupsworks.marunthagam.modules.pricing.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.PriceRule;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Margin price rules (PRC-03). Every query names the tenant. {@code status}: ACTIVE, INACTIVE or ALL; {@code listId} counts
 * only without {@code anyList} and is never null.
 */
public interface PriceRuleRepository extends JpaRepository<PriceRule, UUID> {

    @Query(nativeQuery = true, value = """
            select count(*) from price_rule r
             where r.tenant_id = :tenantId and (:anyList or r.price_list_id = :listId)
               and (:status = 'ALL' or r.is_active = (:status = 'ACTIVE'))""")
    long countMatching(@Param("tenantId") UUID tenantId, @Param("anyList") boolean anyList,
            @Param("listId") UUID listId, @Param("status") String status);

    /** By price list and scope. The names it is sorted by belong to catalog, so this is PostgreSQL's own SQL. */
    @Query(nativeQuery = true, value = """
            select r.* from price_rule r
              join price_list l on l.id = r.price_list_id and l.tenant_id = r.tenant_id
              left join item i on r.scope_type = 'ITEM' and i.id = r.scope_id and i.tenant_id = r.tenant_id
              left join manufacturer m on r.scope_type = 'MANUFACTURER' and m.id = r.scope_id
                   and m.tenant_id = r.tenant_id
             where r.tenant_id = :tenantId and (:anyList or r.price_list_id = :listId)
               and (:status = 'ALL' or r.is_active = (:status = 'ACTIVE'))
             order by l.name, r.scope_type, coalesce(i.name, m.name), r.id
            offset :offset limit :size""")
    List<PriceRule> findMatching(@Param("tenantId") UUID tenantId, @Param("anyList") boolean anyList,
            @Param("listId") UUID listId, @Param("status") String status,
            @Param("offset") long offset, @Param("size") int size);

    @Query("""
            select r from PriceRule r
             where r.tenantId = :tenantId and r.priceListId = :listId and r.active = true""")
    List<PriceRule> findActive(@Param("tenantId") UUID tenantId, @Param("listId") UUID listId);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from PriceRule x where x.tenantId = :tenantId and x.id = :id")
    Optional<PriceRule> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
