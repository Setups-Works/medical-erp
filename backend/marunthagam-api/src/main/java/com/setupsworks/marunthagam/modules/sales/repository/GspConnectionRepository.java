package com.setupsworks.marunthagam.modules.sales.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.GspConnection;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GspConnectionRepository extends JpaRepository<GspConnection, UUID> {

    Optional<GspConnection> findByTenantId(UUID tenantId);

    /** Lets one save at a time go on, until its transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    int lockKey(@Param("key") String key);

    /** What a call answered is not a change of the connection: the version stays, so an open page can still save. */
    @Modifying
    @Query("update GspConnection c set c.lastOkAt = :now, c.lastError = null, c.lastErrorAt = null where c.tenantId = :tenantId")
    void answered(@Param("tenantId") UUID tenantId, @Param("now") Instant now);

    @Modifying
    @Query("update GspConnection c set c.lastError = :error, c.lastErrorAt = :now where c.tenantId = :tenantId")
    void failed(@Param("tenantId") UUID tenantId, @Param("error") String error, @Param("now") Instant now);
}
