package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.LoanInstalment;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LoanInstalmentRepository extends JpaRepository<LoanInstalment, UUID> {

    List<LoanInstalment> findByTenantId(UUID tenantId);

    int countByTenantIdAndLoanId(UUID tenantId, UUID loanId);
}
