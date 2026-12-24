package com.setupsworks.marunthagam.modules.party.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.OpeningBalances.OpeningTotals;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code party_group} rows and the group / opening-balance columns of {@code party}, under the RLS tenant. */
@Repository
public class PartyGroupStore {

    private static final String GROUPS = "select g.id, g.name, g.discount_pct, g.max_discount_pct, g.credit_limit, g.credit_days, "
            + "g.is_active, g.version, g.group_type, g.price_list_id, (select count(*) from party p where p.tenant_id = g.tenant_id "
            + "and p.party_group_id = g.id) as members from party_group g where g.tenant_id = :tenantId";

    public record Group(UUID id, String name, BigDecimal discountPct, BigDecimal maxDiscountPct,
            BigDecimal creditLimit, Integer creditDays, boolean active, long version, long members, String groupType, UUID priceListId) {
    }

    public record Terms(String partyType, UUID groupId, String groupName, BigDecimal openingBalance,
            String openingSide, long version, BigDecimal discountPct, BigDecimal cashDiscountPct,
            BigDecimal specialDiscountPct, BigDecimal maxDiscountPct, BigDecimal groupDiscountPct,
            BigDecimal groupMaxDiscountPct, boolean merged, BigDecimal creditLimit, Integer creditDays,
            BigDecimal groupCreditLimit, Integer groupCreditDays) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PartyGroupStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Active first, then by name. */
    public List<Group> groups(UUID tenantId) {
        return jdbc.query(GROUPS + " order by g.is_active desc, lower(g.name), g.id",
                new MapSqlParameterSource("tenantId", tenantId), PartyGroupStore::group);
    }

    public Optional<Group> group(UUID tenantId, UUID id) {
        return jdbc.query(GROUPS + " and g.id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), PartyGroupStore::group).stream()
                .findFirst();
    }

    /** False when the name is taken (the unique index, ignoring case). */
    public boolean insert(UUID tenantId, Group g, UUID by, Instant now) {
        return jdbc.update("""
                insert into party_group (id, tenant_id, name, discount_pct, max_discount_pct, credit_limit, credit_days,
                    is_active, group_type, price_list_id, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, :discount, :maxDiscount, :limit, :days, :active, :type, :priceList,
                    :now, :by, :now, :by)
                on conflict do nothing""", params(tenantId, g, by, now)) == 1;
    }

    /** False when the version moved on. A taken name raises the unique index's violation. */
    public boolean update(UUID tenantId, Group g, UUID by, Instant now) {
        return jdbc.update("""
                update party_group set name = :name, discount_pct = :discount, max_discount_pct = :maxDiscount,
                       credit_limit = :limit, credit_days = :days, is_active = :active, group_type = :type,
                       price_list_id = :priceList, updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                params(tenantId, g, by, now).addValue("version", g.version())) == 1;
    }

    public record GroupType(String code, String label) {
    }

    /** Reference rows (party_group_type), the same for every business. */
    public List<GroupType> types() {
        return jdbc.query("select code, label from party_group_type order by sort_order",
                (rs, n) -> new GroupType(rs.getString("code"), rs.getString("label")));
    }

    public Optional<UUID> priceListOf(UUID tenantId, UUID partyId) {
        return jdbc.query("""
                select g.price_list_id from party p
                  join party_group g on g.id = p.party_group_id and g.tenant_id = p.tenant_id
                 where p.tenant_id = :tenantId and p.id = :id and g.price_list_id is not null""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> rs.getObject("price_list_id", UUID.class)).stream().findFirst();
    }

    public Optional<Terms> terms(UUID tenantId, UUID partyId) {
        return jdbc.query("""
                select p.party_type, p.party_group_id, g.name, p.opening_balance, p.opening_side, p.version,
                       p.discount_pct, p.cash_discount_pct, p.special_discount_pct, p.max_discount_pct,
                       g.discount_pct as group_discount_pct, g.max_discount_pct as group_max_discount_pct,
                       p.merged_into_id is not null as merged, p.credit_limit, p.credit_days,
                       g.credit_limit as group_credit_limit, g.credit_days as group_credit_days
                  from party p
                  left join party_group g on g.id = p.party_group_id and g.tenant_id = p.tenant_id
                 where p.tenant_id = :tenantId and p.id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> new Terms(rs.getString("party_type"), rs.getObject("party_group_id", UUID.class),
                        rs.getString("name"), rs.getBigDecimal("opening_balance"), rs.getString("opening_side"),
                        rs.getLong("version"), rs.getBigDecimal("discount_pct"),
                        rs.getBigDecimal("cash_discount_pct"), rs.getBigDecimal("special_discount_pct"),
                        rs.getBigDecimal("max_discount_pct"), rs.getBigDecimal("group_discount_pct"),
                        rs.getBigDecimal("group_max_discount_pct"), rs.getBoolean("merged"),
                        rs.getBigDecimal("credit_limit"),
                        (Integer) rs.getObject("credit_days"), rs.getBigDecimal("group_credit_limit"),
                        (Integer) rs.getObject("group_credit_days")))
                .stream().findFirst();
    }

    public OpeningTotals openingTotals(UUID tenantId) {
        return jdbc.queryForObject("""
                select coalesce(sum(opening_balance) filter (where opening_side = 'DR'), 0) as debit,
                       coalesce(sum(opening_balance) filter (where opening_side = 'CR'), 0) as credit
                  from party where tenant_id = :tenantId""", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new OpeningTotals(rs.getBigDecimal("debit"), rs.getBigDecimal("credit")));
    }

    public boolean setDiscounts(UUID tenantId, UUID partyId, BigDecimal discount, BigDecimal cash,
            BigDecimal special, BigDecimal maxDiscount, long version, UUID by, Instant now) {
        return jdbc.update("""
                update party set discount_pct = :discount, cash_discount_pct = :cash, special_discount_pct = :special,
                       max_discount_pct = :maxDiscount, updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                partyParams(tenantId, partyId, version, by, now).addValue("discount", discount, Types.NUMERIC)
                        .addValue("cash", cash, Types.NUMERIC).addValue("special", special, Types.NUMERIC)
                        .addValue("maxDiscount", maxDiscount, Types.NUMERIC)) == 1;
    }

    /**
     * The supplier, customer or retailer of {@code type} (SUPPLIER, CUSTOMER, RETAILER) with this code, or, when the
     * code is null, this name (case and spaces ignored). Null when none or when the name is ambiguous.
     */
    public UUID findParty(UUID tenantId, String type, String code, String name) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("type", type);
        String where = code != null ? "lower(code) = :key" : "lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = :key";
        p.addValue("key", code != null ? code.toLowerCase(java.util.Locale.ROOT)
                : name.trim().replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT));
        List<UUID> ids = jdbc.queryForList("select id from party where tenant_id = :tenantId and party_type = :type and "
                + where + " limit 2", p, UUID.class);
        return ids.size() == 1 ? ids.get(0) : null;
    }

    public boolean setOpening(UUID tenantId, UUID partyId, BigDecimal amount, String side, long version, UUID by,
            Instant now) {
        return jdbc.update("""
                update party set opening_balance = :amount, opening_side = :side, updated_at = :now,
                       updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                partyParams(tenantId, partyId, version, by, now).addValue("amount", amount, Types.NUMERIC)
                        .addValue("side", side, Types.VARCHAR)) == 1;
    }

    public boolean setGroup(UUID tenantId, UUID partyId, UUID groupId, long version, UUID by, Instant now) {
        return jdbc.update("""
                update party set party_group_id = :group, updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                partyParams(tenantId, partyId, version, by, now).addValue("group", groupId, Types.OTHER)) == 1;
    }

    private static MapSqlParameterSource partyParams(UUID tenantId, UUID partyId, long version, UUID by, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId).addValue("version", version)
                .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now));
    }

    private static MapSqlParameterSource params(UUID tenantId, Group g, UUID by, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", g.id()).addValue("name", g.name())
                .addValue("discount", g.discountPct(), Types.NUMERIC)
                .addValue("maxDiscount", g.maxDiscountPct(), Types.NUMERIC)
                .addValue("limit", g.creditLimit(), Types.NUMERIC)
                .addValue("days", g.creditDays(), Types.INTEGER).addValue("active", g.active())
                .addValue("type", g.groupType(), Types.VARCHAR).addValue("priceList", g.priceListId(), Types.OTHER)
                .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now));
    }

    private static Group group(ResultSet rs, int n) throws SQLException {
        return new Group(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBigDecimal("discount_pct"),
                rs.getBigDecimal("max_discount_pct"), rs.getBigDecimal("credit_limit"),
                rs.getObject("credit_days", Integer.class),
                rs.getBoolean("is_active"), rs.getLong("version"), rs.getLong("members"), rs.getString("group_type"),
                rs.getObject("price_list_id", UUID.class));
    }
}
