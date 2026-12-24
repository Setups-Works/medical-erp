package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.party.api.MergedParty;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.repository.RateContractStore;
import com.setupsworks.marunthagam.modules.purchase.repository.RateContractStore.Contract;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Distributor rate contracts (PTY-14): per supplier and medicine, an agreed rate, discount %, free-quantity scheme and
 * credit days between two dates. Rules (builder's, Prakalya to confirm): two contracts of one supplier and medicine
 * never cover the same day; the rate is the PTR before GST; at least one term must be agreed; a merged supplier takes
 * no new contract. Purchase entry reads them to flag deviations.
 */
@Service
public class RateContractService {

    public static final String VIEW = "purchase.ratecontract.view";
    public static final String MANAGE = "purchase.ratecontract.manage";

    private static final Pattern MONEY = Pattern.compile("^\\d{1,9}(\\.\\d{1,4})?$");
    private static final Pattern QTY = Pattern.compile("^\\d{1,5}(\\.\\d{1,3})?$");
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");

    private final RateContractStore store;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    RateContractService(RateContractStore store, SupplierLookup suppliers, CatalogFacade catalog,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Decimal text as typed: blank means not agreed. */
    public record ContractInput(UUID itemId, String agreedRate, String discountPct, String schemeBuy,
            String schemeFree, Integer creditDays, LocalDate validFrom, LocalDate validTo, String notes) {
    }

    public record ContractView(UUID id, UUID supplierId, UUID itemId, String itemCode, String itemName,
            String agreedRate, String discountPct, String schemeBuy, String schemeFree, Integer creditDays,
            LocalDate validFrom, LocalDate validTo, String notes, long version) {
    }

    @Transactional(readOnly = true)
    public List<ContractView> list(UUID supplierId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        supplier(tenantId, supplierId);
        return store.forSupplier(tenantId, supplierId).stream().map(RateContractService::view).toList();
    }

    @Transactional
    public ContractView create(UUID supplierId, ContractInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        writable(tenantId, supplierId);
        UUID itemId = in.itemId();
        var item = itemId == null ? null : catalog.findItem(itemId).orElse(null);
        if (item == null || !item.active()) {
            throw bad("PURCHASE_CONTRACT_ITEM_INVALID", "Choose an active medicine.", "itemId");
        }
        Contract c = build(Uuids.v7(), supplierId, in, 0);
        checkOverlap(tenantId, c);
        store.insert(tenantId, c, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.RATE_CONTRACT, c.id(),
                "Rate contract for " + item.name()).after(snapshot(c)));
        return view(store.find(tenantId, c.id(), false).orElseThrow());
    }

    @Transactional
    public ContractView change(UUID id, ContractInput in, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Contract old = store.find(tenantId, id, true).orElseThrow(RateContractService::notFound);
        writable(tenantId, old.supplierId());
        if (Versions.fromIfMatch(ifMatch) != old.version()) {
            throw conflict();
        }
        Contract c = build(id, old.supplierId(), new ContractInput(old.itemId(), in.agreedRate(), in.discountPct(),
                in.schemeBuy(), in.schemeFree(), in.creditDays(), in.validFrom(), in.validTo(), in.notes()),
                old.version());
        checkOverlap(tenantId, c);
        store.update(tenantId, c, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RATE_CONTRACT, id,
                "Rate contract for " + old.itemName() + " changed").before(snapshot(old)).after(snapshot(c)));
        return view(store.find(tenantId, id, false).orElseThrow());
    }

    @Transactional
    public void remove(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Contract old = store.find(tenantId, id, true).orElseThrow(RateContractService::notFound);
        if (Versions.fromIfMatch(ifMatch) != old.version()) {
            throw conflict();
        }
        store.delete(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.RATE_CONTRACT, id,
                "Removed the rate contract for " + old.itemName()).before(snapshot(old)));
    }

    private Contract build(UUID id, UUID supplierId, ContractInput in, long version) {
        BigDecimal rate = optional(in.agreedRate(), MONEY, "agreedRate", "Enter the rate above 0, up to 4 decimals.");
        if (rate != null && rate.signum() <= 0) {
            throw bad("PURCHASE_CONTRACT_INVALID", "Enter the rate above 0, up to 4 decimals.", "agreedRate");
        }
        BigDecimal discount = optional(in.discountPct(), PERCENT, "discountPct", "Discount is 0 to 100.");
        if (discount == null) {
            discount = BigDecimal.ZERO;
        }
        if (discount.compareTo(new BigDecimal("100")) > 0) {
            throw bad("PURCHASE_CONTRACT_INVALID", "Discount is 0 to 100.", "discountPct");
        }
        BigDecimal buy = optional(in.schemeBuy(), QTY, "schemeBuy", "Enter the quantity bought.");
        BigDecimal free = optional(in.schemeFree(), QTY, "schemeFree", "Enter the free quantity.");
        if ((buy == null) != (free == null) || (buy != null && (buy.signum() <= 0 || free.signum() <= 0))) {
            throw bad("PURCHASE_CONTRACT_INVALID", "Enter both the quantity bought and the free quantity.",
                    "schemeBuy");
        }
        Integer days = in.creditDays();
        if (days != null && (days < 0 || days > 365)) {
            throw bad("PURCHASE_CONTRACT_INVALID", "Credit days are 0 to 365.", "creditDays");
        }
        if (in.validFrom() == null) {
            throw bad("PURCHASE_CONTRACT_INVALID", "Enter the date the contract starts.", "validFrom");
        }
        if (in.validTo() != null && in.validTo().isBefore(in.validFrom())) {
            throw bad("PURCHASE_CONTRACT_INVALID", "The end date can't be before the start.", "validTo");
        }
        if (rate == null && discount.signum() == 0 && buy == null && days == null) {
            throw bad("PURCHASE_CONTRACT_INVALID", "Agree at least one term: rate, discount, scheme or credit days.",
                    "agreedRate");
        }
        String notes = in.notes() == null || in.notes().isBlank() ? null : in.notes().trim();
        if (notes != null && notes.length() > 200) {
            throw bad("PURCHASE_CONTRACT_INVALID", "Keep the notes under 200 characters.", "notes");
        }
        return new Contract(id, supplierId, in.itemId(), null, null, rate, discount, buy, free, days, in.validFrom(),
                in.validTo(), notes, version);
    }

    private void checkOverlap(UUID tenantId, Contract c) {
        store.lockPair(tenantId, c.supplierId(), c.itemId());
        if (store.overlaps(tenantId, c.supplierId(), c.itemId(), c.id(), c.validFrom(), c.validTo())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_CONTRACT_OVERLAP",
                    "This supplier already has a contract for this medicine on those dates.");
        }
    }

    private void writable(UUID tenantId, UUID id) {
        if (suppliers.find(tenantId, id).map(SupplierLookup.SupplierRef::merged).orElse(false)) {
            throw MergedParty.refusal();
        }
        supplier(tenantId, id);
    }

    private void supplier(UUID tenantId, UUID id) {
        suppliers.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
    }

    private static BigDecimal optional(String text, Pattern pattern, String field, String message) {
        if (text == null || text.isBlank()) {
            return null;
        }
        if (!pattern.matcher(text.trim()).matches()) {
            throw bad("PURCHASE_CONTRACT_INVALID", message, field);
        }
        return new BigDecimal(text.trim());
    }

    private static Map<String, Object> snapshot(Contract c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("agreedRate", c.agreedRate() == null ? null : c.agreedRate().toPlainString());
        m.put("discountPct", c.discountPct().toPlainString());
        m.put("scheme", c.schemeBuy() == null ? null : c.schemeBuy().stripTrailingZeros().toPlainString() + "+"
                + c.schemeFree().stripTrailingZeros().toPlainString());
        m.put("creditDays", c.creditDays());
        m.put("validFrom", c.validFrom().toString());
        m.put("validTo", c.validTo() == null ? null : c.validTo().toString());
        return m;
    }

    private static ContractView view(Contract c) {
        return new ContractView(c.id(), c.supplierId(), c.itemId(), c.itemCode(), c.itemName(),
                c.agreedRate() == null ? null : c.agreedRate().stripTrailingZeros().toPlainString(),
                c.discountPct().stripTrailingZeros().toPlainString(),
                c.schemeBuy() == null ? null : c.schemeBuy().stripTrailingZeros().toPlainString(),
                c.schemeFree() == null ? null : c.schemeFree().stripTrailingZeros().toPlainString(), c.creditDays(),
                c.validFrom(), c.validTo(), c.notes(), c.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PURCHASE_CONTRACT_NOT_FOUND",
                "This rate contract doesn't exist.");
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}
