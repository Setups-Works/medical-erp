package com.setupsworks.marunthagam.modules.taxation.repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.GstFiling;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Returns recorded as filed (ACX-09). Every query names the tenant. */
public interface GstFilingRepository extends Repository<GstFiling, GstFiling.Key> {

    Optional<GstFiling> findByTenantIdAndCompanyIdAndPeriodAndReturnType(UUID tenantId, UUID companyId, String period,
            String returnType);

    /** One step, so recording it twice at once doesn't clash; the later date stays. Empty {@code arn}: none. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            insert into gst_filing_status (tenant_id, company_id, period, return_type, filed_on, arn, created_by)
            values (:tenantId, :companyId, :period, :returnType, :filedOn, nullif(:arn, ''), :by)
            on conflict (tenant_id, company_id, period, return_type)
            do update set filed_on = excluded.filed_on, arn = excluded.arn""")
    void put(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId,
            @Param("period") String period,
            @Param("returnType") String returnType, @Param("filedOn") LocalDate filedOn, @Param("arn") String arn,
            @Param("by") UUID by);
}
