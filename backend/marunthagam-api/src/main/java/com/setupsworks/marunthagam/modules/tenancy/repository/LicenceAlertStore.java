package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** What the licence-expiry alert watches (NTF-05): the business's own licences, read only, under one tenant. */
@Repository
public class LicenceAlertStore {

    private final NamedParameterJdbcTemplate jdbc;

    LicenceAlertStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record RunningOut(UUID licenceId, String kind, String number, LocalDate validTo, String companyName,
            String branchName) {
    }

    /** Licences that end on or before {@code until}, expired ones included; a licence with no end date never shows. */
    public List<RunningOut> endingBy(UUID tenantId, LocalDate until) {
        return jdbc.query("""
                select l.id, l.kind, l.number, l.valid_to, c.legal_name as company_name, br.name as branch_name
                  from licence l
                  join company c on c.tenant_id = l.tenant_id and c.id = l.company_id
                  left join branch br on br.tenant_id = l.tenant_id and br.id = l.branch_id
                 where l.tenant_id = :tenantId and l.valid_to is not null and l.valid_to <= :until and c.active
                 order by l.valid_to, l.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("until", Date.valueOf(until)),
                (rs, n) -> new RunningOut(rs.getObject("id", UUID.class), rs.getString("kind"),
                        rs.getString("number"), rs.getDate("valid_to").toLocalDate(), rs.getString("company_name"),
                        rs.getString("branch_name")));
    }
}
