package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.ChallanParcel;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChallanParcelRepository extends JpaRepository<ChallanParcel, UUID> {

    List<ChallanParcel> findByTenantIdAndChallanIdOrderByCaseNo(UUID tenantId, UUID challanId);

    /** What is in the cases goes with them. */
    @Modifying(flushAutomatically = true)
    @Query("delete from ChallanParcel p where p.tenantId = :tenantId and p.challanId = :challanId")
    void deleteOfChallan(@Param("tenantId") UUID tenantId, @Param("challanId") UUID challanId);
}
