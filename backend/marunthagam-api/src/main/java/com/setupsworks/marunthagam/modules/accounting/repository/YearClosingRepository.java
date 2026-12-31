package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.YearClosing;
import com.setupsworks.marunthagam.modules.accounting.domain.YearClosingLedger;
import com.setupsworks.marunthagam.modules.accounting.domain.YearClosingStock;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
public interface YearClosingRepository extends JpaRepository<YearClosing, UUID> {

    /** Every active business; read as the system (RLS bypassed) by the daily job only. */
    @Query(value = "select id from tenant where status = 'ACTIVE' order by id", nativeQuery = true)
    List<UUID> activeTenantIds();

    /** Oldest first: the last one of a year is the one that counts. */
    List<YearClosing> findByTenantIdOrderByClosedAtAsc(UUID tenantId);

    Optional<YearClosing> findFirstByTenantIdAndYearIdOrderByClosedAtDesc(UUID tenantId, UUID yearId);

    /** The closing that holds the year closed now. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from YearClosing c where c.tenantId = :tenantId and c.yearId = :yearId and c.status = 'CLOSED'")
    Optional<YearClosing> findActiveForUpdate(@Param("tenantId") UUID tenantId, @Param("yearId") UUID yearId);

    @Query("""
            select l from YearClosingLedger l where l.tenantId = :tenantId and l.closing.id = :closingId
             order by l.kind, l.name""")
    List<YearClosingLedger> findLedgers(@Param("tenantId") UUID tenantId, @Param("closingId") UUID closingId);

    @Query("""
            select s from YearClosingStock s where s.tenantId = :tenantId and s.closing.id = :closingId
             order by s.itemName""")
    List<YearClosingStock> findStock(@Param("tenantId") UUID tenantId, @Param("closingId") UUID closingId, Limit limit);

    @Query("select count(s) from YearClosingStock s where s.tenantId = :tenantId and s.closing.id = :closingId")
    long countStock(@Param("tenantId") UUID tenantId, @Param("closingId") UUID closingId);
}
