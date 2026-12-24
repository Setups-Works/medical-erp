package com.setupsworks.marunthagam.modules.taxation.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * GST rate changes (GST-15): the HSN rows a change touches, the impact figures, and the saved change with its lines.
 * Plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. The impact figures read the catalog
 * (item.hsn_code), inventory (batch, stock_balance) and purchase (purchase_order) tables read-only, the way the stock
 * pages read item names: a report, no writes outside taxation.
 */
@Repository
public class RateChangeStore {

    /** The HSN row in force on a day (its rate joined). */
    public record Current(UUID id, String hsn, BigDecimal rate, BigDecimal cess, LocalDate validFrom, LocalDate validTo) {
    }

    /** Impact of one HSN: medicines whose HSN begins with these digits, their stock and open purchase orders. */
    public record Impact(String hsn, long medicineCount, long batchCount, BigDecimal stockQty, BigDecimal stockValue,
            long openOrderCount) {
    }

    public record ChangeRow(UUID id, LocalDate effectiveFrom, UUID taxRateId, BigDecimal rate, BigDecimal cess,
            int hsnCount, String notes, Instant createdAt, String createdByName) {
    }

    public record LineRow(String hsn, BigDecimal oldRate, BigDecimal oldCess, long medicineCount, long batchCount,
            BigDecimal stockQty, BigDecimal stockValue, long openOrderCount) {
    }

    public record NewLine(String hsn, UUID oldHsnTaxId, BigDecimal oldRate, BigDecimal oldCess, UUID newHsnTaxId,
            Impact impact) {
    }

    public record Page(List<ChangeRow> rows, long total) {
    }

    private static final String MEDICINES = "m.tenant_id = :tenantId and m.is_active and m.hsn_code like h.hsn || '%'";

    private static final String IMPACT = """
            with h as (select distinct unnest(string_to_array(:hsns, ',')) as hsn)
            select h.hsn,
                   (select count(*) from item m where %1$s) as medicine_count,
                   s.batch_count, s.stock_qty, s.stock_value,
                   (select count(distinct o.id)
                      from purchase_order o
                      join purchase_order_line l on l.order_id = o.id and l.tenant_id = o.tenant_id
                      join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
                     where o.tenant_id = :tenantId and o.status in ('DRAFT', 'ISSUED') and %1$s) as open_order_count
              from h
              cross join lateral (
                    select count(*) as batch_count, coalesce(sum(sb.qty), 0) as stock_qty,
                           coalesce(sum(round(sb.qty * coalesce(b.landed_cost, b.purchase_rate, 0), 4)), 0) as stock_value
                      from stock_balance sb
                      join batch b on b.id = sb.batch_id and b.tenant_id = sb.tenant_id
                      join item m on m.id = b.item_id and m.tenant_id = b.tenant_id
                     where sb.tenant_id = :tenantId and sb.qty > 0 and %1$s) s
            """.formatted(MEDICINES);

    /** Totals over all the HSNs at once, so a medicine matched by two of them (3004 and 30049099) counts once. */
    private static final String ANY = "m.tenant_id = :tenantId and m.is_active "
            + "and exists (select 1 from unnest(string_to_array(:hsns, ',')) as h(hsn) where m.hsn_code like h.hsn || '%')";

    private static final String TOTALS = """
            select (select count(*) from item m where %1$s) as medicine_count,
                   s.batch_count, s.stock_qty, s.stock_value,
                   (select count(distinct o.id)
                      from purchase_order o
                      join purchase_order_line l on l.order_id = o.id and l.tenant_id = o.tenant_id
                      join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
                     where o.tenant_id = :tenantId and o.status in ('DRAFT', 'ISSUED') and %1$s) as open_order_count
              from (select count(*) as batch_count, coalesce(sum(sb.qty), 0) as stock_qty,
                           coalesce(sum(round(sb.qty * coalesce(b.landed_cost, b.purchase_rate, 0), 4)), 0) as stock_value
                      from stock_balance sb
                      join batch b on b.id = sb.batch_id and b.tenant_id = sb.tenant_id
                      join item m on m.id = b.item_id and m.tenant_id = b.tenant_id
                     where sb.tenant_id = :tenantId and sb.qty > 0 and %1$s) s
            """.formatted(ANY);

    private static final RowMapper<ChangeRow> CHANGE = (rs, n) -> new ChangeRow(rs.getObject("id", UUID.class),
            rs.getDate("effective_from").toLocalDate(), rs.getObject("tax_rate_id", UUID.class),
            rs.getBigDecimal("rate"), rs.getBigDecimal("cess"), rs.getInt("hsn_count"), rs.getString("notes"),
            rs.getTimestamp("created_at").toInstant(), rs.getString("created_by_name"));

    private static final String CHANGE_SELECT = """
            select c.id, c.effective_from, c.tax_rate_id, c.rate, c.cess, c.hsn_count, c.notes, c.created_at,
                   u.full_name as created_by_name
              from hsn_rate_change c
              left join app_user u on u.id = c.created_by and u.tenant_id = c.tenant_id
             where c.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    RateChangeStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Serialises changes of one HSN (for this tenant) until the transaction ends. */
    public void lock(UUID tenantId, String hsn) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(:key, 0)) is null",
                new MapSqlParameterSource("key", "hsn_tax:" + tenantId + ":" + hsn), Boolean.class);
    }

    /** The row of this HSN in force on {@code day}, if any; locked when {@code forUpdate}. */
    public Optional<Current> current(UUID tenantId, String hsn, LocalDate day, boolean forUpdate) {
        return jdbc.query("""
                select h.id, h.hsn, t.rate, t.cess, h.valid_from, h.valid_to
                  from hsn_tax h
                  join tax_rate t on t.id = h.tax_rate_id and t.tenant_id = h.tenant_id
                 where h.tenant_id = :tenantId and h.hsn = :hsn and h.valid_from <= :day
                   and (h.valid_to is null or h.valid_to >= :day)""" + (forUpdate ? " for update of h" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("hsn", hsn).addValue("day", Date.valueOf(day)),
                (rs, n) -> new Current(rs.getObject("id", UUID.class), rs.getString("hsn"), rs.getBigDecimal("rate"),
                        rs.getBigDecimal("cess"), rs.getDate("valid_from").toLocalDate(),
                        rs.getDate("valid_to") == null ? null : rs.getDate("valid_to").toLocalDate()))
                .stream().findFirst();
    }

    /** One of this HSN's rows starts on or after {@code day}. */
    public boolean startsOnOrAfter(UUID tenantId, String hsn, LocalDate day) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from hsn_tax where tenant_id = :tenantId and hsn = :hsn and valid_from >= :day)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("hsn", hsn).addValue("day", Date.valueOf(day)),
                Boolean.class));
    }

    public Map<String, Impact> impact(UUID tenantId, List<String> hsns) {
        return jdbc.query(IMPACT, params(tenantId, hsns), (rs, n) -> new Impact(rs.getString("hsn"),
                rs.getLong("medicine_count"), rs.getLong("batch_count"), rs.getBigDecimal("stock_qty"),
                rs.getBigDecimal("stock_value"), rs.getLong("open_order_count")))
                .stream().collect(Collectors.toMap(Impact::hsn, Function.identity()));
    }

    public Impact totals(UUID tenantId, List<String> hsns) {
        return jdbc.queryForObject(TOTALS, params(tenantId, hsns), (rs, n) -> new Impact(null,
                rs.getLong("medicine_count"), rs.getLong("batch_count"), rs.getBigDecimal("stock_qty"),
                rs.getBigDecimal("stock_value"), rs.getLong("open_order_count")));
    }

    public UUID insertChange(UUID tenantId, LocalDate effectiveFrom, UUID taxRateId, BigDecimal rate, BigDecimal cess,
            int hsnCount, String notes, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into hsn_rate_change (id, tenant_id, effective_from, tax_rate_id, rate, cess, hsn_count, notes,
                                             created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :from, :taxRateId, :rate, :cess, :count, :notes, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId)
                        .addValue("from", Date.valueOf(effectiveFrom)).addValue("taxRateId", taxRateId)
                        .addValue("rate", rate).addValue("cess", cess).addValue("count", hsnCount)
                        .addValue("notes", notes).addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    public void insertLine(UUID tenantId, UUID changeId, NewLine l, UUID userId, Instant now) {
        Impact i = l.impact();
        jdbc.update("""
                insert into hsn_rate_change_line (id, tenant_id, change_id, hsn, old_hsn_tax_id, old_rate, old_cess,
                        new_hsn_tax_id, medicine_count, batch_count, stock_qty, stock_value, open_order_count,
                        created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :changeId, :hsn, :oldId, :oldRate, :oldCess, :newId, :medicines, :batches,
                        :qty, :value, :orders, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId).addValue("changeId", changeId)
                        .addValue("hsn", l.hsn()).addValue("oldId", l.oldHsnTaxId()).addValue("oldRate", l.oldRate())
                        .addValue("oldCess", l.oldCess()).addValue("newId", l.newHsnTaxId())
                        .addValue("medicines", i.medicineCount()).addValue("batches", i.batchCount())
                        .addValue("qty", i.stockQty()).addValue("value", i.stockValue())
                        .addValue("orders", i.openOrderCount()).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
    }

    /** Newest change date first. {@code hsn} (digits, already checked) finds changes that touched an HSN with it. */
    public Page page(UUID tenantId, String hsn, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("hsn", hsn)
                .addValue("offset", offset).addValue("limit", limit);
        // The leading space is explicit: a text block drops it.
        String where = hsn == null ? "" : " " + """
                and exists (select 1 from hsn_rate_change_line l
                              where l.tenant_id = c.tenant_id and l.change_id = c.id and strpos(l.hsn, :hsn) > 0)""";
        Long total = jdbc.queryForObject("select count(*) from hsn_rate_change c where c.tenant_id = :tenantId" + where,
                p, Long.class);
        List<ChangeRow> rows = jdbc.query(CHANGE_SELECT + where
                + " order by c.effective_from desc, c.id desc offset :offset limit :limit", p, CHANGE);
        return new Page(rows, total == null ? 0 : total);
    }

    public Optional<ChangeRow> find(UUID tenantId, UUID id) {
        return jdbc.query(CHANGE_SELECT + " and c.id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), CHANGE).stream().findFirst();
    }

    public List<LineRow> lines(UUID tenantId, UUID changeId) {
        return jdbc.query("""
                select hsn, old_rate, old_cess, medicine_count, batch_count, stock_qty, stock_value, open_order_count
                  from hsn_rate_change_line
                 where tenant_id = :tenantId and change_id = :changeId
                 order by hsn""", new MapSqlParameterSource("tenantId", tenantId).addValue("changeId", changeId),
                (rs, n) -> new LineRow(rs.getString("hsn"), rs.getBigDecimal("old_rate"), rs.getBigDecimal("old_cess"),
                        rs.getLong("medicine_count"), rs.getLong("batch_count"), rs.getBigDecimal("stock_qty"),
                        rs.getBigDecimal("stock_value"), rs.getLong("open_order_count")));
    }

    private static MapSqlParameterSource params(UUID tenantId, List<String> hsns) {
        // HSNs are digits only (checked before), so a comma list is safe; an array would be expanded as an IN list.
        return new MapSqlParameterSource("tenantId", tenantId).addValue("hsns", String.join(",", hsns));
    }
}
