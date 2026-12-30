package com.setupsworks.marunthagam.modules.compliance.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules;
import com.setupsworks.marunthagam.modules.compliance.service.BannedDrugService;
import com.setupsworks.marunthagam.modules.compliance.service.BannedDrugService.BannedDrugCheck;
import com.setupsworks.marunthagam.modules.compliance.service.BannedDrugService.Created;
import com.setupsworks.marunthagam.modules.compliance.service.BannedDrugService.BannedDrug;
import com.setupsworks.marunthagam.modules.compliance.service.BannedDrugService.BannedDrugPage;
import com.setupsworks.marunthagam.modules.compliance.service.BannedDrugService.BannedDrugMatches;
import com.setupsworks.marunthagam.modules.compliance.service.BannedDrugService.BannedDrugOptions;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Banned and recalled drugs (/compliance/banned-drugs, CAT-12, CMP-06). Permission is checked in the service; tenant
 * from the token. The pharmacy decides every entry; the official list staff load only suggests them.
 */
@RestController
@RequestMapping(path = "/api/v1/compliance/banned-drugs", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Banned drugs", description = "The banned and recalled drugs a pharmacy records from official notices.")
class BannedDrugController {

    private static final String KIND_PATTERN = "(?i)BANNED|RECALLED";

    private final BannedDrugService service;

    BannedDrugController(BannedDrugService service) {
        this.service = service;
    }

    @Operation(summary = "Banned and recalled drugs (page envelope)",
            description = "Newest notice first. Filters (all optional): q (2+ characters over title, reference "
                    + "number, batch number and medicine name), kind (BANNED or RECALLED), status (ACTIVE, LIFTED or "
                    + "ALL; default ACTIVE), itemId, from / to (notice date, yyyy-MM-dd, inclusive). size defaults to "
                    + "meno.compliance.banned.default-page-size and may be at most max-page-size. summary counts the "
                    + "whole list: activeBanned, activeRecalled, lifted. Needs compliance.banned.view.")
    @ApiResponse(responseCode = "200", description = "One page of entries and the counts")
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_BANNED_SEARCH_TOO_SHORT, "
            + "COMPLIANCE_BANNED_KIND_INVALID, COMPLIANCE_BANNED_STATUS_INVALID, "
            + "COMPLIANCE_BANNED_DATE_RANGE_INVALID, COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    BannedDrugPage listEntries(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 20) String kind,
            @RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID itemId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) @Min(0) Integer page, @RequestParam(required = false) Integer size) {
        return service.list(new BannedDrugService.Filters(q, kind, status, itemId, from, to), page, size);
    }

    @Operation(summary = "Choices and limits for the banned drug screen",
            description = "The kinds and statuses, the text limits, and mode: ENFORCED, sales and purchases "
                    + "refuse what an active entry linked to a medicine covers.")
    @ApiResponse(responseCode = "200", description = "The choices")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    BannedDrugOptions getBannedDrugOptions() {
        return service.options();
    }

    @Operation(summary = "Is this medicine (and batch) on the list?",
            description = "The ACTIVE entries covering the medicine: linked to it and either naming no batch or naming "
                    + "this batch (case ignored; without batchNo only whole-medicine entries match). blocked = any "
                    + "match, and mode is ENFORCED: such a medicine or batch can't be sold, ordered or taken into "
                    + "stock (INVENTORY_ITEM_PROHIBITED). Needs compliance.banned.view.")
    @ApiResponse(responseCode = "200", description = "The matching entries")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED (itemId missing or not a UUID)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/check")
    BannedDrugCheck checkMedicine(@RequestParam UUID itemId,
            @RequestParam(required = false) @Size(max = BannedDrugRules.BATCH_MAX) String batchNo) {
        return service.check(itemId, batchNo);
    }

    @Operation(summary = "Medicines that match the official banned list",
            description = "The business's medicines whose composition has the same salts as a notice staff loaded "
                    + "(strengths, brackets and order ignored). A match blocks nothing: record an entry for the medicine "
                    + "or dismiss it. total counts every open match, items holds the first ones, newest notice first. "
                    + "listLoaded false: staff have not loaded the list. Needs compliance.banned.view.")
    @ApiResponse(responseCode = "200", description = "The state of the list and the open matches")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/matches")
    BannedDrugMatches listOfficialMatches() {
        return service.matches();
    }

    @Operation(summary = "Dismiss a match: not the same medicine",
            description = "The pair is not shown again, also after the list is reloaded. Needs compliance.banned.manage.")
    @ApiResponse(responseCode = "204", description = "Dismissed")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_BANNED_MATCH_NOT_FOUND (also another business's medicine)")
    @PostMapping(path = "/matches/dismiss", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Void> dismissOfficialMatch(@Valid @RequestBody BannedDrugMatchDismissRequest r) {
        service.dismiss(r.noticeId(), r.itemId(), r.note());
        return ResponseEntity.noContent().build();
    }

    record BannedDrugMatchDismissRequest(@NotNull UUID noticeId, @NotNull UUID itemId,
            @NotBlank(message = "Write why it is not the same medicine.")
            @Size(min = BannedDrugRules.LIFT_NOTE_MIN, max = BannedDrugRules.LIFT_NOTE_MAX,
                    message = "Write a note of 3 to 200 characters.")
            @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String note) {
    }

    @Operation(summary = "One entry", description = "ETag = version. Another business's id is 404.")
    @ApiResponse(responseCode = "200", description = "The entry")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_BANNED_NOT_FOUND")
    @GetMapping("/{id}")
    ResponseEntity<BannedDrug> getEntry(@PathVariable UUID id) {
        BannedDrug e = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(e.version())).body(e);
    }

    @Operation(summary = "Record a banned or recalled drug",
            description = "kind, title, referenceNo (gazette or notice number) and notifiedOn (not in the future) are "
                    + "required. itemId links a medicine of the business; batchNo only for a recall (null = every "
                    + "batch). The same active notice (kind, title, batch, reference) can't be entered twice. Entries "
                    + "can't be edited or deleted: lift a wrong one with a note and enter it again. Send an "
                    + "Idempotency-Key (UUID): repeating the request with the same key returns the same entry (200, "
                    + "Idempotent-Replayed: true).")
    @ApiResponse(responseCode = "201", description = "Recorded; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_BANNED_ITEM_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "COMPLIANCE_BANNED_DUPLICATE")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_BANNED_BATCH_ONLY_FOR_RECALL, "
            + "COMPLIANCE_BANNED_NOTIFIED_DATE_INVALID, COMMON_IDEMPOTENCY_MISMATCH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BannedDrug> recordEntry(@Valid @RequestBody BannedDrugRequest r,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same entry")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        Created created = service.create(new BannedDrugService.NewBannedDrug(r.kind(), r.title(), r.itemId(),
                r.batchNo(), r.referenceNo(), r.notifiedOn(), r.sourceNote(), r.reason()), idempotencyKey);
        BannedDrug e = created.entry();
        ResponseEntity.BodyBuilder res = created.replayed() ? ResponseEntity.ok().header("Idempotent-Replayed", "true")
                : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/compliance/banned-drugs/" + e.id()))
                .header(HttpHeaders.ETAG, Versions.etag(e.version())).body(e);
    }

    @Operation(summary = "Lift an entry",
            description = "ACTIVE to LIFTED, once. If-Match = the version. liftedOn is not in the future and not "
                    + "before the notice date; note is 3 to 200 characters. The entry stays on record as Lifted.")
    @ApiResponse(responseCode = "200", description = "Lifted; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_BANNED_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "COMPLIANCE_BANNED_ALREADY_LIFTED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_BANNED_LIFT_DATE_INVALID")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/lift", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BannedDrug> liftEntry(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody BannedDrugLiftRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        BannedDrug e = service.lift(id, new BannedDrugService.Lift(r.liftedOn(), r.note(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(e.version())).body(e);
    }

    /** Limits follow the table (V202612091100). */
    record BannedDrugRequest(
            @NotBlank(message = "Choose banned or recalled.")
            @Pattern(regexp = KIND_PATTERN, message = "Choose banned or recalled.") String kind,
            @NotBlank(message = "Enter what is banned or recalled.")
            @Size(max = BannedDrugRules.TITLE_MAX, message = "Keep the name under 200 characters.")
            @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String title,
            UUID itemId,
            @Size(max = BannedDrugRules.BATCH_MAX, message = "Keep the batch number under 40 characters.")
            @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String batchNo,
            @NotBlank(message = "Enter the gazette or notice number.")
            @Size(max = BannedDrugRules.REFERENCE_MAX, message = "Keep the notice number under 100 characters.")
            @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String referenceNo,
            @NotNull(message = "Enter the notice date.") LocalDate notifiedOn,
            @Size(max = BannedDrugRules.SOURCE_MAX, message = "Keep the source under 300 characters.")
            @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String sourceNote,
            @Size(max = BannedDrugRules.REASON_MAX, message = "Keep the reason under 300 characters.")
            @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String reason) {
    }

    record BannedDrugLiftRequest(
            @NotNull(message = "Enter the date it was lifted.") LocalDate liftedOn,
            @NotBlank(message = "Write why it was lifted.")
            @Size(min = BannedDrugRules.LIFT_NOTE_MIN, max = BannedDrugRules.LIFT_NOTE_MAX,
                    message = "Write a note of 3 to 200 characters.")
            @Pattern(regexp = BannedDrugRules.TEXT_PATTERN, message = BannedDrugRules.TEXT_MESSAGE) String note) {
    }
}
