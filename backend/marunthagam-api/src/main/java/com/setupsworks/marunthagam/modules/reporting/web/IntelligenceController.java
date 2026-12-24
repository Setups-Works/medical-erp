package com.setupsworks.marunthagam.modules.reporting.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.IntelligenceService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Customer and product intelligence (/reports/intelligence, ANX-04, ANX-10). Read-only. */
@RestController
@Validated
@RequestMapping(path = "/api/v1/reports/intelligence", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer and product intelligence")
class IntelligenceController {

    private final IntelligenceService service;

    IntelligenceController(IntelligenceService service) {
        this.service = service;
    }

    @Operation(operationId = "listFlaggedCustomers", summary = "Customers close to their credit limit, lapsed, late against their habit or buying less",
            description = "Needs reporting.intelligence.view. flag OVER_LIMIT, NEAR_LIMIT, LAPSED, AT_RISK or DECLINING. Credit flags need party.outstanding.view and every branch.")
    @GetMapping("/customers")
    IntelligenceService.CustomerPage customers(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) String flag, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.customers(branchId, flag, q, page, size);
    }

    @Operation(operationId = "exportFlaggedCustomers", summary = "The flagged customers as CSV", description = "Needs reporting.intelligence.export.")
    @GetMapping(path = "/customers/export", produces = { ReportDownload.CSV, MediaType.APPLICATION_JSON_VALUE })
    void exportCustomers(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) String flag, @RequestParam(required = false) @Size(max = 100) String q, HttpServletResponse response) {
        service.exportCustomers(branchId, flag, q, ReportDownload.sink(response));
    }

    @Operation(operationId = "getFlaggedCustomer", summary = "A customer's latest bills and what they buy less of", description = "Also needs party.customer.view and sales.invoice.view.")
    @GetMapping("/customers/{id}")
    IntelligenceService.CustomerDetail customer(@PathVariable UUID id, @RequestParam(required = false) UUID branchId) {
        return service.customer(id, branchId);
    }

    @Operation(operationId = "listExpectedRefills", summary = "When customers are expected to need a medicine again",
            description = "The last purchase plus the middle gap between purchases. state LATE, DUE, UPCOMING or STOPPED. Also needs party.customer.view and sales.invoice.view.")
    @GetMapping("/refills")
    IntelligenceService.RefillPage refills(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) String state, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "7") @Min(1) @Max(60) int soonDays, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.refills(branchId, state, q, soonDays, page, size);
    }

    @Operation(operationId = "listFlaggedMedicines", summary = "Medicines on the shelf that are dead, slow or selling less", description = "Needs reporting.intelligence.view. flag DEAD, DECLINING or SLOW.")
    @GetMapping("/medicines")
    IntelligenceService.MedicinePage medicines(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) String flag, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.medicines(branchId, flag, q, page, size);
    }

    @Operation(operationId = "exportFlaggedMedicines", summary = "The flagged medicines as CSV", description = "Needs reporting.intelligence.export.")
    @GetMapping(path = "/medicines/export", produces = { ReportDownload.CSV, MediaType.APPLICATION_JSON_VALUE })
    void exportMedicines(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) String flag, @RequestParam(required = false) @Size(max = 100) String q, HttpServletResponse response) {
        service.exportMedicines(branchId, flag, q, ReportDownload.sink(response));
    }

    @Operation(operationId = "getFlaggedMedicine", summary = "Units sold each month and the latest bills with a medicine", description = "Also needs sales.invoice.view. No customer names.")
    @GetMapping("/medicines/{id}")
    IntelligenceService.MedicineDetail medicine(@PathVariable UUID id, @RequestParam(required = false) UUID branchId) {
        return service.medicine(id, branchId);
    }
}
