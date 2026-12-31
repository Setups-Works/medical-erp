package com.setupsworks.marunthagam.modules.party.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.domain.PartyRegistration;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Registration links. Every query names the tenant, except the public look-up by the token's hash. */
public interface PartyRegistrationRepository
        extends JpaRepository<PartyRegistration, UUID>, JpaSpecificationExecutor<PartyRegistration> {

    interface StatusCount {

        String getStatus();

        long getTotal();

        /** How many of them are SENT past their time. */
        long getExpired();
    }

    Optional<PartyRegistration> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PartyRegistration r where r.tenantId = :tenantId and r.id = :id")
    Optional<PartyRegistration> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Across businesses: the caller runs as the system, because the link is what tells which business it is. */
    Optional<PartyRegistration> findByTokenHash(String tokenHash);

    @Query("""
            select r.status as status, count(r) as total,
                   sum(case when r.status = 'SENT' and r.expiresAt <= :now then 1 else 0 end) as expired
              from PartyRegistration r where r.tenantId = :tenantId group by r.status""")
    List<StatusCount> countByStatus(@Param("tenantId") UUID tenantId, @Param("now") Instant now);
}
