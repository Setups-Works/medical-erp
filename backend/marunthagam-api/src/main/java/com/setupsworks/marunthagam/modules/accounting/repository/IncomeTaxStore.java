package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Instalment;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Rule;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Income-tax overview (ACX-10): the rule tables, the estimate and the payments per PAN and tax year, and the books' figures. Plain JDBC under RLS; every statement names the tenant. */
@Repository
public class IncomeTaxStore {

    public record Taxpayer(String pan, String names) {
    }

    public record Plan(UUID id, String pan, int taxYear, String scheme, BigDecimal estimatedTax, BigDecimal taxDeducted, long version) {
    }

    public record PaymentRow(UUID id, String pan, int taxYear, LocalDate paidOn, BigDecimal amount, String challanNo) {
    }

    /** {@code turnover}: the Sales Accounts group and the groups under it; {@code result}: all income less all expenses, before the change in stock. */
    public record Books(BigDecimal turnover, BigDecimal result) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    IncomeTaxStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    // ------------------------------------------------------------------ reference data

    /** The rule of the tax years that start on or after its date, the latest not after {@code day}. */
    public Optional<Rule> rule(LocalDate day) {
        return jdbc.query("select effective_from, year_start_month, minimum_tax, law from advance_tax_rule where effective_from <= :day order by effective_from desc limit 1", new MapSqlParameterSource("day", Date.valueOf(day)),
                (rs, n) -> new Rule(rs.getDate(1).toLocalDate(), rs.getInt(2), rs.getBigDecimal(3), rs.getString(4))).stream().findFirst();
    }

    /** The first tax year Marunthagam has a rule for. */
    public LocalDate firstRule() {
        return jdbc.getJdbcTemplate().queryForObject("select min(effective_from) from advance_tax_rule", Date.class).toLocalDate();
    }

    public List<Instalment> instalments(LocalDate effectiveFrom, String scheme) {
        return jdbc.query("select seq, due_month, due_day, cumulative_percent from advance_tax_instalment where effective_from = :from and scheme = :scheme order by seq", new MapSqlParameterSource("from", Date.valueOf(effectiveFrom)).addValue("scheme", scheme),
                (rs, n) -> new Instalment(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getBigDecimal(4)));
    }

    // ------------------------------------------------------------------ the business

    /** One row per PAN: several firms of one owner may share it. */
    public List<Taxpayer> taxpayers(UUID tenantId) {
        return jdbc.query("select pan, string_agg(coalesce(trade_name, legal_name), ', ' order by created_at) from company where tenant_id = :tenantId group by pan order by bool_or(is_primary) desc, min(created_at)", t(tenantId),
                (rs, n) -> new Taxpayer(rs.getString(1), rs.getString(2)));
    }

    public Books books(UUID tenantId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("""
                with recursive sales as (
                    select id from ledger_group where tenant_id = :tenantId and system_code = 'SALES_ACCOUNTS'
                    union
                    select g.id from ledger_group g join sales s on g.parent_id = s.id where g.tenant_id = :tenantId)
                select coalesce(sum(x.credit) filter (where x.in_sales), 0), coalesce(sum(x.credit) filter (where x.nature in ('INCOME', 'EXPENSE')), 0)
                  from (select case e.side when 'CR' then e.amount else -e.amount end as credit, a.group_id in (select id from sales) as in_sales, coalesce(g.nature, a.kind) as nature
                          from voucher v
                          join voucher_entry e on e.voucher_id = v.id and e.tenant_id = v.tenant_id
                          join ledger_account a on a.id = e.ledger_id and a.tenant_id = e.tenant_id
                          left join ledger_group g on g.id = a.group_id and g.tenant_id = a.tenant_id
                         where v.tenant_id = :tenantId and v.voucher_date between :from and :to) x""",
                t(tenantId).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)), (rs, n) -> new Books(rs.getBigDecimal(1), rs.getBigDecimal(2)));
    }

    // ------------------------------------------------------------------ estimate

    private static final String PLAN = "select id, pan, tax_year, scheme, estimated_tax, tax_deducted, version from advance_tax_plan where tenant_id = :tenantId and tax_year = :year ";

    private static Plan plan(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Plan(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getLong(7));
    }

    public Optional<Plan> plan(UUID tenantId, String pan, int year) {
        return jdbc.query(PLAN + "and pan = :pan", t(tenantId).addValue("year", year).addValue("pan", pan), IncomeTaxStore::plan).stream().findFirst();
    }

    public List<Plan> plans(UUID tenantId, int year) {
        return jdbc.query(PLAN + "order by pan", t(tenantId).addValue("year", year), IncomeTaxStore::plan);
    }

    private static MapSqlParameterSource values(UUID tenantId, Plan p, UUID userId, Instant now) {
        return t(tenantId).addValue("id", p.id()).addValue("pan", p.pan()).addValue("year", p.taxYear()).addValue("scheme", p.scheme()).addValue("est", p.estimatedTax()).addValue("tds", p.taxDeducted()).addValue("version", p.version())
                .addValue("u", userId).addValue("now", Timestamp.from(now));
    }

    /** False when someone else saved one first. */
    public boolean insertPlan(UUID tenantId, Plan p, UUID userId, Instant now) {
        return jdbc.update("""
                insert into advance_tax_plan (id, tenant_id, pan, tax_year, scheme, estimated_tax, tax_deducted, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :pan, :year, :scheme, :est, :tds, :now, :u, :now, :u) on conflict (tenant_id, pan, tax_year) do nothing""", values(tenantId, p, userId, now)) == 1;
    }

    /** False when the version seen is no longer the current one. */
    public boolean updatePlan(UUID tenantId, Plan p, UUID userId, Instant now) {
        return jdbc.update("update advance_tax_plan set scheme = :scheme, estimated_tax = :est, tax_deducted = :tds, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :tenantId and id = :id and version = :version",
                values(tenantId, p, userId, now)) == 1;
    }

    // ------------------------------------------------------------------ payments

    private static final String PAYMENT = "select id, pan, tax_year, paid_on, amount, challan_no from advance_tax_payment where tenant_id = :tenantId ";

    private static PaymentRow payment(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new PaymentRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getDate(4).toLocalDate(), rs.getBigDecimal(5), rs.getString(6));
    }

    public List<PaymentRow> payments(UUID tenantId, String pan, int year) {
        return jdbc.query(PAYMENT + "and pan = :pan and tax_year = :year order by paid_on, created_at", t(tenantId).addValue("pan", pan).addValue("year", year), IncomeTaxStore::payment);
    }

    public Optional<PaymentRow> payment(UUID tenantId, UUID id) {
        return jdbc.query(PAYMENT + "and id = :id", t(tenantId).addValue("id", id), IncomeTaxStore::payment).stream().findFirst();
    }

    /** False when the id is already used (by this business or, unseen, another). */
    public boolean insertPayment(UUID tenantId, PaymentRow p, UUID userId, Instant now) {
        return jdbc.update("""
                insert into advance_tax_payment (id, tenant_id, pan, tax_year, paid_on, amount, challan_no, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :pan, :year, :on, :amount, :challan, :now, :u, :now, :u) on conflict (id) do nothing""",
                t(tenantId).addValue("id", p.id()).addValue("pan", p.pan()).addValue("year", p.taxYear()).addValue("on", Date.valueOf(p.paidOn())).addValue("amount", p.amount()).addValue("challan", p.challanNo()).addValue("now", Timestamp.from(now)).addValue("u", userId)) == 1;
    }

    public void deletePayment(UUID tenantId, UUID id) {
        jdbc.update("delete from advance_tax_payment where tenant_id = :tenantId and id = :id", t(tenantId).addValue("id", id));
    }

    public static UUID newId() {
        return Uuids.v7();
    }
}
