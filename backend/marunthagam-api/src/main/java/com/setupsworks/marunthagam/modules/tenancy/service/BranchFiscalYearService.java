package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class BranchFiscalYearService implements BranchFiscalYear {

    private final JdbcTemplate jdbc;

    BranchFiscalYearService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<YearRef> on(UUID branchId, LocalDate date) {
        return jdbc.query("""
                select f.id, f.start_date, f.end_date from financial_year f
                  join branch b on b.company_id = f.company_id and b.tenant_id = f.tenant_id
                 where b.id = ? and f.tenant_id = ? and ? between f.start_date and f.end_date
                 order by f.start_date desc limit 1""",
                (rs, n) -> new YearRef(rs.getObject("id", UUID.class), rs.getDate("start_date").toLocalDate(),
                        rs.getDate("end_date").toLocalDate()),
                branchId, TenantContext.requireTenantId(), date).stream().findFirst();
    }
}
