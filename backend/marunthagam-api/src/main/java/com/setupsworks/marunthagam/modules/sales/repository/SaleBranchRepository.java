package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SaleBranch;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Facts of the business's own branches that a sale needs. */
public interface SaleBranchRepository extends Repository<SaleBranch, UUID> {

    interface TaxRule {

        boolean getChargesTax();

        String getRegistrationType();
    }

    Optional<SaleBranch> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Per registration type of the branch's firm, from configuration: RESEARCHED_ANSWERS.md R-14, R-53. */
    @Query(nativeQuery = true, value = """
            select r.can_charge_tax as "chargesTax", c.registration_type as "registrationType"
              from branch b
              join company c on c.id = b.company_id and c.tenant_id = b.tenant_id
              join registration_type_rule r on r.code = c.registration_type
             where b.tenant_id = :tenantId and b.id = :id""")
    Optional<TaxRule> findTaxRule(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
