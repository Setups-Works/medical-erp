package com.setupsworks.meno.modules.sales.service;

import java.util.List;

import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Retail dashboard (/dashboard/retail, DSH-02). Sales invoices, collections and sales returns don't exist yet, so
 * every tile is honestly {@code NOT_AVAILABLE} with no value: nothing is shown as 0. The tiles are built in one place
 * ({@link #tiles()}) so a later task can turn each into a real number.
 */
@Service
public class RetailDashboardService {

    public static final String VIEW = "sales.dashboard.view";

    public static final String NOT_AVAILABLE = "NOT_AVAILABLE";

    private final PermissionChecker permissions;

    RetailDashboardService(PermissionChecker permissions) {
        this.permissions = permissions;
    }

    /**
     * One headline figure. {@code status} is NOT_AVAILABLE until its data exists; {@code value} is then null, and a
     * money or count value will be a decimal string (never a JSON number); {@code reason} says why in plain English.
     */
    public record RetailTile(String key, String status, String value, String reason) {
    }

    public record RetailDashboard(List<RetailTile> tiles) {
    }

    @Transactional(readOnly = true)
    public RetailDashboard get() {
        permissions.require(VIEW);
        // Tenant comes from the token; nothing tenant-owned is read until the sales tables exist.
        TenantContext.requireTenantId();
        return new RetailDashboard(tiles());
    }

    private static List<RetailTile> tiles() {
        return List.of(
                unavailable("COUNTER_SALES", "Needs counter bills (not built yet)."),
                unavailable("BILLS_TODAY", "Needs counter bills (not built yet)."),
                unavailable("COLLECTIONS_BY_MODE",
                        "Needs counter bills and their payment modes (not built yet)."),
                unavailable("RETURNS", "Needs sales returns (not built yet)."),
                unavailable("TOP_ITEMS", "Needs posted bill lines to rank items (no bill can be posted yet)."));
    }

    private static RetailTile unavailable(String key, String reason) {
        return new RetailTile(key, NOT_AVAILABLE, null, reason);
    }
}
