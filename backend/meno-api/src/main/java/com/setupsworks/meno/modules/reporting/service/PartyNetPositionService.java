package com.setupsworks.meno.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.party.api.PartyRoleLinks;
import com.setupsworks.meno.modules.tenancy.api.SettingsFacade;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What a business that is both a customer and a supplier owes us and is owed, netted (PTY-25). Receivable from the
 * customer record's outstanding, payable from the supplier record's; the net is receivable less payable. Shown, never
 * posted (R-35, confidence C: setting one against the other needs the party's agreement and a contra entry a CA
 * confirms). Only while {@code party.net_outstanding_enabled} is on. Needs the outstanding permission, which both
 * outstanding services check.
 */
@Service
public class PartyNetPositionService {

    private final CustomerOutstandingService customerSide;
    private final SupplierOutstandingService supplierSide;
    private final PartyRoleLinks links;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;

    PartyNetPositionService(CustomerOutstandingService customerSide, SupplierOutstandingService supplierSide,
            PartyRoleLinks links, SettingsFacade settings, PermissionChecker permissions) {
        this.customerSide = customerSide;
        this.supplierSide = supplierSide;
        this.links = links;
        this.settings = settings;
        this.permissions = permissions;
    }

    /** {@code net} is an amount and a side: DR they owe us on balance, CR we owe them. */
    @Schema(name = "PartyNetPosition")
    public record NetPosition(UUID supplierId, String supplierName, UUID customerId, String customerName, LocalDate asOf,
            String receivable, String payable, String net, String netSide, String note) {
    }

    @Transactional(readOnly = true)
    public NetPosition of(UUID partyId, LocalDate asOf) {
        permissions.require(CustomerOutstandingService.VIEW);
        if (!settings.flag("party.net_outstanding_enabled")) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "REPORTING_NET_OFF",
                    "Netting is switched off. Turn it on in Settings first.");
        }
        var pair = links.pairOf(TenantContext.requireTenantId(), partyId).orElseThrow(() -> new MenoException(
                HttpStatus.NOT_FOUND, "REPORTING_ROLE_LINK_NOT_FOUND", "This business is not linked as both customer and supplier."));
        var c = customerSide.outstanding(pair.customerId(), asOf, null, 0, 1);
        var s = supplierSide.outstanding(pair.supplierId(), asOf, null, 0, 1);
        // Signed with "they owe us" positive: the customer side DR is positive; the supplier side CR (we owe them) is negative.
        BigDecimal receivable = signed(c.totals().outstanding(), c.totals().outstandingSide(), "DR");
        BigDecimal payable = signed(s.totals().outstanding(), s.totals().outstandingSide(), "DR");
        BigDecimal net = receivable.add(payable);
        return new NetPosition(pair.supplierId(), pair.supplierName(), pair.customerId(), pair.customerName(), c.asOf(),
                money(receivable), money(payable.negate()), money(net.abs()),
                net.signum() == 0 ? "NIL" : net.signum() > 0 ? "DR" : "CR",
                "Shown only. Setting one against the other needs their agreement and a contra entry; nothing is posted.");
    }

    private static BigDecimal signed(String amount, String side, String positiveSide) {
        BigDecimal v = new BigDecimal(amount);
        return "NIL".equals(side) ? BigDecimal.ZERO : positiveSide.equals(side) ? v : v.negate();
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
