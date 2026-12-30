package com.setupsworks.marunthagam.modules.catalog.web;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.domain.BarcodeRules;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;
import com.setupsworks.marunthagam.modules.catalog.service.HsnChoiceService;
import com.setupsworks.marunthagam.modules.catalog.service.HsnChoiceService.HsnChoices;
import com.setupsworks.marunthagam.modules.catalog.service.BarcodeService;
import com.setupsworks.marunthagam.modules.catalog.service.BarcodeService.BarcodeView;
import com.setupsworks.marunthagam.modules.catalog.service.BarcodeService.ItemBarcodes;
import com.setupsworks.marunthagam.modules.catalog.service.DrugReferenceService;
import com.setupsworks.marunthagam.modules.catalog.service.DrugReferenceService.DrugReferencePanel;
import com.setupsworks.marunthagam.modules.catalog.service.ItemAddService;
import com.setupsworks.marunthagam.modules.catalog.service.ItemAddService.AddOptions;
import com.setupsworks.marunthagam.modules.catalog.service.ItemAddService.HsnTax;
import com.setupsworks.marunthagam.modules.catalog.service.ItemAddService.NewItem;
import com.setupsworks.marunthagam.modules.catalog.service.ItemDefaultsRules;
import com.setupsworks.marunthagam.modules.catalog.service.ItemProfileService;
import com.setupsworks.marunthagam.modules.catalog.service.ItemProfileService.ItemProfile;
import com.setupsworks.marunthagam.modules.catalog.service.ItemEditService;
import com.setupsworks.marunthagam.modules.catalog.service.ItemExportService;
import com.setupsworks.marunthagam.modules.catalog.service.ItemExportService.Request;
import com.setupsworks.marunthagam.modules.catalog.service.ItemEditService.ItemChange;
import com.setupsworks.marunthagam.modules.catalog.service.ItemEditService.ItemDetail;
import com.setupsworks.marunthagam.modules.catalog.service.ItemEditService.ItemFormOptions;
import com.setupsworks.marunthagam.modules.catalog.service.ItemHistoryService;
import com.setupsworks.marunthagam.modules.catalog.service.ItemHistoryService.ItemHistoryEntry;
import com.setupsworks.marunthagam.modules.catalog.service.ItemSubstituteService;
import com.setupsworks.marunthagam.modules.catalog.service.ItemSubstituteService.ItemSubstitutes;
import com.setupsworks.marunthagam.modules.catalog.service.ItemMergeService;
import com.setupsworks.marunthagam.modules.catalog.service.ItemMergeService.MergeCommand;
import com.setupsworks.marunthagam.modules.catalog.service.ItemMergeService.MergeResult;
import com.setupsworks.marunthagam.modules.catalog.service.ItemListService;
import com.setupsworks.marunthagam.modules.catalog.service.ItemListService.ItemListOptions;
import com.setupsworks.marunthagam.modules.catalog.service.ItemListService.ItemPage;
import com.setupsworks.marunthagam.modules.catalog.service.ItemListService.Query;
import com.setupsworks.marunthagam.modules.catalog.service.ItemListService.StatusFilter;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Medicine master (CAT-01): the list (/masters/items, {@code catalog.item.view}) and one medicine to read or change
 * (Edit medicine, {@code catalog.item.manage}). Permissions are checked in the services; tenant from the token only.
 * Creating medicines comes with the Add medicine page.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem (with
// @Validated the AOP check throws ConstraintViolationException, which no handler maps, so it would be a 500).
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class ItemController {

    private final ItemListService service;
    private final ItemEditService edits;
    private final ItemHistoryService history;
    private final ItemMergeService merges;
    private final ItemExportService exports;
    private final ItemSubstituteService substituteService;
    private final ItemAddService adds;
    private final ItemProfileService profiles;
    private final BarcodeService barcodes;
    private final DrugReferenceService drugReference;

    private final HsnChoiceService hsnChoices;

    ItemController(ItemListService service, ItemEditService edits, ItemHistoryService history,
            ItemMergeService merges, ItemExportService exports, ItemSubstituteService substituteService,
            ItemAddService adds, ItemProfileService profiles, BarcodeService barcodes,
            DrugReferenceService drugReference, HsnChoiceService hsnChoices) {
        this.hsnChoices = hsnChoices;
        this.service = service;
        this.edits = edits;
        this.history = history;
        this.merges = merges;
        this.exports = exports;
        this.substituteService = substituteService;
        this.adds = adds;
        this.profiles = profiles;
        this.barcodes = barcodes;
        this.drugReference = drugReference;
    }

    @Operation(summary = "Lists for the Add medicine form: manufacturers, dosage forms, schedules, departments, natures, "
            + "categories, therapeutic classes, storage conditions, units and the GST rates in force")
    @ApiResponse(responseCode = "200", description = "The form lists")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/add-options")
    AddOptions addOptions() {
        return adds.options();
    }

    @Operation(summary = "HSN codes to pick from on the medicine form",
            description = "Common pharmacy HSN codes and the business's own mapped codes, each with its GST today when "
                    + "it has one. Any other 4, 6 or 8 digit code can still be saved.")
    @ApiResponse(responseCode = "200", description = "The codes")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/hsn-codes")
    HsnChoices hsnCodes() {
        return hsnChoices.choices();
    }

    @Operation(summary = "The GST an HSN code carries today",
            description = "From the business's HSN mapping (GST configuration). mapped = false when the HSN has no "
                    + "mapping today: a non-pharma medicine may then carry its own rate.")
    @ApiResponse(responseCode = "200", description = "The rate, or mapped = false")
    @ApiResponse(responseCode = "400", description = "Field errors (the HSN has 4, 6 or 8 digits)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/hsn-tax")
    HsnTax hsnTax(@RequestParam @Pattern(regexp = "[0-9]{4}([0-9]{2}){0,2}", message = ItemFieldRules.HSN_MESSAGE) String hsn) {
        return adds.hsnTax(hsn);
    }

    @Operation(summary = "Add a medicine",
            description = "One transaction: the medicine with its identity, control and tax fields, its barcodes (typed "
                    + "or scanned codes, plus an own-label EAN-13 when generateBarcode is true) and the audit entry. "
                    + "Only the name is required; schedule, Rx, HSN and GST can wait for the pharmacist. The HSN's GST "
                    + "mapping wins; only a non-pharma medicine without one may carry its own taxRateId. "
                    + "Masters that don't exist yet are added with it: the manufacturer, marketer and brand by name, "
                    + "categoryName / therapeuticClassName / packUnitName when the matching id is not sent, and the "
                    + "salts and composition when referenceId is sent. "
                    + "Needs catalog.item.manage.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version, Location = the medicine")
    @ApiResponse(responseCode = "400", description = "Field errors, CATALOG_SCHEDULE_UNKNOWN, CATALOG_PACK_QUANTITY_INVALID, "
            + "CATALOG_DEPARTMENT_UNKNOWN, CATALOG_NATURE_UNKNOWN, CATALOG_CATEGORY_NOT_FOUND, CATALOG_CLASS_NOT_FOUND, "
            + "CATALOG_STORAGE_NOT_FOUND, CATALOG_UNIT_NOT_FOUND, TAX_RATE_NOT_FOUND, CATALOG_BARCODE_INVALID, "
            + "CATALOG_CATEGORY_INACTIVE, CATALOG_CLASS_INACTIVE, CATALOG_UNIT_INACTIVE, CATALOG_UNIT_NAME_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "CATALOG_ITEM_CODE_TAKEN, CATALOG_ITEM_DUPLICATE, "
            + "CATALOG_DUPLICATE_BARCODE, CATALOG_BARCODE_GENERATE_FAILED")
    @ApiResponse(responseCode = "422", description = "CATALOG_ITEM_BATCH_REQUIRED, CATALOG_ITEM_TAX_FROM_HSN, "
            + "CATALOG_ITEM_OWN_GST_NOT_ALLOWED, CATALOG_ITEM_UNIT_PACK_REQUIRED, CATALOG_ITEM_UNIT_SAME, "
            + "CATALOG_ITEM_UNIT_NO_CONVERSION, CATALOG_BARCODE_LIMIT")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ItemAddService.Created> createItem(@Valid @RequestBody ItemCreateRequest r) {
        ItemAddService.Created created = adds.create(new NewItem(text(r.code()), text(r.name()), text(r.printName()),
                text(r.brand()), text(r.genericName()), text(r.composition()), text(r.manufacturerName()),
                text(r.dosageForm()), text(r.packType()),
                text(r.packQuantity()) == null ? null : new BigDecimal(r.packQuantity().trim()), text(r.packLabel()),
                text(r.schedule()), r.rxRequired(), text(r.hsnCode()), r.active() == null || r.active(),
                text(r.department()), text(r.nature()), r.categoryId(), r.therapeuticClassId(), r.storageConditionId(),
                r.packUnitId(), r.looseUnitId(), r.taxRateId(), Boolean.TRUE.equals(r.taxInclusive()),
                r.shelfLifeMonths(), r.warrantyMonths(), r.barcodeEnabled() == null || r.barcodeEnabled(),
                r.batchEnabled() == null || r.batchEnabled(), text(r.remarks()),
                r.barcodes() == null ? List.of() : r.barcodes(), Boolean.TRUE.equals(r.generateBarcode()),
                text(r.referenceId()), text(r.marketedBy())), r.defaults() == null ? null : r.defaults().typed(),
                new ItemAddService.MasterNames(text(r.categoryName()), text(r.therapeuticClassName()), text(r.packUnitName())));
        return ResponseEntity.created(URI.create("/api/v1/items/" + created.item().id()))
                .header(HttpHeaders.ETAG, Versions.etag(created.item().version())).body(created);
    }

    @Operation(summary = "A medicine's product profile: department, units, shelf life, the GST in force and its barcodes")
    @ApiResponse(responseCode = "200", description = "The profile")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @GetMapping("/{id}/profile")
    ItemProfile getItemProfile(@PathVariable UUID id) {
        return profiles.get(id);
    }

    @Operation(summary = "A medicine's barcodes")
    @ApiResponse(responseCode = "200", description = "The barcodes, oldest first, with the most one medicine may carry")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @GetMapping("/{id}/barcodes")
    ItemBarcodes getItemBarcodes(@PathVariable UUID id) {
        return barcodes.forItem(id);
    }

    @Operation(summary = "Add a barcode to a medicine",
            description = "The kind is read from the code: 8, 12, 13 or 14 digits must have a right GS1 check digit "
                    + "(EAN-8, UPC-A, EAN-13, GTIN-14); a 13-digit code starting with 2 is the pharmacy's own; any other "
                    + "3 to 48 letters, digits or . _ / - is a supplier's own. Unique in the business ignoring case.")
    @ApiResponse(responseCode = "201", description = "Added")
    @ApiResponse(responseCode = "400", description = "Field errors, CATALOG_BARCODE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @ApiResponse(responseCode = "409", description = "CATALOG_DUPLICATE_BARCODE, CATALOG_ITEM_MERGED")
    @ApiResponse(responseCode = "422", description = "CATALOG_BARCODE_LIMIT")
    @PostMapping(path = "/{id}/barcodes", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BarcodeView> addItemBarcode(@PathVariable UUID id, @Valid @RequestBody BarcodeRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(barcodes.add(id, r.code()));
    }

    @Operation(summary = "Make an own-label barcode for a medicine",
            description = "An EAN-13 starting with 2 (GS1's in-store range) from the business's own counter.")
    @ApiResponse(responseCode = "201", description = "Made")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @ApiResponse(responseCode = "409", description = "CATALOG_ITEM_MERGED, CATALOG_BARCODE_GENERATE_FAILED")
    @ApiResponse(responseCode = "422", description = "CATALOG_BARCODE_LIMIT")
    @PostMapping("/{id}/barcodes/generate")
    ResponseEntity<BarcodeView> generateItemBarcode(@PathVariable UUID id) {
        return ResponseEntity.status(HttpStatus.CREATED).body(barcodes.generate(id));
    }

    @Operation(summary = "Remove a barcode from a medicine")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND, CATALOG_BARCODE_NOT_FOUND (also another tenant's)")
    @DeleteMapping("/{id}/barcodes/{barcodeId}")
    ResponseEntity<Void> removeItemBarcode(@PathVariable UUID id, @PathVariable UUID barcodeId) {
        barcodes.remove(id, barcodeId);
        return ResponseEntity.noContent().build();
    }

    /** One barcode as typed or scanned; shape rules match the Zod schema {@code barcodeForm}. */
    record BarcodeRequest(@NotBlank(message = BarcodeRules.REQUIRED_MESSAGE) @Size(max = 60)
            @Pattern(regexp = BarcodeRules.CODE, message = BarcodeRules.CODE_MESSAGE) String code) {
    }

    /**
     * Every value of a new medicine. Text limits are the Edit medicine form's ({@link ItemFieldRules}); only the name is
     * required. {@code active}, {@code barcodeEnabled} and {@code batchEnabled} default to true.
     */
    record ItemCreateRequest(
            @Size(max = ItemFieldRules.CODE_MAX) @Pattern(regexp = ItemFieldRules.CODE,
                    message = ItemFieldRules.CODE_MESSAGE) String code,
            @NotBlank @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String name,
            @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String printName,
            @Size(max = ItemFieldRules.BRAND_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String brand,
            @Size(max = ItemFieldRules.GENERIC_NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String genericName,
            @Size(max = ItemFieldRules.COMPOSITION_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String composition,
            @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String manufacturerName,
            @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String marketedBy,
            @Size(max = ItemFieldRules.DOSAGE_FORM_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String dosageForm,
            @Size(max = ItemFieldRules.PACK_TYPE_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packType,
            @Pattern(regexp = ItemFieldRules.PACK_QUANTITY, message = ItemFieldRules.PACK_QUANTITY_MESSAGE) String packQuantity,
            @Size(max = ItemFieldRules.PACK_LABEL_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packLabel,
            @Size(max = ItemFieldRules.SCHEDULE_MAX) String schedule,
            Boolean rxRequired,
            @Pattern(regexp = ItemFieldRules.HSN, message = ItemFieldRules.HSN_MESSAGE) String hsnCode,
            Boolean active,
            @Size(max = 50) String department,
            @Size(max = 50) String nature,
            UUID categoryId,
            @Size(max = 100) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String categoryName,
            UUID therapeuticClassId,
            @Size(max = 100) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String therapeuticClassName,
            UUID storageConditionId,
            UUID packUnitId,
            @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packUnitName,
            UUID looseUnitId,
            UUID taxRateId,
            Boolean taxInclusive,
            @Min(value = 1, message = ItemFieldRules.MONTHS_MESSAGE) @Max(value = ItemFieldRules.MONTHS_MAX, message = ItemFieldRules.MONTHS_MESSAGE) Integer shelfLifeMonths,
            @Min(value = 1, message = ItemFieldRules.MONTHS_MESSAGE) @Max(value = ItemFieldRules.MONTHS_MAX, message = ItemFieldRules.MONTHS_MESSAGE) Integer warrantyMonths,
            Boolean barcodeEnabled,
            Boolean batchEnabled,
            @Size(max = ItemFieldRules.REMARKS_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String remarks,
            @Size(max = 20, message = "Add up to 20 barcodes.") List<@NotBlank(message = BarcodeRules.REQUIRED_MESSAGE) @Size(max = 60)
                    @Pattern(regexp = BarcodeRules.CODE, message = BarcodeRules.CODE_MESSAGE) String> barcodes,
            Boolean generateBarcode,
            @Pattern(regexp = "^(DDID|SEED)[A-Z0-9]{4,20}$", message = "That isn't a medicine reference id.") String referenceId,
            @Valid ItemDefaultsRequest defaults) {
    }

    /** Price and stock defaults of a new medicine (PRC-12, PRC-13, CAT-27); percentages are decimal text. */
    record ItemDefaultsRequest(@Size(max = 10) String purchaseDiscountPct, @Size(max = 10) String saleDiscountPct,
            @Size(max = 10) String maxDiscountPct, @Size(max = 10) String minMarkupPct,
            @Size(max = 10) String maxMarkupPct, @Size(max = 10) String commissionPct,
            @Min(value = 0, message = "Enter a lead time from 0 to 365 days.")
            @Max(value = 365, message = "Enter a lead time from 0 to 365 days.") Integer leadTimeDays,
            @Size(max = 5, message = "Choose up to 5 different suppliers.") List<@NotNull UUID> preferredSupplierIds,
            UUID defaultInWarehouseId, UUID defaultOutWarehouseId) {

        ItemDefaultsRules.Typed typed() {
            return new ItemDefaultsRules.Typed(purchaseDiscountPct, saleDiscountPct, maxDiscountPct, minMarkupPct,
                    maxMarkupPct, commissionPct, leadTimeDays, preferredSupplierIds, defaultInWarehouseId,
                    defaultOutWarehouseId);
        }
    }

    @Operation(summary = "Filter lists: manufacturers and dosage forms in use, and the drug schedules")
    @ApiResponse(responseCode = "200", description = "The filter lists")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    ItemListOptions itemListOptions() {
        return service.options();
    }

    @Operation(summary = "Medicines by name (page envelope)",
            description = "q searches name, brand, generic name, composition and code (2+ letters; names starting "
                    + "with it come first). schedule is a code from the options or NONE for \"not set yet\".")
    @ApiResponse(responseCode = "200", description = "One page of medicines")
    @ApiResponse(responseCode = "400", description = "CATALOG_SEARCH_TOO_SHORT, CATALOG_SCHEDULE_UNKNOWN, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ItemPage listItems(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID manufacturerId,
            @RequestParam(required = false) @Size(max = 60) String dosageForm,
            @RequestParam(required = false) @Size(max = 10) String schedule,
            @RequestParam(defaultValue = "ACTIVE") StatusFilter status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(new Query(q, manufacturerId, dosageForm, schedule, status, page, size));
    }

    @Operation(summary = "Download the medicines as a CSV or Excel file (same columns as the medicine import)",
            description = "The same filters as the list (q, manufacturerId, dosageForm, schedule, status; no paging). "
                    + "format CSV (default) or XLSX. The CSV is "
                    + "UTF-8 with a byte-order mark so Excel opens it; the header row is the import's column labels; "
                    + "sorted by name. A CSV cell starting with = + - @ gets a leading apostrophe; every Excel cell is text. "
                    + "Needs catalog.item.export. Written while read, so a large file is not held in memory.")
    @ApiResponse(responseCode = "200", description = "The file, filename medicines-yyyyMMdd.csv or .xlsx",
            content = { @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")),
                    @Content(mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "400", description = "CATALOG_SEARCH_TOO_SHORT, CATALOG_SCHEDULE_UNKNOWN, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "CATALOG_EXPORT_TOO_LARGE (narrow the filters)")
    @GetMapping(path = "/export", produces = { "text/csv",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", MediaType.APPLICATION_JSON_VALUE })
    void exportItems(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID manufacturerId,
            @RequestParam(required = false) @Size(max = 60) String dosageForm,
            @RequestParam(required = false) @Size(max = 10) String schedule,
            @RequestParam(defaultValue = "ACTIVE") StatusFilter status,
            @RequestParam(defaultValue = "CSV") ItemExportService.Format format, HttpServletResponse response) {
        // Written straight to the response in this request's thread (the tenant is a thread-local), after the
        // service has checked permission, filters and size; so an error is still a normal Problem Details answer.
        exports.export(new Request(q, manufacturerId, dosageForm, schedule, status), format, (filename, contentType) -> {
            response.setContentType(contentType);
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            return response.getOutputStream();
        });
    }

    @Operation(summary = "Lists for the medicine form: every active manufacturer, dosage forms in use, schedules")
    @ApiResponse(responseCode = "200", description = "The form lists")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/form-options")
    ItemFormOptions itemFormOptions() {
        return edits.formOptions();
    }

    @Operation(summary = "One medicine", description = "ETag = the medicine's version; send it back in If-Match.")
    @ApiResponse(responseCode = "200", description = "The medicine")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @GetMapping("/{id}")
    ResponseEntity<ItemDetail> getItem(@PathVariable UUID id) {
        ItemDetail item = edits.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(item.version())).body(item);
    }

    @Operation(summary = "Who changed this medicine, newest first (Medicine details)",
            description = "Only this medicine's entries, with the values that changed. Needs catalog.item.view.")
    @ApiResponse(responseCode = "200", description = "The newest changes")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @GetMapping("/{id}/history")
    List<ItemHistoryEntry> getItemHistory(@PathVariable UUID id,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return history.history(id, size);
    }

    @Operation(summary = "Substitute medicines: the same salts and strengths in the same dosage form",
            description = "Other active medicines of the business whose composition (salts and strengths, in any "
                    + "order) and dosage form match. unavailableReason says why there is no lookup (NO_COMPOSITION, "
                    + "NO_DOSAGE_FORM). At most 100, by name. Read only.")
    @ApiResponse(responseCode = "200", description = "The substitutes (may be empty)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @GetMapping("/{id}/substitutes")
    ItemSubstitutes getItemSubstitutes(@PathVariable UUID id) {
        return substituteService.substitutes(id);
    }

    @Operation(summary = "Drug reference of a medicine, salt by salt (CAT-21)",
            description = "US label sections for a pharmacist to read. available=false: no provider is set up or it did "
                    + "not answer. Reference only; it never fills a field or decides a sale.")
    @ApiResponse(responseCode = "200", description = "One entry per salt; leaflet is null when the source has none")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @GetMapping("/{id}/drug-reference")
    DrugReferencePanel getItemDrugReference(@PathVariable UUID id) {
        return drugReference.panel(id);
    }

    @Operation(summary = "Change a medicine (whole set of details)",
            description = "If-Match: the medicine's version. Blank text clears a field. manufacturerName picks your "
                    + "manufacturer with that name (ignoring case) or adds it. Saving without changes keeps the "
                    + "version. Audited with the changed values. A new marketer and brand are added too, and the salts and "
                    + "composition when the medicine came from the reference or referenceId is sent. classification "
                    + "files the medicine under a category, therapeutic class and pack unit by id, or by name (added "
                    + "when new); without it they stay as they are. A pack unit can be set once, not changed.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "CATALOG_SCHEDULE_UNKNOWN, CATALOG_PACK_QUANTITY_INVALID, "
            + "COMMON_IF_MATCH_INVALID, CATALOG_CATEGORY_NOT_FOUND, CATALOG_CLASS_NOT_FOUND, CATALOG_UNIT_NOT_FOUND, "
            + "CATALOG_CATEGORY_INACTIVE, CATALOG_CLASS_INACTIVE, CATALOG_UNIT_INACTIVE, CATALOG_UNIT_NAME_INVALID, "
            + "field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "CATALOG_ITEM_CODE_TAKEN, COMMON_VERSION_CONFLICT, "
            + "CATALOG_ITEM_UNIT_FIXED")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ItemDetail> updateItem(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ItemUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        ItemDetail item = edits.update(id, new ItemChange(text(r.code()), text(r.name()), text(r.printName()),
                text(r.brand()), text(r.genericName()), text(r.composition()), text(r.manufacturerName()),
                text(r.dosageForm()), text(r.packType()),
                text(r.packQuantity()) == null ? null : new BigDecimal(r.packQuantity().trim()), text(r.packLabel()),
                text(r.schedule()), r.rxRequired(), text(r.hsnCode()), r.active(), version, text(r.marketedBy())),
                r.classification() == null ? null : r.classification().change(), text(r.referenceId()) != null);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(item.version())).body(item);
    }

    @Operation(summary = "Merge a duplicate medicine into another (final, no unmerge)",
            description = "keepId survives, mergeId is made inactive and points at it; it stays readable but can't be "
                    + "edited or reactivated. Both must be active, not merged before, and share manufacturer, "
                    + "dosage form and schedule. keepVersion / mergeVersion are the versions you saw (ETag). "
                    + "Needs catalog.item.merge. Audited on both medicines.")
    @ApiResponse(responseCode = "200", description = "Merged; the surviving medicine (ETag = its new version) and "
            + "the merged id")
    @ApiResponse(responseCode = "400", description = "Field errors (ids and versions are required)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "CATALOG_ITEM_MERGE_SAME, CATALOG_ITEM_MERGE_INACTIVE, "
            + "CATALOG_ITEM_MERGE_ALREADY_MERGED, CATALOG_ITEM_MERGE_MISMATCH (errors[] names each field)")
    @PostMapping(path = "/merge", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<MergeResult> mergeItems(@Valid @RequestBody ItemMergeRequest r) {
        MergeResult result = merges.merge(new MergeCommand(r.keepId(), r.mergeId(), r.keepVersion(),
                r.mergeVersion()));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(result.item().version())).body(result);
    }

    /** Ids and the versions the person saw; messages match the Zod schema {@code itemMergeForm}. */
    record ItemMergeRequest(
            @NotNull(message = "Choose the medicine to keep.") UUID keepId,
            @NotNull(message = "Choose the medicine to merge.") UUID mergeId,
            @NotNull(message = "Reload the medicines and try again.")
            @Min(value = 0, message = "Reload the medicines and try again.") Long keepVersion,
            @NotNull(message = "Reload the medicines and try again.")
            @Min(value = 0, message = "Reload the medicines and try again.") Long mergeVersion) {
    }

    /** Trimmed, blank = not set. */
    private static String text(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /**
     * Every editable value of a medicine (PUT replaces them all). Limits follow the item table's columns and
     * constraints (V202611301000); text has no control characters. {@code packQuantity} is a decimal string with up to
     * 3 decimals (loose units). {@code schedule} is a code from the options, or blank while it isn't confirmed.
     */
    record ItemUpdateRequest(
            @Size(max = ItemFieldRules.CODE_MAX) @Pattern(regexp = ItemFieldRules.CODE,
                    message = ItemFieldRules.CODE_MESSAGE) String code,
            @NotBlank @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String name,
            @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String printName,
            @Size(max = ItemFieldRules.BRAND_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String brand,
            @Size(max = ItemFieldRules.GENERIC_NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String genericName,
            @Size(max = ItemFieldRules.COMPOSITION_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String composition,
            @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String manufacturerName,
            @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String marketedBy,
            @Size(max = ItemFieldRules.DOSAGE_FORM_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String dosageForm,
            @Size(max = ItemFieldRules.PACK_TYPE_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packType,
            @Pattern(regexp = ItemFieldRules.PACK_QUANTITY, message = ItemFieldRules.PACK_QUANTITY_MESSAGE) String packQuantity,
            @Size(max = ItemFieldRules.PACK_LABEL_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packLabel,
            @Size(max = ItemFieldRules.SCHEDULE_MAX) String schedule,
            Boolean rxRequired,
            @Pattern(regexp = ItemFieldRules.HSN, message = ItemFieldRules.HSN_MESSAGE) String hsnCode,
            @NotNull Boolean active,
            @Pattern(regexp = "^(DDID|SEED)[A-Z0-9]{4,20}$", message = "That isn't a medicine reference id.") String referenceId,
            @Valid ItemClassification classification) {
    }

    /** Category, therapeutic class and pack unit, each by id or by the name of one that may not exist yet. */
    record ItemClassification(UUID categoryId,
            @Size(max = 100) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String categoryName,
            UUID therapeuticClassId,
            @Size(max = 100) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String therapeuticClassName,
            UUID packUnitId,
            @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packUnitName) {

        ItemEditService.GroupChange change() {
            return new ItemEditService.GroupChange(categoryId, text(categoryName), therapeuticClassId,
                    text(therapeuticClassName), packUnitId, text(packUnitName));
        }
    }
}
