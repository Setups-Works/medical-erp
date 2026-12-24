package com.setupsworks.marunthagam.modules.party.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.party.service.PartyMergeService;
import com.setupsworks.marunthagam.modules.party.service.PartyMergeService.CandidatePage;
import com.setupsworks.marunthagam.modules.party.service.PartyMergeService.MergeCommand;
import com.setupsworks.marunthagam.modules.party.service.PartyMergeService.MergeResult;
import com.setupsworks.marunthagam.modules.party.service.PartyMergeService.Preview;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Party merge (PTY-31): the two pickers, the preview and the final merge. Tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/parties/merge", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party merge", description = "Merge a duplicate supplier, customer or retailer into another (final).")
class PartyMergeController {

    private final PartyMergeService service;

    PartyMergeController(PartyMergeService service) {
        this.service = service;
    }

    @Operation(operationId = "listPartyMergeCandidates", summary = "Parties of one kind to pick from",
            description = "kind = SUPPLIER, CUSTOMER or RETAILER. Parties already merged away are not listed. q: 2+ "
                    + "characters over name, code, GSTIN, phone. Needs party.record.merge.")
    @ApiResponse(responseCode = "200", description = "One page of parties")
    @ApiResponse(responseCode = "400", description = "PARTY_MERGE_KIND_INVALID, PARTY_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/candidates")
    CandidatePage candidates(@RequestParam String kind, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.candidates(kind, q, page, size);
    }

    @Operation(operationId = "previewPartyMerge", summary = "What a merge would do, side by side",
            description = "The two parties' fields (differing ones flagged), whether the GSTINs differ and how many "
                    + "linked records each holds (documents, payments, ...). Changes nothing. Needs party.record.merge.")
    @ApiResponse(responseCode = "200", description = "The comparison")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND (also another tenant's party)")
    @ApiResponse(responseCode = "422", description = "PARTY_MERGE_SAME, PARTY_MERGE_KIND_MISMATCH, "
            + "PARTY_MERGE_ALREADY_MERGED, PARTY_MERGE_INACTIVE")
    @GetMapping("/preview")
    Preview preview(@RequestParam UUID keepId, @RequestParam UUID mergeId) {
        return service.preview(keepId, mergeId);
    }

    @Operation(operationId = "mergePartiesIntoOne", summary = "Merge a duplicate supplier or customer into another (final, no unmerge)",
            description = "keepId survives, mergeId is made inactive and points at it; it stays readable but can't be "
                    + "changed. Both must be of the same kind, active and not merged before. Every document, "
                    + "payment and price record of the duplicate is moved to the survivor in the same transaction. "
                    + "If both have a GSTIN and they differ, confirmGstinDiffers must be true. keepVersion / "
                    + "mergeVersion are the versions you saw. Needs party.record.merge. Audited on both parties.")
    @ApiResponse(responseCode = "200", description = "Merged; the surviving party (ETag = its new version), the merged "
            + "id and what moved")
    @ApiResponse(responseCode = "400", description = "Field errors (ids and versions are required)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_NOT_FOUND (also another tenant's party)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "PARTY_MERGE_SAME, PARTY_MERGE_KIND_MISMATCH, "
            + "PARTY_MERGE_ALREADY_MERGED, PARTY_MERGE_INACTIVE, PARTY_MERGE_GSTIN_MISMATCH, PARTY_MERGE_DOCUMENT_CLASH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<MergeResult> mergeParties(@Valid @RequestBody PartyMergeRequest r) {
        MergeResult result = service.merge(new MergeCommand(r.keepId(), r.mergeId(), r.keepVersion(),
                r.mergeVersion(), Boolean.TRUE.equals(r.confirmGstinDiffers())));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(result.survivor().version())).body(result);
    }

    /** Ids and the versions the person saw; messages match the Zod schema {@code partyMergeForm}. */
    @Schema(name = "PartyMergeRequest")
    record PartyMergeRequest(
            @NotNull(message = "Choose the party to keep.") UUID keepId,
            @NotNull(message = "Choose the party to merge.") UUID mergeId,
            @NotNull(message = "Reload the parties and try again.")
            @Min(value = 0, message = "Reload the parties and try again.") Long keepVersion,
            @NotNull(message = "Reload the parties and try again.")
            @Min(value = 0, message = "Reload the parties and try again.") Long mergeVersion,
            Boolean confirmGstinDiffers) {
    }
}
