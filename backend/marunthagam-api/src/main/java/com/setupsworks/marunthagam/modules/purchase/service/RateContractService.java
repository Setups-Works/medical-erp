package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.party.api.MergedParty;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.domain.RateContract.Terms;
import com.setupsworks.marunthagam.modules.purchase.domain.RateContract;
import com.setupsworks.marunthagam.modules.purchase.dto.request.RateContractRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.RateContractResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.RateContractMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseItemRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.RateContractRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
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

    private static final Pattern MONEY = Pattern.compile("^\\d{1,9}(\\.\\d{1,4})?$");
    private static final Pattern QTY = Pattern.compile("^\\d{1,5}(\\.\\d{1,3})?$");
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");

    /** Stands for "no end date" when two periods are compared. */
    private static final LocalDate OPEN_END = LocalDate.of(9999, 12, 31);
    private static final UUID NOT_SAVED = new UUID(0, 0);
    private static final int LIST_MAX = 500;
    private final RateContractRepository contracts;
    private final PurchaseItemRepository items;
    private final RateContractMapper mapper;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final AuditRecorder audit;
    private final Clock clock;

    RateContractService(RateContractRepository contracts, PurchaseItemRepository items, RateContractMapper mapper,
            SupplierLookup suppliers, CatalogFacade catalog,
            AuditRecorder audit, Clock clock) {
        this.contracts = contracts;
        this.items = items;
        this.mapper = mapper;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<RateContractResponse> list(UUID supplierId) {
        UUID tenantId = TenantContext.requireTenantId();
        supplier(tenantId, supplierId);
        return contracts.findForSupplier(tenantId, supplierId, Limit.of(LIST_MAX)).stream().map(mapper::toResponse)
                .toList();
    }

    @Transactional
    public RateContractResponse create(UUID supplierId, RateContractRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        writable(tenantId, supplierId);
        UUID itemId = in.itemId();
        var item = itemId == null ? null : catalog.findItem(itemId).orElse(null);
        if (item == null || !item.active()) {
            throw bad("PURCHASE_CONTRACT_ITEM_INVALID", "Choose an active medicine.", "itemId");
        }
        Terms terms = terms(in);
        checkOverlap(tenantId, supplierId, itemId, NOT_SAVED, terms);
        RateContract c = contracts.saveAndFlush(new RateContract(tenantId, supplierId,
                items.findByTenantIdAndId(tenantId, itemId).orElseThrow(), terms,
                TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.RATE_CONTRACT, c.getId(),
                "Rate contract for " + item.name()).after(snapshot(c)));
        return mapper.toResponse(c);
    }

    @Transactional
    public RateContractResponse change(UUID id, RateContractRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        RateContract old = contracts.findForUpdate(tenantId, id).orElseThrow(RateContractService::notFound);
        writable(tenantId, old.getSupplierId());
        if (old.getVersion() != version) {
            throw PurchaseErrors.changedMeanwhile();
        }
        Terms terms = terms(in);
        checkOverlap(tenantId, old.getSupplierId(), old.getItem().getId(), id, terms);
        Map<String, Object> before = snapshot(old);
        old.change(terms, TenantContext.userId().orElse(null), clock.instant());
        contracts.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RATE_CONTRACT, id,
                "Rate contract for " + old.getItem().getName() + " changed").before(before).after(snapshot(old)));
        return mapper.toResponse(old);
    }

    @Transactional
    public void remove(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        RateContract old = contracts.findForUpdate(tenantId, id).orElseThrow(RateContractService::notFound);
        if (old.getVersion() != version) {
            throw PurchaseErrors.changedMeanwhile();
        }
        contracts.delete(old);
        contracts.flush();
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.RATE_CONTRACT, id,
                "Removed the rate contract for " + old.getItem().getName()).before(snapshot(old)));
    }

    private static Terms terms(RateContractRequest in) {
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
        return new Terms(rate, discount, buy, free, days, in.validFrom(),
                in.validTo(), notes);
    }

    private void checkOverlap(UUID tenantId, UUID supplierId, UUID itemId, UUID exceptId, Terms t) {
        contracts.lock("rate_contract:" + tenantId + ":" + supplierId + ":" + itemId);
        if (contracts.overlaps(tenantId, supplierId, itemId, exceptId, t.validFrom(),
                t.validTo() == null ? OPEN_END : t.validTo())) {
            throw PurchaseErrors.conflict( "PURCHASE_CONTRACT_OVERLAP",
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
        suppliers.find(tenantId, id).orElseThrow(() -> PurchaseErrors.supplierNotFound());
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

    private static Map<String, Object> snapshot(RateContract c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("agreedRate", c.getAgreedRate() == null ? null : c.getAgreedRate().toPlainString());
        m.put("discountPct", c.getDiscountPct().toPlainString());
        m.put("scheme", c.getSchemeBuy() == null ? null : c.getSchemeBuy().stripTrailingZeros().toPlainString() + "+"
                + c.getSchemeFree().stripTrailingZeros().toPlainString());
        m.put("creditDays", c.getCreditDays());
        m.put("validFrom", c.getValidFrom().toString());
        m.put("validTo", c.getValidTo() == null ? null : c.getValidTo().toString());
        return m;
    }

    private static MarunthagamException notFound() {
        return PurchaseErrors.notFound( "PURCHASE_CONTRACT_NOT_FOUND",
                "This rate contract doesn't exist.");
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return PurchaseErrors.invalid(code, message, field);
    }
}
