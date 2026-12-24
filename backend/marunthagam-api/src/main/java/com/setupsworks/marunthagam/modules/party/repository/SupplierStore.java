package com.setupsworks.marunthagam.modules.party.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Write side of the supplier master: plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. The
 * "taken" checks use the same expressions as the unique indexes of V202612012200, so a check and the index agree.
 */
@Repository
public class SupplierStore {

    private final NamedParameterJdbcTemplate jdbc;

    SupplierStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Values(String code, String name, String printName, String gstin, String stateCode, String phone,
            Integer creditDays) {
    }

    /** One supplier name per pharmacy, ignoring case and extra spaces (customers may share it). */
    public boolean nameTaken(UUID tenantId, String name) {
        return exists("""
                select exists (select 1 from party where tenant_id = :tenantId and party_type = 'SUPPLIER'
                   and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g'))
                     = lower(regexp_replace(btrim(:value), '\\s+', ' ', 'g')))""", tenantId, name);
    }

    public boolean gstinTaken(UUID tenantId, String gstin) {
        return exists("select exists (select 1 from party where tenant_id = :tenantId and party_type = 'SUPPLIER' "
                + "and gstin = :value)", tenantId, gstin);
    }

    /** One code per pharmacy across suppliers, customers and doctors, ignoring case. */
    public boolean codeTaken(UUID tenantId, String code) {
        return exists("select exists (select 1 from party where tenant_id = :tenantId and lower(code) = lower(:value))",
                tenantId, code);
    }

    public UUID insert(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into party (id, tenant_id, party_type, code, name, print_name, gstin, state_code, phone,
                                   credit_days, is_active, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, 'SUPPLIER', :code, :name, :printName, :gstin, :stateCode, :phone, :creditDays,
                        true, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("code", v.code())
                        .addValue("name", v.name()).addValue("printName", v.printName()).addValue("gstin", v.gstin())
                        .addValue("stateCode", v.stateCode()).addValue("phone", v.phone())
                        .addValue("creditDays", v.creditDays()).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
        return id;
    }

    private boolean exists(String sql, UUID tenantId, String value) {
        Boolean found = jdbc.queryForObject(sql,
                new MapSqlParameterSource("tenantId", tenantId).addValue("value", value), Boolean.class);
        return Boolean.TRUE.equals(found);
    }
}
