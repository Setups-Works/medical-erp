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

/** The tenant's HSN to rate mapping (GST-09): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class HsnRateStore {

    public record Row(UUID id, String hsn, UUID taxRateId, BigDecimal rate, BigDecimal cess, LocalDate validFrom,
            LocalDate validTo, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    private static final String FROM = """
              from hsn_tax h
              join tax_rate t on t.id = h.tax_rate_id and t.tenant_id = h.tenant_id
             where h.tenant_id = :tenantId""";

    private static final String SELECT = """
            select h.id, h.hsn, h.tax_rate_id, t.rate, t.cess, h.valid_from, h.valid_to, h.updated_at, h.version
            """ + FROM;

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("hsn"),
            rs.getObject("tax_rate_id", UUID.class), rs.getBigDecimal("rate"), rs.getBigDecimal("cess"),
            rs.getDate("valid_from").toLocalDate(),
            rs.getDate("valid_to") == null ? null : rs.getDate("valid_to").toLocalDate(),
            rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    HsnRateStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * HSN order, newest period first. {@code digits} (digits only, already checked) matches anywhere in the HSN; codes
     * that start with it come first. {@code active} null = all; true = valid on {@code today}; false = otherwise.
     */
    public Page page(UUID tenantId, String digits, UUID taxRateId, Boolean active, LocalDate today, int offset,
            int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("taxRateId", taxRateId)
                .addValue("digits", digits).addValue("today", Date.valueOf(today)).addValue("offset", offset)
                .addValue("limit", limit);
        String running = "(h.valid_from <= :today and (h.valid_to is null or h.valid_to >= :today))";
        String where = (digits == null ? "" : " and strpos(h.hsn, :digits) > 0")
                + (taxRateId == null ? "" : " and h.tax_rate_id = :taxRateId")
                + (active == null ? "" : (active ? " and " + running : " and not " + running));
        Long total = jdbc.queryForObject("select count(*)" + FROM + where, p, Long.class);
        String prefixFirst = digits == null ? "" : "(strpos(h.hsn, :digits) = 1) desc, ";
        List<Row> rows = jdbc.query(SELECT + where + " order by " + prefixFirst
                + "h.hsn, h.valid_from desc, h.id offset :offset limit :limit", p, ROW);
        return new Page(rows, total == null ? 0 : total);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and h.id = :id" + (forUpdate ? " for update of h" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    /** A mapping for this HSN starting on this day already exists. */
    public boolean startTaken(UUID tenantId, String hsn, LocalDate from) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from hsn_tax where tenant_id = :tenantId and hsn = :hsn and valid_from = :from)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("hsn", hsn).addValue("from", Date.valueOf(from)),
                Boolean.class));
    }

    /** Another mapping of the same HSN shares a day with {@code from}..{@code to} (null = open-ended). */
    public boolean overlaps(UUID tenantId, String hsn, LocalDate from, LocalDate to, UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from hsn_tax where tenant_id = :tenantId and hsn = :hsn and id <> :id
                                  and valid_from <= coalesce(cast(:to as date), 'infinity'::date)
                                  and coalesce(valid_to, 'infinity'::date) >= :from)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("hsn", hsn).addValue("from", Date.valueOf(from))
                        .addValue("to", to == null ? null : Date.valueOf(to))
                        .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class));
    }

    public UUID insert(UUID tenantId, String hsn, UUID taxRateId, LocalDate from, LocalDate to, UUID userId,
            Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into hsn_tax (id, tenant_id, hsn, tax_rate_id, valid_from, valid_to, created_at, created_by,
                                     updated_at, updated_by)
                values (:id, :tenantId, :hsn, :taxRateId, :from, :to, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("hsn", hsn)
                        .addValue("taxRateId", taxRateId).addValue("from", Date.valueOf(from))
                        .addValue("to", to == null ? null : Date.valueOf(to)).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
        return id;
    }

    /** Only the end date ever changes on a saved mapping. */
    public void updateValidTo(UUID tenantId, UUID id, LocalDate to, UUID userId, Instant now) {
        jdbc.update("""
                update hsn_tax set valid_to = :to, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                        .addValue("to", to == null ? null : Date.valueOf(to)).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
    }

    /** Every mapping row (any period) of these HSN codes, with its rate and cess (GST-11 invoice checks). */
    public List<Row> forHsns(UUID tenantId, List<String> hsns) {
        if (hsns.isEmpty()) {
            return List.of();
        }
        return jdbc.query(SELECT + " and h.hsn = any (string_to_array(:hsns, ','))",
                new MapSqlParameterSource("tenantId", tenantId).addValue("hsns", String.join(",", hsns)), ROW);
    }
}
