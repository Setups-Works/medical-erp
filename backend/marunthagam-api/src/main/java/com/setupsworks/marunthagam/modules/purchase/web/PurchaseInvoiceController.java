package com.setupsworks.marunthagam.modules.purchase.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseInvoiceFilter;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseInvoicePageResponse;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseInvoiceService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Purchase invoices (PUR-02, /purchase/invoices), the list only. Thin: validates the request, calls the service. The
 * permission is checked here; the tenant comes from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/purchase-invoices", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase invoices", description = "Supplier bills entered into the books. Status: DRAFT, POSTED, "
        + "REVERSED. Only the list exists so far: nothing can create an invoice yet. Money is decimal text with 4 "
        + "decimals.")
@RequiresPermission("purchase.invoice.view")
class PurchaseInvoiceController {

    private final PurchaseInvoiceService service;

    PurchaseInvoiceController(PurchaseInvoiceService service) {
        this.service = service;
    }

    @Operation(summary = "Purchase invoices (page envelope)",
            description = "Invoices of every branch of the tenant, newest invoice date first. Drafts and reversed "
                    + "invoices are included (see status). Filters (all optional): status (DRAFT, POSTED, "
                    + "REVERSED, any case), supplierId, branchId, q (our document number, the supplier's invoice "
                    + "number or the supplier's name, 2+ characters), from / to (invoice date, inclusive). "
                    + "taxTotal = CGST + SGST + IGST + cess. Needs purchase.invoice.view.")
    @ApiResponse(responseCode = "200", description = "One page of invoices")
    @ApiResponse(responseCode = "400", description = "PURCHASE_SEARCH_TOO_SHORT, PURCHASE_INVOICE_STATUS_INVALID, "
            + "PURCHASE_INVOICE_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    PurchaseInvoicePageResponse list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID supplierId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(new PurchaseInvoiceFilter(status, supplierId, branchId, q, from, to), page, size);
    }
}
