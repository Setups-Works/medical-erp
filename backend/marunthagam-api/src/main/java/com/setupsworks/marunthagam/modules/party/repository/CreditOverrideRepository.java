package com.setupsworks.marunthagam.modules.party.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.domain.CreditOverride;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Credit overrides. Every query names the tenant. A customer has one ACTIVE override at most (unique index); whether it
 * has run out is decided by the database's clock, so two servers never disagree.
 */
public interface CreditOverrideRepository extends JpaRepository<CreditOverride, UUID> {

    /** The database's own time (of the start of the transaction): the reference for "valid until". */
    @Query(value = "select now()", nativeQuery = true)
    Instant databaseNow();

    /** Newest first. */
    @Query("""
            select o from CreditOverride o where o.tenantId = :tenantId and o.partyId = :partyId
             order by o.grantedAt desc, o.id desc""")
    List<CreditOverride> findOfParty(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    /** Those that can still be used at {@code databaseNow}. */
    @Query("""
            select o from CreditOverride o
             where o.tenantId = :tenantId and o.partyId in :partyIds and o.status = 'ACTIVE'
               and o.validUntil > :databaseNow""")
    List<CreditOverride> findLive(@Param("tenantId") UUID tenantId, @Param("partyIds") Collection<UUID> partyIds,
            @Param("databaseNow") Instant databaseNow);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select o from CreditOverride o
             where o.tenantId = :tenantId and o.partyId = :partyId and o.id = :id""")
    Optional<CreditOverride> findForUpdate(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId,
            @Param("id") UUID id);

    /** The one stored as ACTIVE, run out or not. Locked, so two bills never use the same one. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select o from CreditOverride o
             where o.tenantId = :tenantId and o.partyId = :partyId and o.status = 'ACTIVE'""")
    Optional<CreditOverride> findActiveForUpdate(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);
}
