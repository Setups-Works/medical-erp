package com.setupsworks.marunthagam.modules.purchase.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.dto.request.ShortBookCloseRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.ShortBookRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ReorderSuggestionsResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ShortBookEntryResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ShortBookResponse;
import com.setupsworks.marunthagam.modules.purchase.service.ReorderService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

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

/** Reorder suggestions and the short book (/inventory/reorder). Permissions are checked here; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Reorder", description = "What to order in a branch, and the short book.")
@RequiresPermission("purchase.reorder.view")
class ReorderController {

    private final ReorderService service;

    ReorderController(ReorderService service) {
        this.service = service;
    }

    @Operation(summary = "What to order in a branch",
            description = "CALCULATIONS.md section 17. Without branchId, the first branch the person works at.")
    @ApiResponse(responseCode = "200", description = "Medicines in the short book or at their reorder point")
    @ApiResponse(responseCode = "400", description = "PURCHASE_ORDER_BRANCH_INVALID")
    @GetMapping("/reorder/suggestions")
    ReorderSuggestionsResponse getReorderSuggestions(@RequestParam(required = false) UUID branchId) {
        return service.suggestions(branchId);
    }

    @Operation(summary = "Download the reorder suggestions (CSV)")
    @GetMapping(path = "/reorder/suggestions/export", produces = "text/csv")
    void exportReorderSuggestions(@RequestParam(required = false) UUID branchId, HttpServletResponse response) {
        service.export(branchId, ReportDownload.sink(response));
    }

    @Operation(summary = "The short book of a branch")
    @ApiResponse(responseCode = "200", description = "Newest first")
    @GetMapping("/short-book")
    ShortBookResponse listShortBook(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 10) String status) {
        return service.shortBook(branchId, status);
    }

    @Operation(summary = "Add a medicine to the short book")
    @ApiResponse(responseCode = "201", description = "Added")
    @ApiResponse(responseCode = "409", description = "PURCHASE_SHORTBOOK_EXISTS")
    @RequiresPermission("purchase.reorder.manage")
    @PostMapping(path = "/short-book", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ShortBookEntryResponse> addToShortBook(@Valid @RequestBody ShortBookRequest r) {
        ShortBookEntryResponse e = service.add(r);
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(e.version())).body(e);
    }

    @Operation(summary = "Mark a short book entry ordered or closed", description = "If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Closed")
    @ApiResponse(responseCode = "404", description = "PURCHASE_SHORTBOOK_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @RequiresPermission("purchase.reorder.manage")
    @PostMapping(path = "/short-book/{id}/close", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ShortBookEntryResponse> closeShortBookEntry(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ShortBookCloseRequest r) {
        ShortBookEntryResponse e = service.close(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(e.version())).body(e);
    }
}
