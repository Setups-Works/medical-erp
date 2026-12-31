package com.setupsworks.marunthagam.modules.party.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.domain.CustomerGroup;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Customer groups (PTY-12). Every query names the tenant; row-level security is the safety net behind it. */
public interface CustomerGroupRepository extends JpaRepository<CustomerGroup, UUID> {

    interface Members {
        UUID getGroupId();

        long getTotal();
    }

    Optional<CustomerGroup> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from CustomerGroup g where g.tenantId = :tenantId and g.id = :id")
    Optional<CustomerGroup> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Active first, then by name. */
    @Query("select g from CustomerGroup g where g.tenantId = :tenantId order by g.active desc, lower(g.name), g.id")
    List<CustomerGroup> findInOrder(@Param("tenantId") UUID tenantId);

    /** Customers in each group; a group without any is left out. */
    @Query("""
            select p.group.id as groupId, count(p.id) as total from Party p
             where p.tenantId = :tenantId and p.group.id in :ids
             group by p.group.id""")
    List<Members> memberCounts(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);
}
