package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.CashShiftCloseRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.CashShiftOpenRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftReportResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftTransactionPageResponse;
import com.setupsworks.marunthagam.modules.sales.service.CashShiftService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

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

/** Counter shifts (/sales/counter-closing, POS-14). The permission is checked here. */
@RestController
@RequestMapping(path = "/api/v1/sales/cash-shifts", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.shift.view")
@Tag(name = "Counter closing", description = "Open and close a counter shift with a denomination count and a day-end report.")
class CashShiftController {

    private final CashShiftService service;

    CashShiftController(CashShiftService service) {
        this.service = service;
    }

    @Operation(operationId = "cashShiftOptions", summary = "Branches and the denomination list for the counter closing screen")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = CashShiftOptionsResponse.class)))
    @GetMapping("/options")
    CashShiftOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listCashShifts", summary = "Shifts, newest first", description = "Needs sales.shift.view; limited to the branches the person works at. status OPEN | CLOSED | ALL (default).")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = CashShiftPageResponse.class)))
    @ApiResponse(responseCode = "400", description = "SALES_SHIFT_STATUS_INVALID")
    @ApiResponse(responseCode = "404", description = "SALES_SHIFT_BRANCH_NOT_FOUND")
    @GetMapping
    CashShiftPageResponse list(@RequestParam(required = false) String status, @RequestParam(required = false) UUID branchId, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, branchId, page, size);
    }

    @Operation(operationId = "currentCashShift", summary = "The open shift of a branch with live figures (204 when none is open)")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = CashShiftReportResponse.class)))
    @ApiResponse(responseCode = "204", description = "No open shift")
    @GetMapping("/current")
    ResponseEntity<CashShiftReportResponse> current(@RequestParam UUID branchId) {
        CashShiftReportResponse r = service.current(branchId);
        return r == null ? ResponseEntity.noContent().build() : ResponseEntity.ok().eTag("\"" + r.version() + "\"").body(r);
    }

    @Operation(operationId = "getCashShift", summary = "One shift as the day-end report",
            description = "An open shift shows live figures; a closed one shows the snapshot taken at closing: bills, sales, what came in per tender, cash sales, expected and counted cash by denomination, and the difference.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = CashShiftReportResponse.class)))
    @ApiResponse(responseCode = "404", description = "SALES_SHIFT_NOT_FOUND (also another business's)")
    @GetMapping("/{id}")
    ResponseEntity<CashShiftReportResponse> get(@PathVariable UUID id) {
        CashShiftReportResponse r = service.get(id);
        return ResponseEntity.ok().eTag("\"" + r.version() + "\"").body(r);
    }

    @Operation(operationId = "listCashShiftTransactions", summary = "The counter transactions of a shift: bills posted while it was open, newest first",
            description = "Needs sales.shift.view. For an open shift the window runs to now. cash = the bill total less what was paid by UPI, card, wallet or credit.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = CashShiftTransactionPageResponse.class)))
    @ApiResponse(responseCode = "404", description = "SALES_SHIFT_NOT_FOUND")
    @GetMapping("/{id}/transactions")
    CashShiftTransactionPageResponse transactions(@PathVariable UUID id, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.transactions(id, page, size);
    }

    @Operation(operationId = "openCashShift", summary = "Open a shift with a float",
            description = "Needs sales.shift.manage at a branch the person works at. One open shift per branch (409 SALES_SHIFT_ALREADY_OPEN). Idempotency-Key makes a retry return the first shift.")
    @ApiResponse(responseCode = "201", description = "Opened", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = CashShiftReportResponse.class)))
    @ApiResponse(responseCode = "400", description = "SALES_SHIFT_FLOAT_INVALID, SALES_SHIFT_BRANCH_INVALID")
    @ApiResponse(responseCode = "409", description = "SALES_SHIFT_ALREADY_OPEN")
    @RequiresPermission("sales.shift.manage")
    @PostMapping
    ResponseEntity<CashShiftReportResponse> open(@RequestBody CashShiftOpenRequest body, @RequestHeader(name = "Idempotency-Key", required = false) UUID key) {
        CashShiftReportResponse r = service.open(body, key);
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + r.version() + "\"").body(r);
    }

    @Operation(operationId = "closeCashShift", summary = "Close a shift with the cash counted by denomination",
            description = "Needs sales.shift.manage; If-Match carries the version. counts: denomination (from the configured list) and a whole number of notes or coins. Expected cash = opening float + the cash kept from the bills posted in the shift; "
                    + "a difference needs a note (422 SALES_SHIFT_VARIANCE_NOTE_REQUIRED). Freezes the day-end report.")
    @ApiResponse(responseCode = "200", description = "Closed", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = CashShiftReportResponse.class)))
    @ApiResponse(responseCode = "400", description = "SALES_SHIFT_DENOMINATION_INVALID, SALES_SHIFT_DENOMINATION_DUPLICATE, SALES_SHIFT_COUNT_INVALID, SALES_SHIFT_NOTE_INVALID")
    @ApiResponse(responseCode = "409", description = "SALES_SHIFT_NOT_OPEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "SALES_SHIFT_VARIANCE_NOTE_REQUIRED")
    @RequiresPermission("sales.shift.manage")
    @PostMapping("/{id}/close")
    ResponseEntity<CashShiftReportResponse> close(@PathVariable UUID id, @RequestBody CashShiftCloseRequest body, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        CashShiftReportResponse r = service.close(id, body, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().eTag("\"" + r.version() + "\"").body(r);
    }
}
