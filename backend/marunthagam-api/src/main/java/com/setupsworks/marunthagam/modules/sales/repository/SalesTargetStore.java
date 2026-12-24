package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.IncentiveType;
import com.setupsworks.marunthagam.modules.sales.domain.SalesTargetRules.Slab;
import com.setupsworks.marunthagam.modules.sales.domain.TargetMeasure;
import com.setupsworks.marunthagam.modules.sales.domain.TargetScope;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Sales targets (WHS-22): plain JDBC under the caller's RLS tenant; every statement names the tenant as well. */
@Repository
public class SalesTargetStore {

    /** What a target is about; fixed once it is saved. */
    public record Subject(TargetScope scope, UUID salesmanId, String area, UUID manufacturerId, UUID itemId, UUID branchId,
            TargetMeasure measure) {
    }

    /** What can be changed later. */
    public record Terms(BigDecimal target, LocalDate from, LocalDate to, IncentiveType incentiveType, List<Slab> slabs, String notes) {
    }

    /** {@code subjectName}: the salesman, area, company or medicine the target is about. */
    public record Row(UUID id, Subject subject, String subjectName, String salesmanName, String branchName, Terms terms, long version) {
    }

    /** Null fields are not filtered on. The dates keep targets whose period touches them. */
    public record Filter(LocalDate from, LocalDate to, TargetScope scope, UUID salesmanId, String q) {
    }

    /** Net of returns. */
    public record Achieved(BigDecimal value, BigDecimal qty) {
    }

    private static final String NAME = "case t.scope when 'SALESMAN' then s.name when 'AREA' then t.area when 'COMPANY' then m.name else i.name end";

    private static final String FROM = """
              from sales_target t
              left join salesman s on s.id = t.salesman_id and s.tenant_id = t.tenant_id
              left join manufacturer m on m.id = t.manufacturer_id and m.tenant_id = t.tenant_id
              left join item i on i.id = t.item_id and i.tenant_id = t.tenant_id
              left join branch b on b.id = t.branch_id and b.tenant_id = t.tenant_id
             where t.tenant_id = :t""";

    private static final String SELECT = "select t.*, s.name as salesman_name, b.name as branch_name, " + NAME + " as subject_name\n" + FROM;

    private static final String FILTER = "\n" + """
             and t.period_from <= :to and t.period_to >= :from
             and (cast(:scope as text) is null or t.scope = :scope)
             and (cast(:salesmanId as uuid) is null or t.salesman_id = :salesmanId)
             and (cast(:pattern as text) is null or lower(s.name) like :pattern escape '\\' or lower(t.area) like :pattern escape '\\'
                  or lower(m.name) like :pattern escape '\\' or lower(i.name) like :pattern escape '\\')""";

    /** The first recorded address decides the area, as in party's PartyAreas (UUIDv7 ids are time-ordered). */
    private static final String IN_AREA = "lower(t.area) = (select lower(btrim(a.city)) from party_address a where a.tenant_id = t.tenant_id "
            + "and a.party_id = d.party_id order by a.id limit 1)";

    private static final String FOR_SALESMAN = "(t.salesman_id is null or exists (select 1 from customer_sales_setup c where c.tenant_id = t.tenant_id "
            + "and c.party_id = d.party_id and c.salesman_id = t.salesman_id))";

    private static final String SOLD = "d.tenant_id = t.tenant_id and d.status = 'POSTED' and d.sale_type = 'WHOLESALE' "
            + "and d.doc_date between t.period_from and t.period_to and (t.branch_id is null or d.branch_id = t.branch_id) and " + FOR_SALESMAN;

    /** A return follows the type of the invoice it returns; one without an invoice counts when the customer is a wholesale retailer. */
    private static final String RETURNED = "d.tenant_id = t.tenant_id and d.status = 'POSTED' and d.return_date between t.period_from and t.period_to "
            + "and (t.branch_id is null or d.branch_id = t.branch_id) and coalesce((select o.sale_type from sales_invoice o where o.id = d.sales_invoice_id "
            + "and o.tenant_id = d.tenant_id), (select case when p.party_type = 'RETAILER' then 'WHOLESALE' end from party p where p.id = d.party_id "
            + "and p.tenant_id = d.tenant_id)) = 'WHOLESALE' and " + FOR_SALESMAN;

    /** A medicine merged into the target's one keeps its old lines, so both count. */
    private static final String OF_ITEM = "exists (select 1 from item x where x.id = l.item_id and x.tenant_id = l.tenant_id and "
            + "((t.scope = 'COMPANY' and x.manufacturer_id = t.manufacturer_id) or (t.scope = 'PRODUCT' and (x.id = t.item_id or x.merged_into_id = t.item_id))))";

    private final NamedParameterJdbcTemplate jdbc;

    SalesTargetStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(UUID tenantId, Filter f) {
        Long n = jdbc.queryForObject("select count(*) " + FROM + FILTER, params(tenantId, f), Long.class);
        return n == null ? 0 : n;
    }

    /** Latest period first, then by name. */
    public List<Row> page(UUID tenantId, Filter f, long offset, int limit) {
        return rows(tenantId, SELECT + FILTER + " order by t.period_to desc, t.period_from desc, lower(" + NAME + "), t.id offset :offset limit :limit",
                params(tenantId, f).addValue("offset", offset).addValue("limit", limit));
    }

    /** Every target that has a salesman, for the leaderboard. */
    public List<Row> withSalesman(UUID tenantId, Filter f) {
        return rows(tenantId, SELECT + FILTER + " and t.salesman_id is not null order by lower(s.name), t.salesman_id, t.id", params(tenantId, f));
    }

    public Optional<Row> find(UUID tenantId, UUID id) {
        return rows(tenantId, SELECT + " and t.id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id)).stream().findFirst();
    }

    /**
     * What each target has sold so far: posted wholesale invoices less posted returns in its period. A salesman's or an area's
     * sales are the documents' totals before GST (as in the Salesman report); a company's or a medicine's are its lines.
     * Replacements given free are left out of the packs.
     */
    public Map<UUID, Achieved> achieved(UUID tenantId, Collection<UUID> ids) {
        Map<UUID, Achieved> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        String sql = """
                select t.id, coalesce(sum(x.value), 0) as value, coalesce(sum(x.qty), 0) as qty
                  from sales_target t
                  left join lateral (
                    select d.taxable_total as value, 0 as qty from sales_invoice d
                     where t.scope in ('SALESMAN', 'AREA') and %1$s and (t.scope = 'SALESMAN' or %3$s)
                    union all
                    select -d.taxable_total, 0 from sales_return d
                     where t.scope in ('SALESMAN', 'AREA') and %2$s and (t.scope = 'SALESMAN' or %3$s)
                    union all
                    select l.taxable, case when l.replacement then 0 else l.qty end from sales_invoice d
                      join sales_line l on l.invoice_id = d.id and l.tenant_id = d.tenant_id
                     where t.scope in ('COMPANY', 'PRODUCT') and %1$s and %4$s
                    union all
                    select -l.taxable, -l.qty from sales_return d
                      join sales_return_line l on l.return_id = d.id and l.tenant_id = d.tenant_id
                     where t.scope in ('COMPANY', 'PRODUCT') and %2$s and %4$s
                  ) x on true
                 where t.tenant_id = :t and t.id in (:ids) group by t.id""".formatted(SOLD, RETURNED, IN_AREA, OF_ITEM);
        jdbc.query(sql, new MapSqlParameterSource("t", tenantId).addValue("ids", ids), rs -> {
            out.put(rs.getObject("id", UUID.class), new Achieved(rs.getBigDecimal("value"), rs.getBigDecimal("qty")));
        });
        return out;
    }

    /** The areas customers are in, spelt as first recorded. */
    public List<String> areas(UUID tenantId) {
        return jdbc.queryForList("""
                select (array_agg(x.city order by x.id))[1] from (
                    select distinct on (a.party_id) a.party_id, a.id, btrim(a.city) as city from party_address a
                      join party p on p.id = a.party_id and p.tenant_id = a.tenant_id
                     where a.tenant_id = :t and p.party_type in ('CUSTOMER', 'RETAILER') order by a.party_id, a.id) x
                 group by lower(x.city) order by lower(x.city)""", new MapSqlParameterSource("t", tenantId), String.class);
    }

    public void insert(UUID tenantId, UUID id, Subject s, Terms v, UUID userId, Instant now) {
        jdbc.update("""
                insert into sales_target (id, tenant_id, scope, salesman_id, area, manufacturer_id, item_id, branch_id, measure, target,
                    period_from, period_to, incentive_type, notes, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :scope, :salesmanId, :area, :manufacturerId, :itemId, :branchId, :measure, :target,
                    :from, :to, :incentiveType, :notes, :now, :userId, :now, :userId)""",
                terms(tenantId, id, v, userId, now).addValue("scope", s.scope().name()).addValue("salesmanId", s.salesmanId(), Types.OTHER)
                        .addValue("area", s.area()).addValue("manufacturerId", s.manufacturerId(), Types.OTHER)
                        .addValue("itemId", s.itemId(), Types.OTHER).addValue("branchId", s.branchId(), Types.OTHER)
                        .addValue("measure", s.measure().name()));
        slabs(tenantId, id, s.salesmanId(), v.slabs());
    }

    /** False when the version moved on (someone else saved first). */
    public boolean update(UUID tenantId, UUID id, long version, UUID salesmanId, Terms v, UUID userId, Instant now) {
        if (jdbc.update("""
                update sales_target set target = :target, period_from = :from, period_to = :to, incentive_type = :incentiveType,
                       notes = :notes, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :t and id = :id and version = :version""", terms(tenantId, id, v, userId, now).addValue("version", version)) != 1) {
            return false;
        }
        jdbc.update("delete from sales_target_slab where tenant_id = :t and target_id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id));
        slabs(tenantId, id, salesmanId, v.slabs());
        return true;
    }

    public boolean delete(UUID tenantId, UUID id, long version) {
        return jdbc.update("delete from sales_target where tenant_id = :t and id = :id and version = :version",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("version", version)) == 1;
    }

    /** Medicine merge: targets follow the medicine that stays, unless it already has the same target. */
    public void repointItem(UUID tenantId, UUID keepId, UUID mergedId) {
        jdbc.update("""
                update sales_target t set item_id = :keep, version = t.version + 1
                 where t.tenant_id = :t and t.item_id = :merged and not exists (select 1 from sales_target o
                       where o.tenant_id = t.tenant_id and o.item_id = :keep and o.salesman_id is not distinct from t.salesman_id
                         and o.branch_id is not distinct from t.branch_id and o.measure = t.measure
                         and o.period_from = t.period_from and o.period_to = t.period_to)""",
                new MapSqlParameterSource("t", tenantId).addValue("keep", keepId).addValue("merged", mergedId));
    }

    private void slabs(UUID tenantId, UUID id, UUID salesmanId, List<Slab> slabs) {
        for (Slab s : slabs) {
            jdbc.update("insert into sales_target_slab (tenant_id, target_id, salesman_id, from_percent, reward) values (:t, :id, :salesmanId, :from, :reward)",
                    new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("salesmanId", salesmanId, Types.OTHER)
                            .addValue("from", s.fromPercent()).addValue("reward", s.reward()));
        }
    }

    private List<Row> rows(UUID tenantId, String sql, MapSqlParameterSource p) {
        List<Row> rows = jdbc.query(sql, p, SalesTargetStore::row);
        if (rows.isEmpty()) {
            return rows;
        }
        Map<UUID, List<Slab>> slabs = new HashMap<>();
        jdbc.query("select target_id, from_percent, reward from sales_target_slab where tenant_id = :t and target_id in (:ids) order by from_percent",
                new MapSqlParameterSource("t", tenantId).addValue("ids", rows.stream().map(Row::id).toList()),
                rs -> {
                    slabs.computeIfAbsent(rs.getObject("target_id", UUID.class), k -> new ArrayList<>())
                            .add(new Slab(rs.getBigDecimal("from_percent"), rs.getBigDecimal("reward")));
                });
        return rows.stream().map(r -> {
            Terms v = r.terms();
            return new Row(r.id(), r.subject(), r.subjectName(), r.salesmanName(), r.branchName(), new Terms(v.target(), v.from(), v.to(),
                    v.incentiveType(), slabs.getOrDefault(r.id(), List.of()), v.notes()), r.version());
        }).toList();
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        String incentive = rs.getString("incentive_type");
        return new Row(rs.getObject("id", UUID.class),
                new Subject(TargetScope.valueOf(rs.getString("scope")), rs.getObject("salesman_id", UUID.class), rs.getString("area"),
                        rs.getObject("manufacturer_id", UUID.class), rs.getObject("item_id", UUID.class), rs.getObject("branch_id", UUID.class),
                        TargetMeasure.valueOf(rs.getString("measure"))),
                rs.getString("subject_name"), rs.getString("salesman_name"), rs.getString("branch_name"),
                new Terms(rs.getBigDecimal("target"), rs.getObject("period_from", LocalDate.class), rs.getObject("period_to", LocalDate.class),
                        incentive == null ? null : IncentiveType.valueOf(incentive), List.of(), rs.getString("notes")),
                rs.getLong("version"));
    }

    private static MapSqlParameterSource terms(UUID tenantId, UUID id, Terms v, UUID userId, Instant now) {
        return new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("target", v.target()).addValue("from", v.from())
                .addValue("to", v.to()).addValue("incentiveType", v.incentiveType() == null ? null : v.incentiveType().name(), Types.VARCHAR)
                .addValue("notes", v.notes()).addValue("now", Timestamp.from(now)).addValue("userId", userId, Types.OTHER);
    }

    private static MapSqlParameterSource params(UUID tenantId, Filter f) {
        return new MapSqlParameterSource("t", tenantId).addValue("from", f.from()).addValue("to", f.to())
                .addValue("scope", f.scope() == null ? null : f.scope().name(), Types.VARCHAR).addValue("salesmanId", f.salesmanId(), Types.OTHER)
                .addValue("pattern", f.q() == null ? null : "%" + f.q().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                        .replace("_", "\\_") + "%", Types.VARCHAR);
    }
}
