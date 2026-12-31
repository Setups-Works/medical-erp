package com.setupsworks.marunthagam.modules.taxation.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.TaxRate;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * The business's own GST rates (GST-09). Every query names the tenant; row-level security is the safety net behind it.
 * {@code state}: RUNNING on {@code today}, OTHER (ended or not started) or ALL.
 */
public interface TaxRateRepository extends JpaRepository<TaxRate, UUID> {

    /** How many HSN codes point at a rate, in any period. */
    interface Uses {
        UUID getRateId();

        long getCodes();
    }

    Optional<TaxRate> findByTenantIdAndId(UUID tenantId, UUID id);

    @Query("""
            select count(t) from TaxRate t
             where t.tenantId = :tenantId and (:state = 'ALL'
                    or :state = 'RUNNING' and t.validFrom <= :today and (t.validTo is null or t.validTo >= :today)
                    or :state = 'OTHER' and (t.validFrom > :today or t.validTo < :today))""")
    long countMatching(@Param("tenantId") UUID tenantId, @Param("state") String state, @Param("today") LocalDate today);

    /** The newest start first. */
    @Query("""
            select t from TaxRate t
             where t.tenantId = :tenantId and (:state = 'ALL'
                    or :state = 'RUNNING' and t.validFrom <= :today and (t.validTo is null or t.validTo >= :today)
                    or :state = 'OTHER' and (t.validFrom > :today or t.validTo < :today))
             order by t.validFrom desc, t.rate, t.cess, t.id""")
    List<TaxRate> findMatching(@Param("tenantId") UUID tenantId, @Param("state") String state,
            @Param("today") LocalDate today, Pageable page);

    @Query("""
            select h.taxRate.id as rateId, count(h.id) as codes from HsnTax h
             where h.tenantId = :tenantId and h.taxRate.id in :ids group by h.taxRate.id""")
    List<Uses> countUses(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** The latest start among the HSN codes that use the rate; empty when none does. */
    @Query("select max(h.validFrom) from HsnTax h where h.tenantId = :tenantId and h.taxRate.id = :id")
    Optional<LocalDate> findLatestCodeStart(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("""
            select count(t) > 0 from TaxRate t
             where t.tenantId = :tenantId and t.rate = :rate and t.cess = :cess and t.validFrom = :start""")
    boolean startTaken(@Param("tenantId") UUID tenantId, @Param("rate") BigDecimal rate, @Param("cess") BigDecimal cess,
            @Param("start") LocalDate start);

    /** Another row of this rate and cess shares a day with the period. {@code exceptId}: a rate, or a random id. */
    @Query("""
            select count(t) > 0 from TaxRate t
             where t.tenantId = :tenantId and t.rate = :rate and t.cess = :cess and t.id <> :exceptId
               and t.validFrom <= :lastDay and (t.validTo is null or t.validTo >= :firstDay)""")
    boolean overlaps(@Param("tenantId") UUID tenantId, @Param("rate") BigDecimal rate, @Param("cess") BigDecimal cess,
            @Param("firstDay") LocalDate firstDay, @Param("lastDay") LocalDate lastDay, @Param("exceptId") UUID exceptId);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from TaxRate x where x.tenantId = :tenantId and x.id = :id")
    Optional<TaxRate> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
