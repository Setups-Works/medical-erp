package com.setupsworks.marunthagam.modules.accounting.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.accounting.service.YearClosingService;
import com.setupsworks.marunthagam.modules.accounting.service.YearClosingService.Detail;
import com.setupsworks.marunthagam.modules.accounting.service.YearClosingService.Started;
import com.setupsworks.marunthagam.modules.accounting.service.YearClosingService.Years;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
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

/** Financial year management and year-end closing (PLT-04). Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/year-closing", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Year closing", description = "Financial years, starting the next one, closing a year that has ended and the carry-forward record.")
class YearClosingController {

    @Schema(name = "YearStartRequest")
    record StartRequest(UUID companyId) {
    }

    @Schema(name = "YearCloseRequest")
    record CloseRequest(String note) {
    }

    @Schema(name = "YearReopenRequest")
    record ReopenRequest(String reason) {
    }

    private final YearClosingService service;

    YearClosingController(YearClosingService service) {
        this.service = service;
    }

    @Operation(operationId = "listFinancialYears", summary = "The financial years of every company with what blocks closing and the closing record", description = "Needs accounting.yearclose.view.")
    @GetMapping("/years")
    Years list() {
        return service.list();
    }

    @Operation(operationId = "startNextFinancialYear", summary = "Start the next financial year of a company", description = "Needs accounting.yearclose.manage. The day after the latest year ends, a year long; the earlier year's number series continue from 1. 409 YEAR_START_TOO_EARLY.")
    @PostMapping(path = "/years", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Started> start(@RequestBody StartRequest r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.startNext(r.companyId()));
    }

    @Operation(operationId = "getYearClosing", summary = "What a closed year carried forward: ledger balances, the year's movement, net profit and stock", description = "Needs accounting.yearclose.view. 404 YEAR_CLOSING_NOT_FOUND when the year was never closed.")
    @GetMapping("/years/{id}/closing")
    Detail closing(@PathVariable UUID id) {
        return service.detail(id);
    }

    @Operation(operationId = "closeFinancialYear", summary = "Close a financial year that has ended",
            description = "Needs accounting.yearclose.manage. If-Match = the year's version. After its last day, with the next year started and every earlier year closed; records the carry-forward, locks the year's dates (period lock) and marks it CLOSED. 409 YEAR_CLOSE_BLOCKED.")
    @PostMapping(path = "/years/{id}/close", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> close(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody CloseRequest r) {
        return ResponseEntity.ok().body(service.close(id, r.note(), ifMatch));
    }

    @Operation(operationId = "reopenFinancialYear", summary = "Reopen a closed financial year, with a reason", description = "Needs accounting.yearclose.reopen. If-Match = the year's version. Unlocks the year's dates; refused while the next year is closed (YEAR_NEXT_CLOSED).")
    @PostMapping(path = "/years/{id}/reopen", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> reopen(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody ReopenRequest r) {
        return ResponseEntity.ok().body(service.reopen(id, r.reason(), ifMatch));
    }
}
