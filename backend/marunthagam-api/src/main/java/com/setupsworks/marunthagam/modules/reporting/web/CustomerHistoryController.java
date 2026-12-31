package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.service.CustomerHistoryService;
import com.setupsworks.marunthagam.modules.reporting.service.CustomerHistoryService.BillPage;
import com.setupsworks.marunthagam.modules.reporting.service.CustomerHistoryService.PrescriptionPage;
import com.setupsworks.marunthagam.modules.reporting.service.CustomerHistoryService.ReturnPage;
import com.setupsworks.marunthagam.modules.reporting.service.CustomerHistoryService.Summary;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Customer history, "customer 360" (CRM-01). Lives in reporting beside the customer ledger and reads sales, returns,
 * compliance and party through their facades. Permissions are checked in the service; tenant from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/customers/{customerId}/history", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer history", description = "One retail customer on one page: bills, returns, prescriptions, outstanding and refill pattern.")
class CustomerHistoryController {

    private final CustomerHistoryService service;

    CustomerHistoryController(CustomerHistoryService service) {
        this.service = service;
    }

    @Operation(operationId = "getCustomerHistorySummary", summary = "A customer's header figures, outstanding and refill pattern",
            description = "Identity, phone, group and credit terms; number of bills, total billed (posted invoices minus "
                    + "posted credit notes), average bill, first and last purchase date; the closing outstanding and overdue "
                    + "amount as of today (only for people who may see outstanding and work at every branch); and the refill "
                    + "pattern: medicines bought on at least the configured number of different days in the configured "
                    + "window, with the median gap and the day after that gap. Figures cover only the branches the viewer "
                    + "works at. access says which sections the viewer may open (prescriptions are never read here). A "
                    + "customer merged into another answers 200 with mergedIntoId and empty figures. Only retail customers "
                    + "(not retailers). Money is a decimal string with 4 places.")
    @ApiResponse(responseCode = "200", description = "The summary")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND (also a retailer, supplier or doctor, or another tenant's customer)")
    @GetMapping("/summary")
    Summary summary(@PathVariable UUID customerId) {
        return service.summary(customerId);
    }

    @Operation(operationId = "listCustomerHistoryBills", summary = "A customer's posted bills, newest first",
            description = "Posted sales invoices made out to the customer at the viewer's branches, newest first, "
                    + "optionally between two inclusive invoice dates. filteredTotal sums every matching bill, not only the page.")
    @ApiResponse(responseCode = "200", description = "One page of bills")
    @ApiResponse(responseCode = "400", description = "PARTY_HISTORY_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @GetMapping("/bills")
    BillPage bills(@PathVariable UUID customerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.bills(customerId, from, to, page, size);
    }

    @Operation(operationId = "listCustomerHistoryReturns", summary = "A customer's posted returns (credit notes), newest first",
            description = "Posted credit notes given to the customer at the viewer's branches, including those settled by "
                    + "refund, newest first, optionally between two inclusive dates. filteredTotal sums every matching note.")
    @ApiResponse(responseCode = "200", description = "One page of credit notes")
    @ApiResponse(responseCode = "400", description = "PARTY_HISTORY_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @GetMapping("/returns")
    ReturnPage returns(@PathVariable UUID customerId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.returns(customerId, from, to, page, size);
    }

    @Operation(operationId = "listCustomerHistoryPrescriptions", summary = "Prescriptions linked to a customer's bills, and their prescribers",
            description = "Restricted: needs compliance.prescription.view and a purpose (DISPENSING, CUSTOMER_REQUEST, "
                    + "LEGAL_INSPECTION, PHARMACY_AUDIT or OTHER), exactly like the prescription list. Each prescription shown "
                    + "gets an access event and an audit entry (purpose only). No patient name, address or drug is returned. "
                    + "A prescription counts as the customer's only through the sale it was linked to. doctors counts every "
                    + "matching prescription by prescriber, not only the page.")
    @ApiResponse(responseCode = "200", description = "One page of prescription records and the prescriber counts")
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_ACCESS_PURPOSE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @GetMapping("/prescriptions")
    PrescriptionPage prescriptions(@PathVariable UUID customerId, @RequestParam(required = false) String purpose,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.prescriptions(customerId, purpose, page, size);
    }
}
