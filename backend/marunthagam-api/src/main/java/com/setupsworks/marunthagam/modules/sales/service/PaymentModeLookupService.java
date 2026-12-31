package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.PaymentModeLookup;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PaymentModeLookup} over {@code payment_mode}: bound parameters, tenant filter plus RLS. */
@Service
class PaymentModeLookupService implements PaymentModeLookup {

    private final NamedParameterJdbcTemplate jdbc;

    PaymentModeLookupService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ModeRef> activeModes(UUID tenantId) {
        return jdbc.query("select code, name from payment_mode where tenant_id = :tenantId and is_active "
                + "order by lower(name), code", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new ModeRef(rs.getString("code"), rs.getString("name")));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ModeRef> activeMode(UUID tenantId, String code) {
        return jdbc.query("select code, name from payment_mode where tenant_id = :tenantId and code = :code "
                + "and is_active", new MapSqlParameterSource("tenantId", tenantId).addValue("code", code),
                (rs, n) -> new ModeRef(rs.getString("code"), rs.getString("name"))).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> ledgerCode(UUID tenantId, String code) {
        return jdbc.query("select ledger_system_code from payment_mode where tenant_id = :tenantId and code = :code",
                new MapSqlParameterSource("tenantId", tenantId).addValue("code", code), (rs, n) -> rs.getString(1))
                .stream().filter(Objects::nonNull).findFirst();
    }
}
