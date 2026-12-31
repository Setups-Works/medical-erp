package com.setupsworks.marunthagam.modules.tenancy.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.InputTaxCredit;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Read from the registration type's {@code can_charge_tax}; the practice company teaches GST, so it takes credit. */
@Component
class InputTaxCreditService implements InputTaxCredit {

    private final JdbcTemplate jdbc;
    private final PracticeCompanies practice;

    InputTaxCreditService(JdbcTemplate jdbc, PracticeCompanies practice) {
        this.jdbc = jdbc;
        this.practice = practice;
    }

    @Override
    public boolean claims(UUID tenantId, UUID branchId) {
        boolean registered = jdbc.query("""
                select r.can_charge_tax
                  from branch b
                  join company c on c.id = b.company_id and c.tenant_id = b.tenant_id
                  join registration_type_rule r on r.code = c.registration_type
                 where b.tenant_id = ? and b.id = ?""",
                rs -> !rs.next() || rs.getBoolean(1), tenantId, branchId);
        return registered || practice.isPractice(tenantId);
    }
}
