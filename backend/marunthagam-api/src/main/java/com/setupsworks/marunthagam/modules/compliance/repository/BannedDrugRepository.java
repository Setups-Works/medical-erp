package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrug;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules.Kind;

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

/** Banned and recalled drugs. Every query names the tenant; row-level security is the safety net behind it. */
public interface BannedDrugRepository extends JpaRepository<BannedDrug, UUID>, JpaSpecificationExecutor<BannedDrug> {

    interface Counts {
        long getActiveBanned();

        long getActiveRecalled();

        long getLifted();
    }

    /** One transaction at a time per key, until it ends: a repeated request waits and then finds the first entry. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    @Override
    @EntityGraph(attributePaths = "item")
    Page<BannedDrug> findAll(Specification<BannedDrug> filter, Pageable page);

    @EntityGraph(attributePaths = "item")
    Optional<BannedDrug> findByTenantIdAndId(UUID tenantId, UUID id);

    @EntityGraph(attributePaths = "item")
    Optional<BannedDrug> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BannedDrug b where b.tenantId = :tenantId and b.id = :id")
    Optional<BannedDrug> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Over the whole list, whatever filter the screen has. */
    @Query("""
            select count(case when b.status = 'ACTIVE' and b.kind = 'BANNED' then 1 end) as activeBanned,
                   count(case when b.status = 'ACTIVE' and b.kind = 'RECALLED' then 1 end) as activeRecalled,
                   count(case when b.status = 'LIFTED' then 1 end) as lifted
              from BannedDrug b where b.tenantId = :tenantId""")
    Counts counts(@Param("tenantId") UUID tenantId);

    /**
     * An active entry with the same notice, as {@code ux_banned_drug_active_notice} compares it: no batch is an empty text
     * and no medicine is the all-zero id.
     */
    @Query("""
            select count(b) > 0 from BannedDrug b
             where b.tenantId = :tenantId and b.status = 'ACTIVE' and b.kind = :kind and lower(b.title) = lower(:title)
               and coalesce(b.batchNo, '') = :batchNo and lower(b.referenceNo) = lower(:referenceNo)
               and coalesce(b.item.id, :noItem) = :itemId""")
    boolean activeDuplicate(@Param("tenantId") UUID tenantId, @Param("kind") Kind kind, @Param("title") String title,
            @Param("itemId") UUID itemId, @Param("noItem") UUID noItem, @Param("batchNo") String batchNo,
            @Param("referenceNo") String referenceNo);

    /**
     * The ACTIVE entries that cover this medicine: linked to it, and either naming no batch or naming this one (case
     * ignored). With an empty {@code batchNo} only the whole-medicine entries match.
     */
    @Query("""
            select b from BannedDrug b join fetch b.item i
             where b.tenantId = :tenantId and b.status = 'ACTIVE' and i.id = :itemId
               and (b.batchNo is null or lower(b.batchNo) = lower(:batchNo))
             order by b.notifiedOn desc, b.id desc""")
    List<BannedDrug> activeFor(@Param("tenantId") UUID tenantId, @Param("itemId") UUID itemId,
            @Param("batchNo") String batchNo);

    /** The ACTIVE entries linked to any of these medicines (any batch), newest notice first. */
    @Query("""
            select b from BannedDrug b join fetch b.item i
             where b.tenantId = :tenantId and b.status = 'ACTIVE' and i.id in :itemIds
             order by b.notifiedOn desc, b.id desc""")
    List<BannedDrug> activeForItems(@Param("tenantId") UUID tenantId, @Param("itemIds") Collection<UUID> itemIds);

    /** The medicines with at least one ACTIVE entry (entries without a linked medicine never match). */
    @Query("""
            select distinct b.item.id from BannedDrug b
             where b.tenantId = :tenantId and b.status = 'ACTIVE' and b.item is not null""")
    List<UUID> activeItemIds(@Param("tenantId") UUID tenantId);
}
