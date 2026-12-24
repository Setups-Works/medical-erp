package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.domain.Company;
import com.setupsworks.marunthagam.modules.tenancy.domain.FinancialYear;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FinancialYearRepository extends JpaRepository<FinancialYear, UUID> {
    Optional<FinancialYear> findFirstByTenantIdAndCompanyIdOrderByStartDateDesc(UUID tenantId, UUID companyId);

    /** The year of the branch's company that contains the date. */
    @Query(value = """
            select f.* from financial_year f
              join branch b on b.company_id = f.company_id and b.tenant_id = f.tenant_id
             where b.id = :branchId and f.tenant_id = :tenantId and :date between f.start_date and f.end_date
             limit 1""", nativeQuery = true)
    Optional<FinancialYear> findForBranchOn(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId,
            @Param("date") LocalDate date);
}
