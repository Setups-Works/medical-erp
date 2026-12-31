package com.setupsworks.marunthagam.modules.pricing.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.CompanyDiscount;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Company-wise discounts (PRC-11). Every query names the tenant. {@code status}: ACTIVE, INACTIVE or ALL. */
public interface CompanyDiscountRepository extends JpaRepository<CompanyDiscount, UUID> {

    @Query(nativeQuery = true, value = """
            select count(*) from company_discount_rule d
             where d.tenant_id = :tenantId and (:status = 'ALL' or d.is_active = (:status = 'ACTIVE'))""")
    long countMatching(@Param("tenantId") UUID tenantId, @Param("status") String status);

    /** By manufacturer, the discount for everyone first, the newest start first. */
    @Query(nativeQuery = true, value = """
            select d.* from company_discount_rule d
              join manufacturer m on m.id = d.manufacturer_id and m.tenant_id = d.tenant_id
              left join price_list l on l.id = d.price_list_id and l.tenant_id = d.tenant_id
             where d.tenant_id = :tenantId and (:status = 'ALL' or d.is_active = (:status = 'ACTIVE'))
             order by m.name, l.name nulls first, d.valid_from desc, d.id
            offset :offset limit :size""")
    List<CompanyDiscount> findMatching(@Param("tenantId") UUID tenantId, @Param("status") String status,
            @Param("offset") long offset, @Param("size") int size);

    /** The newest start first. */
    @Query("""
            select d from CompanyDiscount d
             where d.tenantId = :tenantId and d.manufacturerId = :manufacturerId and d.active = true
             order by d.validFrom desc""")
    List<CompanyDiscount> findActive(@Param("tenantId") UUID tenantId, @Param("manufacturerId") UUID manufacturerId);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from CompanyDiscount x where x.tenantId = :tenantId and x.id = :id")
    Optional<CompanyDiscount> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
