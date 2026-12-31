package com.setupsworks.marunthagam.modules.pricing.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.OfferUse;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** What offers took off posted bills. Every query names the tenant. */
public interface OfferUseRepository extends JpaRepository<OfferUse, UUID> {

    interface Uses {
        UUID getOfferId();

        long getBills();

        BigDecimal getDiscount();
    }

    interface UsageLine {
        UUID getOfferId();

        String getName();

        String getCouponCode();

        long getBills();

        long getCustomers();

        BigDecimal getDiscount();

        BigDecimal getBillTotal();

        LocalDate getLastUsed();
    }

    @Query("""
            select u.offerId as offerId, count(u.id) as bills, sum(u.discount) as discount from OfferUse u
             where u.tenantId = :tenantId and u.offerId in :offerIds group by u.offerId""")
    List<Uses> countUses(@Param("tenantId") UUID tenantId, @Param("offerIds") Collection<UUID> offerIds);

    @Query("""
            select u.offerId as offerId, count(u.id) as bills, sum(u.discount) as discount from OfferUse u
             where u.tenantId = :tenantId and u.offerId in :offerIds and u.partyId = :partyId group by u.offerId""")
    List<Uses> countUses(@Param("tenantId") UUID tenantId, @Param("offerIds") Collection<UUID> offerIds,
            @Param("partyId") UUID partyId);

    /** One line per offer used in the period at these branches, the largest discount first. */
    @Query("""
            select o.id as offerId, o.name as name, o.couponCode as couponCode, count(u.id) as bills,
                   count(distinct u.partyId) as customers, sum(u.discount) as discount, sum(u.billTotal) as billTotal,
                   max(u.usedOn) as lastUsed
              from OfferUse u join SavedOffer o on o.id = u.offerId and o.tenantId = u.tenantId
             where u.tenantId = :tenantId and u.branchId in :branchIds and u.usedOn between :firstDay and :lastDay
             group by o.id, o.name, o.couponCode
             order by sum(u.discount) desc, o.name""")
    List<UsageLine> usage(@Param("tenantId") UUID tenantId, @Param("branchIds") Collection<UUID> branchIds,
            @Param("firstDay") LocalDate from, @Param("lastDay") LocalDate to);

    long countByTenantIdAndPartyId(UUID tenantId, UUID partyId);

    /** Customer merge (PTY-31): how many uses moved. The merge is still at work, so nothing is cleared here. */
    @Modifying(flushAutomatically = true)
    @Query("update OfferUse u set u.partyId = :keepId where u.tenantId = :tenantId and u.partyId = :mergedId")
    int moveToSurvivor(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId,
            @Param("mergedId") UUID mergedId);
}
