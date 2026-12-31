package com.setupsworks.marunthagam.modules.pricing.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.SavedOffer;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Offers and coupons (CRM-05, PRC-15). Every query names the tenant. {@code pattern}: a {@code SearchText} pattern over names
 * and codes, {@code %} for all; {@code state}: an {@code OfferRules.State} or ALL; {@code coupon}: WITH, WITHOUT or ANY.
 */
public interface SavedOfferRepository extends JpaRepository<SavedOffer, UUID> {

    /** How often an offer can be used, as it is stored now. */
    interface UseLimit {
        UUID getId();

        String getName();

        Integer getMaxUses();

        Integer getMaxUsesPerCustomer();
    }

    Optional<SavedOffer> findByTenantIdAndId(UUID tenantId, UUID id);

    @Query(nativeQuery = true, value = """
            select count(*) from offer o
             where o.tenant_id = :tenantId and (o.kind = 'FLASH') = :flash
               and (lower(o.name) like :pattern escape '!' or lower(o.coupon_code) like :pattern escape '!')
               and :coupon in ('ANY', case when o.coupon_code is null then 'WITHOUT' else 'WITH' end)
               and :state in ('ALL', case when not o.is_active then 'OFF'
                    when o.valid_from > :today or o.kind = 'FLASH' and o.valid_from + o.from_time > :now then 'UPCOMING'
                    when o.valid_to < :today or o.kind = 'FLASH' and o.valid_to + o.to_time <= :now then 'ENDED'
                    else 'CURRENT' end)""")
    long countMatching(@Param("tenantId") UUID tenantId, @Param("pattern") String pattern, @Param("state") String state,
            @Param("coupon") String coupon, @Param("flash") boolean flash, @Param("today") LocalDate today,
            @Param("now") LocalDateTime now);

    /** In the order the counter applies them, the switched-off ones last. */
    @Query(nativeQuery = true, value = """
            select o.* from offer o
             where o.tenant_id = :tenantId and (o.kind = 'FLASH') = :flash
               and (lower(o.name) like :pattern escape '!' or lower(o.coupon_code) like :pattern escape '!')
               and :coupon in ('ANY', case when o.coupon_code is null then 'WITHOUT' else 'WITH' end)
               and :state in ('ALL', case when not o.is_active then 'OFF'
                    when o.valid_from > :today or o.kind = 'FLASH' and o.valid_from + o.from_time > :now then 'UPCOMING'
                    when o.valid_to < :today or o.kind = 'FLASH' and o.valid_to + o.to_time <= :now then 'ENDED'
                    else 'CURRENT' end)
             order by o.is_active desc, o.priority, lower(o.name), o.id
            offset :offset limit :size""")
    List<SavedOffer> findMatching(@Param("tenantId") UUID tenantId, @Param("pattern") String pattern, @Param("state") String state,
            @Param("coupon") String coupon, @Param("flash") boolean flash, @Param("today") LocalDate today,
            @Param("now") LocalDateTime now, @Param("offset") long offset,
            @Param("size") int size);

    /** The active offers whose dates include {@code day}, for this branch or for every branch. */
    @Query("""
            select o from SavedOffer o
             where o.tenantId = :tenantId and o.active = true and o.validFrom <= :onDay
               and (o.validTo is null or o.validTo >= :onDay) and (o.branchId is null or o.branchId = :branchId)""")
    List<SavedOffer> findRunning(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("onDay") LocalDate day);

    /** The active one first, then the one changed last. */
    @Query("""
            select o from SavedOffer o where o.tenantId = :tenantId and o.couponCode = :code
             order by o.active desc, o.updatedAt desc""")
    List<SavedOffer> findByCode(@Param("tenantId") UUID tenantId, @Param("code") String code, Limit limit);

    /**
     * Two bills can't take the last use at once: whoever is second waits here and counts again. The ids alone, so an offer
     * already read in this transaction is not compared with a newer row.
     */
    @Query(nativeQuery = true,
            value = "select id from offer where tenant_id = :tenantId and id in (:ids) order by id for update")
    List<UUID> lock(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    @Query("""
            select o.id as id, o.name as name, o.maxUses as maxUses, o.maxUsesPerCustomer as maxUsesPerCustomer
              from SavedOffer o where o.tenantId = :tenantId and o.id in :ids""")
    List<UseLimit> findLimits(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from SavedOffer x where x.tenantId = :tenantId and x.id = :id")
    Optional<SavedOffer> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
