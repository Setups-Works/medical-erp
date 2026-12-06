package com.setupsworks.meno.modules.catalog.web;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.common.web.Versions;
import com.setupsworks.meno.modules.catalog.domain.ItemFieldRules;
import com.setupsworks.meno.modules.catalog.service.ItemEditService;
import com.setupsworks.meno.modules.catalog.service.ItemExportService;
import com.setupsworks.meno.modules.catalog.service.ItemExportService.Request;
import com.setupsworks.meno.modules.catalog.service.ItemEditService.ItemChange;
import com.setupsworks.meno.modules.catalog.service.ItemEditService.ItemDetail;
import com.setupsworks.meno.modules.catalog.service.ItemEditService.ItemFormOptions;
import com.setupsworks.meno.modules.catalog.service.ItemHistoryService;
import com.setupsworks.meno.modules.catalog.service.ItemHistoryService.ItemHistoryEntry;
import com.setupsworks.meno.modules.catalog.service.ItemSubstituteService;
import com.setupsworks.meno.modules.catalog.service.ItemSubstituteService.ItemSubstitutes;
import com.setupsworks.meno.modules.catalog.service.ItemMergeService;
import com.setupsworks.meno.modules.catalog.service.ItemMergeService.MergeCommand;
import com.setupsworks.meno.modules.catalog.service.ItemMergeService.MergeResult;
import com.setupsworks.meno.modules.catalog.service.ItemListService;
import com.setupsworks.meno.modules.catalog.service.ItemListService.ItemListOptions;
import com.setupsworks.meno.modules.catalog.service.ItemListService.ItemPage;
import com.setupsworks.meno.modules.catalog.service.ItemListService.Query;
import com.setupsworks.meno.modules.catalog.service.ItemListService.StatusFilter;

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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

    ItemController(ItemListService service, ItemEditService edits, ItemHistoryService history,
            ItemMergeService merges, ItemExportService exports, ItemSubstituteService substituteService) {
        this.service = service;
        this.edits = edits;
        this.history = history;
        this.merges = merges;
        this.exports = exports;
        this.substituteService = substituteService;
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

    @Operation(summary = "Download the medicines as a CSV file (same columns as the medicine import)",
            description = "The same filters as the list (q, manufacturerId, dosageForm, schedule, status; no paging). "
                    + "UTF-8 with a byte-order mark so Excel opens it; the header row is the import's column labels; "
                    + "sorted by name. A cell starting with = + - @ gets a leading apostrophe. Excel (.xlsx) is not built. "
                    + "Needs catalog.item.export. Written while read, so a large file is not held in memory.")
    @ApiResponse(responseCode = "200", description = "The file, filename medicines-yyyyMMdd.csv",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400", description = "CATALOG_SEARCH_TOO_SHORT, CATALOG_SCHEDULE_UNKNOWN, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "CATALOG_EXPORT_TOO_LARGE (narrow the filters)")
    @GetMapping(path = "/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void exportItems(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID manufacturerId,
            @RequestParam(required = false) @Size(max = 60) String dosageForm,
            @RequestParam(required = false) @Size(max = 10) String schedule,
            @RequestParam(defaultValue = "ACTIVE") StatusFilter status, HttpServletResponse response) {
        // Written straight to the response in this request's thread (the tenant is a thread-local), after the
        // service has checked permission, filters and size; so an error is still a normal Problem Details answer.
        exports.export(new Request(q, manufacturerId, dosageForm, schedule, status), (filename, contentType) -> {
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

    @Operation(summary = "Change a medicine (whole set of details)",
            description = "If-Match: the medicine's version. Blank text clears a field. manufacturerName picks your "
                    + "manufacturer with that name (ignoring case) or adds it. Saving without changes keeps the "
                    + "version. Audited with the changed values.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "CATALOG_SCHEDULE_UNKNOWN, CATALOG_PACK_QUANTITY_INVALID, "
            + "COMMON_IF_MATCH_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "CATALOG_ITEM_CODE_TAKEN, COMMON_VERSION_CONFLICT")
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
                text(r.schedule()), r.rxRequired(), text(r.hsnCode()), r.active(), version));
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
            @Size(max = ItemFieldRules.DOSAGE_FORM_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String dosageForm,
            @Size(max = ItemFieldRules.PACK_TYPE_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packType,
            @Pattern(regexp = ItemFieldRules.PACK_QUANTITY, message = ItemFieldRules.PACK_QUANTITY_MESSAGE) String packQuantity,
            @Size(max = ItemFieldRules.PACK_LABEL_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packLabel,
            @Size(max = ItemFieldRules.SCHEDULE_MAX) String schedule,
            Boolean rxRequired,
            @Pattern(regexp = ItemFieldRules.HSN, message = ItemFieldRules.HSN_MESSAGE) String hsnCode,
            @NotNull Boolean active) {
    }
}
