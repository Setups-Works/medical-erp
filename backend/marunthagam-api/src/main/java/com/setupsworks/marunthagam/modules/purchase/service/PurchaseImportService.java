package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierImportStore;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierImportStore.ItemCode;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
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

    public static final String MANAGE = "purchase.import.manage";

    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final TypeReference<LinkedHashMap<String, String>> COLUMNS = new TypeReference<>() { };

    /** A field a bill line can carry. The keys are part of the screen's and the database's contract. */
    public record ImportField(String key, String label, boolean required) {
    }

    private static final List<ImportField> FIELDS = List.of(
            new ImportField("supplierCode", "Supplier item code", true), new ImportField("itemName", "Item name", false),
            new ImportField("batchNo", "Batch number", true), new ImportField("expiry", "Expiry", true),
            new ImportField("qty", "Quantity", true), new ImportField("freeQty", "Free quantity", false),
            new ImportField("rate", "Rate", true), new ImportField("mrp", "MRP", true),
            new ImportField("discountPct", "Discount %", false),
            new ImportField("invoiceNo", "Invoice number", false), new ImportField("invoiceDate", "Invoice date", false));

    public record MappedItem(String supplierCode, UUID itemId, String itemName, boolean usable) {
    }

    /** {@code maxItems}: the most item codes one save may carry. */
    public record SupplierMapping(List<ImportField> fields, Map<String, String> columns, List<MappedItem> items,
            int maxItems) {
    }

    public record ItemCodeInput(String supplierCode, UUID itemId) {
    }

    private final SupplierImportStore store;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final PurchaseImportProperties limits;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    PurchaseImportService(SupplierImportStore store, SupplierLookup suppliers, CatalogFacade catalog,
            PurchaseImportProperties limits, PermissionChecker permissions, AuditRecorder audit, JsonMapper json,
            Clock clock) {
        this.store = store;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.limits = limits;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SupplierMapping get(UUID supplierId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        supplier(tenantId, supplierId);
        return view(tenantId, supplierId);
    }

    /** Replaces the column mapping and adds or changes the given item codes; other remembered codes stay. */
    @Transactional
    public SupplierMapping save(UUID supplierId, Map<String, String> columns, List<ItemCodeInput> items) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String name = supplier(tenantId, supplierId);
        Map<String, String> cleanColumns = columns(columns);
        List<ItemCode> codes = items(items);
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        store.saveColumns(tenantId, supplierId, json.writeValueAsString(cleanColumns), userId, now);
        for (ItemCode code : codes) {
            store.saveItem(tenantId, supplierId, code, userId, now);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, supplierId,
                "Saved the purchase file mapping of " + name)
                .after(Map.of("columns", cleanColumns.size(), "itemCodes", codes.size())));
        return view(tenantId, supplierId);
    }

    private String supplier(UUID tenantId, UUID supplierId) {
        return suppliers.find(tenantId, supplierId).map(s -> s.name()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
    }

    private Map<String, String> columns(Map<String, String> given) {
        Map<String, String> out = new LinkedHashMap<>();
        Set<String> used = new HashSet<>();
        for (ImportField f : FIELDS) {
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

    private List<ItemCode> items(List<ItemCodeInput> given) {
        List<ItemCodeInput> list = given == null ? List.of() : given;
        if (list.size() > limits.maxItems()) {
            throw bad("PURCHASE_IMPORT_TOO_MANY_ITEMS", "Save up to " + limits.maxItems() + " item codes at once.");
        }
        List<ItemCode> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ItemCodeInput in : list) {
            String code = in.supplierCode() == null ? "" : in.supplierCode().trim().toLowerCase(Locale.ROOT);
            if (code.isEmpty() || code.length() > 60 || CONTROL.matcher(code).find() || !seen.add(code)) {
                throw bad("PURCHASE_IMPORT_CODE_INVALID", "Each supplier item code must be 1 to 60 characters, once.");
            }
            if (in.itemId() == null || catalog.findItem(in.itemId()).filter(i -> i.active()).isEmpty()) {
                throw bad("PURCHASE_IMPORT_ITEM_UNKNOWN", "Choose an active medicine for code " + code + ".");
            }
            out.add(new ItemCode(code, in.itemId()));
        }
        return out;
    }

    private SupplierMapping view(UUID tenantId, UUID supplierId) {
        Map<String, String> columns = store.columns(tenantId, supplierId)
                .<Map<String, String>>map(c -> json.readValue(c, COLUMNS)).orElseGet(Map::of);
        List<MappedItem> items = store.items(tenantId, supplierId).stream().map(i -> {
            var item = catalog.findItem(i.itemId());
            return new MappedItem(i.supplierCode(), i.itemId(), item.map(x -> x.name()).orElse(""),
                    item.filter(x -> x.active() && !x.discontinued()).isPresent());
        }).toList();
        return new SupplierMapping(FIELDS, columns, items, limits.maxItems());
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}
