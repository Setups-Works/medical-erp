package com.setupsworks.marunthagam.modules.catalog.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.domain.DiscontinuationRules;
import com.setupsworks.marunthagam.modules.catalog.service.ItemDiscontinuationService;
import com.setupsworks.marunthagam.modules.catalog.service.ItemDiscontinuationService.Discontinue;
import com.setupsworks.marunthagam.modules.catalog.service.ItemDiscontinuationService.DiscontinuedPage;
import com.setupsworks.marunthagam.modules.catalog.service.ItemEditService.ItemDetail;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
 * Discontinued items (/masters/items/discontinued, CAT-28). The list needs {@code catalog.item.view}; flagging and
 * resuming need {@code catalog.item.discontinue} (checked in the service). Tenant from the token only.
 */
// No @Validated on purpose: see ItemController (a bad page / size must be a 400 Problem, not a 500).
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class ItemDiscontinuationController {

    private final ItemDiscontinuationService service;

    ItemDiscontinuationController(ItemDiscontinuationService service) {
        this.service = service;
    }

    @Operation(summary = "Discontinued medicines (page envelope)",
            description = "Medicines flagged discontinued, newest date first then by name. q searches name, brand, "
                    + "generic name, composition and code (2+ letters).")
    @ApiResponse(responseCode = "200", description = "One page of flagged medicines")
    @ApiResponse(responseCode = "400", description = "CATALOG_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/discontinued")
    DiscontinuedPage listDiscontinued(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(q, page, size);
    }

    @Operation(summary = "Mark a medicine discontinued, or change the date, reason or replacement",
            description = "If-Match: the medicine's version. The medicine stays active and listed. The date can't be in "
                    + "the future; the reason is 3 to 200 characters; the replacement (optional) is another active "
                    + "medicine of yours that is not discontinued. Saving what is already there keeps the version. "
                    + "Audited.")
    @ApiResponse(responseCode = "200", description = "Saved; the medicine, ETag = the new version")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, COMMON_IF_MATCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "CATALOG_ITEM_DISCONTINUE_DATE_FUTURE, "
            + "CATALOG_ITEM_DISCONTINUE_INACTIVE, CATALOG_ITEM_REPLACEMENT_INVALID")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}/discontinuation", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ItemDetail> discontinue(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody DiscontinueRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        ItemDetail item = service.discontinue(id,
                new Discontinue(r.discontinuedAt(), r.reason(), r.replacementItemId(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(item.version())).body(item);
    }

    @Operation(summary = "Put a discontinued medicine back in use",
            description = "If-Match: the medicine's version. Clears the date, reason and replacement. A medicine that "
                    + "is not discontinued is returned as it is. Audited.")
    @ApiResponse(responseCode = "200", description = "Back in use; the medicine, ETag = the new version")
    @ApiResponse(responseCode = "400", description = "COMMON_IF_MATCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/resume")
    ResponseEntity<ItemDetail> resume(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        ItemDetail item = service.resume(id, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(item.version())).body(item);
    }

    /**
     * {@code discontinuedAt} is a date (yyyy-MM-dd) not after today in India; {@code reason} is free text of 3 to 200
     * characters once trimmed, without control characters; {@code replacementItemId} is optional.
     */
    record DiscontinueRequest(
            @NotNull(message = DiscontinuationRules.DATE_REQUIRED_MESSAGE) LocalDate discontinuedAt,
            @NotNull(message = DiscontinuationRules.REASON_MESSAGE)
            @Pattern(regexp = DiscontinuationRules.REASON, message = DiscontinuationRules.REASON_MESSAGE) String reason,
            UUID replacementItemId) {
    }
}
