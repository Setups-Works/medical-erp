package com.setupsworks.marunthagam.modules.party.service;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyLicences;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PartyLicences}: plain JDBC under RLS; every statement names the tenant. Inactive (and so merged) parties are left out. */
@Service
class PartyLicenceListService implements PartyLicences {

    private final NamedParameterJdbcTemplate jdbc;

    PartyLicenceListService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Page page(UUID tenantId, String like, LocalDate endsFrom, LocalDate endsTo, int offset, int limit) {
        StringBuilder where = new StringBuilder(" where pl.tenant_id = :tenantId and p.is_active");
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("n", limit).addValue("o", offset);
        if (like != null) {
            where.append(" and (lower(p.name) like :like escape '\\' or lower(pl.number) like :like escape '\\')");
            p.addValue("like", like);
        }
        if (endsFrom != null) {
            where.append(" and pl.valid_to >= :from");
            p.addValue("from", Date.valueOf(endsFrom));
        }
        if (endsTo != null) {
            where.append(" and pl.valid_to <= :to");
            p.addValue("to", Date.valueOf(endsTo));
        }
        String from = " from party_licence pl join party p on p.tenant_id = pl.tenant_id and p.id = pl.party_id"
                + " left join lookup_option k on k.list_code = 'party_licence_kind' and k.code = pl.kind";
        Long total = jdbc.queryForObject("select count(*)" + from + where, p, Long.class);
        List<PartyLicence> items = jdbc.query("select pl.id, pl.party_id, p.name, p.party_type, pl.kind, coalesce(k.label, pl.kind), pl.form, pl.number, pl.valid_from, pl.valid_to" + from + where
                + " order by pl.valid_to, p.name, pl.id limit :n offset :o", p,
                (rs, n) -> new PartyLicence(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                        rs.getDate(9) == null ? null : rs.getDate(9).toLocalDate(), rs.getDate(10).toLocalDate()));
        return new Page(items, total == null ? 0 : total);
    }
}
