package com.setupsworks.marunthagam.modules.sales.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.sales.dto.request.PosBillRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosBillResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosItemsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosLastBillResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosLastRatesResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosQuoteResponse;
import com.setupsworks.marunthagam.modules.sales.service.PosBillService;
import com.setupsworks.marunthagam.modules.sales.service.RefusedBillRecorder;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The billing counter. Tenant from the token only. */
@RestController
@Validated
@RequestMapping(path = "/api/v1/pos", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.bill.create")
@Tag(name = "Counter billing", description = "Find medicines and batches, price a bill and post it.")
class PosBillController {

    private final PosBillService service;
    private final RefusedBillRecorder refused;

    PosBillController(PosBillService service, RefusedBillRecorder refused) {
        this.service = service;
        this.refused = refused;
    }

    @Operation(summary = "Branches, payment modes and counter settings for the billing screen")
    @ApiResponse(responseCode = "200", description = "The options")
    @GetMapping("/options")
    PosOptionsResponse posOptions() {
        return service.options();
    }

    @Operation(summary = "Medicines with their sellable batches, first expiry first",
            description = "By name, brand, generic name, salt, manufacturer, code or barcode. similar=true: nothing matched as typed, these names look alike.")
    @ApiResponse(responseCode = "200", description = "Up to 20 medicines")
    @ApiResponse(responseCode = "400", description = "SALES_POS_SEARCH_TOO_SHORT")
    @GetMapping("/items")
    PosItemsResponse posItems(@RequestParam @Size(max = 100) String q, @RequestParam(required = false) UUID branchId) {
        return service.search(branchId, q);
    }

    @Operation(summary = "Medicines with the same salts, strength and form: in stock first, then by early expiry and margin")
    @ApiResponse(responseCode = "200", description = "Up to 20 medicines")
    @ApiResponse(responseCode = "404", description = "SALES_POS_ITEM_NOT_FOUND")
    @GetMapping("/items/{itemId}/substitutes")
    PosItemsResponse posSubstitutes(@PathVariable UUID itemId, @RequestParam(required = false) UUID branchId) {
        return service.substitutes(branchId, itemId);
    }

    @Operation(summary = "A customer's last bill with today's stock, to bill it again")
    @ApiResponse(responseCode = "200", description = "The lines; empty when the customer has no bill")
    @ApiResponse(responseCode = "404", description = "SALES_POS_CUSTOMER_NOT_FOUND")
    @GetMapping("/customers/{partyId}/last-bill")
    PosLastBillResponse posLastBill(@PathVariable UUID partyId, @RequestParam(required = false) UUID branchId) {
        return service.lastBill(branchId, partyId);
    }

    @Operation(summary = "What a customer last paid for each medicine")
    @ApiResponse(responseCode = "200", description = "One entry per medicine the customer has bought")
    @GetMapping("/customers/{partyId}/last-rates")
    PosLastRatesResponse posLastRates(@PathVariable UUID partyId, @RequestParam List<UUID> itemId) {
        return service.lastRates(partyId, itemId);
    }

    @Operation(summary = "Price a bill without saving it")
    @ApiResponse(responseCode = "200", description = "Lines and totals")
    @ApiResponse(responseCode = "422", description = "SALES_POS_* (batch, stock, discount, tax or MRP rule)")
    @PostMapping(path = "/quote", consumes = MediaType.APPLICATION_JSON_VALUE)
    PosQuoteResponse posQuote(@Valid @RequestBody PosBillRequest body,
            @io.swagger.v3.oas.annotations.Parameter(description = "The bill's own client id (its Idempotency-Key): a manager's discount approval for that bill lifts the limit in the quote too (POS-21)")
            @org.springframework.web.bind.annotation.RequestParam(required = false) java.util.UUID approvalKey) {
        return service.quote(body, approvalKey);
    }

    @Operation(summary = "Post a counter bill: invoice, payments and stock in one transaction")
    @ApiResponse(responseCode = "201", description = "Posted")
    @ApiResponse(responseCode = "200", description = "The same Idempotency-Key again: the earlier bill")
    @ApiResponse(responseCode = "422", description = "SALES_POS_* or a prescription / credit rule")
    @PostMapping(path = "/bills", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PosBillResponse> posPost(@Valid @RequestBody PosBillRequest body,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey) {
        PosBillResponse bill;
        try {
            bill = service.post(body, idempotencyKey);
        } catch (MarunthagamException e) {
            // The billing transaction has rolled back; keep a note for the exception report (RPT-18).
            if ("INVENTORY_INSUFFICIENT_STOCK".equals(e.code())) {
                refused.record(body.branchId(), e.code(), e.getMessage());
            }
            throw e;
        }
        return ResponseEntity.status(bill.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(bill);
    }
}
