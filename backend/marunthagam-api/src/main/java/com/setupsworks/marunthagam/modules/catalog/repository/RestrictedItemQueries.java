package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.RestrictedGroup;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.RestrictedItem;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.RestrictedItemPage;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Restricted medicines for the compliance alerts (CMP-09): active medicines under a schedule other than the "no
 * schedule" code, or with the prescription flag on. Plain JDBC under the caller's RLS tenant, filtering on
 * {@code tenant_id} too.
 */
@Repository
public class RestrictedItemQueries {

    private static final String RESTRICTED = " (i.rx_required is true or (i.schedule is not null"
            + " and i.schedule <> :unscheduled))";

    private static final RowMapper<RestrictedItem> ITEM = (rs, n) -> new RestrictedItem(rs.getObject("id", UUID.class),
            rs.getString("name"), rs.getString("generic_name"), rs.getString("dosage_form"), rs.getString("pack_label"),
            rs.getString("schedule"), (Boolean) rs.getObject("rx_required"), rs.getBoolean("restricted"));

    private final NamedParameterJdbcTemplate jdbc;

    RestrictedItemQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** By schedule (list order, none last) then name. {@code q} is already lower-case; null filters are skipped. */
    public RestrictedItemPage page(UUID tenantId, String unscheduled, String q, String scheduleCode,
            Collection<UUID> onlyIds, int offset, int limit) {
        if (onlyIds != null && onlyIds.isEmpty()) {
            return new RestrictedItemPage(List.of(), 0);
        }
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("unscheduled", unscheduled)
                .addValue("q", q == null ? null : like(q)).addValue("schedule", scheduleCode)
                .addValue("offset", offset).addValue("limit", limit);
        String where = " where i.tenant_id = :tenantId and i.is_active and" + RESTRICTED
                + (q == null ? "" : " and (lower(i.name) like :q escape '\\' or lower(coalesce(i.generic_name, '')) like :q"
                        + " escape '\\' or lower(coalesce(i.code, '')) like :q escape '\\')")
                + (scheduleCode == null ? "" : " and i.schedule = :schedule");
        if (onlyIds != null) {
            where += " and i.id in (:ids)";
            p.addValue("ids", onlyIds);
        }
        Long total = jdbc.queryForObject("select count(*) from item i" + where, p, Long.class);
        List<RestrictedItem> rows = jdbc.query("""
                select i.id, i.name, i.generic_name, i.dosage_form, i.pack_label, i.schedule, i.rx_required,
                       true as restricted
                  from item i
                  left join lookup_option o on o.list_code = 'drug_schedule' and o.code = i.schedule""" + where + """

                 order by coalesce(o.sort_order, 9999), lower(i.name), i.id offset :offset limit :limit""", p, ITEM);
        return new RestrictedItemPage(rows, total == null ? 0 : total);
    }

    public List<RestrictedGroup> groups(UUID tenantId, String unscheduled) {
        return jdbc.query("select i.schedule, i.rx_required, count(*) as n from item i where i.tenant_id = :tenantId"
                + " and i.is_active and" + RESTRICTED + " group by i.schedule, i.rx_required",
                new MapSqlParameterSource("tenantId", tenantId).addValue("unscheduled", unscheduled),
                (rs, n) -> new RestrictedGroup(rs.getString("schedule"), (Boolean) rs.getObject("rx_required"),
                        rs.getLong("n")));
    }

    public long countAmong(UUID tenantId, String unscheduled, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return 0;
        }
        Long n = jdbc.queryForObject("select count(*) from item i where i.tenant_id = :tenantId and i.is_active and"
                + RESTRICTED + " and i.id in (:ids)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("unscheduled", unscheduled)
                        .addValue("ids", ids), Long.class);
        return n == null ? 0 : n;
    }

    public Optional<RestrictedItem> find(UUID tenantId, String unscheduled, UUID id) {
        return jdbc.query("select i.id, i.name, i.generic_name, i.dosage_form, i.pack_label, i.schedule, i.rx_required,"
                + " (" + RESTRICTED + ") as restricted from item i"
                + " where i.tenant_id = :tenantId and i.id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("unscheduled", unscheduled)
                        .addValue("id", id), ITEM).stream().findFirst();
    }

    public List<RestrictedItem> findAll(UUID tenantId, String unscheduled, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query("select i.id, i.name, i.generic_name, i.dosage_form, i.pack_label, i.schedule, i.rx_required,"
                + " (" + RESTRICTED + ") as restricted from item i where i.tenant_id = :tenantId and i.id in (:ids)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("unscheduled", unscheduled).addValue("ids", ids), ITEM);
    }

    private static String like(String q) {
        return "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
