package com.setupsworks.meno.modules.inventory.service;

import java.util.List;

import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Inventory dashboard (/dashboard/inventory, DSH-04). The module has no batch, stock ledger or GRN tables yet, so
 * every tile is honestly {@code NOT_AVAILABLE} with no value: nothing is shown as 0. The tiles are built in one place
 * ({@link #tiles()}) so a later task can turn each into a real number. The near-expiry window and the dead-stock days
 * are not confirmed business rules yet, so no threshold exists here.
 */
@Service
public class InventoryDashboardService {

    public static final String VIEW = "inventory.dashboard.view";

    public static final String NOT_AVAILABLE = "NOT_AVAILABLE";

    private final PermissionChecker permissions;

    InventoryDashboardService(PermissionChecker permissions) {
        this.permissions = permissions;
    }

    /**
     * One headline number. {@code status} is NOT_AVAILABLE until its data exists; {@code value} is then null, and a
     * money or count value will be a decimal string (never a JSON number); {@code reason} says why in plain English.
     */
    public record InventoryTile(String key, String status, String value, String reason) {
    }

    public record InventoryDashboard(List<InventoryTile> tiles) {
    }

    @Transactional(readOnly = true)
    public InventoryDashboard get() {
        permissions.require(VIEW);
        // Tenant comes from the token; nothing tenant-owned is read until the stock tables exist.
        TenantContext.requireTenantId();
        return new InventoryDashboard(tiles());
    }

    private static List<InventoryTile> tiles() {
        String stock = "Needs batches and the stock ledger (not built yet).";
        return List.of(
                unavailable("STOCK_VALUE", stock),
                unavailable("LOW_STOCK", "Needs the stock ledger and reorder levels (not built yet)."),
                unavailable("NEAR_EXPIRY", "Needs batches (not built yet). The near-expiry window is to be confirmed."),
                unavailable("EXPIRED", "Needs batches (not built yet)."),
                unavailable("DEAD_STOCK", "Needs the stock ledger (not built yet). The no-movement days are to be confirmed."),
                unavailable("PENDING_GRNS", "Needs purchase receipts, GRN (not built yet)."));
    }

    private static InventoryTile unavailable(String key, String reason) {
        return new InventoryTile(key, NOT_AVAILABLE, null, reason);
    }
}
