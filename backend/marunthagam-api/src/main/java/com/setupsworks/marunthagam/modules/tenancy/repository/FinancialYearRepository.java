package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.domain.Company;
import com.setupsworks.marunthagam.modules.tenancy.domain.FinancialYear;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FinancialYearRepository extends JpaRepository<FinancialYear, UUID> {
    Optional<FinancialYear> findFirstByTenantIdAndCompanyIdOrderByStartDateDesc(UUID tenantId, UUID companyId);

    List<FinancialYear> findByTenantIdOrderByStartDateDesc(UUID tenantId);

    Optional<FinancialYear> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select y from FinancialYear y where y.tenantId = :tenantId and y.id = :id")
    Optional<FinancialYear> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** The active number series of a year (not a computer's own blocks) become the next year's, counting from 1. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, next_value, is_active,
                                       created_at, created_by, updated_at, updated_by)
            select gen_random_uuid(), tenant_id, branch_id, doc_type, :to, prefix, padding, 1, true,
                   :now, cast(:by as uuid), :now, cast(:by as uuid)
              from number_series s
             where s.tenant_id = :tenantId and s.fy_id = :from and s.device_id is null and s.is_active
               and not exists (select 1 from number_series x where x.tenant_id = s.tenant_id
                    and x.branch_id = s.branch_id and x.doc_type = s.doc_type and x.fy_id = :to and x.device_id is null)""")
    int copySeries(@Param("tenantId") UUID tenantId, @Param("from") UUID from, @Param("to") UUID to,
            @Param("by") UUID by, @Param("now") Instant now);

    @Query("select max(y.startDate) from FinancialYear y where y.tenantId = :tenantId and y.startDate <= :day")
    Optional<LocalDate> findLatestStart(@Param("tenantId") UUID tenantId, @Param("day") LocalDate day);

    /** The year of the branch's company that contains the date. */
    @Query(value = """
            select f.* from financial_year f
              join branch b on b.company_id = f.company_id and b.tenant_id = f.tenant_id
             where b.id = :branchId and f.tenant_id = :tenantId and :date between f.start_date and f.end_date
             limit 1""", nativeQuery = true)
    Optional<FinancialYear> findForBranchOn(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("date") LocalDate date);
}
