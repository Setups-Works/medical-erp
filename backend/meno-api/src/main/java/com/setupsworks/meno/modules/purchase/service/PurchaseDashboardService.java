package com.setupsworks.meno.modules.purchase.service;

import java.util.List;

import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Purchase dashboard (/purchase, PUR-12). Purchase orders, goods received notes and supplier payments don't exist
 * yet, and no purchase invoice can be posted, so every tile is honestly {@code NOT_AVAILABLE} with no value: nothing
 * is shown as 0. The tiles are built in one place ({@link #tiles()}) so a later task can turn each into a real number.
 */
@Service
public class PurchaseDashboardService {

    public static final String VIEW = "purchase.dashboard.view";

    public static final String NOT_AVAILABLE = "NOT_AVAILABLE";

    private final PermissionChecker permissions;

    PurchaseDashboardService(PermissionChecker permissions) {
        this.permissions = permissions;
    }

    /**
     * One headline number. {@code status} is NOT_AVAILABLE until its data exists; {@code value} is then null, and a
     * money or count value will be a decimal string (never a JSON number); {@code reason} says why in plain English.
     */
    public record PurchaseTile(String key, String status, String value, String reason) {
    }

    public record PurchaseDashboard(List<PurchaseTile> tiles) {
    }

    @Transactional(readOnly = true)
    public PurchaseDashboard get() {
        permissions.require(VIEW);
        // Tenant comes from the token; nothing tenant-owned is read until the purchase tables exist.
        TenantContext.requireTenantId();
        return new PurchaseDashboard(tiles());
    }

    private static List<PurchaseTile> tiles() {
        return List.of(
                unavailable("OPEN_POS", "Needs purchase orders (not built yet)."),
                unavailable("PENDING_GRNS", "Needs goods received notes, GRN (not built yet)."),
                unavailable("PAYABLES_DUE",
                        "Needs supplier payments and due dates (not built yet). Purchase invoices have no due date or paid amount yet."),
                unavailable("PRICE_CHANGES",
                        "Needs posted purchase lines to compare with the last rate (no purchase invoice can be posted yet)."));
    }

    private static PurchaseTile unavailable(String key, String reason) {
        return new PurchaseTile(key, NOT_AVAILABLE, null, reason);
    }
}
