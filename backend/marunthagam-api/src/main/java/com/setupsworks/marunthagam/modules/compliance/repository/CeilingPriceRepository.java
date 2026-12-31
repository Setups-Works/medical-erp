package com.setupsworks.marunthagam.modules.compliance.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.CeilingPrice;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Ceiling prices and the batches the MRP check reads. Every query names the tenant; row-level security is the safety net
 * behind it. The batch, its stock balance, the branch and the GST rate are read-only joins on other modules' tables,
 * because their facades have no such list yet; this module never writes them.
 */
public interface CeilingPriceRepository extends JpaRepository<CeilingPrice, UUID>, JpaSpecificationExecutor<CeilingPrice> {

    /** How many entries are in force, not started, or ended on a day. */
    interface Counts {
        long getActive();

        long getUpcoming();

        long getEnded();
    }

    /** A batch in stock whose medicine has an entry in force; {@code gstRate} null = no HSN rate on the day. */
    interface BatchFact {
        UUID getItemId();

        String getItemName();

        UUID getBatchId();

        UUID getBranchId();

        String getBranchName();

        String getBatchNo();

        LocalDate getExpiryDate();

        BigDecimal getMrp();

        BigDecimal getQty();

        BigDecimal getGstRate();

        BigDecimal getCeilingPrice();
    }

    /** One transaction at a time per key, until it ends: a repeated request waits and then finds the first entry. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    @Override
    @EntityGraph(attributePaths = "item")
    Page<CeilingPrice> findAll(Specification<CeilingPrice> filter, Pageable page);

    @EntityGraph(attributePaths = "item")
    Optional<CeilingPrice> findByTenantIdAndId(UUID tenantId, UUID id);

    @EntityGraph(attributePaths = "item")
    Optional<CeilingPrice> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CeilingPrice c where c.tenantId = :tenantId and c.id = :id")
    Optional<CeilingPrice> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("""
            select count(case when c.validFrom <= :today and (c.validTo is null or c.validTo >= :today) then 1 end) as active,
                   count(case when c.validFrom > :today then 1 end) as upcoming,
                   count(case when c.validTo < :today then 1 end) as ended
              from CeilingPrice c where c.tenantId = :tenantId""")
    Counts counts(@Param("tenantId") UUID tenantId, @Param("today") LocalDate today);

    /** The entry in force on {@code date} for each of the medicines (at most one each); those with none are absent. */
    @Query("""
            select c from CeilingPrice c join fetch c.item i
             where c.tenantId = :tenantId and i.id in :itemIds
               and c.validFrom <= :date and (c.validTo is null or c.validTo >= :date)""")
    List<CeilingPrice> effective(@Param("tenantId") UUID tenantId, @Param("itemIds") Collection<UUID> itemIds,
            @Param("date") LocalDate date);

    /** Whether an entry of the medicine still applies on {@code from} or later: a new open-ended one would overlap it. */
    @Query("""
            select count(c) > 0 from CeilingPrice c
             where c.tenantId = :tenantId and c.item.id = :itemId and (c.validTo is null or c.validTo >= :from)""")
    boolean appliesFrom(@Param("tenantId") UUID tenantId, @Param("itemId") UUID itemId, @Param("from") LocalDate from);

    /**
     * Every batch in stock (balance above zero) of a medicine with an entry in force on {@code today}, with the GST rate
     * the medicine's HSN has that day. Ordered by medicine, then expiry. With {@code everyBranch} the {@code branchId} is
     * not looked at.
     */
    @Query(nativeQuery = true, value = """
            select i.id as itemId, i.name as itemName, b.id as batchId, b.branch_id as branchId, br.name as branchName,
                   b.batch_no as batchNo, b.expiry_date as expiryDate, b.mrp as mrp, sb.qty as qty, t.rate as gstRate,
                   c.ceiling_price as ceilingPrice
              from compliance_ceiling_price c
              join item i on i.id = c.item_id and i.tenant_id = c.tenant_id
              join batch b on b.item_id = c.item_id and b.tenant_id = c.tenant_id
              join stock_balance sb on sb.batch_id = b.id and sb.tenant_id = b.tenant_id and sb.qty > 0
              join branch br on br.id = b.branch_id and br.tenant_id = b.tenant_id
              left join hsn_tax h on h.tenant_id = c.tenant_id and h.hsn = i.hsn_code
                   and h.valid_from <= :today and (h.valid_to is null or h.valid_to >= :today)
              left join tax_rate t on t.id = h.tax_rate_id and t.tenant_id = h.tenant_id
             where c.tenant_id = :tenantId and c.valid_from <= :today and (c.valid_to is null or c.valid_to >= :today)
               and (:everyBranch or b.branch_id = :branchId)
             order by lower(i.name), i.id, b.expiry_date, b.batch_no, b.id""")
    List<BatchFact> batchFacts(@Param("tenantId") UUID tenantId, @Param("today") LocalDate today,
            @Param("everyBranch") boolean everyBranch, @Param("branchId") UUID branchId);
}
