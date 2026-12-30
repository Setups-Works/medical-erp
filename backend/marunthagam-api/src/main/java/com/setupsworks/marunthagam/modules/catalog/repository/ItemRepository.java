package com.setupsworks.marunthagam.modules.catalog.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Item;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Medicines. Every query names the tenant; row-level security is the safety net behind it. */
public interface ItemRepository extends JpaRepository<Item, UUID>, JpaSpecificationExecutor<Item>, ItemBatches {

    /** How many medicines have one schedule; a null code is those with none yet. */
    interface ScheduleCount {
        String getCode();

        long getTotal();
    }

    /** How many active medicines carry one HSN. */
    interface HsnCount {
        String getHsn();

        long getTotal();
    }

    /** The discount caps that apply to a medicine; each may be null. */
    interface Caps {
        BigDecimal getItemCap();

        BigDecimal getCategoryCap();

        BigDecimal getParentCap();
    }

    Optional<Item> findByTenantIdAndId(UUID tenantId, UUID id);

    boolean existsByTenantIdAndId(UUID tenantId, UUID id);

    /** The ones among {@code ids} that are the tenant's own. */
    List<Item> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    /** Locks the row until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Item i where i.tenantId = :tenantId and i.id = :id")
    Optional<Item> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("select count(i) > 0 from Item i where i.tenantId = :tenantId and lower(i.code) = lower(:code)")
    boolean codeInUse(@Param("tenantId") UUID tenantId, @Param("code") String code);

    /** {@code exceptId}: the medicine being changed. */
    @Query("""
            select count(i) > 0 from Item i
             where i.tenantId = :tenantId and lower(i.code) = lower(:code) and i.id <> :exceptId""")
    boolean codeTaken(@Param("tenantId") UUID tenantId, @Param("code") String code, @Param("exceptId") UUID exceptId);

    @Query("""
            select i.schedule as code, count(i.id) as total from Item i
             where i.tenantId = :tenantId group by i.schedule""")
    List<ScheduleCount> countBySchedule(@Param("tenantId") UUID tenantId);

    /** Dosage forms as the tenant's medicines spell them (they come from a reference or a person, not a fixed list). */
    @Query("""
            select min(i.dosageForm) from Item i
             where i.tenantId = :tenantId and i.dosageForm is not null
             group by lower(i.dosageForm) order by lower(i.dosageForm)""")
    List<String> findDosageForms(@Param("tenantId") UUID tenantId);

    /** Other active medicines with the same salts and strengths in the same dosage form, by name. */
    @Query("""
            select i from Item i left join fetch i.manufacturer
             where i.tenantId = :tenantId and i.active = true and i.id <> :id
               and i.compositionKey = :compositionKey and lower(i.dosageForm) = lower(:dosageForm)
             order by lower(i.name), i.id""")
    List<Item> findSubstitutes(@Param("tenantId") UUID tenantId, @Param("id") UUID id,
            @Param("compositionKey") String compositionKey, @Param("dosageForm") String dosageForm, Limit limit);

    /** A missing manufacturer on either side doesn't rule a medicine out; the caller compares the names. */
    @Query("""
            select i from Item i left join fetch i.manufacturer
             where i.tenantId = :tenantId and i.active = true and lower(i.name) = lower(:name)
             order by i.id""")
    List<Item> findActiveByName(@Param("tenantId") UUID tenantId, @Param("name") String name);

    @Query("select i from Item i where i.tenantId = :tenantId and i.id in :ids order by lower(i.name), i.id")
    List<Item> findAllByName(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    @Query("""
            select i.hsnCode as hsn, count(i.id) as total from Item i
             where i.tenantId = :tenantId and i.active = true and i.hsnCode is not null
             group by i.hsnCode order by i.hsnCode""")
    List<HsnCount> countByHsn(@Param("tenantId") UUID tenantId);

    @Query("""
            select i from Item i where i.tenantId = :tenantId and i.active = true and i.hsnCode is null
             order by lower(i.name), i.id""")
    List<Item> findWithoutHsn(@Param("tenantId") UUID tenantId, Limit limit);

    @Query("select count(i) from Item i where i.tenantId = :tenantId and i.active = true and i.hsnCode is null")
    long countWithoutHsn(@Param("tenantId") UUID tenantId);

    @Query("""
            select i.maxDiscountPct as itemCap, c.maxDiscountPct as categoryCap, p.maxDiscountPct as parentCap
              from Item i left join i.category c left join c.parent p
             where i.tenantId = :tenantId and i.id = :id""")
    Optional<Caps> findDiscountCaps(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
