package com.setupsworks.marunthagam.modules.taxation.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.HsnTax;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Which rate an HSN code has (GST-09). Every query names the tenant. {@code state}: RUNNING on {@code today}, OTHER or ALL;
 * {@code rateId} counts only without {@code anyRate} and is never null.
 */
public interface HsnTaxRepository extends JpaRepository<HsnTax, UUID> {

    /** {@code digits}: a LIKE pattern of digits, {@code %} for all. */
    @Query("""
            select count(h) from HsnTax h
             where h.tenantId = :tenantId and h.hsn like :digits and (:anyRate = true or h.taxRate.id = :rateId)
               and (:state = 'ALL'
                    or :state = 'RUNNING' and h.validFrom <= :today and (h.validTo is null or h.validTo >= :today)
                    or :state = 'OTHER' and (h.validFrom > :today or h.validTo < :today))""")
    long countMatching(@Param("tenantId") UUID tenantId, @Param("digits") String digits,
            @Param("anyRate") boolean anyRate, @Param("rateId") UUID rateId, @Param("state") String state,
            @Param("today") LocalDate today);

    /** Codes that start with the digits first, then in HSN order, the newest start first. */
    @Query("""
            select h from HsnTax h join fetch h.taxRate
             where h.tenantId = :tenantId and h.hsn like :digits and (:anyRate = true or h.taxRate.id = :rateId)
               and (:state = 'ALL'
                    or :state = 'RUNNING' and h.validFrom <= :today and (h.validTo is null or h.validTo >= :today)
                    or :state = 'OTHER' and (h.validFrom > :today or h.validTo < :today))
             order by case when h.hsn like :starting then 0 else 1 end, h.hsn, h.validFrom desc, h.id""")
    List<HsnTax> findMatching(@Param("tenantId") UUID tenantId, @Param("digits") String digits,
            @Param("anyRate") boolean anyRate, @Param("rateId") UUID rateId, @Param("state") String state,
            @Param("today") LocalDate today, @Param("starting") String starting, Pageable page);

    /** Every row (any period) of these codes. */
    @Query("select h from HsnTax h join fetch h.taxRate where h.tenantId = :tenantId and h.hsn in :codes")
    List<HsnTax> findOfCodes(@Param("tenantId") UUID tenantId, @Param("codes") Collection<String> codes);

    /** The row of the code in force on the day; at most one. */
    @Query("""
            select h from HsnTax h
             where h.tenantId = :tenantId and h.hsn = :hsn and h.validFrom <= :onDay
               and (h.validTo is null or h.validTo >= :onDay)""")
    Optional<HsnTax> findInForce(@Param("tenantId") UUID tenantId, @Param("hsn") String hsn,
            @Param("onDay") LocalDate onDay);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select h from HsnTax h
             where h.tenantId = :tenantId and h.hsn = :hsn and h.validFrom <= :onDay
               and (h.validTo is null or h.validTo >= :onDay)""")
    Optional<HsnTax> findInForceForUpdate(@Param("tenantId") UUID tenantId, @Param("hsn") String hsn,
            @Param("onDay") LocalDate onDay);

    /** One of the code's rows starts on or after the day. */
    @Query("""
            select count(h) > 0 from HsnTax h
             where h.tenantId = :tenantId and h.hsn = :hsn and h.validFrom >= :onDay""")
    boolean startsOnOrAfter(@Param("tenantId") UUID tenantId, @Param("hsn") String hsn, @Param("onDay") LocalDate onDay);

    /** Another row of the code shares a day with the period. {@code exceptId}: a row, or a random id. */
    @Query("""
            select count(h) > 0 from HsnTax h
             where h.tenantId = :tenantId and h.hsn = :hsn and h.id <> :exceptId
               and h.validFrom <= :lastDay and (h.validTo is null or h.validTo >= :firstDay)""")
    boolean overlaps(@Param("tenantId") UUID tenantId, @Param("hsn") String hsn, @Param("firstDay") LocalDate firstDay,
            @Param("lastDay") LocalDate lastDay, @Param("exceptId") UUID exceptId);

    /** Rate changes of one code take turns until the transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from HsnTax x where x.tenantId = :tenantId and x.id = :id")
    Optional<HsnTax> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
