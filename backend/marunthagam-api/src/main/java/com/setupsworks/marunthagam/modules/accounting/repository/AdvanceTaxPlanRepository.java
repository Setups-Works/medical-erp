package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.AdvanceTaxPlan;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdvanceTaxPlanRepository extends JpaRepository<AdvanceTaxPlan, UUID> {

    Optional<AdvanceTaxPlan> findByTenantIdAndPanAndTaxYear(UUID tenantId, String pan, int taxYear);

    List<AdvanceTaxPlan> findByTenantIdAndTaxYearOrderByPanAsc(UUID tenantId, int taxYear);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from AdvanceTaxPlan p where p.tenantId = :tenantId and p.pan = :pan and p.taxYear = :taxYear")
    Optional<AdvanceTaxPlan> findForUpdate(@Param("tenantId") UUID tenantId, @Param("pan") String pan,
            @Param("taxYear") int taxYear);
}
