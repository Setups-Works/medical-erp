package com.setupsworks.marunthagam.modules.party.service;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.repository.PartyMasterStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the counter must know when a customer is chosen for a sale (PTY-15): when the GST portal last showed the
 * customer's GSTIN as cancelled or suspended, the sale is flagged, never blocked (the buyer may still be sold to; the
 * invoice's tax treatment is the accountant's call). Needs the customer list permission or the sales invoice one, since a
 * cashier picks customers without managing them.
 */
@Service
public class CustomerSaleCheckService {

    private static final String SALES_VIEW = "sales.invoice.view";

    private final CustomerLookup customers;
    private final PartyMasterStore master;
    private final PermissionChecker permissions;

    CustomerSaleCheckService(CustomerLookup customers, PartyMasterStore master, PermissionChecker permissions) {
        this.customers = customers;
        this.master = master;
        this.permissions = permissions;
    }

    /** {@code gstStatus} is null when the GSTIN was never checked; {@code warning} is null when nothing needs saying. */
    @Schema(name = "CustomerSaleCheck")
    public record SaleCheck(UUID customerId, String name, String gstStatus, LocalDate gstCheckedOn, String warning) {
    }

    @Transactional(readOnly = true)
    public SaleCheck check(UUID id) {
        if (!permissions.has(CustomerListService.VIEW) && !permissions.has(SALES_VIEW)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        var customer = customers.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        var m = master.master(tenantId, id);
        LocalDate on = m.gstCheckedAt() == null ? null : LocalDate.ofInstant(m.gstCheckedAt(), java.time.ZoneId.of("Asia/Kolkata"));
        String warning = m.gstStatus() == null || "ACTIVE".equals(m.gstStatus()) ? null
                : "The GST portal showed this customer's GSTIN as " + m.gstStatus().toLowerCase() + " when it was checked on " + on
                        + ". Check the GSTIN before you bill them on a tax invoice.";
        return new SaleCheck(customer.id(), customer.name(), m.gstStatus(), on, warning);
    }
}
