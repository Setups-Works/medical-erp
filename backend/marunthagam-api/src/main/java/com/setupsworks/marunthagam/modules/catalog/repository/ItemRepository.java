package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Item;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Medicines, as other masters see them. Every query names the tenant; row-level security is the safety net behind it. */
public interface ItemRepository extends JpaRepository<Item, UUID> {

    /** How many medicines have one schedule; a null code is those with none yet. */
    interface ScheduleCount {
        String getCode();

        long getTotal();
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

    @Query("""
            select i.schedule as code, count(i.id) as total from Item i
             where i.tenantId = :tenantId group by i.schedule""")
    List<ScheduleCount> countBySchedule(@Param("tenantId") UUID tenantId);
}
