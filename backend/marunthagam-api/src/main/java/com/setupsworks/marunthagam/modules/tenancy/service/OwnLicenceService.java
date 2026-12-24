package com.setupsworks.marunthagam.modules.tenancy.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.OwnLicences;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link OwnLicences}: plain JDBC under RLS; every statement names the tenant. */
@Service
class OwnLicenceService implements OwnLicences {

    private final NamedParameterJdbcTemplate jdbc;

    OwnLicenceService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OwnLicence> list(UUID tenantId) {
        return jdbc.query("""
                select l.id, l.company_id, c.legal_name, l.branch_id, br.name as branch_name, l.kind, l.number, l.valid_to
                  from licence l
                  join company c on c.tenant_id = l.tenant_id and c.id = l.company_id
                  left join branch br on br.tenant_id = l.tenant_id and br.id = l.branch_id
                 where l.tenant_id = :tenantId and c.active
                 order by (l.branch_id is not null), br.name nulls first, l.kind, l.id""", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new OwnLicence(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), label(rs.getString(6)), rs.getString(7),
                        rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate()));
    }

    private static String label(String kind) {
        String words = kind.toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(words.charAt(0)) + words.substring(1) + " licence";
    }
}
