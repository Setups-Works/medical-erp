package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.TenantRetentionPolicy;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The business's own periods next to the legal minimums ({@code retention_rule}, the same for every business). */
public interface RetentionPolicyRepository extends JpaRepository<TenantRetentionPolicy, TenantRetentionPolicy.Key> {

    interface PolicyRow {
        String getCode();

        String getLabel();

        String getLegalBasis();

        String getSourceUrl();

        int getMinimumYears();

        int getKeepYears();

        boolean getLegalHold();
    }

    /** One transaction at a time per key, until it ends: a first save that arrives twice then finds the row. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    @Query(nativeQuery = true, value = """
            select r.code as code, r.label as label, r.legal_basis as legalBasis, r.source_url as sourceUrl,
                   r.years as minimumYears, greatest(coalesce(p.keep_years, r.years), r.years) as keepYears,
                   coalesce(p.legal_hold, false) as legalHold
              from retention_rule r
              left join tenant_retention_policy p on p.tenant_id = :tenantId and p.rule_code = r.code
             order by r.sort_order, r.code""")
    List<PolicyRow> policies(@Param("tenantId") UUID tenantId);

    @Query(nativeQuery = true, value = "select years from retention_rule where code = :code")
    Optional<Integer> minimumYears(@Param("code") String code);
}
