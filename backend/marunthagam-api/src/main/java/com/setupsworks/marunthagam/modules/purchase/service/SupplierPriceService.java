package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.party.api.MergedParty;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.domain.SupplierItemRate;
import com.setupsworks.marunthagam.modules.purchase.domain.SupplierRateRules;
import com.setupsworks.marunthagam.modules.purchase.dto.request.AgreedRateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PriceSupplierResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierPricePageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierPriceResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.DecimalText;
import com.setupsworks.marunthagam.modules.purchase.mapper.SupplierPriceMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierItemRateRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The supplier price list (/masters/suppliers/[id]/prices, PTY-11): per medicine, the rate agreed with the supplier and
 * the last rate actually bought at (from posted purchases). Reading needs {@code purchase.supplierprice.view}, setting
 * or removing an agreed rate {@code purchase.supplierprice.manage}. Rules (this task's own, Prakalya to confirm): the
 * rate is the purchase rate (PTR) before GST, above 0 with up to 4 decimals; one agreed rate per supplier and medicine;
 * changing it needs the current version (If-Match); a medicine that is no longer active can't get a new agreed rate;
 * removing a rate deletes it (the audit trail keeps the old value). A supplier that is inactive can still be priced.
 */
@Service
public class SupplierPriceService {

    private static final Pattern RATE = Pattern.compile(SupplierRateRules.RATE_PATTERN);
    static final int MIN_SEARCH = 2;

    private final SupplierItemRateRepository rates;
    private final SupplierPriceMapper mapper;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final AuditRecorder audit;
    private final Clock clock;

    SupplierPriceService(SupplierItemRateRepository rates, SupplierPriceMapper mapper, SupplierLookup suppliers, CatalogFacade catalog,
            AuditRecorder audit, Clock clock) {
        this.rates = rates;
        this.mapper = mapper;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SupplierPricePageResponse list(UUID supplierId, String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        PriceSupplierResponse supplier = supplier(tenantId, supplierId);
        String search = q == null ? "" : SearchText.tidy(q);
        if (!search.isEmpty() && search.length() < MIN_SEARCH) {
            throw PurchaseErrors.invalid( "PURCHASE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        String pattern = SearchText.contains(search);
        long total = rates.countPrices(tenantId, supplierId, pattern);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<SupplierPriceResponse> rows = offset >= total ? List.of()
                : rates.findPrices(tenantId, supplierId, pattern, offset, size).stream().map(mapper::toResponse).toList();
        return new SupplierPricePageResponse(supplier, rows, page, size, total, (int) ((total + size - 1) / size));
    }

    /** Sets the agreed rate of one medicine; {@code version} is needed only when there is a rate already. */
    @Transactional
    public SupplierPriceResponse setAgreedRate(UUID supplierId, UUID itemId, AgreedRateRequest request, Long version) {
        UUID tenantId = TenantContext.requireTenantId();
        writable(tenantId, supplierId);
        BigDecimal rate = rate(request.agreedRate());
        UUID userId = TenantContext.userId().orElse(null);
        SupplierItemRate current = rates.findForUpdate(tenantId, supplierId, itemId).orElse(null);
        ItemRef item = catalog.findItem(itemId).orElseThrow(SupplierPriceService::itemNotFound);
        if (current == null) {
            if (!item.active()) {
                throw PurchaseErrors.refused( "PURCHASE_ITEM_INACTIVE",
                        "This medicine is not active, so it can't get a new agreed rate.");
            }
            try {
                UUID id = rates.saveAndFlush(
                        new SupplierItemRate(tenantId, supplierId, itemId, rate, userId, clock.instant())).getId();
                audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUPPLIER_PRICE, id,
                        "Agreed rate " + show(rate) + " for " + item.name()).after(snapshot(supplierId, itemId, rate)));
            } catch (DataIntegrityViolationException e) {
                throw PurchaseErrors.changedMeanwhile(); // another save took it between the check and the insert
            }
        } else {
            if (version == null) {
                throw PurchaseErrors.versionRequired();
            }
            if (version != current.getVersion()) {
                throw PurchaseErrors.changedMeanwhile();
            }
            if (current.getAgreedRate().compareTo(rate) == 0) {
                return one(tenantId, supplierId, itemId); // nothing changed: no new version, no audit entry
            }
            BigDecimal before = current.getAgreedRate();
            current.changeRate(rate, userId, clock.instant());
            rates.flush();
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER_PRICE, current.getId(),
                    "Agreed rate for " + item.name() + " changed to " + show(rate))
                    .before(snapshot(supplierId, itemId, before)).after(snapshot(supplierId, itemId, rate)));
        }
        return one(tenantId, supplierId, itemId);
    }

    @Transactional
    public void removeAgreedRate(UUID supplierId, UUID itemId, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        writable(tenantId, supplierId);
        SupplierItemRate current = rates.findForUpdate(tenantId, supplierId, itemId)
                .orElseThrow(() -> PurchaseErrors.notFound( "PURCHASE_PRICE_NOT_FOUND",
                        "There is no agreed rate to remove."));
        if (current.getVersion() != version) {
            throw PurchaseErrors.changedMeanwhile();
        }
        rates.delete(current);
        rates.flush();
        String name = catalog.findItem(itemId).map(ItemRef::name).orElse("this medicine");
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.SUPPLIER_PRICE, current.getId(),
                "Removed the agreed rate for " + name).before(snapshot(supplierId, itemId, current.getAgreedRate())));
    }

    private SupplierPriceResponse one(UUID tenantId, UUID supplierId, UUID itemId) {
        return mapper.toResponse(
                rates.findPrice(tenantId, supplierId, itemId).orElseThrow(SupplierPriceService::itemNotFound));
    }

    /** A supplier that was merged into another keeps its history but takes no price changes (PARTY_MERGED). */
    private void writable(UUID tenantId, UUID id) {
        if (suppliers.find(tenantId, id).map(SupplierLookup.SupplierRef::merged).orElse(false)) {
            throw MergedParty.refusal();
        }
        supplier(tenantId, id);
    }

    private PriceSupplierResponse supplier(UUID tenantId, UUID id) {
        SupplierLookup.SupplierRef s = suppliers.find(tenantId, id).orElseThrow(() -> PurchaseErrors.supplierNotFound());
        return mapper.toSupplier(s);
    }

    private static BigDecimal rate(String text) {
        if (text == null || !RATE.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
            throw PurchaseErrors.invalid( "PURCHASE_RATE_INVALID", SupplierRateRules.RATE_MESSAGE)
                    .setProperty("field", "agreedRate");
        }
        return new BigDecimal(text).setScale(4, RoundingMode.UNNECESSARY);
    }

    private static String show(BigDecimal v) {
        return DecimalText.four(v);
    }

    private static Map<String, Object> snapshot(UUID supplierId, UUID itemId, BigDecimal rate) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("supplierId", supplierId.toString());
        m.put("itemId", itemId.toString());
        m.put("agreedRate", show(rate));
        return m;
    }

    private static MarunthagamException itemNotFound() {
        return PurchaseErrors.notFound( "PURCHASE_ITEM_NOT_FOUND", "This medicine doesn't exist.");
    }
}
