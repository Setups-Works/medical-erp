package com.setupsworks.marunthagam.modules.pricing.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.SavedOfferTarget;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** What offers are for. Every query names the tenant. */
public interface SavedOfferTargetRepository extends JpaRepository<SavedOfferTarget, UUID> {

    @Query("select t from SavedOfferTarget t where t.tenantId = :tenantId and t.offerId in :offerIds order by t.id")
    List<SavedOfferTarget> findOfOffers(@Param("tenantId") UUID tenantId, @Param("offerIds") Collection<UUID> offerIds);

    /** At once, so the new ones can name the same medicines. */
    @Modifying
    @Query("delete from SavedOfferTarget t where t.tenantId = :tenantId and t.offerId = :offerId")
    void deleteOfOffer(@Param("tenantId") UUID tenantId, @Param("offerId") UUID offerId);

    /**
     * Medicine merge (CAT-11): drops a target of the merged medicine where the offer already names the one that stays. The
     * merge itself is still at work in this transaction, so the persistence context is never cleared here.
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            delete from SavedOfferTarget t where t.tenantId = :tenantId and t.itemId = :mergedId
               and exists (select 1 from SavedOfferTarget k where k.tenantId = t.tenantId and k.offerId = t.offerId
                    and k.itemId = :keepId and k.reward = t.reward)""")
    void dropDoubled(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId, @Param("mergedId") UUID mergedId);

    @Modifying(flushAutomatically = true)
    @Query("update SavedOfferTarget t set t.itemId = :keepId where t.tenantId = :tenantId and t.itemId = :mergedId")
    void moveToSurvivor(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId,
            @Param("mergedId") UUID mergedId);
}
