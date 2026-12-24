package com.setupsworks.marunthagam.modules.taxation.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The tenant's GST rate master (GST-09): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class TaxRateStore {

    /** {@code inUse} = how many HSN mappings point at the rate (any period). */
    public record Row(UUID id, BigDecimal rate, BigDecimal cess, LocalDate validFrom, LocalDate validTo, long inUse,
            Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    /** A suggested rate from tax_rate_preset (the same for every tenant). */
    public record Preset(String code, String label, String note, BigDecimal rate, BigDecimal cess, LocalDate validFrom,
            String sourceUrl) {
    }

    private static final String SELECT = """
            select t.id, t.rate, t.cess, t.valid_from, t.valid_to, t.updated_at, t.version,
                   (select count(*) from hsn_tax h where h.tenant_id = t.tenant_id and h.tax_rate_id = t.id) as in_use
              from tax_rate t
             where t.tenant_id = :tenantId""";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            rs.getBigDecimal("rate"), rs.getBigDecimal("cess"), rs.getDate("valid_from").toLocalDate(),
            rs.getDate("valid_to") == null ? null : rs.getDate("valid_to").toLocalDate(), rs.getLong("in_use"),
            rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    TaxRateStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Preset> presets() {
        return jdbc.query("select code, label, note, rate, cess, valid_from, source_url from tax_rate_preset order by sort_order, code",
                (rs, n) -> new Preset(rs.getString("code"), rs.getString("label"), rs.getString("note"), rs.getBigDecimal("rate"),
                        rs.getBigDecimal("cess"), rs.getDate("valid_from").toLocalDate(), rs.getString("source_url")));
    }

    /** Newest first. {@code active} null = all; true = valid on {@code today}; false = ended or not started yet. */
    public Page page(UUID tenantId, Boolean active, LocalDate today, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("today", Date.valueOf(today))
                .addValue("offset", offset).addValue("limit", limit);
        String running = "(t.valid_from <= :today and (t.valid_to is null or t.valid_to >= :today))";
        String where = active == null ? "" : (active ? " and " + running : " and not " + running);
        Long total = jdbc.queryForObject("select count(*) from tax_rate t where t.tenant_id = :tenantId" + where, p,
                Long.class);
        List<Row> rows = jdbc.query(SELECT + where
                + " order by t.valid_from desc, t.rate, t.cess, t.id offset :offset limit :limit", p, ROW);
        return new Page(rows, total == null ? 0 : total);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and t.id = :id" + (forUpdate ? " for update of t" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    /** A row with this rate, cess and start date already exists. */
    public boolean startTaken(UUID tenantId, BigDecimal rate, BigDecimal cess, LocalDate from) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from tax_rate where tenant_id = :tenantId and rate = :rate and cess = :cess
                                  and valid_from = :from)""", scope(tenantId, rate, cess).addValue("from", Date.valueOf(from)),
                Boolean.class));
    }

    /** Another row with the same rate and cess shares a day with {@code from}..{@code to} (null = open-ended). */
    public boolean overlaps(UUID tenantId, BigDecimal rate, BigDecimal cess, LocalDate from, LocalDate to,
            UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from tax_rate where tenant_id = :tenantId and rate = :rate and cess = :cess
                                  and id <> :id
                                  and valid_from <= coalesce(cast(:to as date), 'infinity'::date)
                                  and coalesce(valid_to, 'infinity'::date) >= :from)""",
                scope(tenantId, rate, cess).addValue("from", Date.valueOf(from))
                        .addValue("to", to == null ? null : Date.valueOf(to))
                        .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class));
    }

    /** The latest start date among the HSN mappings that use this rate, if any. */
    public Optional<LocalDate> latestMappingStart(UUID tenantId, UUID id) {
        Date d = jdbc.queryForObject("select max(valid_from) from hsn_tax where tenant_id = :tenantId and tax_rate_id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), Date.class);
        return Optional.ofNullable(d).map(Date::toLocalDate);
    }

    public UUID insert(UUID tenantId, BigDecimal rate, BigDecimal cess, LocalDate from, LocalDate to, UUID userId,
            Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into tax_rate (id, tenant_id, rate, cess, valid_from, valid_to, created_at, created_by,
                                      updated_at, updated_by)
                values (:id, :tenantId, :rate, :cess, :from, :to, :now, :userId, :now, :userId)""",
                scope(tenantId, rate, cess).addValue("id", id).addValue("from", Date.valueOf(from))
                        .addValue("to", to == null ? null : Date.valueOf(to)).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
        return id;
    }

    /** Only the end date ever changes on a saved rate. */
    public void updateValidTo(UUID tenantId, UUID id, LocalDate to, UUID userId, Instant now) {
        jdbc.update("""
                update tax_rate set valid_to = :to, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                        .addValue("to", to == null ? null : Date.valueOf(to)).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
    }

    private static MapSqlParameterSource scope(UUID tenantId, BigDecimal rate, BigDecimal cess) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("rate", rate).addValue("cess", cess);
    }
}
