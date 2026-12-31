package com.setupsworks.marunthagam.modules.taxation.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.RcmSupply;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Supplies taxed under reverse charge (GST-12). Every query names the tenant. */
public interface RcmSupplyRepository extends JpaRepository<RcmSupply, RcmSupply.Key> {

    interface BranchOfCompany {
        UUID getId();

        String getName();
    }

    /** The newest first. */
    @Query("""
            select s from RcmSupply s
             where s.tenantId = :tenantId and s.companyId = :companyId and s.docDate between :firstDay and :lastDay
             order by s.docDate desc, s.seq desc""")
    List<RcmSupply> findOfPeriod(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId,
            @Param("firstDay") LocalDate firstDay, @Param("lastDay") LocalDate lastDay);

    /** Those that count in the returns, the oldest first. */
    @Query("""
            select s from RcmSupply s
             where s.tenantId = :tenantId and s.companyId = :companyId and s.status = 'POSTED'
               and s.docDate between :firstDay and :lastDay
             order by s.docDate, s.seq""")
    List<RcmSupply> findPosted(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId,
            @Param("firstDay") LocalDate firstDay, @Param("lastDay") LocalDate lastDay);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from RcmSupply s where s.tenantId = :tenantId and s.id = :id")
    Optional<RcmSupply> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("""
            select coalesce(max(s.seq), 0) from RcmSupply s
             where s.tenantId = :tenantId and s.companyId = :companyId and s.fy = :fy""")
    int lastNumber(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId, @Param("fy") String fy);

    /** Two people posting at once take turns until the transaction ends, so a number is never used twice. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtext(:key))")
    Integer lockNumbers(@Param("key") String key);

    @Query(nativeQuery = true, value = "select company_id from branch where tenant_id = :tenantId and id = :branchId")
    Optional<UUID> companyOf(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId);

    @Query(nativeQuery = true, value = """
            select id, name from branch where tenant_id = :tenantId and company_id = :companyId order by name""")
    List<BranchOfCompany> branchesOf(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId);
}
