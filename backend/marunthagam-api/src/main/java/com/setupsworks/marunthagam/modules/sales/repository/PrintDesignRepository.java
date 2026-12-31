package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.PrintDesign;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PrintDesignRepository extends JpaRepository<PrintDesign, UUID> {

    Optional<PrintDesign> findByTenantIdAndDocType(UUID tenantId, String docType);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from PrintDesign d where d.tenantId = :tenantId and d.docType = :docType")
    Optional<PrintDesign> findForUpdate(@Param("tenantId") UUID tenantId, @Param("docType") String docType);
}
