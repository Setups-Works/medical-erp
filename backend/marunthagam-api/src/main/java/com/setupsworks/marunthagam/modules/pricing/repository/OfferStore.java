package com.setupsworks.marunthagam.modules.pricing.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Benefit;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Kind;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Offer;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Target;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** SQL for {@code offer}, {@code offer_target} and {@code offer_use} (CRM-05, PRC-15). Every method filters by tenant (plus RLS). */
@Repository
public class OfferStore {

    public record Saved(Offer offer, long version) {
    }


    public record Uses(long bills, BigDecimal discount) {
    }

    /** What a medicine belongs to. */
    public record Belongs(Set<UUID> groups, UUID manufacturerId) {
    }

    public record UsageRow(UUID offerId, String name, String couponCode, long bills, long customers, BigDecimal discount, BigDecimal billTotal, LocalDate lastUsed) {
    }

    public record Category(UUID id, String name) {
    }

    /** {@code state}: OFF, UPCOMING, CURRENT, ENDED or null for all. */
    public record Filter(String q, String state, Boolean coupon, boolean flash, java.time.LocalDateTime now) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    OfferStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("t", tenantId);
    }

    // ------------------------------------------------------------------ reads

    private static final String WHERE = """
             where o.tenant_id = :t and (o.kind = 'FLASH') = :flash
               and (cast(:q as text) is null or o.name ilike :q or o.coupon_code ilike :q)
               and (cast(:coupon as boolean) is null or (o.coupon_code is not null) = :coupon)
               and (cast(:state as text) is null or :state = case when not o.is_active then 'OFF'
                    when o.valid_from > :today or o.kind = 'FLASH' and o.valid_from + o.from_time > :now then 'UPCOMING'
                    when o.valid_to < :today or o.kind = 'FLASH' and o.valid_to + o.to_time <= :now then 'ENDED' else 'CURRENT' end)""";

    private static MapSqlParameterSource filter(UUID tenantId, Filter f) {
        String like = f.q() == null || f.q().isBlank() ? null : "%" + f.q().strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return t(tenantId).addValue("q", like, Types.VARCHAR).addValue("coupon", f.coupon(), Types.BOOLEAN).addValue("state", f.state(), Types.VARCHAR)
                .addValue("today", Date.valueOf(f.now().toLocalDate())).addValue("now", Timestamp.valueOf(f.now())).addValue("flash", f.flash());
    }

    public long count(UUID tenantId, Filter f) {
        Long n = jdbc.queryForObject("select count(*) from offer o " + WHERE, filter(tenantId, f), Long.class);
        return n == null ? 0 : n;
    }

    public List<Saved> page(UUID tenantId, Filter f, long offset, int limit) {
        return withTargets(tenantId, "select o.* from offer o " + WHERE + " order by o.is_active desc, o.priority, lower(o.name), o.id offset :o limit :n",
                filter(tenantId, f).addValue("o", offset).addValue("n", limit));
    }

    public Optional<Saved> find(UUID tenantId, UUID id) {
        return withTargets(tenantId, "select o.* from offer o where o.tenant_id = :t and o.id = :id", t(tenantId).addValue("id", id)).stream().findFirst();
    }

    /** The active offers whose dates include {@code day}, for this branch or for every branch. */
    public List<Offer> running(UUID tenantId, UUID branchId, LocalDate day) {
        return withTargets(tenantId, "select o.* from offer o where o.tenant_id = :t and o.is_active and o.valid_from <= :day and (o.valid_to is null or o.valid_to >= :day) "
                + "and (o.branch_id is null or o.branch_id = :b)", t(tenantId).addValue("day", Date.valueOf(day)).addValue("b", branchId)).stream().map(Saved::offer).toList();
    }

    /** The offer a code belongs to: the active one first, else the one changed last. */
    public Optional<Offer> byCode(UUID tenantId, String code) {
        return withTargets(tenantId, "select o.* from offer o where o.tenant_id = :t and o.coupon_code = :c order by o.is_active desc, o.updated_at desc limit 1",
                t(tenantId).addValue("c", code)).stream().map(Saved::offer).findFirst();
    }

    private List<Saved> withTargets(UUID tenantId, String sql, MapSqlParameterSource args) {
        List<Saved> found = jdbc.query(sql, args, (rs, n) -> new Saved(offer(rs, List.of()), rs.getLong("version")));
        if (found.isEmpty()) {
            return found;
        }
        Map<UUID, List<Target>> targets = new HashMap<>();
        jdbc.query("select * from offer_target where tenant_id = :t and offer_id in (:ids) order by id", t(tenantId).addValue("ids", found.stream().map(s -> s.offer().id()).toList()),
                rs -> {
                    targets.computeIfAbsent(rs.getObject("offer_id", UUID.class), k -> new java.util.ArrayList<>()).add(new Target(rs.getObject("item_id", UUID.class),
                            rs.getObject("category_id", UUID.class), rs.getObject("manufacturer_id", UUID.class), integer(rs, "qty"), rs.getBoolean("is_reward"), rs.getBigDecimal("price")));
                });
        return found.stream().map(s -> new Saved(with(s.offer(), targets.getOrDefault(s.offer().id(), List.of())), s.version())).toList();
    }

    private static Offer offer(ResultSet rs, List<Target> targets) throws SQLException {
        Date to = rs.getDate("valid_to");
        return new Offer(rs.getObject("id", UUID.class), rs.getString("name"), Kind.valueOf(rs.getString("kind")), rs.getObject("branch_id", UUID.class), rs.getInt("priority"),
                rs.getBoolean("combinable"), Benefit.valueOf(rs.getString("benefit")), rs.getBigDecimal("benefit_value"), rs.getBigDecimal("max_discount"), rs.getBigDecimal("min_bill"),
                integer(rs, "min_qty"), integer(rs, "buy_qty"), integer(rs, "get_qty"), integer(rs, "near_expiry_days"), rs.getDate("valid_from").toLocalDate(),
                to == null ? null : to.toLocalDate(), rs.getInt("weekdays"), rs.getObject("from_time", LocalTime.class), rs.getObject("to_time", LocalTime.class),
                rs.getObject("segment_id", UUID.class), integer(rs, "spend_days"), rs.getBigDecimal("spend_min"), rs.getString("coupon_code"), integer(rs, "max_uses"),
                integer(rs, "max_uses_per_customer"), rs.getBoolean("is_active"), targets);
    }

    private static Offer with(Offer o, List<Target> targets) {
        return new Offer(o.id(), o.name(), o.kind(), o.branchId(), o.priority(), o.combinable(), o.benefit(), o.value(), o.maxDiscount(), o.minBill(), o.minQty(), o.buyQty(), o.getQty(),
                o.nearExpiryDays(), o.validFrom(), o.validTo(), o.weekdays(), o.fromTime(), o.toTime(), o.segmentId(), o.spendDays(), o.spendMin(), o.couponCode(), o.maxUses(),
                o.maxUsesPerCustomer(), o.active(), targets);
    }

    private static Integer integer(ResultSet rs, String column) throws SQLException {
        int v = rs.getInt(column);
        return rs.wasNull() ? null : v;
    }

    /** The names of what the offers are for, by the target's own id. */
    public Map<UUID, String> targetNames(UUID tenantId, Collection<UUID> offerIds) {
        if (offerIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        jdbc.query("""
                select coalesce(x.item_id, x.category_id, x.manufacturer_id) as id, coalesce(i.name, c.name, m.name) as name
                  from offer_target x
                  left join item i on i.id = x.item_id and i.tenant_id = x.tenant_id
                  left join item_category c on c.id = x.category_id and c.tenant_id = x.tenant_id
                  left join manufacturer m on m.id = x.manufacturer_id and m.tenant_id = x.tenant_id
                 where x.tenant_id = :t and x.offer_id in (:ids)""", t(tenantId).addValue("ids", offerIds), rs -> {
            names.put(rs.getObject("id", UUID.class), rs.getString("name"));
        });
        return names;
    }

    /** The active medicine categories, "Parent / Child". */
    public List<Category> categories(UUID tenantId) {
        return jdbc.query("""
                select c.id, case when p.id is null then c.name else p.name || ' / ' || c.name end as name
                  from item_category c left join item_category p on p.id = c.parent_id and p.tenant_id = c.tenant_id
                 where c.tenant_id = :t and c.kind = 'CATEGORY' and c.is_active order by lower(coalesce(p.name, c.name)), p.id nulls first, lower(c.name)""",
                t(tenantId), (rs, n) -> new Category(rs.getObject("id", UUID.class), rs.getString("name")));
    }

    public Map<UUID, Belongs> belongs(UUID tenantId, Collection<UUID> itemIds) {
        if (itemIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.query("""
                select i.id, i.category_id, c.parent_id, i.manufacturer_id
                  from item i left join item_category c on c.id = i.category_id and c.tenant_id = i.tenant_id
                 where i.tenant_id = :t and i.id in (:ids)""", t(tenantId).addValue("ids", itemIds), (rs, n) -> {
            Set<UUID> groups = new HashSet<>();
            groups.add(rs.getObject("category_id", UUID.class));
            groups.add(rs.getObject("parent_id", UUID.class));
            groups.remove(null);
            return Map.entry(rs.getObject("id", UUID.class), new Belongs(groups, rs.getObject("manufacturer_id", UUID.class)));
        }).stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    // ------------------------------------------------------------------ writes

    private static MapSqlParameterSource values(UUID tenantId, Offer o, UUID by, Instant now) {
        return t(tenantId).addValue("id", o.id()).addValue("name", o.name()).addValue("kind", o.kind().name()).addValue("branch", o.branchId(), Types.OTHER)
                .addValue("priority", o.priority()).addValue("combinable", o.combinable()).addValue("benefit", o.benefit().name()).addValue("value", o.value())
                .addValue("maxDiscount", o.maxDiscount(), Types.NUMERIC).addValue("minBill", o.minBill(), Types.NUMERIC).addValue("minQty", o.minQty(), Types.INTEGER)
                .addValue("buy", o.buyQty(), Types.INTEGER).addValue("get", o.getQty(), Types.INTEGER).addValue("near", o.nearExpiryDays(), Types.INTEGER)
                .addValue("from", Date.valueOf(o.validFrom())).addValue("to", o.validTo() == null ? null : Date.valueOf(o.validTo()), Types.DATE).addValue("weekdays", o.weekdays())
                .addValue("fromTime", o.fromTime() == null ? null : Time.valueOf(o.fromTime()), Types.TIME).addValue("toTime", o.toTime() == null ? null : Time.valueOf(o.toTime()), Types.TIME)
                .addValue("segment", o.segmentId(), Types.OTHER).addValue("spendDays", o.spendDays(), Types.INTEGER).addValue("spendMin", o.spendMin(), Types.NUMERIC)
                .addValue("code", o.couponCode(), Types.VARCHAR).addValue("maxUses", o.maxUses(), Types.INTEGER).addValue("perCustomer", o.maxUsesPerCustomer(), Types.INTEGER)
                .addValue("active", o.active()).addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER);
    }

    public void insert(UUID tenantId, Offer o, UUID by, Instant now) {
        jdbc.update("""
                insert into offer (id, tenant_id, name, kind, branch_id, priority, combinable, benefit, benefit_value, max_discount, min_bill, min_qty, buy_qty, get_qty,
                       near_expiry_days, valid_from, valid_to, weekdays, from_time, to_time, segment_id, spend_days, spend_min, coupon_code, max_uses, max_uses_per_customer,
                       is_active, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :name, :kind, :branch, :priority, :combinable, :benefit, :value, :maxDiscount, :minBill, :minQty, :buy, :get, :near, :from, :to, :weekdays,
                       :fromTime, :toTime, :segment, :spendDays, :spendMin, :code, :maxUses, :perCustomer, :active, :now, :by, :now, :by)""", values(tenantId, o, by, now));
        insertTargets(tenantId, o);
    }

    /** The kind stays. False when someone else changed it. */
    public boolean update(UUID tenantId, Offer o, long version, UUID by, Instant now) {
        if (jdbc.update("""
                update offer set name = :name, branch_id = :branch, priority = :priority, combinable = :combinable, benefit = :benefit, benefit_value = :value,
                       max_discount = :maxDiscount, min_bill = :minBill, min_qty = :minQty, buy_qty = :buy, get_qty = :get, near_expiry_days = :near, valid_from = :from,
                       valid_to = :to, weekdays = :weekdays, from_time = :fromTime, to_time = :toTime, segment_id = :segment, spend_days = :spendDays, spend_min = :spendMin,
                       coupon_code = :code, max_uses = :maxUses, max_uses_per_customer = :perCustomer, is_active = :active, updated_at = :now, updated_by = :by,
                       version = version + 1
                 where tenant_id = :t and id = :id and version = :version""", values(tenantId, o, by, now).addValue("version", version)) == 0) {
            return false;
        }
        jdbc.update("delete from offer_target where tenant_id = :t and offer_id = :id", t(tenantId).addValue("id", o.id()));
        insertTargets(tenantId, o);
        return true;
    }

    private void insertTargets(UUID tenantId, Offer o) {
        for (Target x : o.targets()) {
            jdbc.update("insert into offer_target (id, tenant_id, offer_id, item_id, category_id, manufacturer_id, qty, is_reward, price) values (:id, :t, :offer, :item, :category, :maker, :qty, :reward, :price)",
                    t(tenantId).addValue("id", Uuids.v7()).addValue("offer", o.id()).addValue("item", x.itemId(), Types.OTHER).addValue("category", x.categoryId(), Types.OTHER)
                            .addValue("maker", x.manufacturerId(), Types.OTHER).addValue("qty", x.qty(), Types.INTEGER).addValue("reward", x.reward()).addValue("price", x.price(), Types.NUMERIC));
        }
    }

    /** Medicine merge (CAT-11): offers follow the medicine that stays. */
    public void repointItem(UUID tenantId, UUID keepId, UUID mergedId) {
        MapSqlParameterSource p = t(tenantId).addValue("keep", keepId).addValue("merged", mergedId);
        jdbc.update("""
                delete from offer_target x where x.tenant_id = :t and x.item_id = :merged and exists (select 1 from offer_target k
                 where k.tenant_id = x.tenant_id and k.offer_id = x.offer_id and k.item_id = :keep and k.is_reward = x.is_reward)""", p);
        jdbc.update("update offer_target set item_id = :keep where tenant_id = :t and item_id = :merged", p);
    }

    public int repointParty(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("update offer_use set party_id = :keep where tenant_id = :t and party_id = :merged", t(tenantId).addValue("keep", keepId).addValue("merged", mergedId));
    }

    public long countForParty(UUID tenantId, UUID partyId) {
        Long n = jdbc.queryForObject("select count(*) from offer_use where tenant_id = :t and party_id = :p", t(tenantId).addValue("p", partyId), Long.class);
        return n == null ? 0 : n;
    }

    // ------------------------------------------------------------------ uses

    /** Two bills can't take the last use at once: whoever is second waits here and counts again. */
    public void lock(UUID tenantId, Collection<UUID> offerIds) {
        jdbc.query("select id from offer where tenant_id = :t and id in (:ids) order by id for update", t(tenantId).addValue("ids", offerIds), (rs, n) -> rs.getObject(1, UUID.class));
    }

    public Map<UUID, Uses> uses(UUID tenantId, Collection<UUID> offerIds, UUID partyId) {
        if (offerIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Uses> out = new HashMap<>();
        jdbc.query("select offer_id, count(*) as bills, sum(discount) as discount from offer_use where tenant_id = :t and offer_id in (:ids)"
                + (partyId == null ? "" : " and party_id = :p") + " group by offer_id", t(tenantId).addValue("ids", offerIds).addValue("p", partyId, Types.OTHER), rs -> {
            out.put(rs.getObject("offer_id", UUID.class), new Uses(rs.getLong("bills"), rs.getBigDecimal("discount")));
        });
        return out;
    }

    public void insertUse(UUID tenantId, UUID branchId, UUID offerId, UUID invoiceId, UUID partyId, LocalDate on, String name, BigDecimal discount, BigDecimal billTotal, UUID by, Instant now) {
        jdbc.update("""
                insert into offer_use (id, tenant_id, branch_id, offer_id, invoice_id, party_id, used_on, offer_name, discount, bill_total, created_at, created_by)
                values (:id, :t, :branch, :offer, :invoice, :party, :on, :name, :discount, :total, :now, :by)""", t(tenantId).addValue("id", Uuids.v7()).addValue("branch", branchId)
                .addValue("offer", offerId).addValue("invoice", invoiceId).addValue("party", partyId, Types.OTHER).addValue("on", Date.valueOf(on)).addValue("name", name)
                .addValue("discount", discount).addValue("total", billTotal).addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER));
    }

    /** One row per offer used in the period, the largest discount first. {@code branchIds}: the branches this person works at. */
    public List<UsageRow> usage(UUID tenantId, Collection<UUID> branchIds, LocalDate from, LocalDate to) {
        if (branchIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                select o.id, o.name, o.coupon_code, count(*) as bills, count(distinct u.party_id) as customers, sum(u.discount) as discount, sum(u.bill_total) as bill_total, max(u.used_on) as last_used
                  from offer_use u join offer o on o.id = u.offer_id and o.tenant_id = u.tenant_id
                 where u.tenant_id = :t and u.branch_id in (:branches) and u.used_on between :from and :to
                 group by o.id, o.name, o.coupon_code order by discount desc, o.name""",
                t(tenantId).addValue("branches", branchIds).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)),
                (rs, n) -> new UsageRow(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("coupon_code"), rs.getLong("bills"), rs.getLong("customers"),
                        rs.getBigDecimal("discount"), rs.getBigDecimal("bill_total"), rs.getDate("last_used").toLocalDate()));
    }
}
