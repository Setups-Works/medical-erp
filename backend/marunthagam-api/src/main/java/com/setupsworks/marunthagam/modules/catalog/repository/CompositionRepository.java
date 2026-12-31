package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Composition;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Compositions (CAT-15). Every query names the tenant; row-level security is the safety net behind it. */
public interface CompositionRepository
        extends JpaRepository<Composition, UUID>, JpaSpecificationExecutor<Composition> {

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Composition c where c.tenantId = :tenantId and c.id = :id")
    Optional<Composition> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    boolean existsByTenantIdAndKey(UUID tenantId, String key);

    @Query("""
            select count(c) > 0 from Composition c join c.lines l
             where c.tenantId = :tenantId and c.active = true and l.salt.id = :saltId""")
    boolean activeWithSalt(@Param("tenantId") UUID tenantId, @Param("saltId") UUID saltId);
}
