package com.setupsworks.marunthagam.modules.party.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Write side of the customer master (party types CUSTOMER and RETAILER): plain JDBC under the caller's RLS tenant,
 * filtering on tenant_id as well. The "taken" checks use the same expressions as the unique indexes of V202612012200,
 * so a check and the index agree. The party type is "CUSTOMER" or "RETAILER" (the structural set of the table).
 */
@Repository
public class CustomerStore {

    private final NamedParameterJdbcTemplate jdbc;

    CustomerStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Values(String partyType, String code, String name, String printName, String gstin, String stateCode,
            String phone, Integer creditDays) {
    }

    /** One name per pharmacy and party type, ignoring case and extra spaces (a customer and a retailer may share it). */
    public boolean nameTaken(UUID tenantId, String partyType, String name) {
        return exists("""
                select exists (select 1 from party where tenant_id = :tenantId and party_type = :type
                   and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g'))
                     = lower(regexp_replace(btrim(:value), '\\s+', ' ', 'g')))""", tenantId, partyType, name);
    }

    public boolean nameTakenByAnother(UUID tenantId, String partyType, String name, UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from party where tenant_id = :tenantId and party_type = :type and id <> :id
                   and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g'))
                     = lower(regexp_replace(btrim(:value), '\\s+', ' ', 'g')))""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("type", partyType).addValue("value", name)
                        .addValue("id", id), Boolean.class));
    }

    public boolean gstinTaken(UUID tenantId, String partyType, String gstin) {
        return exists("select exists (select 1 from party where tenant_id = :tenantId and party_type = :type "
                + "and gstin = :value)", tenantId, partyType, gstin);
    }

    /** One code per pharmacy across suppliers, customers and doctors, ignoring case. */
    public boolean codeTaken(UUID tenantId, String code) {
        return exists("select exists (select 1 from party where tenant_id = :tenantId and lower(code) = lower(:value))",
                tenantId, null, code);
    }

    public UUID insert(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into party (id, tenant_id, party_type, code, name, print_name, gstin, state_code, phone,
                                   credit_days, is_active, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :type, :code, :name, :printName, :gstin, :stateCode, :phone, :creditDays,
                        true, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("type", v.partyType())
                        .addValue("code", v.code()).addValue("name", v.name()).addValue("printName", v.printName())
                        .addValue("gstin", v.gstin()).addValue("stateCode", v.stateCode())
                        .addValue("phone", v.phone()).addValue("creditDays", v.creditDays())
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    private boolean exists(String sql, UUID tenantId, String partyType, String value) {
        MapSqlParameterSource params = new MapSqlParameterSource("tenantId", tenantId).addValue("value", value);
        if (partyType != null) {
            params.addValue("type", partyType);
        }
        return Boolean.TRUE.equals(jdbc.queryForObject(sql, params, Boolean.class));
    }
}
