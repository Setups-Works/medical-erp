package com.setupsworks.marunthagam.modules.accounting.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.accounting.dto.request.CloseYearRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.ReopenYearRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.StartYearRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.YearClosingResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.YearListResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.YearStartedResponse;
import com.setupsworks.marunthagam.modules.accounting.service.YearClosingService;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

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
import org.springframework.web.bind.annotation.RestController;

/** Financial year management and year-end closing (PLT-04). */
@RestController
@RequestMapping(path = "/api/v1/year-closing", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Year closing", description = "Financial years, starting the next one, closing a year that has ended and the carry-forward record.")
@RequiresPermission(YearClosingController.VIEW)
class YearClosingController {

    static final String VIEW = "accounting.yearclose.view";

    private final YearClosingService service;
    private final PermissionChecker permissions;

    YearClosingController(YearClosingService service, PermissionChecker permissions) {
        this.service = service;
        this.permissions = permissions;
    }

    @Operation(operationId = "listFinancialYears", summary = "The financial years of every company with what blocks closing and the closing record", description = "Needs accounting.yearclose.view.")
    @GetMapping("/years")
    YearListResponse list() {
        return service.list();
    }

    @Operation(operationId = "startNextFinancialYear", summary = "Start the next financial year of a company", description = "Needs accounting.yearclose.manage. The day after the latest year ends, a year long; the earlier year's number series continue from 1. 409 YEAR_START_TOO_EARLY.")
    @RequiresPermission("accounting.yearclose.manage")
    @PostMapping(path = "/years", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<YearStartedResponse> start(@RequestBody StartYearRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.startNext(r.companyId()));
    }

    @Operation(operationId = "getYearClosing", summary = "What a closed year carried forward: ledger balances, the year's movement, net profit and stock", description = "Needs accounting.yearclose.view. 404 YEAR_CLOSING_NOT_FOUND when the year was never closed.")
    @GetMapping("/years/{id}/closing")
    YearClosingResponse closing(@PathVariable UUID id) {
        return service.closing(id);
    }

    @Operation(operationId = "closeFinancialYear", summary = "Close a financial year that has ended",
            description = "Needs accounting.yearclose.manage. If-Match = the year's version. After its last day, with the next year started and every earlier year closed; records the carry-forward, locks the year's dates (period lock) and marks it CLOSED. 409 YEAR_CLOSE_BLOCKED.")
    @RequiresPermission("accounting.yearclose.manage")
    @PostMapping(path = "/years/{id}/close", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<YearClosingResponse> close(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody CloseYearRequest r) {
        permissions.require(VIEW); // the answer is the closing record, so both are needed
        return ResponseEntity.ok().body(service.close(id, r.note(), Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "reopenFinancialYear", summary = "Reopen a closed financial year, with a reason", description = "Needs accounting.yearclose.reopen. If-Match = the year's version. Unlocks the year's dates; refused while the next year is closed (YEAR_NEXT_CLOSED).")
    @RequiresPermission("accounting.yearclose.reopen")
    @PostMapping(path = "/years/{id}/reopen", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<YearClosingResponse> reopen(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody ReopenYearRequest r) {
        permissions.require(VIEW);
        return ResponseEntity.ok().body(service.reopen(id, r.reason(), Versions.fromIfMatch(ifMatch)));
    }
}
