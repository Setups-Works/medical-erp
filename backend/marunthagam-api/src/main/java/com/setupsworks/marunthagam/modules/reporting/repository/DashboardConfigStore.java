package com.setupsworks.marunthagam.modules.reporting.repository;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** The home dashboard's configuration: the widget library and the landing rules (platform lists, no tenant). */
@Repository
public class DashboardConfigStore {

    public record WidgetRow(String code, String group, String label, String kind, String permission, String route) {
    }

    /** {@code permission} is null on the fallback row; {@code edition} is null when every edition has the page. */
    public record LandingRow(String permission, String route, String edition) {
    }

    private final JdbcTemplate jdbc;

    DashboardConfigStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<WidgetRow> widgets() {
        return jdbc.query("select code, group_label, label, kind, permission_code, route from dashboard_widget "
                + "where is_active order by sort_order",
                (rs, i) -> new WidgetRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6)));
    }

    public List<LandingRow> landing() {
        return jdbc.query("select permission_code, route, edition from dashboard_landing order by sort_order",
                (rs, i) -> new LandingRow(rs.getString(1), rs.getString(2), rs.getString(3)));
    }
}
