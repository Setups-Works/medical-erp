package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Ledger accounts and their opening balances (table ledger_account, V202612181700). */
@Repository
public class LedgerAccountStore {

    /** Totals of the opening balances by side. */
    public record Totals(BigDecimal debit, BigDecimal credit) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    LedgerAccountStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The option code for a group given as its code or its label (any case), else null. */
    public String kindCode(String text) {
        return jdbc.queryForList("""
                select code from lookup_option where list_code = 'ledger_kind' and active
                   and (lower(code) = lower(btrim(:t)) or lower(label) = lower(btrim(:t))) limit 1""",
                new MapSqlParameterSource("t", text), String.class).stream().findFirst().orElse(null);
    }

    public boolean codeTaken(UUID tenantId, String code) {
        return exists(tenantId, "lower(code) = lower(:v)", code);
    }

    public boolean nameTaken(UUID tenantId, String name) {
        return exists(tenantId, "lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = lower(:v)",
                name.trim().replaceAll("\\s+", " "));
    }

    private boolean exists(UUID tenantId, String where, String value) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from ledger_account where tenant_id = :tenantId and "
                + where + ")", new MapSqlParameterSource("tenantId", tenantId).addValue("v", value), Boolean.class));
    }

    public UUID insert(UUID tenantId, String code, String name, String kind, BigDecimal amount, String side, UUID by,
            Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into ledger_account (id, tenant_id, code, name, kind, opening_balance, opening_side,
                       created_at, created_by, updated_at, updated_by, version)
                values (:id, :tenantId, :code, :name, :kind, :amount, :side, :now, :by, :now, :by, 0)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("code", code)
                        .addValue("name", name.trim().replaceAll("\\s+", " ")).addValue("kind", kind)
                        .addValue("amount", amount, Types.NUMERIC).addValue("side", side, Types.VARCHAR)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now)));
        return id;
    }

    /** A system ledger with this code or name, of this kind, with no opening yet; null when none or more than one. */
    public UUID seededWithoutOpening(UUID tenantId, String code, String name, String kind) {
        var ids = jdbc.queryForList("""
                select id from ledger_account where tenant_id = :tenantId and system_code is not null and kind = :kind
                   and opening_balance = 0 and (lower(code) = lower(:code) or lower(name) = lower(:name))""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("kind", kind).addValue("code", code)
                        .addValue("name", name.trim().replaceAll("\\s+", " ")), UUID.class);
        return ids.size() == 1 ? ids.getFirst() : null;
    }

    public void setOpening(UUID tenantId, UUID id, BigDecimal amount, String side, UUID by, Instant now) {
        jdbc.update("""
                update ledger_account set opening_balance = :amount, opening_side = :side, updated_at = :now,
                       updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and opening_balance = 0""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                        .addValue("amount", amount, Types.NUMERIC).addValue("side", side)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    public Totals totals(UUID tenantId) {
        return jdbc.queryForObject("""
                select coalesce(sum(opening_balance) filter (where opening_side = 'DR'), 0) as dr,
                       coalesce(sum(opening_balance) filter (where opening_side = 'CR'), 0) as cr
                  from ledger_account where tenant_id = :tenantId""",
                new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new Totals(rs.getBigDecimal("dr"), rs.getBigDecimal("cr")));
    }
}
