package com.setupsworks.marunthagam.modules.subscription.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code plan} rows. Platform data: RLS lets only the staff realm read or write them. */
@Repository
public class PlanStore {

    private static final String SELECT = "select id, code, name, edition, max_users, max_branches, max_devices, "
            + "max_invoices_per_month, array_to_string(features, ',') as features, duration_months, grace_days, "
            + "list_price, currency, is_active, valid_from, valid_to, version from plan";

    public record PlanRow(UUID id, String code, String name, String edition, Integer maxUsers, Integer maxBranches,
            Integer maxDevices, Integer maxInvoicesPerMonth, List<String> features, int durationMonths, int graceDays,
            BigDecimal listPrice, String currency, boolean active, LocalDate validFrom, LocalDate validTo,
            long version) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PlanStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Active first, then by code. */
    public List<PlanRow> all() {
        return jdbc.query(SELECT + " order by is_active desc, code", new MapSqlParameterSource(), PlanStore::row);
    }

    public Optional<PlanRow> find(UUID id) {
        return jdbc.query(SELECT + " where id = :id", new MapSqlParameterSource("id", id), PlanStore::row).stream()
                .findFirst();
    }

    /** False when the code is taken. */
    public boolean insert(PlanRow plan, UUID by, Instant now) {
        return jdbc.update("""
                insert into plan (id, code, name, edition, max_users, max_branches, max_devices,
                    max_invoices_per_month, features, duration_months, grace_days, list_price, currency, is_active,
                    valid_from, valid_to, created_at, created_by, updated_at, updated_by)
                values (:id, :code, :name, :edition, :users, :branches, :devices, :invoices,
                    string_to_array(:features, ','), :duration, :grace, :price, :currency, :active, :from, :to,
                    :now, :by, :now, :by)
                on conflict (code) do nothing""", params(plan, by, now)) == 1;
    }

    /** False when the version moved on. The code never changes. */
    public boolean update(PlanRow plan, UUID by, Instant now) {
        return jdbc.update("""
                update plan set name = :name, edition = :edition, max_users = :users, max_branches = :branches,
                    max_devices = :devices, max_invoices_per_month = :invoices,
                    features = string_to_array(:features, ','), duration_months = :duration, grace_days = :grace,
                    list_price = :price, currency = :currency, is_active = :active, valid_from = :from,
                    valid_to = :to, updated_at = :now, updated_by = :by, version = version + 1
                 where id = :id and version = :version""",
                params(plan, by, now).addValue("version", plan.version())) == 1;
    }

    private static MapSqlParameterSource params(PlanRow p, UUID by, Instant now) {
        return new MapSqlParameterSource("id", p.id()).addValue("code", p.code()).addValue("name", p.name())
                .addValue("edition", p.edition()).addValue("users", p.maxUsers(), Types.INTEGER)
                .addValue("branches", p.maxBranches(), Types.INTEGER).addValue("devices", p.maxDevices(), Types.INTEGER)
                .addValue("invoices", p.maxInvoicesPerMonth(), Types.INTEGER)
                .addValue("features", String.join(",", p.features())).addValue("duration", p.durationMonths())
                .addValue("grace", p.graceDays()).addValue("price", p.listPrice()).addValue("currency", p.currency())
                .addValue("active", p.active()).addValue("from", Date.valueOf(p.validFrom()))
                .addValue("to", p.validTo() == null ? null : Date.valueOf(p.validTo()), Types.DATE)
                .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now));
    }

    private static PlanRow row(ResultSet rs, int n) throws SQLException {
        String features = rs.getString("features");
        Date to = rs.getDate("valid_to");
        return new PlanRow(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("edition"), rs.getObject("max_users", Integer.class),
                rs.getObject("max_branches", Integer.class), rs.getObject("max_devices", Integer.class),
                rs.getObject("max_invoices_per_month", Integer.class),
                features == null || features.isEmpty() ? List.of() : List.of(features.split(",")),
                rs.getInt("duration_months"), rs.getInt("grace_days"), rs.getBigDecimal("list_price"),
                rs.getString("currency"), rs.getBoolean("is_active"), rs.getDate("valid_from").toLocalDate(),
                to == null ? null : to.toLocalDate(), rs.getLong("version"));
    }
}
