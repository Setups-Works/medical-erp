package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.dto.request.ImportItemCodeRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.ImportMappingRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ImportFieldResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.MappedItemResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierMappingResponse;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierImportRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the purchase import wizard remembers for each supplier (PUR-04, Hub #512): the file column behind each field,
 * and the medicine behind each of the supplier's item codes (matched without regard to case). Turning the mapped lines
 * into a draft purchase invoice is not done here yet.
 */
@Service
public class PurchaseImportService {

    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final TypeReference<LinkedHashMap<String, String>> COLUMNS = new TypeReference<>() { };

    private static final List<ImportFieldResponse> FIELDS = List.of(
            new ImportFieldResponse("supplierCode", "Supplier item code", true), new ImportFieldResponse("itemName", "Item name", false),
            new ImportFieldResponse("batchNo", "Batch number", true), new ImportFieldResponse("expiry", "Expiry", true),
            new ImportFieldResponse("qty", "Quantity", true), new ImportFieldResponse("freeQty", "Free quantity", false),
            new ImportFieldResponse("rate", "Rate", true), new ImportFieldResponse("mrp", "MRP", true),
            new ImportFieldResponse("discountPct", "Discount %", false),
            new ImportFieldResponse("invoiceNo", "Invoice number", false), new ImportFieldResponse("invoiceDate", "Invoice date", false));

    private final SupplierImportRepository mappings;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final PurchaseImportProperties limits;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    PurchaseImportService(SupplierImportRepository mappings, SupplierLookup suppliers, CatalogFacade catalog,
            PurchaseImportProperties limits, AuditRecorder audit, JsonMapper json,
            Clock clock) {
        this.mappings = mappings;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.limits = limits;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SupplierMappingResponse get(UUID supplierId) {
        UUID tenantId = TenantContext.requireTenantId();
        supplier(tenantId, supplierId);
        return view(tenantId, supplierId);
    }

    /** Replaces the column mapping and adds or changes the given item codes; other remembered codes stay. */
    @Transactional
    public SupplierMappingResponse save(UUID supplierId, ImportMappingRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        String name = supplier(tenantId, supplierId);
        Map<String, String> cleanColumns = columns(request.columns());
        Map<String, UUID> codes = items(request.items());
        UUID userId = TenantContext.userId().orElseThrow();
        Instant now = clock.instant();
        mappings.saveColumns(tenantId, supplierId, json.writeValueAsString(cleanColumns), userId, now);
        codes.forEach((code, itemId) -> mappings.saveItemCode(tenantId, supplierId, code, itemId, userId, now));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, supplierId,
                "Saved the purchase file mapping of " + name)
                .after(Map.of("columns", cleanColumns.size(), "itemCodes", codes.size())));
        return view(tenantId, supplierId);
    }

    private String supplier(UUID tenantId, UUID supplierId) {
        return suppliers.find(tenantId, supplierId).map(s -> s.name()).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
    }

    private Map<String, String> columns(Map<String, String> given) {
        Map<String, String> out = new LinkedHashMap<>();
        Set<String> used = new HashSet<>();
        for (ImportFieldResponse f : FIELDS) {
            String header = given == null ? null : given.get(f.key());
            header = header == null ? "" : header.trim();
            if (header.isEmpty()) {
                if (f.required()) {
                    throw bad("PURCHASE_IMPORT_COLUMN_REQUIRED", "Choose the column for " + f.label() + ".");
                }
                continue;
            }
            if (header.length() > 100 || CONTROL.matcher(header).find()) {
                throw bad("PURCHASE_IMPORT_COLUMN_INVALID", "A column name is too long or has strange characters.");
            }
            if (!used.add(header)) {
                throw bad("PURCHASE_IMPORT_COLUMN_TWICE", "One column is used for two fields: " + header + ".");
            }
            out.put(f.key(), header);
        }
        if (given != null && given.keySet().stream().anyMatch(k -> FIELDS.stream().noneMatch(f -> f.key().equals(k)))) {
            throw bad("PURCHASE_IMPORT_FIELD_UNKNOWN", "That field can't be mapped.");
        }
        return out;
    }

    /** Supplier code to medicine, checked. */
    private Map<String, UUID> items(List<ImportItemCodeRequest> given) {
        List<ImportItemCodeRequest> list = given == null ? List.of() : given;
        if (list.size() > limits.maxItems()) {
            throw bad("PURCHASE_IMPORT_TOO_MANY_ITEMS", "Save up to " + limits.maxItems() + " item codes at once.");
        }
        Map<String, UUID> out = new LinkedHashMap<>();
        for (ImportItemCodeRequest in : list) {
            String code = in.supplierCode() == null ? "" : in.supplierCode().trim().toLowerCase(Locale.ROOT);
            if (code.isEmpty() || code.length() > 60 || CONTROL.matcher(code).find() || out.containsKey(code)) {
                throw bad("PURCHASE_IMPORT_CODE_INVALID", "Each supplier item code must be 1 to 60 characters, once.");
            }
            if (in.itemId() == null || catalog.findItem(in.itemId()).filter(i -> i.active()).isEmpty()) {
                throw bad("PURCHASE_IMPORT_ITEM_UNKNOWN", "Choose an active medicine for code " + code + ".");
            }
            out.put(code, in.itemId());
        }
        return out;
    }

    private SupplierMappingResponse view(UUID tenantId, UUID supplierId) {
        Map<String, String> columns = mappings.findColumns(tenantId, supplierId)
                .<Map<String, String>>map(c -> json.readValue(c, COLUMNS)).orElseGet(Map::of);
        List<MappedItemResponse> items = mappings.findItemCodes(tenantId, supplierId).stream().map(i -> {
            var item = catalog.findItem(i.getItemId());
            return new MappedItemResponse(i.getSupplierCode(), i.getItemId(), item.map(x -> x.name()).orElse(""),
                    item.filter(x -> x.active() && !x.discontinued()).isPresent());
        }).toList();
        return new SupplierMappingResponse(FIELDS, columns, items, limits.maxItems());
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(ErrorKind.INVALID, code, message);
    }
}
