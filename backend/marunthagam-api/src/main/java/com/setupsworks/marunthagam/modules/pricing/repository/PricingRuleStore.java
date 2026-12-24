package com.setupsworks.marunthagam.modules.pricing.repository;

import java.math.BigDecimal;
import java.sql.Date;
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

/** Margin price rules (PRC-03) and company-wise discounts (PRC-11). Every statement names the tenant. */
@Repository
public class PricingRuleStore {

    public record Rule(UUID id, UUID priceListId, String priceListName, String scopeType, UUID scopeId, String scopeName, String kind, BigDecimal pct, boolean active, long version) {
    }

    public record Discount(UUID id, UUID manufacturerId, String manufacturerName, UUID priceListId, String priceListName, BigDecimal pct, LocalDate validFrom, LocalDate validTo, boolean active, long version) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PricingRuleStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("t", tenantId);
    }

    // ------------------------------------------------------------------ price rules

    private static final String RULE_SELECT = "select r.id, r.price_list_id, l.name as list_name, r.scope_type, r.scope_id, coalesce(i.name, m.name) as scope_name, r.kind, r.pct, r.is_active, r.version "
            + "from price_rule r join price_list l on l.id = r.price_list_id and l.tenant_id = r.tenant_id left join item i on r.scope_type = 'ITEM' and i.id = r.scope_id and i.tenant_id = r.tenant_id "
            + "left join manufacturer m on r.scope_type = 'MANUFACTURER' and m.id = r.scope_id and m.tenant_id = r.tenant_id ";

    private static Rule rule(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Rule(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getString(7), rs.getBigDecimal(8), rs.getBoolean(9), rs.getLong(10));
    }

    public long countRules(UUID tenantId, UUID listId, Boolean active) {
        Long n = jdbc.queryForObject("select count(*) from price_rule r where r.tenant_id = :t" + (listId == null ? "" : " and r.price_list_id = :l") + (active == null ? "" : " and r.is_active = :a"),
                t(tenantId).addValue("l", listId, Types.OTHER).addValue("a", active, Types.BOOLEAN), Long.class);
        return n == null ? 0 : n;
    }

    public List<Rule> rules(UUID tenantId, UUID listId, Boolean active, int offset, int limit) {
        return jdbc.query(RULE_SELECT + "where r.tenant_id = :t" + (listId == null ? "" : " and r.price_list_id = :l") + (active == null ? "" : " and r.is_active = :a")
                + " order by l.name, r.scope_type, scope_name, r.id offset :o limit :n", t(tenantId).addValue("l", listId, Types.OTHER).addValue("a", active, Types.BOOLEAN).addValue("o", offset).addValue("n", limit), (rs, n) -> rule(rs));
    }

    public Optional<Rule> findRule(UUID tenantId, UUID id) {
        return jdbc.query(RULE_SELECT + "where r.tenant_id = :t and r.id = :id", t(tenantId).addValue("id", id), (rs, n) -> rule(rs)).stream().findFirst();
    }

    public List<Rule> activeRules(UUID tenantId, UUID listId) {
        return jdbc.query(RULE_SELECT + "where r.tenant_id = :t and r.price_list_id = :l and r.is_active", t(tenantId).addValue("l", listId), (rs, n) -> rule(rs));
    }

    public boolean listExists(UUID tenantId, UUID listId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from price_list where tenant_id = :t and id = :l)", t(tenantId).addValue("l", listId), Boolean.class));
    }

    public void insertRule(UUID tenantId, UUID id, UUID listId, String scopeType, UUID scopeId, String kind, BigDecimal pct, UUID by, Instant now) {
        jdbc.update("insert into price_rule (id, tenant_id, price_list_id, scope_type, scope_id, kind, pct, created_at, created_by, updated_at, updated_by) values (:id, :t, :l, :st, :sid, :k, :p, :now, :by, :now, :by)",
                t(tenantId).addValue("id", id).addValue("l", listId).addValue("st", scopeType).addValue("sid", scopeId, Types.OTHER).addValue("k", kind).addValue("p", pct).addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER));
    }

    public boolean updateRule(UUID tenantId, UUID id, String kind, BigDecimal pct, boolean active, long version, UUID by, Instant now) {
        return jdbc.update("update price_rule set kind = :k, pct = :p, is_active = :a, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id and version = :v",
                t(tenantId).addValue("id", id).addValue("k", kind).addValue("p", pct).addValue("a", active).addValue("v", version).addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER)) == 1;
    }

    // ------------------------------------------------------------------ company-wise discounts

    private static final String DISC_SELECT = "select d.id, d.manufacturer_id, m.name, d.price_list_id, l.name, d.discount_pct, d.valid_from, d.valid_to, d.is_active, d.version "
            + "from company_discount_rule d join manufacturer m on m.id = d.manufacturer_id and m.tenant_id = d.tenant_id left join price_list l on l.id = d.price_list_id and l.tenant_id = d.tenant_id ";

    private static Discount discount(java.sql.ResultSet rs) throws java.sql.SQLException {
        Date to = rs.getDate(8);
        return new Discount(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getBigDecimal(6), rs.getDate(7).toLocalDate(), to == null ? null : to.toLocalDate(),
                rs.getBoolean(9), rs.getLong(10));
    }

    public long countDiscounts(UUID tenantId, Boolean active) {
        Long n = jdbc.queryForObject("select count(*) from company_discount_rule d where d.tenant_id = :t" + (active == null ? "" : " and d.is_active = :a"), t(tenantId).addValue("a", active, Types.BOOLEAN), Long.class);
        return n == null ? 0 : n;
    }

    public List<Discount> discounts(UUID tenantId, Boolean active, int offset, int limit) {
        return jdbc.query(DISC_SELECT + "where d.tenant_id = :t" + (active == null ? "" : " and d.is_active = :a") + " order by m.name, l.name nulls first, d.valid_from desc, d.id offset :o limit :n",
                t(tenantId).addValue("a", active, Types.BOOLEAN).addValue("o", offset).addValue("n", limit), (rs, n) -> discount(rs));
    }

    public Optional<Discount> findDiscount(UUID tenantId, UUID id) {
        return jdbc.query(DISC_SELECT + "where d.tenant_id = :t and d.id = :id", t(tenantId).addValue("id", id), (rs, n) -> discount(rs)).stream().findFirst();
    }

    /** Active rules of the manufacturer for the list (null = the general ones) that overlap the period, other than {@code exceptId}. */
    public boolean overlaps(UUID tenantId, UUID manufacturerId, UUID listId, LocalDate from, LocalDate to, UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from company_discount_rule d where d.tenant_id = :t and d.manufacturer_id = :m and d.is_active and d.price_list_id is not distinct from :l "
                + "and (cast(:ex as uuid) is null or d.id <> :ex) and d.valid_from <= coalesce(cast(:to as date), date '9999-12-31') and coalesce(d.valid_to, date '9999-12-31') >= :from)",
                t(tenantId).addValue("m", manufacturerId).addValue("l", listId, Types.OTHER).addValue("from", Date.valueOf(from)).addValue("to", to == null ? null : Date.valueOf(to), Types.DATE).addValue("ex", exceptId, Types.OTHER), Boolean.class));
    }

    public void insertDiscount(UUID tenantId, UUID id, UUID manufacturerId, UUID listId, BigDecimal pct, LocalDate from, LocalDate to, UUID by, Instant now) {
        jdbc.update("insert into company_discount_rule (id, tenant_id, manufacturer_id, price_list_id, discount_pct, valid_from, valid_to, created_at, created_by, updated_at, updated_by) values (:id, :t, :m, :l, :p, :from, :to, :now, :by, :now, :by)",
                t(tenantId).addValue("id", id).addValue("m", manufacturerId).addValue("l", listId, Types.OTHER).addValue("p", pct).addValue("from", Date.valueOf(from)).addValue("to", to == null ? null : Date.valueOf(to), Types.DATE)
                        .addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER));
    }

    public boolean updateDiscount(UUID tenantId, UUID id, BigDecimal pct, LocalDate from, LocalDate to, boolean active, long version, UUID by, Instant now) {
        return jdbc.update("update company_discount_rule set discount_pct = :p, valid_from = :from, valid_to = :to, is_active = :a, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id and version = :v",
                t(tenantId).addValue("id", id).addValue("p", pct).addValue("from", Date.valueOf(from)).addValue("to", to == null ? null : Date.valueOf(to), Types.DATE).addValue("a", active).addValue("v", version)
                        .addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER)) == 1;
    }

    /** The discount that applies on {@code on}: the rule for the list first, else the general one. */
    public Optional<BigDecimal> lookupDiscount(UUID tenantId, UUID manufacturerId, UUID listId, LocalDate on) {
        return jdbc.queryForList("select d.discount_pct from company_discount_rule d where d.tenant_id = :t and d.manufacturer_id = :m and d.is_active and d.valid_from <= :on and (d.valid_to is null or d.valid_to >= :on) "
                + "and (d.price_list_id is null or d.price_list_id = :l) order by (d.price_list_id is null), d.valid_from desc limit 1", t(tenantId).addValue("m", manufacturerId).addValue("l", listId, Types.OTHER).addValue("on", Date.valueOf(on)), BigDecimal.class)
                .stream().findFirst();
    }
}
