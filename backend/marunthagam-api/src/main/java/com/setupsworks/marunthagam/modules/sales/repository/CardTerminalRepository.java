package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.CardTerminal;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CardTerminalRepository extends JpaRepository<CardTerminal, UUID> {

    /** The ones in use first, then by name. */
    @Query("select t from CardTerminal t where t.tenantId = :tenantId order by t.active desc, lower(t.name), t.id")
    List<CardTerminal> findInOrder(@Param("tenantId") UUID tenantId);

    boolean existsByTenantIdAndIdAndBranchId(UUID tenantId, UUID id, UUID branchId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from CardTerminal t where t.tenantId = :tenantId and t.id = :id")
    Optional<CardTerminal> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** The machines that already use the name in this branch, or the ID anywhere in the business. */
    @Query("""
            select t from CardTerminal t where t.tenantId = :tenantId and t.id <> :except
               and ((t.branchId = :branchId and lower(t.name) = lower(:name)) or t.terminalCode = :code)""")
    List<CardTerminal> findClashes(@Param("tenantId") UUID tenantId, @Param("except") UUID except,
            @Param("branchId") UUID branchId, @Param("name") String name, @Param("code") String code);
}
