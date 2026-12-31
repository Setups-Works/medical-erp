package com.setupsworks.marunthagam.modules.returns.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.returns.dto.request.ReturnInspectionRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnInspectionLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnInspectionOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnInspectionPageResponse;
import com.setupsworks.marunthagam.modules.returns.service.ReturnInspectionService;
import com.setupsworks.marunthagam.modules.returns.service.ReturnInspectionService.Filters;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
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
 * Return inspection (RET-08, /returns/inspection). Thin: validates the request, calls the service. The permission is
 * checked in the service; the tenant comes from the token only. Recording a result never moves stock.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/return-inspections", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("returns.inspection.view")
@Tag(name = "Return inspection", description = "A pharmacist decides, for each line of a returned sale, whether it is "
        + "saleable, damaged or expired, before stock goes back. Only the decision is recorded: no stock moves, and "
        + "posting a return, the damaged-stock bucket and the ledger entry are not built. Quantities are decimal text "
        + "with 4 decimals.")
class ReturnInspectionController {

    private final ReturnInspectionService service;

    ReturnInspectionController(ReturnInspectionService service) {
        this.service = service;
    }

    @Operation(summary = "Returned items to inspect (page envelope)",
            description = "Lines of sales returns, newest return first. status: PENDING (default; lines of DRAFT "
                    + "returns with no result yet), INSPECTED (lines with a result) or ALL; a posted or cancelled "
                    + "return's lines show only once inspected, read only (canInspect false). Filters (optional): "
                    + "q (return number, customer, invoice number, medicine or batch, 2+ characters), branchId, "
                    + "from / to (return date, yyyy-MM-dd, inclusive). summary counts pending and inspected lines "
                    + "for the same q / branch / dates whatever the status. Needs returns.inspection.view.")
    @ApiResponse(responseCode = "200", description = "One page of lines")
    @ApiResponse(responseCode = "400", description = "RETURNS_INSPECTION_STATUS_INVALID, "
            + "RETURNS_INSPECTION_SEARCH_TOO_SHORT, RETURNS_INSPECTION_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_INSPECTION_BRANCH_NOT_FOUND")
    @GetMapping
    ReturnInspectionPageResponse list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) @Size(max = 100) String q, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(new Filters(status, q, branchId, from, to), page, size);
    }

    @Operation(summary = "What the screen needs",
            description = "The three results with labels and the restock mark each sets, the longest note and the "
                    + "status filters. Needs returns.inspection.view.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    ReturnInspectionOptionsResponse options() {
        return service.options();
    }

    @Operation(summary = "Record or change the result of one returned line",
            description = "result: SALEABLE, DAMAGED or EXPIRED; note optional (up to 200 characters). If-Match = "
                    + "the line's version (the version in the list). Allowed while the return is a DRAFT. Sets the "
                    + "line's restock mark (SALEABLE, or NOT_SALEABLE for DAMAGED / EXPIRED); nothing is restocked "
                    + "and no stock moves. Answers the line with ETag = the new version. Needs "
                    + "returns.inspection.manage.")
    @ApiResponse(responseCode = "200", description = "Recorded; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "RETURNS_INSPECTION_RESULT_INVALID, "
            + "RETURNS_INSPECTION_NOTE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_INSPECTION_LINE_NOT_FOUND (also another tenant's line)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_INSPECTION_NOT_DRAFT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("returns.inspection.manage")
    @PostMapping("/lines/{lineId}")
    ResponseEntity<ReturnInspectionLineResponse> record(@PathVariable UUID lineId, @Valid @RequestBody ReturnInspectionRequest body,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        ReturnInspectionLineResponse line = service.record(lineId, body, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(line.version())).body(line);
    }
}
